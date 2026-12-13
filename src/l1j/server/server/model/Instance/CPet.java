package l1j.server.server.model.Instance;

import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.storage.cached.CTransaction;
import l1j.server.server.datatables.CObjectDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathInfo;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.companion.basic.buff.CompanionBuffInfo;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.character.companion.basic.exp.CompanionExpPenalty;
import l1j.server.server.model.character.companion.basic.friendship.CompanionFriendShipBonus;
import l1j.server.server.model.character.companion.basic.skills.CompanionClassSkillInfo;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillEffect;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillInfo;
import l1j.server.server.model.character.companion.basic.stat.CompanionStatEffect;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.character.companion.instance.CompanionTraining;
import l1j.server.server.model.character.companion.instance.CompanionUpdateFlag;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.ai.action.dFollow;
import l1j.server.server.model.npc.ai.action.dPetDefault;
import l1j.server.server.model.npc.ai.action.CNpcGetItemAction;
import l1j.server.server.model.world.instance.shared.CEffectTrigger;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CompanionT.eCommand;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.SC_COMPANION_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.SC_COMPANION_SKILL_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.SC_COMPANION_SKILL_NOTI.Skill;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.SC_COMPANION_STATUS_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.SC_UPDATE_INVENTORY_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.templates.CNPCClassConst;
public class CPet extends CNPC{
    private static final Logger COMPANION_LOG = Logger.getLogger(CPet.class.getName());
    private static final AtomicReferenceFieldUpdater<CPet, CIOThreadCallback.WheelTask> FOLLOW_TRANSFER =
            AtomicReferenceFieldUpdater.newUpdater(CPet.class, CIOThreadCallback.WheelTask.class,
                    "pendingFollowTransfer");
    
    public static void do_store_companions(){
        for(CPet companion : CWorld.getInstance().getAllCompanions()){
            synchronized (companion) {
                if (companion.isDestroyed()) continue;
                companion.update_instance();
                companion.update_buffs();
                companion.update_skills();
            }
        }
    }
    
    private static boolean unload_companion(User master, CItem item){
        CPet companion = master.get_companion();
        if(companion == null)
            return false;
        
        if(companion.get_control_object_id() == item.getId()){
            master.remove_companion();		
            return true;
        }
        return false;
    }
    
    private static boolean use_stats_initialized(User master, CItem item){
        if(item.getItemId() != CompanionSettings.STATS_INITIALIZED_ITEM_ID)
            return false;
        
        CPet companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return true;
        }
        if(companion.getLevel() < CompanionSettings.STATS_INITIALIZED_NEED_LEVEL){
            master.sendPackets(String.format("스탯 초기화를 위해서는 최소 %d레벨 이상이 되어야 합니다.", CompanionSettings.STATS_INITIALIZED_NEED_LEVEL));
            return true;
        }
        if(!master.getInventory().DeleteItemInInventory(CompanionSettings.STATS_INITIALIZED_ITEM_ID, 1)){
            master.sendPackets("아이템 정보를 찾을 수 없습니다.");
            return true;
        }
        companion.do_stats_initialized();
        return true;
    }
    
    private static boolean use_name_change_initialized(User master, CItem item){
        if(item.getItemId() != CompanionSettings.NAME_CHANGED_ITEM_ID)
            return false;
        
        CPet companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return true;
        }
        
        if(!master.getInventory().DeleteItemInInventory(CompanionSettings.NAME_CHANGED_ITEM_ID, 1)){
            master.sendPackets("아이템 정보를 찾을 수 없습니다.");
            return true;
        }
        String source_name = companion.getName();
        companion.set_name_changed_count(0);
        companion.do_name_change(companion.get_class_info().get_class_npc_name_id());
        master.sendPackets(String.format("%s의 이름을 초기화했습니다.", source_name));
        return true;
    }
    
    private static boolean use_friend_ship_bonuses(User master, CItem item){
        CompanionFriendShipBonus bonus = CompanionFriendShipBonus.from_item_id(item.getItemId());
        if(bonus == null)
            return false;
        
        CPet companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return true;
        }
        if(!master.getInventory().DeleteItemInInventory(item.getItemId(), 1)){
            master.sendPackets("아이템 정보를 찾을 수 없습니다.");
            return true;
        }
        int friend_ship_guage = bonus.get_friend_ship_guage();
        int friend_ship_marble = bonus.get_friend_ship_marble();
        int update_flag = CompanionUpdateFlag.UPDATE_FRIEND_SHIP;
        if(friend_ship_guage > 0){
            companion.add_friend_ship_guage(friend_ship_guage);
            if(companion.get_friend_ship_guage() >= CompanionSettings.FRIEND_SHIP_MAX_GUAGE)
                companion.do_combo_run();
            update_flag |= CompanionUpdateFlag.UPDATE_COMBO_TIME | CompanionUpdateFlag.UPDATE_DELAY_REDUCE;
            master.sendPackets(String.format("%s의 투지게이지가 %d만큼 상승했습니다.", companion.getName(), friend_ship_guage));
        }
        if(friend_ship_marble > 0){
            companion.add_friend_ship_marble(friend_ship_marble);
            companion.update_friend_ship_marble();
            master.sendPackets(String.format("%s와의 우정포인트가 %d만큼 상승했습니다.", companion.getName(), friend_ship_marble));
        }
        SC_COMPANION_STATUS_NOTI.send(master, companion, update_flag);
        if(bonus.get_effect_id() > 0)
            companion.send_effect(bonus.get_effect_id());
        return true;
    }
    
    private static boolean use_buff_item(User master, CItem item){
        CompanionBuffInfo bInfo = CompanionBuffInfo.from_item_id(item.getItemId());
        if(bInfo == null)
            return false;
        
        CPet companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return true;
        }
        synchronized (companion) {
            if (companion.retiring || companion.isDestroyed() || master.get_companion() != companion
                    || companion.m_master != master || !CNPCServer.getInstance().isRunning()) return true;
            // Take the inventory monitor before the short handoff lock. This
            // also prevents another request from taking the same item during admission.
            final boolean accepted;
            synchronized (master.getInventory()) {
                accepted = companion.AddInfectedSkill(bInfo, bInfo.get_duration(), item);
            }
            if (!accepted) {
                master.sendPackets("펫 버프를 사용할 수 없습니다. 잠시 후 다시 시도해주세요.");
                return true;
            }
            SC_COMPANION_BUFF_NOTI.send(master, bInfo.get_spell_id(), bInfo.get_duration());
            if (bInfo.get_pvp_offense() > 0)
                SC_COMPANION_STATUS_NOTI.send(master, companion, CompanionUpdateFlag.UPDATE_PVP_DAMAGE);
            if (bInfo.get_effect_id() > 0)
                companion.send_effect(bInfo.get_effect_id());
            if (bInfo.get_trigger_effect_id() > 0) {
                companion.remove_trigger(bInfo.get_spell_id());
                CEffectTrigger trigger = CEffectTrigger.newInstance(
                        bInfo.get_spell_id(), bInfo.get_trigger_effect_id(), 0, companion.getX(), companion.getY(), companion.getMapId());
                companion.add_trigger(trigger);
            }
        }
        return true;
    }

    private static boolean use_elixir(User master, CItem item){
        int item_id = item.getItemId();
        if(item_id == CompanionSettings.ELIXIR_STR_ITEM_ID){
            use_elixir(master, item_id, new int[]{ 1, 0, 0});
        }else if(item_id == CompanionSettings.ELIXIR_CON_ITEM_ID){
            use_elixir(master, item_id, new int[]{ 0, 1, 0});
        }else if(item_id == CompanionSettings.ELIXIR_INT_ITEM_ID){			
            use_elixir(master, item_id, new int[]{ 0, 0, 1});
        }else{
            return false;
        }
        return true;
    }
    
    private static void use_elixir(User master, int item_id, int[] added_stats){
        CPet companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return;
        }
        if(companion.get_remain_elixir() <= 0){			
            master.sendPackets("펫에게 남아있는 엘릭서 갯수가 모자랍니다.");
            return;
        }
        var ability = companion;
        if(ability.getNonSkillAddedStatStr() + added_stats[0] > CompanionSettings.MAX_STAT ||
                ability.getNonSkillAddedStatCon() + added_stats[1] > CompanionSettings.MAX_STAT ||
                ability.getNonSkillAddedStatInt() + added_stats[2] > CompanionSettings.MAX_STAT
                ){
            master.sendPackets(String.format("모든 스탯은 %d까지만 올릴 수 있습니다.", CompanionSettings.MAX_STAT));
            return;
        }
        if(!master.getInventory().DeleteItemInInventory(item_id, 1)){
            master.sendPackets("아이템 정보를 찾을 수 없습니다.");
            return;
        }
        ability.AddStatBonusStr(added_stats[0]);
        ability.AddStatBonusCon(added_stats[1]);
        ability.AddStatBonusInt(added_stats[2]);
        companion.set_elixir_use_count(companion.get_elixir_use_count() + 1);
        companion.update_stats();
        companion.update_elixir_use_count();
        SC_COMPANION_STATUS_NOTI.send(master, companion, CompanionUpdateFlag.UPDATE_ALL);
    }
    
    public static boolean use_item(User master, CItem item){
        if(use_stats_initialized(master, item))
            return true;
        
        if(use_friend_ship_bonuses(master, item))
            return true;
        
        if(use_buff_item(master, item))
            return true;
        
        if(use_elixir(master, item))
            return true;
        
        if(use_name_change_initialized(master, item))
            return true;
        
        CompanionClassInfo cInfo = CompanionClassInfo.from_item_id(item.getItemId());
        if(cInfo == null)
            return false;
        
        if(unload_companion(master, item))
            return true;
        
        if(master.get_companion() != null){
            master.remove_companion();
            return true;
        }
        
        final int controlId = item.getId();
        if (!canOpenNecklace(master, item)) return true;
        if (CPetDB.needsRecovery(controlId)) {
            master.sendPackets(CPetDB.recover(item, master)
                    ? "펫 정보가 복구되었습니다. 다시 사용해주세요."
                    : "펫 저장 상태를 확인하지 못했습니다. 잠시 후 다시 시도해주세요.");
            return true;
        }
        if (!CPetDB.beginSummon(controlId)) {
            master.sendPackets("현재 펫 목걸이를 사용할 수 없습니다.");
            return true;
        }
        boolean uncertain = false;
        CPet companion = null;
        boolean activated = false;
        boolean buffsApplied = false;
        try {
            final LoadedCompanion loaded = from_database(master, controlId);
            if (loaded == null) {
                master.sendPackets("펫 정보를 읽을 수 없습니다. 다시 시도해주세요.");
                return true;
            }
            if (!canOpenNecklace(master, item)) return true;
            companion = loaded.companion;
            if (companion == null) {
                if (!CPetDB.mayCreate(controlId)) {
                    master.sendPackets("펫 정보가 일치하지 않습니다. 관리자에게 문의해주세요.");
                    return true;
                }
                companion = newInstance(master, cInfo, controlId);
                // The first base row and initial skills commit together. Never
                // use the regular UPSERT when a missing row is being created.
                uncertain = true;
                if (!companion.create_instance()) {
                    master.sendPackets("펫을 저장하지 못했습니다. 다시 시도해주세요.");
                    return true;
                }
                CPetDB.confirmBound(controlId);
            } else {
                if (companion.get_class_info().get_item_id() != item.getItemId()
                        || CWorld.getInstance().findObject(companion.getId()) != null) {
                    master.sendPackets("펫 정보가 일치하지 않습니다. 관리자에게 문의해주세요.");
                    return true;
                }
                // Read all persistent skill data before charging resurrection.
                if (!companion.load_skills()) {
                    master.sendPackets("펫 스킬을 읽을 수 없습니다. 다시 시도해주세요.");
                    return true;
                }
                if (loaded.currentHp <= 0
                        && !master.getInventory().HaveItemByClassId(41246, 1000)) {
                    master.sendPackets("결정체가 부족합니다.");
                    return true;
                }
                final int[] buffs = companion.LoadInfectedSkills();
                if (buffs == null) {
                    master.sendPackets("펫 버프를 읽을 수 없습니다. 다시 시도해주세요.");
                    return true;
                }
                if (!canOpenNecklace(master, item)) return true;
                // Reserve every saved effect before charging for resurrection.
                buffsApplied = true;
                for (int i = 0; i < buffs.length; i++) {
                    if (buffs[i] > 0 && !companion.AddInfectedSkill(
                            CompanionBuffInfo.from_spell_id(CSkillId.COMPANION_BUFFS[i]), buffs[i], null))
                        throw new RejectedExecutionException("Companion effect restoration failed");
                }
                if (loaded.currentHp <= 0) {
                    if (!master.getInventory().DeleteItemInInventory(41246, 1000)) {
                        master.sendPackets("결정체가 부족합니다.");
                        return true;
                    }
                    companion.setDead(true);
                    companion.resurrect(companion.get_base_max_hp() / 4);
                    companion.setResurrect(true);
                }
                // Preserve existing binding persistence (regular save / removal).
                // Pending/active admission already prevents transfers meanwhile.
                companion.set_is_oblivion(false);
            }

            companion.update_skill_effect();
            companion.update_stats();
            loaded.restoreVitals();
            if (!canOpenNecklace(master, item)) return true;
            companion.set_master(master);
            companion.set_master_id(master.getId());
            companion.set_master_name(master.getName());
            companion.setX(master.getX() + (GameRandom.next(3) * (GameRandom.isBoolean() ? 1 : -1)));
            companion.setY(master.getY() + (GameRandom.next(3) * (GameRandom.isBoolean() ? 1 : -1)));
            companion.setMap(master.getMapId());
            companion.setHeading(master.getHeading());
            companion.setLightSize(companion.getNpcTemplate().getLightSize());
            if (loaded.companion != null) {
                // A restart after activation must not reopen a previously
                // oblivious necklace as transferable. Persist the binding first.
                uncertain = true;
                if (loaded.wasOblivion && !companion.persistBinding()) {
                    master.sendPackets("펫 소환 상태를 저장하지 못했습니다. 다시 시도해주세요.");
                    return true;
                }
                CPetDB.confirmBound(controlId);
            }
            CPetDB.activate(companion);
            activated = true;
            master.set_companion(companion);
            companion.do_store_object();
            SC_COMPANION_SKILL_NOTI.send(master, companion);
            SC_COMPANION_BUFF_NOTI.send(master, companion);
            companion.set_command_state(eCommand.TM_Aggressive);
            CPetDB.update_cache(companion, true);
            return true;
        } catch (RuntimeException failure) {
            COMPANION_LOG.log(Level.WARNING, "Companion summon failed: " + controlId, failure);
            if (activated && companion != null) {
                try {
                    if (CWorld.getInstance().findObject(companion.getId()) == companion) {
                        companion.deleteMe();
                    } else {
                        // Failed publication must not persist or delete some
                        // other actor that already owns the world ID.
                        try {
                            master.clear_companion(companion);
                            companion.set_master(null);
                            companion.clearSkillEffectTimer();
                        } finally {
                            CPetDB.finishRemoval(companion, master, false);
                        }
                    }
                } catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
            }
            master.sendPackets("펫을 소환할 수 없습니다. 다시 시도해주세요.");
            return true;
        } finally {
            if (!activated) {
                try {
                    if (buffsApplied && companion != null) companion.clearSkillEffectTimer();
                } finally {
                    CPetDB.cancelSummon(controlId, uncertain);
                }
            }
        }
    }
    
    private static boolean canOpenNecklace(User master, CItem item) {
        return !master.isLogoutStarted() && !master.isItemTransferBusy()
                && master.getTradeID() == 0 && !master.isTradeResolving()
                && master.get_companion() == null
                && master.getInventory().GetByServerID(item.getId()) == item;
    }

    private static final class LoadedCompanion {
        CPet companion;
        int currentHp;
        int currentMp;
        boolean wasOblivion;

        void restoreVitals() {
            if (companion == null) return;
            // The saved current values can exceed the bare maximum until
            // learned skills and buffs are restored. Keep a fresh resurrection.
            if (currentHp > 0) companion.setCurrentHp(currentHp);
            companion.setCurrentMp(currentMp);
        }
    }

    private static LoadedCompanion from_database(final User master, final int control_object_id){
        final LoadedCompanion loaded = new LoadedCompanion();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("select * from companion_instance where control_object_id=?")) {
            pstm.setInt(1, control_object_id);
            try (var rs = pstm.executeQuery()) {
                if(rs.next()){
                    final CPet restored = newInstance(master, rs);
                    loaded.currentHp = rs.getInt("current_hp");
                    loaded.currentMp = rs.getInt("current_mp");
                    loaded.wasOblivion = restored.get_is_oblivion();
                    loaded.companion = restored;
                    if (rs.next()) throw new SQLException("Duplicate companion necklace: " + control_object_id);
                }
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "from_database", failure);
            return null;
        }
        return loaded;
    }
    
    private static CPet newInstance(User master, CompanionClassInfo cInfo, int control_object_id){
        CPet companion = newInstance();
        companion.setId(IdFactory.getInstance().nextId());
        companion.set_control_object_id(control_object_id);
        companion.set_class_info(cInfo);
        
        CNPCClassConst npc = companion.getNpcTemplate();
        companion.setName(cInfo.get_class_npc_name_id());
        companion.setLevel(1);
        companion.setExp(1);
        companion.setMaxHp(npc.get_hp());
        companion.setMaxMp(npc.get_mp());
        companion.setCurrentHp(companion.getMaxHp());
        companion.setCurrentMp(companion.getMaxMp());
        companion.setLawful(npc.get_lawful());
        companion.set_tier(1);
        companion.set_is_oblivion(false);
        companion.set_name_changed_count(0);
        CompanionClassSkillInfo class_skill_info = CompanionClassSkillInfo.get_companion_skills(cInfo.get_class_name(), companion.get_tier());
        companion.installTier(class_skill_info);
        return companion;
    }
    
    private static CPet newInstance(User master, ResultSet rs) throws SQLException{
        CPet companion = newInstance();
        companion.setId(rs.getInt("object_id"));
        companion.set_control_object_id(rs.getInt("control_object_id"));
        CompanionClassInfo cInfo = CompanionClassInfo.from_class_name(rs.getString("class_name"));
        if(cInfo == null)
            throw new IllegalArgumentException(String.format("CPet::newInstance()...invalid class info %s", rs.getString("class_name")));
        companion.set_class_info(cInfo);
        companion.setName(rs.getString("companion_name"));
        companion.setLevel(rs.getInt("level"));
        companion.setExp(rs.getInt("exp"));
        companion.set_keep_exp(rs.getInt("keep_exp"));
        companion.set_friend_ship_guage(rs.getInt("friend_ship_guage"));
        companion.set_friend_ship_marble(rs.getInt("friend_ship_marble"));
        companion.setMaxHp(rs.getInt("max_hp"));
        companion.setMaxMp(rs.getInt("max_mp"));
        companion.setLawful(rs.getInt("lawful"));
        companion.set_tier(rs.getInt("tier"));
        companion.AddStatBonusStr(rs.getInt("str"));
        companion.AddStatBonusCon(rs.getInt("con"));
        companion.AddStatBonusInt(rs.getInt("intel"));
        companion.set_elixir_use_count(rs.getInt("elixir_use_count"));
        companion.set_is_oblivion(rs.getInt("is_oblivion") != 0);
        companion.set_name_changed_count(rs.getInt("name_changed_count"));
        return companion;
    }
    
    private static CPet newInstance(){
        return new CPet();
    }
    
    private static final long serialVersionUID = 1L;
    private int m_control_object_id;
    private CompanionClassInfo m_class_info;
    private volatile eCommand m_command_state;
    private volatile User m_master;
    private volatile CIOThreadCallback.WheelTask pendingFollowTransfer;
    private volatile long companionRegenerationAt;
    private int companionRegenerationGeneration;
    private int m_master_id;
    private String m_master_name;
    private int m_tier;
    private int m_keep_exp;
    private int m_elixir_use_count;
    private int m_friend_ship_guage;
    private volatile int m_friend_ship_marble;
    private int m_pvp_dmg_ratio;
    private boolean m_is_oblivion;
    private static final int TIMER_COMBO_END = 0x434F4D42;
    private volatile boolean m_is_combo_time;
    private int comboGeneration;
    private int m_combo_count;
    private int m_name_changed_count;
    private ArrayList<Skill> m_exercise_skills;
    private ArrayList<Skill> m_non_exercise_skills;
    private volatile CompanionSkillEffect m_skill_effect;
    private volatile CompanionStatEffect m_stat_effect;
    private boolean m_is_teleporting;
    private long m_pink_name_millis;
    // Buff expiry can race replacement or retirement. Detach under this
    // short lock, then dispose world objects outside the trigger lock.
    private final Object triggerLock = new Object();
    private volatile ConcurrentHashMap<Integer, CEffectTrigger> m_triggers;
    private CPet(){
        super(null);
    
        m_exercise_skills = new ArrayList<Skill>();
        m_non_exercise_skills = new ArrayList<Skill>();
        m_is_combo_time = false;
        m_is_teleporting = false;
        m_pink_name_millis = 0;
        m_combo_count = 0;
        m_name_changed_count = 0;
    }
    
    public void set_control_object_id(int control_object_id){
        m_control_object_id = control_object_id;
    }
    public int get_control_object_id(){
        return m_control_object_id;
    }
    public void set_class_info(CompanionClassInfo cInfo){
        CNPCClassConst npc = CObjectDB.GetNPC(cInfo.get_npc_id());
        if(npc == null)
            throw new IllegalArgumentException(String.format("CPet::set_class_info()... found companion npc template...class name %s, npc id : %d ", cInfo.get_class_name(), cInfo.get_npc_id()));
        CopyFrom(npc);
        m_class_info = cInfo;
    }
    public CompanionClassInfo get_class_info(){
        return m_class_info;
    }
    public void set_command_state(eCommand command_state){
        m_command_state = command_state;
        final boolean collecting = command_state == eCommand.TM_GetItem;
        // Publish the pickup command to the existing CIO owner. Before,
        // find_items() only assigned _targetItem; CNpcAI required
        // isPickupItem() and never entered ACTION_GET_ITEM.
        if (!collecting) {
            // Publish canceled item A before the pickup-mode flag changes,
            // so a concurrent CIO owner cannot observe the new command
            // while still finding the old pickup target.
            _targetItem = null;
        }
        setPickupItem(collecting);
        if (collecting) {
            // Search must run on the CIO NPC owner, not the command thread.
            _itemSearchCooldown = 0;
        }
        if (!isAiRunning()) {
            startAI();
        }
    }
    public eCommand get_command_state(){
        return m_command_state;
    }

    /** A temporary map mismatch may have stopped the existing follow action. */
    public void resumeAfterFollowTeleport() {
        startAI();
    }

    /** Keep a rejected wheel submission for the existing owner heartbeat. */
    public void deferFollowTransferRetry(CIOThreadCallback.WheelTask transfer) {
        for (;;) {
            if (retiring || isDestroyed()) return;
            final var pending = pendingFollowTransfer;
            if (transfer.isCancelled() || (pending != null && !pending.isCancelled())) return;
            if (FOLLOW_TRANSFER.compareAndSet(this, pending, transfer)) {
                if (retiring || isDestroyed() || transfer.isCancelled())
                    FOLLOW_TRANSFER.compareAndSet(this, transfer, null);
                return;
            }
        }
    }

    public void repairFollowTransferRetry() {
        if (pendingFollowTransfer == null) return;
        final var transfer = FOLLOW_TRANSFER.getAndSet(this, null);
        if (transfer != null && !retiring && !isDestroyed() && !transfer.isCancelled()) transfer.run();
    }

    public synchronized void set_master(User master){
        m_master = master;
        final var pending = pendingFollowTransfer;
        if (pending != null && pending.isCancelled()) FOLLOW_TRANSFER.compareAndSet(this, pending, null);
    }
    public User get_master(){
        return m_master;
    }
    public void set_master_id(int master_id){
        m_master_id = master_id;
    }
    public int get_master_id(){
        return m_master_id;
    }
    public void set_master_name(String master_name){
        m_master_name = master_name;
    }
    public String get_master_name(){
        return m_master_name;
    }
    public void set_tier(int tier){
        m_tier = tier;
    }
    public int get_tier(){
        return m_tier;
    }
    public void set_keep_exp(int keep_exp){
        m_keep_exp = keep_exp;
    }
    public int get_keep_exp(){
        return m_keep_exp;
    }
    public void set_elixir_use_count(int elixir_use_count){
        m_elixir_use_count = elixir_use_count;
    }
    public int get_elixir_use_count(){
        return m_elixir_use_count;
    }
    public void set_friend_ship_guage(int friend_ship_guage){
        m_friend_ship_guage = friend_ship_guage;
    }
    public void add_friend_ship_guage(int friend_ship_guage){
        m_friend_ship_guage = Math.min(m_friend_ship_guage + (int)friend_ship_guage, CompanionSettings.FRIEND_SHIP_MAX_GUAGE);
    }
    public int get_friend_ship_guage(){
        return m_friend_ship_guage;
    }
    public boolean get_is_combo_time(){
        return m_is_combo_time;
    }
    public void set_is_combo_time(boolean is_combo_time){
        m_is_combo_time = is_combo_time;
    }
    public int get_combo_count(){
        return m_combo_count;
    }
    public void set_combo_count(int combo_count){
        m_combo_count = combo_count;
    }
    public int increase_combo_count(){
        return ++m_combo_count;
    }
    public void set_name_changed_count(int name_changed_count){
        m_name_changed_count = name_changed_count;
    }
    public int get_name_changed_count(){
        return m_name_changed_count;
    }
    public int increase_name_changed_count(){
        return ++m_name_changed_count;
    }
    public synchronized void set_friend_ship_marble(int friend_ship_marble){
        m_friend_ship_marble = friend_ship_marble;
    }
    public synchronized void add_friend_ship_marble(int friend_ship_marble){
        m_friend_ship_marble += friend_ship_marble;
    }
    public int get_friend_ship_marble(){
        return m_friend_ship_marble;
    }
    public double get_attackdelay_reduce(){
        return (m_skill_effect == null ? 0D : m_skill_effect.get_attack_delay_reduce()) +
                (get_is_combo_time() ? CompanionSettings.COMBO_ATTACK_DELAY_REDUCE : 0D);
    }
    public double get_movedelay_reduce(){
        return m_skill_effect == null ? 0D : m_skill_effect.get_move_delay_reduce() + 
                (get_is_combo_time() ? CompanionSettings.COMBO_MOVE_DELAY_REDUCE : 0D);
    }
    public int get_pvp_dmg_ratio(){
        return m_pvp_dmg_ratio + CompanionBuffInfo.get_pvp_melee_offense_bonus(this);
    }
    public void set_pvp_dmg_ratio(int pvp_dmg_ratio){
        m_pvp_dmg_ratio = pvp_dmg_ratio;
    }
    public boolean get_is_oblivion(){
        return m_is_oblivion;
    }
    public void set_is_oblivion(boolean is_oblivion){
        m_is_oblivion = is_oblivion;
    }
    public void set_exercise_skills(ArrayList<Skill> exercise_skills){
        m_exercise_skills = exercise_skills;
    }
    public void add_exercise_skills(Skill sk){
        m_exercise_skills.add(sk);
    }
    public ArrayList<Skill> get_exercise_skills(){
        return m_exercise_skills;
    }
    public CompanionSkillInfo select_exercise_skills(){
        if(m_exercise_skills == null || m_exercise_skills.size() <= 0)
            return null;
        
        Skill sk = m_exercise_skills.get(GameRandom.next(m_exercise_skills.size()));
        return sk == null ? null : CompanionSkillInfo.get_companion_skills(sk.get_id(), sk.get_enchant());
    }
    public void set_non_exercise_skills(ArrayList<Skill> non_exercise_skills){
        m_non_exercise_skills = non_exercise_skills;
    }
    public void add_non_exercise_skills(Skill sk){
        m_non_exercise_skills.add(sk);
    }
    public ArrayList<Skill> get_non_exercise_skills(){
        return m_non_exercise_skills;
    }
    public ArrayList<Skill> get_all_skills(){
        ArrayList<Skill> skills = new ArrayList<Skill>(m_exercise_skills);
        skills.addAll(m_non_exercise_skills);
        return skills;
    }
    public Skill find_skills(int skill_id){
        Skill sk = find_skills(skill_id, m_non_exercise_skills);
        return sk == null ? find_skills(skill_id, m_exercise_skills) : sk;
    }
    public Skill find_skills(int skill_id, ArrayList<Skill> skills){
        for(Skill sk : skills){
            if(skill_id == sk.get_id())
                return sk;
        }
        return null;
    }
    
    public CompanionSkillEffect get_skill_effect(){
        return m_skill_effect;
    }
    public int get_melee_dmg(){
        return m_skill_effect.get_melee_dmg() +
                m_stat_effect.get_melee_dmg();
    }
    public int get_melee_hit(){
        return m_skill_effect.get_melee_hit() +
                m_stat_effect.get_melee_hit();
    }
    public int get_melee_cri_hit(){
        return m_skill_effect.get_melee_cri_hit() +
                m_stat_effect.get_melee_cri();
    }
    public int get_ignore_reduction(){
        return m_skill_effect.get_ignore_reduction();
    }
    public int get_blood_suck_hit(){
        return m_skill_effect.get_blood_suck_hit();
    }
    public int get_blood_suck_heal(){
        return m_skill_effect.get_blood_suck_heal();
    }
    public int get_dmg_reduction(){
        return m_skill_effect.get_dmg_reduction() +
                m_stat_effect.get_reduction();
    }
    public int get_spell_dmg_multi(){
        return m_skill_effect.get_spell_dmg_multi() +
                m_stat_effect.get_skill_dmg();
    }
    public int get_spell_hit(){
        return m_skill_effect.get_spell_hit() +
                m_stat_effect.get_skill_ratio();
    }
    public int get_spell_dmg(){
        return m_skill_effect.get_spell_dmg_add() +
                m_stat_effect.get_skill_dmg();
    }
    public int get_spell_cri(){
        return m_stat_effect.get_skill_cri();
    }
    public int get_fire_elemental_dmg(){
        return m_skill_effect.get_fire_elemental_dmg();
    }
    public int get_water_elemental_dmg(){
        return m_skill_effect.get_water_elemental_dmg();
    }
    public int get_air_elemental_dmg(){
        return m_skill_effect.get_air_elemental_dmg();
    }
    public int get_earth_elemental_dmg(){
        return m_skill_effect.get_earth_elemental_dmg();
    }
    public int get_light_elemental_dmg(){
        return m_skill_effect.get_light_elemental_dmg();
    }
    public int get_combo_dmg(){
        return m_skill_effect.get_combo_dmg_multi();
    }
    public void use_healing_potion(int heal_hp){
        applyNpcHpDelta(m_skill_effect.get_potion_hp() + heal_hp);
    }
    public void set_is_teleporting(boolean is_teleporting){
        m_is_teleporting = is_teleporting;
    }
    public boolean get_is_teleporting(){
        return m_is_teleporting;
    }
    public void update_pink_name_millis(){
        m_pink_name_millis = System.currentTimeMillis();
    }
    public long get_pink_name_millis(){
        return m_pink_name_millis;
    }
    public void add_trigger(CEffectTrigger trigger){
        final int identity = trigger.get_identity();
        final CEffectTrigger displaced;
        synchronized (triggerLock) {
            if (retiring || isDestroyed()) {
                // Ownership was already handed to this method by the publisher.
                displaced = trigger;
            } else {
                if (m_triggers == null) m_triggers = new ConcurrentHashMap<>();
                displaced = m_triggers.put(identity, trigger);
                if (displaced == trigger) return;
            }
        }
        if (displaced != null) displaced.dispose();
    }
    public void remove_trigger(int identity){
        final CEffectTrigger trigger;
        synchronized (triggerLock) {
            if (m_triggers == null) return;
            trigger = m_triggers.remove(identity);
            if (m_triggers.isEmpty()) m_triggers = null;
        }
        if (trigger != null) trigger.dispose();
    }
    public void remove_triggers(){
        final ConcurrentHashMap<Integer, CEffectTrigger> detached;
        synchronized (triggerLock) {
            detached = m_triggers;
            m_triggers = null;
        }
        if (detached == null) return;
        RuntimeException first = null;
        for (CEffectTrigger trigger : detached.values()) {
            try { trigger.dispose(); }
            catch (RuntimeException failure) {
                if (first == null) first = failure;
                else if (first != failure) first.addSuppressed(failure);
            }
        }
        if (first != null) throw first;
    }
    public ArrayList<CEffectTrigger> get_triggers(){
        synchronized (triggerLock) {
            return m_triggers == null ? null : new ArrayList<>(m_triggers.values());
        }
    }
    
    public int get_pink_name_remain_seconds(){
        long diff = System.currentTimeMillis() - get_pink_name_millis();
        return (int)(diff >= 1000 && diff < 20000 ? diff / 1000 : 0);
    }
    
    public void do_name_change(String replace_name){
        setName(replace_name);
        update_name();
        CAsyncSendConstBuffer sharedPut = SC_WORLD_PUT_OBJECT_NOTI.openNpcBroadcast(this);
        try (sharedPut;
             var sharedRemove = new CAsyncSendConstBuffer(
                     SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
                for (int index = 0; index < neighbors.size(); index++) {
                    final User visible = neighbors.get(index);
                    CSharedBroadcast.sendRecipientBestEffort(sharedRemove, visible);
                    CSharedBroadcast.sendRecipientBestEffort(sharedPut, visible);
                }
            }
        } catch (RuntimeException noticeFailure) {
            COMPANION_LOG.log(Level.WARNING, "Companion rename visual notice failed", noticeFailure);
        }
        if(m_master != null)
            SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_NAME);
    }
    
    public synchronized boolean do_open_tier(CompanionClassSkillInfo class_skill_info){
        if (retiring || isDestroyed()) return false;
        return update_skills(installTier(class_skill_info));
    }

    private ArrayList<Skill> installTier(CompanionClassSkillInfo class_skill_info){
        set_tier(class_skill_info.get_tier());
        ArrayList<Skill> skills = new ArrayList<Skill>();
        for(int skill_id : class_skill_info.get_skills_id()){
            Skill sk = Skill.newInstance();
            sk.set_id(skill_id);
            sk.set_enchant(0);
            skills.add(sk);
            if(CompanionSkillInfo.is_exercise_skill(skill_id))
                add_exercise_skills(sk);
            else
                add_non_exercise_skills(sk);
        }
        return skills;
    }
    public int get_remain_stats(){
        int level = getLevel();
        int total_added_stats = getNonSkillAddedStatStr() + getNonSkillAddedStatCon()
                + getNonSkillAddedStatInt() - get_elixir_use_count();
        
        int added_stat = (Math.min(level, 50)) / 10;
        if(level > 50)
            added_stat += (level - 50);
        
        return added_stat - total_added_stats;
    }
    
    public int get_remain_elixir(){
        int level = getLevel();
        if(level < CompanionSettings.ELIXIR_MIN_USE_LEVEL)
            return 0;
        
        int remain_level = (level - CompanionSettings.ELIXIR_MIN_USE_LEVEL) + CompanionSettings.ELIXIR_BY_LEVEL;
        int remain_elixir = remain_level / CompanionSettings.ELIXIR_BY_LEVEL;
        return Math.min(remain_elixir, CompanionSettings.ELIXIR_MAX_USE_COUNT);
    }
    
    // Dedicated event codes in the existing NPC inbox. Neither is combat credit.
    public static final int PET_ATTACK = Integer.MIN_VALUE + 10;
    public static final int PET_PULL_BACK = Integer.MIN_VALUE + 11;
    private final PetSummonActionHelper petCommands = new PetSummonActionHelper();

    // Serialize only this pet's order producers. Never retain a character or a pooled
    // event in the duplicate filter, and never take a combat/inventory lock here.
    private static final class PetSummonActionHelper {
        private volatile long pendingAttack;

        synchronized void Help(CPet pet, int command, CCreature target) {
            final long key = command == PET_ATTACK ? CWorld.getInstance().smartIdOf(target) : 0L;
            if (key != 0L && key == pendingAttack && pet.hasPendingHate()) return;
            pendingAttack = key;
            CNPCServer.getInstance().HandleEvent(pet, NpcEventFactory.CreateHateEvent(pet, target, command));
        }
    }

    public void set_target(CCreature target) {
        if (m_command_state == eCommand.TM_Aggressive) RequestAttack(target);
    }

    private void set_target_by_defensive(CCreature target) {
        if (m_command_state == eCommand.TM_Defensive) RequestAttack(target);
    }

    private void RequestAttack(CCreature target) {
        if (target == null || target.getId() == getId() || isDead() || isDestroyed()) return;
        petCommands.Help(this, PET_ATTACK, target);
        if (!isAiRunning()) startAI();
    }

    public void RequestPullBack(User owner) {
        if (owner == null || m_master != owner || isDead() || isDestroyed()) return;
        petCommands.Help(this, PET_PULL_BACK, owner);
        if (!isAiRunning()) startAI();
    }

    /** Only the NPC owner may change the current target for a player order. */
    public boolean OnPetCommand(int command, CCreature target) {
        petCommands.pendingAttack = 0L;
        if (command == PET_PULL_BACK) {
            if (target != m_master) return false;
            allTargetClear();
            return true;
        }
        if (command != PET_ATTACK || target == this || target.isDead() || target.getCurrentHp() <= 0
                || target.getMapId() != getMapId() || !canSeeCombatTarget(target)
                || (target instanceof CNPC npc && npc.isDestroyed())
                || CWorld.getInstance().findObject(target.getId()) != target) return false;
        GetHateInfoList().EnsureHateInfo(target);
        _target = target;
        return true;
    }

    public void do_store_object(){
        if (!CWorld.getInstance().storeAndEnterWorldIfAbsent(this))
            throw new IllegalStateException("Companion object ID already in use: " + getId());
        try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                onPerceive(pc);
            }
        }
    }
    
    private synchronized void do_death_penalty() {
        if (retiring || isDestroyed()) return;
        if (trainingClaim != null) {
            deferExp(0, 0, ExpChange.DEATH_PENALTY);
            return;
        }
        applyDeathPenalty(true);
    }

    private void applyDeathPenalty(boolean notify) {
        int old_level = getLevel();
        if(old_level <= 30)
            return;

        final User master = m_master;
        if (master != null && master.getInventory().HaveItemByClassId(CompanionSettings.EXP_SAFETY_ITEMID)) {
            // A retiring inventory cannot safely disprove the protection.
            if (!master.getInventory().tryBeginEquipmentChange()) return;
            try {
                if (master.getInventory().DeleteItemInInventory(CompanionSettings.EXP_SAFETY_ITEMID, 1)) {
                    if (notify) master.sendPackets("가호로 인해 펫의 경험치가 보호되었습니다.");
                    return;
                }
            } finally {
                master.getInventory().endEquipmentChange();
            }
        }
        int need_exp = ExpTable.getNeedExpNextLevel(old_level);
        int exp = (int)(need_exp * 0.05);
        final int controlObjectId = get_control_object_id();
        final int ownerId = m_master != null ? m_master.getId() : getId();
        // Admission precedes the memory mutation. If CacheD is full/closed,
        // leave the companion's XP untouched rather than accepting a change
        // with no persistence work. SQL failures remain in the ordered retry lane.
        try {
            CacheD.getInstance().submitDbJobRetryOrdered(ownerId, () -> {
            synchronized (this) {
            if (retiring || isDestroyed() || get_keep_exp() != exp) return;
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(
                         "UPDATE companion_instance SET keep_exp=? WHERE control_object_id=?")) {
                ps.setInt(1, exp);
                ps.setInt(2, controlObjectId);
                ps.executeUpdate();
            } catch (java.sql.SQLException ex) {
                throw new IllegalStateException("Companion recovery persistence failed: " + controlObjectId, ex);
            }
            }
            });
        } catch (RejectedExecutionException rejected) {
            // Death/cleanup must still complete. Do NOT apply an XP penalty
            // if its recovery value cannot be durably queued.
            COMPANION_LOG.log(Level.SEVERE, "Companion penalty persistence admission failed: " + controlObjectId, rejected);
            return;
        }
        set_keep_exp(exp);
        applyExpChange(-exp, CompanionUpdateFlag.UPDATE_EXP, ExpChange.COMBAT, notify);
    }
    
    public void do_restore_keep_exp(boolean is_pass_needed){
        int keep_exp = get_keep_exp();
        if(keep_exp <= 0){
            m_master.sendPackets("복구할 경험치가 없습니다.");
            return;
        }
        if(!is_pass_needed){
            if(CompanionSettings.EXP_RESTORE_NEED_ADENA > 0){
                if(!m_master.getInventory().HaveItemByClassId(CItemId.ADENA, CompanionSettings.EXP_RESTORE_NEED_ADENA) ||
                        !m_master.getInventory().DeleteItemInInventory(CItemId.ADENA, CompanionSettings.EXP_RESTORE_NEED_ADENA))
                m_master.sendPackets(String.format("경험치 복구를 위해서는 최소 아데나 %d(이)가 필요합니다.", CompanionSettings.EXP_RESTORE_NEED_ADENA));
                return;
            }
        }
        
        synchronized (this) {
            if (get_keep_exp() != keep_exp) return;
            set_keep_exp(0);
            changeExp(keep_exp, CompanionUpdateFlag.UPDATE_EXP, ExpChange.RESTORE);
            update_keep_exp();
        }
    }
    
    public void do_combo_run(){
        synchronized (this) {
            int generation = comboGeneration + 1;
            if (generation == 0) generation = 1;
            if (!CIOThreadCallback.getInstance().tryScheduleNpcTimer(
                    this, TIMER_COMBO_END, generation, Math.max(1L, CompanionSettings.COMBO_DURATION_MILLIS))) {
                throw new RejectedExecutionException("Companion combo timer unavailable: " + getId());
            }
            comboGeneration = generation;
            set_is_combo_time(true);
            set_friend_ship_guage(0);
            add_friend_ship_marble(CompanionSettings.FRIEND_SHIP_TO_MARBLE);
        }
        update_friend_ship_marble();
    }

    @Override
    public void TimerExpired(int timerId, int generation) {
        if (timerId != TIMER_COMBO_END) {
            super.TimerExpired(timerId, generation);
            return;
        }
        final User master;
        synchronized (this) {
            if (comboGeneration != generation || isDestroyed() || !get_is_combo_time()) return;
            set_is_combo_time(false);
            master = m_master;
        }
        if (master != null) {
            SC_COMPANION_STATUS_NOTI.send(master, this, CompanionUpdateFlag.UPDATE_FRIEND_SHIP
                    | CompanionUpdateFlag.UPDATE_DELAY_REDUCE | CompanionUpdateFlag.UPDATE_COMBO_TIME);
        }
    }

    private static long companionRegenerationIntervalMs() {
        // A nonpositive setting used to trigger on every second of the game clock.
        return Math.max(1, CompanionSettings.REGENERATION_TICK_SECONDS) * 1_000L;
    }

    // The NPC monitor serializes registration, ticks, and retirement.
    final long startCompanionRegeneration(long nowMs) {
        ++companionRegenerationGeneration;
        // Spread newly registered companions across their first configured interval.
        companionRegenerationAt = nowMs + 1L + GameRandom.nextLong(companionRegenerationIntervalMs());
        return companionRegenerationAt;
    }

    final void stopCompanionRegeneration() {
        ++companionRegenerationGeneration;
        companionRegenerationAt = 0L;
    }

    final long companionRegenerationDeadlineMs() {
        return companionRegenerationAt;
    }

    final int companionRegenerationGeneration() {
        return companionRegenerationGeneration;
    }

    final boolean hasCompanionRegeneration(long smartId, CNPCClassConst template, int generation) {
        return companionRegenerationGeneration == generation && getNpcTemplate() == template
                && CWorld.getInstance().smartIdOf(this) == smartId;
    }

    private boolean canRecover(User master) {
        return master != null && !master.isLogoutStarted()
                && !isDestroyed() && !isDead() && !isDeathProcessing() && getCurrentHp() > 0;
    }

    final void tickCompanionRegeneration(long nowMs, long smartId, CNPCClassConst template, int generation) {
        if (companionRegenerationAt == 0L || nowMs < companionRegenerationAt
                || !hasCompanionRegeneration(smartId, template, generation)) return;
        companionRegenerationAt = nowMs + companionRegenerationIntervalMs();

        final User master = m_master;
        if (!canRecover(master)) return;
        if (getCurrentHp() < getMaxHp()) {
            final int hpr = Math.max(m_skill_effect.get_regen_hp() + m_stat_effect.get_hpr(), 1);
            applyNpcHpDelta(hpr);
            if (m_master != master || !canRecover(master) || !hasCompanionRegeneration(smartId, template, generation)) {
                return;
            }
        }
        if (getCurrentMp() < getMaxMp()) changeNpcMp(1L);
    }
    
    // This instance may never write after retirement starts. The existing
    // instance monitor orders all pet writes against the retirement transaction.
    private volatile boolean retiring;
    private boolean retirementCleanupPending;
    private boolean retirementSaved;
    private boolean trainingRetirement;
    private TrainingClaim trainingClaim;

    public synchronized boolean do_oblivion(boolean is_pass_needed){
        if (retiring || isDestroyed() || m_master == null) return false;
        if (trainingClaim != null) {
            m_master.sendPackets("펫 훈련 처리 중입니다. 잠시 후 다시 시도해주세요.");
            return false;
        }
        final User master = m_master;
        final String originalName = getName();
        final CompanionClassSkillInfo tierOne = CompanionClassSkillInfo.get_companion_skills(
                get_class_info().get_class_name(), 1);
        if (tierOne == null) {
            master.sendPackets("펫 초기 스킬 정보를 찾을 수 없습니다.");
            return false;
        }
        if (!is_pass_needed && CompanionSettings.OBLIVION_NEED_ADENA > 0) {
            if (!master.getInventory().HaveItemByClassId(CItemId.ADENA, CompanionSettings.OBLIVION_NEED_ADENA)
                    || !master.getInventory().DeleteItemInInventory(CItemId.ADENA, CompanionSettings.OBLIVION_NEED_ADENA)) {
                master.sendPackets(String.format("망각하기 위해서는 최소 아데나 %d(이)가 필요합니다.", CompanionSettings.OBLIVION_NEED_ADENA));
                return false;
            }
        }

        // Preserve the old reset values and order, but do not perform any
        // separate child-table write. If preparation or commit fails, retire
        // without a fallback save that could overwrite the authoritative row.
        retiring = true;
        boolean prepared = false;
        try {
            set_is_oblivion(true);
            resetAllocatedStats();
            for (int spellId : CSkillId.COMPANION_BUFFS) {
                if (hasSkillEffect(spellId)) removeSkillEffect(spellId);
            }
            // Replace rather than clear arrays a concurrent reader may hold.
            set_exercise_skills(new ArrayList<Skill>());
            set_non_exercise_skills(new ArrayList<Skill>());
            installTier(tierOne);
            setName(m_class_info.get_class_npc_name());
            set_name_changed_count(0);
            prepared = true;
        } catch (RuntimeException failure) {
            COMPANION_LOG.log(Level.WARNING, "Companion oblivion preparation failed: " + get_control_object_id(), failure);
        }
        final boolean completed = retire(true, prepared);
        if (completed) master.sendPackets(String.format("펫 %s(이)를 망각시켰습니다.", originalName));
        else master.sendPackets("펫 망각 저장을 완료하지 못했습니다. 펫 목걸이를 다시 사용해 확인해주세요.");
        return completed;
    }

    public void do_stats_initialized(){
        if(m_master == null)
            return;
        
        resetAllocatedStats();
        update_stats();
        update_instance();
        SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_ALL);		
    }

    private void resetAllocatedStats() {
        AddStatBonusStr(-getNonSkillAddedStatStr());
        AddStatBonusCon(-getNonSkillAddedStatCon());
        AddStatBonusInt(-getNonSkillAddedStatInt());
    }
    
    public void do_traning(boolean skipCosts) {
        final User owner = m_master;
        if (owner == null) return;

        try (var receipt = CInventoryTransaction.begin(owner, get_control_object_id())) {
            final TrainingClaim claim;
            synchronized (this) {
                if (retiring || isDestroyed() || trainingClaim != null || !isTrainingOwner(owner, owner.getSessionStamp())
                        || isDead() || owner.isDead()) return;
                int friendshipCost = skipCosts ? 0 : CompanionSettings.TRANING_NEED_FRIEND_SHIP;
                String refusal = trainingRequirements(receipt, friendshipCost, skipCosts);
                double exp = CompanionSettings.TRANING_PERCENT_BY_EXP
                        * ExpTable.getNeedExpNextLevel(CompanionSettings.TRANING_EXP_BY_LEVEL);
                int trainedExp = refusal == null ? (int) (getExp() + exp) : getExp();
                int trainedLevel = Math.max(getLevel(), ExpTable.getLevelByExp(trainedExp));
                int hpGrowth = 0;
                for (int level = getLevel(); level < trainedLevel; level++) {
                    hpGrowth += GameRandom.next(m_stat_effect.get_add_min_hp(), m_stat_effect.get_add_max_hp());
                }
                int mpGrowth = (trainedLevel - getLevel()) * (GetTotalStatWis() / 2);
                claim = new TrainingClaim(owner, owner.getSessionStamp(), getId(), get_control_object_id(),
                        friendshipCost, get_friend_ship_marble() - friendshipCost, trainedExp, trainedLevel,
                        hpGrowth, mpGrowth, Math.clamp((long) getBaseAndAddedMaxHp() + hpGrowth, 1, 10_000_000),
                        Math.clamp((long) getBaseAndAddedMaxMp() + mpGrowth, 0, 10_000_000), refusal);
                trainingClaim = claim;
            }
            try {
                receipt.requireTables("character_items", "companion_instance", "companion_training_reset");
                receipt.checkBeforeItemWrites(con -> persistTraining(con, claim));
                receipt.onDurableCommit(() -> claim.committed = true);
                receipt.onTerminalFailure(() -> {
                    if (claim.committed || receipt.isUncertainFailure()) {
                        finishTrainingOutsideOwner(claim, receipt.isUncertainFailure());
                    }
                });
                receipt.onFailureReplayUnavailable(() -> finishTrainingOutsideOwner(claim, false));
                receipt.onFailure(() -> {
                    finishTraining(claim, false, true);
                    if (isTrainingOwner(owner, claim.session)) owner.sendPackets(claim.failureMessage);
                });
                receipt.commitAfterInventoryRelease(() -> finishTraining(claim, false, true));
            } catch (RuntimeException | Error failure) {
                // try-with-resources releases the staging gate before normal exception handling.
                finishTrainingOutsideOwner(claim, false);
                throw failure;
            }
        } catch (IllegalStateException | RejectedExecutionException failure) {
            owner.sendPackets("펫 훈련을 시작하지 못했습니다. 잠시 후 다시 시도해주세요.");
        }
    }

    private String trainingRequirements(CInventoryTransaction receipt, int friendshipCost, boolean skipCosts) {
        int minLevel = CompanionSettings.TRANING_MIN_LEVEL;
        if (getLevel() < minLevel)
            return String.format("훈련은 펫의 레벨이 최소 %d 이상 되어야 합니다.", minLevel);
        if (get_friend_ship_marble() < friendshipCost)
            return String.format("훈련 시키기 위해서는 %d 우정 포인트가 필요합니다.", friendshipCost);
        int itemCount = CompanionSettings.TRANING_NEED_ITEM_COUNT;
        if (!skipCosts && itemCount > 0 && !receipt.debit(CompanionSettings.TRANING_NEED_ITEM_ID, itemCount))
            return String.format("훈련 시키기 위해서는 환생의 보석이 %d개 필요합니다.", itemCount);
        return null;
    }

    private void finishTrainingOutsideOwner(TrainingClaim claim, boolean uncertain) {
        // Terminal publication can originate from CacheD or a retiring CIO wheel.
        // World cleanup may write pet rows and must run off the storage worker.
        final Runnable finish = () -> finishTraining(claim, uncertain, false);
        if (!CWorldWork.tryExecute(finish)) {
            // Shutdown drains CacheD after world admission closes. Preserve the
            // authoritative state and release this exact companion in that case.
            finish.run();
        }
    }

    private boolean isTrainingOwner(User owner, int session) {
        return m_master == owner && owner.get_companion() == this && !owner.isLogoutStarted()
                && owner.getSessionStamp() == session && CWorld.getInstance().findObject(owner.getId()) == owner;
    }

    private void persistTraining(Connection con, TrainingClaim claim) throws SQLException {
        final long resetAt = CompanionTraining.lockManualReset(con);
        final long trainedAt;
        try (var statement = con.prepareStatement("SELECT last_trained_at FROM companion_instance"
                + " WHERE control_object_id=? AND object_id=? FOR UPDATE")) {
            statement.setInt(1, claim.controlId);
            statement.setInt(2, claim.objectId);
            try (var row = statement.executeQuery()) {
                if (!row.next()) throw new SQLException("Training pet row missing: " + claim.controlId);
                long now = System.currentTimeMillis();
                long cycleStart = CompanionTraining.cycleStartMillis(now, CompanionSettings.TRANING_INITIALIZE_HOUR);
                if (row.getLong(1) >= Math.max(cycleStart, resetAt)) {
                    claim.failureMessage = "오늘 이미 훈련했습니다.";
                    throw new CTransaction.ReceiptRejectedException("Pet already trained in this cycle");
                }
                if (claim.retirementRequested || !isTrainingOwner(claim.owner, claim.session)
                        || isDestroyed() || isDead() || claim.owner.isDead()) {
                    throw new CTransaction.ReceiptRejectedException("Training pet or owner retired");
                }
                if (claim.requirementFailure != null) {
                    claim.failureMessage = claim.requirementFailure;
                    throw new CTransaction.ReceiptRejectedException("Pet training requirements unmet");
                }
                trainedAt = Math.max(now, resetAt);
            }
        }
        try (var statement = con.prepareStatement("UPDATE companion_instance SET last_trained_at=?, is_traning=1,"
                + " friend_ship_marble=?, exp=?, level=?, max_hp=?, max_mp=?"
                + " WHERE control_object_id=? AND object_id=?")) {
            statement.setLong(1, trainedAt);
            statement.setInt(2, claim.friendshipAfter);
            statement.setInt(3, claim.exp);
            statement.setInt(4, claim.level);
            statement.setInt(5, claim.maxHp);
            statement.setInt(6, claim.maxMp);
            statement.setInt(7, claim.controlId);
            statement.setInt(8, claim.objectId);
            if (statement.executeUpdate() != 1) throw new SQLException("Training pet update failed: " + claim.controlId);
        }
    }

    private synchronized void finishTraining(TrainingClaim claim, boolean uncertain, boolean ownerReplay) {
        if (trainingClaim != claim) return;
        trainingClaim = null;
        final boolean attached = !claim.retirementRequested && isTrainingOwner(claim.owner, claim.session);
        final boolean notify = attached && ownerReplay;
        final boolean remove = !attached || uncertain || (claim.committed && !ownerReplay);
        if (uncertain && !claim.committed) {
            // An unknown commit may have installed the new XP. Never save the old image over it.
            retireAfterTraining(false);
            return;
        }

        final boolean leveledUp = claim.committed && claim.level > getLevel();
        if (claim.committed) {
            m_friend_ship_marble -= claim.friendshipCost;
            setExp(claim.exp);
            setLevel(claim.level);
            addMaxHp(claim.hpGrowth);
            addMaxMp(claim.mpGrowth);
        }

        try {
            // Relative monster/fishing XP is calculated from the committed progression.
            // An explicit GM total remains an absolute assignment.
            if (claim.deferredExp != null) {
                for (var exp : claim.deferredExp) {
                    try {
                        if (exp.change() == ExpChange.DEATH_PENALTY) {
                            applyDeathPenalty(notify);
                        } else {
                            applyExpChange(exp.amount(), exp.flags(), exp.change(), notify);
                        }
                    } catch (RuntimeException failure) {
                        COMPANION_LOG.log(Level.WARNING, "Deferred companion experience failed: " + getId(), failure);
                    }
                }
            }
        } finally {
            if (remove) {
                retireAfterTraining(true);
            } else if (claim.fullSaveRequested || (!ownerReplay && claim.deferredExp != null)) {
                update_instance();
            } else if (claim.friendshipSaveRequested) {
                update_friend_ship_marble();
            }
        }

        if (claim.committed && notify) {
            int updateFlags = CompanionUpdateFlag.UPDATE_EXP;
            if (claim.friendshipCost != 0) updateFlags |= CompanionUpdateFlag.UPDATE_FRIEND_SHIP;
            notifyExp(claim.owner, leveledUp, updateFlags);
            claim.owner.sendPackets(String.format("펫 %s(을)를 훈련시켰습니다.", getName()));
        }
    }

    private void retireAfterTraining(boolean save) {
        retiring = true;
        trainingRetirement = true;
        try {
            retire(false, save);
        } catch (RuntimeException failure) {
            COMPANION_LOG.log(Level.WARNING, "Companion training retirement needs cleanup: " + getId(), failure);
            if (retirementCleanupPending) scheduleLootRetry(100L);
        }
    }

    private static final class TrainingClaim {
        final User owner;
        final int session, objectId, controlId, friendshipCost, friendshipAfter;
        final int exp, level, hpGrowth, mpGrowth, maxHp, maxMp;

        final String requirementFailure;
        volatile boolean committed;
        volatile boolean retirementRequested;
        volatile String failureMessage = "펫 훈련을 완료하지 못했습니다. 잠시 후 다시 시도해주세요.";
        boolean fullSaveRequested;
        boolean friendshipSaveRequested;
        ArrayList<DeferredExp> deferredExp;

        TrainingClaim(User owner, int session, int objectId, int controlId, int friendshipCost,
                int friendshipAfter, int exp, int level, int hpGrowth, int mpGrowth, int maxHp, int maxMp,
                String requirementFailure) {
            this.owner = owner;
            this.session = session;
            this.objectId = objectId;
            this.controlId = controlId;
            this.friendshipCost = friendshipCost;
            this.friendshipAfter = friendshipAfter;
            this.exp = exp;
            this.level = level;
            this.hpGrowth = hpGrowth;
            this.mpGrowth = mpGrowth;
            this.maxHp = maxHp;
            this.maxMp = maxMp;
            this.requirementFailure = requirementFailure;
        }
    }

    private enum ExpChange { COMBAT, ABSOLUTE, RESTORE, DEATH_PENALTY }

    private record DeferredExp(int amount, int flags, ExpChange change) {}

    @Override
    public void searchTargetItem() {
        if (retiring || isDestroyed() || m_master == null) return;
        CNpcGetItemAction.searchTarget(this, 10);
    }

    @Override
    public void pickupTargetItem(CItem targetItem) {
        // A pending AI action must finish before the final inventory check,
        // or observe retirement before it takes anything from the ground.
        synchronized (this) {
            if (retiring || isDestroyed() || m_master == null) return;
            super.pickupTargetItem(targetItem);
        }
    }

    private void find_items() {
        searchTargetItem();
    }
    
    private synchronized void do_drain_items(){
        if (retiring || isDestroyed() || m_master == null) return;
        final CInventory source = getInventoryIfPresent();
        if (source == null) return;
        CUserInventory master_inventory = m_master.getInventory();
        List<CItem> items = source.getItems();
        for(CItem item : items){
            if(master_inventory.CheckAddableTransfer(item, item.getCount()) == CInventory.OK){
                if (source.tradeItem(item, item.getCount(), master_inventory) != null)
                    SC_ServerMessage.send(m_master, 143, getName(), item.getLogName());
            }else{
                source.tradeItem(item,  item.getCount(), CWorld.getInstance().getInventory(getX(), getY(), getMapId()));
            }
        }
    }
    
    private CInventory find_drop_inventory(){
        final User owner = m_master;
        if (owner != null && !owner.isLogoutComplete()) return owner.getInventory();
        CWorldObject obj = CWorld.getInstance().findObject(m_master_id);
        if(obj != null && obj instanceof User){
            User pc = (User)obj;
            if(pc.getNetConnection() != null && pc.getNetConnection().isConnected())
                return pc.getInventory();
        }
        return CUserDb.getInstance().GetCharNameById(m_master_id) != null ?
                null : 
                CWorld.getInstance().getInventory(getX(), getY(), getMapId());
    }
    
    private static final class LootPending extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        LootPending(int id) { super("Companion loot transfer pending " + id); }
    }

    private void do_drop_items() {
        final CInventory source = getInventoryIfPresent();
        if (source == null || source.getItems().isEmpty()) return;
        final CInventory target = find_drop_inventory();
        for (CItem item : source.getItems()) {
            if (target == null) {
                // A previously queued stack must not be submitted again if a later
                // item fails. Match clearItems' world cleanup only after acceptance.
                synchronized (source) {
                    if (source.GetByServerID(item.getId()) != item) continue;
                    try {
                        CCachedItem.Store(m_master_id, item);
                    } catch (java.util.concurrent.RejectedExecutionException busy) {
                        throw new LootPending(item.getId());
                    } catch (Exception failure) {
                        throw new IllegalStateException("Companion item submission failed " + item.getId(), failure);
                    }
                    source.Pop(item);
                }
                CWorld.getInstance().removeObject(item);
                continue;
            }
            final int count = item.getCount();
            final boolean full = target instanceof CUserInventory bag
                    && bag.CheckAddableTransfer(item, count, false) != CInventory.OK;
            if (full || source.tradeItem(item, count, target) == null) {
                // Normal returns wait out transient owner locks. Training already
                // uses the pet tile when the former owner cannot receive loot.
                if (!full && !trainingRetirement) throw new LootPending(item.getId());
                var ground = CWorld.getInstance().getInventory(getX(), getY(), getMapId());
                if (ground == target || source.tradeItem(item, count, ground) == null)
                    throw new LootPending(item.getId());
            }
            if (source.GetByServerID(item.getId()) == item) throw new LootPending(item.getId());
        }
        if (!source.getItems().isEmpty()) throw new LootPending(getId());
    }

    private volatile boolean lootRetryQueued;
    private byte lootRetryStep;

    // Called with the companion monitor held. The timer captures the world
    // generation only, so a replacement pet with the same numeric ID is safe.
    private void retryLootRemoval() {
        if (lootRetryQueued) return;
        final long delay = 250L << lootRetryStep;
        if (lootRetryStep < 5) lootRetryStep++;
        scheduleLootRetry(delay);
    }

    private void scheduleLootRetry(long delay) {
        if (lootRetryQueued) return;
        final long identity = CWorld.getInstance().smartIdOf(this);
        if (identity == 0L) return;
        lootRetryQueued = true;
        CWorldWork.scheduleActorTimer(identity, delay, CPet::runLootRetry, CPet::abandonLootRetry);
    }

    private static void runLootRetry(long identity) {
        final CWorld world = CWorld.getInstance();
        if (world.findObjectBySmartId(identity) instanceof CPet pet) {
            synchronized (pet) {
                if (world.findObjectBySmartId(identity) != pet || !pet.lootRetryQueued) return;
                pet.lootRetryQueued = false;
                if (pet.retirementCleanupPending && !pet.isDestroyed()) pet.deleteMe();
            }
        }
    }

    private static void abandonLootRetry(long identity) {
        if (CWorld.getInstance().findObjectBySmartId(identity) instanceof CPet pet)
            pet.lootRetryQueued = false;
    }
    
    public void do_pink_name(){
        update_pink_name_millis();
        send_pink_name(20);
    }
    
    public void on_master_attacked(User receiver){
        if(m_command_state.equals(eCommand.TM_Aggressive)){
            update_pink_name_millis();
            send_pink_name(20);
        }
    }
    
    public boolean on_buff_stopped(int skill_id){
        CompanionBuffInfo bInfo = CompanionBuffInfo.from_spell_id(skill_id);
        if(bInfo == null)
            return false;
        
        if(m_master != null){
            SC_COMPANION_BUFF_NOTI.send(m_master, skill_id, 0);
            if(bInfo.get_pvp_offense() > 0)
                SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_PVP_DAMAGE);
        }
        if(bInfo.get_trigger_effect_id() > 0){
            remove_trigger(bInfo.get_spell_id());
        }
        return true;
    }
    
    @Override
    protected void onDeath(CCreature last_attacker) {
        if (!Die()) return;
        final int lifeEpoch = npcEventEpoch();
        final long smartId = CWorld.getInstance().smartIdOf(this);
        try {
            setStatus(ActionCodes.ACTION_Die);
            send_action(ActionCodes.ACTION_Die);
            releaseNpcTileNow();

            if (getZoneType() != 1 && getZoneType() != -1) {
                if (last_attacker instanceof User pc && get_pink_name_remain_seconds() <= 0) {
                    int lawful = CUserKillDeathInfo.calculate_lawful(pc);
                    pc.setLawful(lawful);
                    pc.send_lawful();
                }
                if (AreaBasedRule.isDeathPenaltyEnabled(this)) do_death_penalty();
            }
            if (get_is_combo_time()) set_is_combo_time(false);
            CPetDB.update_cache(this, true);
            if (m_master != null)
                SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_ALL);
        } finally {
            DeathFinished(false);
            // A revived or replaced pet must not inherit this death deadline.
            if (smartId != 0L) {
                CWorldWork.scheduleActorTimer(smartId, 60_000L, sid -> {
                    final CWorld world = CWorld.getInstance();
                    if (world.findObjectBySmartId(sid) instanceof CPet pet
                            && world.contains_companion(pet.getId())
                            && pet.ClaimDeathRemoval(lifeEpoch, sid)) pet.deleteMe();
                }, null);
            }
        }
    }

    @Override
    public synchronized void resurrect(int hp) {
        final boolean wasDead = isDead();
        super.resurrect(hp);
        if (wasDead && !isDead() && m_master != null
                && CWorld.getInstance().smartIdOf(this) != 0L) {
            CPetDB.update_cache(this, true);
        }
    }

    @Override
    public synchronized void deleteMe(){
        if (isDestroyed()) return;
        if (trainingClaim != null) {
            trainingClaim.retirementRequested = true;
            return;
        }
        if (retiring) {
            if (retirementCleanupPending) finishRetirement();
            return;
        }
        retiring = true;
        retire(false, true);
    }

    /** One persistent retirement, then the original world cleanup. Never
     * release transfer protection if world removal failed or commit is unknown. */
    private boolean retire(boolean reset, boolean prepared) {
        try {
            if(get_is_combo_time()) set_is_combo_time(false);
            retirementSaved = prepared && saveRetirement(reset);
        } catch (RuntimeException failure) {
            COMPANION_LOG.log(Level.WARNING, "Companion retirement preparation failed", failure);
            retirementSaved = false;
        }
        return finishRetirement();
    }

    private boolean finishRetirement() {
        // Delayed loot admission needs the persisted owner id, not a retired
        // player, its follow task or a reference to a replacement session.
        pendingFollowTransfer = null;
        if (m_master != null && m_master.isLogoutComplete()) {
            m_master.clear_companion(this);
            m_master = null;
        }
        final User master = m_master;
        retirementCleanupPending = false;
        try {
            do_drop_items();
            if(m_master != null){
                m_master.clear_companion(this);
                m_master = null;
            }
            try {
                remove_triggers();
            } catch (RuntimeException failure) {
                COMPANION_LOG.log(Level.WARNING, "Companion effect cleanup failed " + getId(), failure);
            }
            super.deleteMe();
            lootRetryQueued = false;
        } catch (LootPending busy) {
            retirementCleanupPending = true;
            retryLootRemoval();
            return false;
        } catch (RuntimeException | Error failure) {
            retirementCleanupPending = !isDestroyed();
            throw failure;
        } finally {
            CPetDB.finishRemoval(this, master, retirementSaved && !retirementCleanupPending);
        }
        return retirementSaved;
    }

    @Override
    public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;
        
        
        if (!SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(perceivedFrom, this)) return;
		perceivedFrom.addKnownObject(this);
        if(perceivedFrom.getId() == get_master_id()){
            SC_COMPANION_STATUS_NOTI.send(perceivedFrom, this, CompanionUpdateFlag.UPDATE_ALL);
        }
//        if(isDead()){
//            SC_DoActionGFX.send(perceivedFrom.getNetConnection(), getId(), ActionCodes.ACTION_Die);
//        }else{
//            int remain_pink_name_seconds = get_pink_name_remain_seconds();
//            if(remain_pink_name_seconds > 0)
//                perceivedFrom.sendPackets(S_PinkName.create(getId(), remain_pink_name_seconds));
//        }
    }
    
    public int get_temp_max_hp(){
        return m_skill_effect == null ? 0 : m_skill_effect.get_max_hp();
    }
    
    public int get_base_max_hp(){
        return super.getMaxHp();
    }
    
    @Override
    protected void on_moved(){
        final var triggers = m_triggers;
        if (triggers == null) return;
        for(CEffectTrigger trigger : triggers.values())
            trigger.do_move(getX(), getY(), getHeading());
    }
    
    public void on_attacked(){
    }
    
    @Override
    public int getMaxHp() {
        return get_base_max_hp() + get_temp_max_hp();
    }
    
    @Override
    public void setCurrentHp(int i){
        synchronized (this) {
            super.setCurrentHp(i);
        }
        if(m_master != null){
            SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_HP);
            SC_HPMeter.send(m_master, this);
        }
    }
    
    @Override
    protected void onNpcAtomicHpChanged(int hp) {
        if (m_master != null) {
            SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_HP);
            SC_HPMeter.send(m_master, this);
        }
    }

    @Override
    public void setCurrentMp(int i) {
        super.setCurrentMp(i);
    }
    
    @Override
    public boolean noTarget(){
        final User master = m_master;
        if (retiring || isDestroyed()) return true;
        if(master == null){
            deleteMe();
            return true;
        }
        if (master.getMapId() != getMapId()) {
            // A map-changing owner must not leave an obsolete follow goal.
            dPetDefault.follow(this, master);
            return true;
        }

        if (m_command_state.equals(eCommand.TM_GetItem)) {
            find_items();
            if (_targetItem != null) {
                // Item collection has its own CGetItemAction destination.
                // Stop carrying a stale pet-default follow goal into it.
                dFollow.clear(this);
                return false;
            }
        }

        final boolean awayFromMaster =
                getTileLineDistance(master) > 2;
        dPetDefault.follow(this, master);
        if (awayFromMaster && m_command_state.equals(eCommand.TM_GetItem)) {
            do_drain_items();
        }
        return false;
    }

    @Override
    public boolean noTargetMaster(){
        return noTarget();
    }
    
    @Override
    public void receiveDamage(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    @Override
    public void receiveSpellHpDrain(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, true);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, false);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion, boolean spellHpDrain) {
        if(attacker instanceof User){
            if(m_master == null){
                deleteMe();
                return;
            }
            User.OnVioletAction(m_master, attacker);
        }
        
        if(getCurrentHp() <= 0) return;
        if(hasSkillEffect(CSkillId.FOG_OF_SLEEPING)){
            removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
        }else if (hasSkillEffect(CSkillId.PHANTASM)){
            removeSkillEffect(CSkillId.PHANTASM);
        }
        
        if (damage <= 0) return;
        damage -= get_dmg_reduction();
        if (damage <= 0) return;

        if (attacker instanceof User player) {
            // Signed PvP defence is a flat adjustment before the PC-to-pet multiplier.
            final long adjusted = (long) damage - CompanionBuffInfo.get_pvp_melee_defense_bonus(this);
            if (adjusted <= 0) return;
            damage = (int) Math.min(Integer.MAX_VALUE, adjusted);
            player.set_pet_target(this);
            damage = (int)(damage * CompanionSettings.MAGNIFICATION_BY_PC_TO_PET);
            set_target_by_defensive(attacker);
        }
        int new_hp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);
        if (new_hp == 0) onDeath(attacker);
    }
    
    @Override
    public void onAction(User player){
        if(player == null)
            return;
        
        if(m_master == null){
            deleteMe();
            return;
        }
        
        if(m_master.get_teleport())
            return;
        
        if (AreaBasedRule.isSafetyZone(this)) {
            CAttackAction.swingOnly(player, this);
            return;
        }
        if (player.checkNonPvP(player, this))
            return;
        
        CAttackAction.attackPcNpc(player, this, false);
    }
    @Override
    public void onGetItem(CItem item){
        synchronized (this) {
            if (retiring || isDestroyed() || item == null || item.getItem() == null || m_master == null) return;
            final CInventory source = getInventoryIfPresent();
            if (source == null) return;
            final CUserInventory bag = m_master.getInventory();
            final int count = item.getCount();
            if (bag.CheckAddableTransfer(item, count) == CInventory.OK) {
                if (source.tradeItem(item, count, bag) != null)
                    SC_ServerMessage.send(m_master, 143, getName(), item.getLogName());
            } else {
                source.tradeItem(item, count, CWorld.getInstance().getInventory(getX(), getY(), getMapId()));
            }
        }
    }

    @Override
    public boolean checkCondition(){
        if (retiring || isDestroyed()) return true;
        if(m_master == null){
            deleteMe();
            return true;
        }
        
        if(m_master.isInWarArea()){
            m_master.remove_companion();
            return true;
        }
        return false;
    }
    
    private void update_friend_ship_by_exp(int exp){
        double guage = exp * CompanionSettings.FRIEND_SHIP_BY_EXP;
        double guage_bonus = CompanionBuffInfo.get_friend_ship_bonus_percent(this);
        if(guage_bonus > 0)
            guage += (exp * guage_bonus);
        add_friend_ship_guage((int)guage);
    }
    
    private int calculate_total_exp(int exp){
        int total_exp = (int)((exp > 0 ? (exp * CompanionSettings.EXP_SCALE) : exp) + getExp());
        int exp_by_level = ExpTable.getExpByLevel(CompanionSettings.COMPANION_MAX_LEVEL + 1);
        total_exp = Math.min(total_exp, exp_by_level - 1);
        return total_exp;
    }
    
    public synchronized void update_exp(int exp) {
        changeExp(exp, CompanionUpdateFlag.UPDATE_EXP, ExpChange.COMBAT);
    }

    public synchronized void update_exp(int totalExp, int updateFlags) {
        changeExp(totalExp, updateFlags, ExpChange.ABSOLUTE);
    }

    private void changeExp(int amount, int updateFlags, ExpChange change) {
        if (m_master == null || retiring || isDestroyed()) return;
        if (trainingClaim != null) {
            deferExp(amount, updateFlags, change);
            return;
        }
        applyExpChange(amount, updateFlags, change, true);
    }

    private void deferExp(int amount, int updateFlags, ExpChange change) {
        if (trainingClaim.deferredExp == null) trainingClaim.deferredExp = new ArrayList<>(2);
        trainingClaim.deferredExp.add(new DeferredExp(amount, updateFlags, change));
    }

    private void applyExpChange(int amount, int updateFlags, ExpChange change, boolean notify) {
        int totalExp = amount;
        if (change == ExpChange.RESTORE) {
            totalExp = getExp() + amount;
        } else if (change == ExpChange.COMBAT) {
            if (amount > 0) {
                double bonus = CompanionBuffInfo.get_exp_bonus_percent(this);
                if (bonus > 0) amount += amount * bonus;
                amount *= CompanionExpPenalty.get_companion_penalty_rate(getLevel());
            }
            totalExp = calculate_total_exp(amount);
            if (amount > 0) {
                updateFlags |= CompanionUpdateFlag.UPDATE_FRIEND_SHIP;
                update_friend_ship_by_exp(amount);
                if (!get_is_combo_time() && m_friend_ship_guage >= CompanionSettings.FRIEND_SHIP_MAX_GUAGE) {
                    updateFlags |= CompanionUpdateFlag.UPDATE_COMBO_TIME | CompanionUpdateFlag.UPDATE_DELAY_REDUCE;
                    do_combo_run();
                }
            }
        }

        setExp(totalExp);
        int beforeLevel = getLevel();
        int nextLevel = ExpTable.getLevelByExp(totalExp);
        boolean leveledUp = nextLevel > beforeLevel;
        if (leveledUp) {
            setLevel(nextLevel);
            for (int level = beforeLevel; level < nextLevel; level++) {
                addMaxHp(GameRandom.next(m_stat_effect.get_add_min_hp(), m_stat_effect.get_add_max_hp()));
                addMaxMp(GetTotalStatWis() / 2);
            }
            if (notify) update_instance();
        }
        if (notify) notifyExp(m_master, leveledUp, updateFlags);
    }

    private void notifyExp(User owner, boolean leveledUp, int updateFlags) {
        if (leveledUp) {
            SC_SkillSound.broadcast(this, getId(), 6353);
            SC_ServerMessage.send(owner, 320, getName());
            CPetDB.update_cache(this, true);
            updateFlags |= CompanionUpdateFlag.UPDATE_ALL;
        }
        SC_COMPANION_STATUS_NOTI.send(owner, this, updateFlags);
        if (leveledUp) {
            SC_UPDATE_INVENTORY_NOTI.send_companion_control_item_name(owner, get_control_object_id(),
                    get_class_info().get_class_npc_name_id(), getLevel());
        }
    }

    public boolean load_skills(){
        ArrayList<Skill> exercise = new ArrayList<Skill>();
        ArrayList<Skill> non_exercise = new ArrayList<Skill>();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("select * from companion_instance_skills where object_id=?")) {
            pstm.setInt(1, getId());
            try (var rs = pstm.executeQuery()) {
                while(rs.next()){
                    Skill sk = Skill.newInstance();
                    sk.set_id(rs.getInt("skill_id"));
                    sk.set_enchant(rs.getInt("enchant"));
                    if(CompanionSkillInfo.is_exercise_skill(sk.get_id())){
                        exercise.add(sk);
                    }else{
                        non_exercise.add(sk);
                    }
                }
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "load_skills", failure);
            return false;
        }
        set_exercise_skills(exercise);
        set_non_exercise_skills(non_exercise);
        return true;
    }
    
    public synchronized boolean update_skills(){
        if (retiring || isDestroyed()) return false;
        final ArrayList<Skill> skills = get_all_skills();
        return update_skills(skills);
    }
    
    public synchronized boolean update_skills(ArrayList<Skill> skills){
        if (retiring || isDestroyed()) return false;
        try {
            DatabaseFactory.executeBatch("insert into companion_instance_skills set object_id=?, skill_id=?, enchant=? "
                    + "on duplicate key update "
                    + "enchant=?", skills.size(), (pstm, callNumber) -> {
                int idx = 0;
                Skill sk = skills.get(callNumber);
                pstm.setInt(++idx, getId());
                pstm.setInt(++idx, sk.get_id());
                pstm.setInt(++idx, sk.get_enchant());
                pstm.setInt(++idx, sk.get_enchant());
            });
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_skills", failure);
            return false;
        }
        return true;
    }
    
    private static int InfectedSkillSlot(int id) {
        for (int i = 0; i < CSkillId.COMPANION_BUFFS.length; i++) {
            if (CSkillId.COMPANION_BUFFS[i] == id) return i;
        }
        return -1;
    }

    // Old upserts left mutually exclusive leaves in separate rows. There is no
    // application timestamp. Keep the longest valid remaining time, breaking
    // ties by the stronger EXP effect, without transferring time between rows.
    private int[] LoadInfectedSkills() {
        int[] seconds = new int[CSkillId.COMPANION_BUFFS.length];
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement(
                        "SELECT spell_id,remain_seconds FROM companion_instance_buff WHERE object_id=?")) {
            pstm.setInt(1, getId());
            try (var rs = pstm.executeQuery()) {
                while (rs.next()) {
                    final int id = rs.getInt(1);
                    final int slot = InfectedSkillSlot(id);
                    if (slot < 0) continue;
                    final CompanionBuffInfo info = CompanionBuffInfo.from_spell_id(id);
                    final int time = rs.getInt(2);
                    if (info == null || time <= 0 || time > info.get_duration() || time > Integer.MAX_VALUE / 1000)
                        continue;
                    seconds[slot] = time;
                }
            }
            for (int i = 0; i < seconds.length; i++) {
                if (seconds[i] == 0) continue;
                final int id = CSkillId.COMPANION_BUFFS[i];
                final CompanionBuffInfo info = CompanionBuffInfo.from_spell_id(id);
                for (int otherId : info.get_deduplications_spell_id()) {
                    int j = InfectedSkillSlot(otherId);
                    if (j < 0 || j == i || seconds[j] == 0) continue;
                    final int strength = Double.compare(info.get_exp_added_percent(),
                            CompanionBuffInfo.from_spell_id(otherId).get_exp_added_percent());
                    if (seconds[j] > seconds[i] || (seconds[j] == seconds[i]
                            && (strength < 0 || (strength == 0 && otherId < id)))) {
                        seconds[i] = 0;
                        break;
                    }
                    seconds[j] = 0;
                }
            }
            return seconds;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "LoadInfectedSkills", failure);
            return null;
        }
    }

    // Only a pet holding a persistent effect needs this fixed, five-slot overlay.
    // A necklace may be removed before the NPC owner handles an accepted buff.
    // Never wait for its shard or hold this lock during SQL.
    private transient volatile int[] pendingInfectedSkills;

    private synchronized boolean AddInfectedSkill(CompanionBuffInfo info, int seconds, CItem payment) {
        if (info == null || seconds <= 0 || seconds > Integer.MAX_VALUE / 1000) return false;
        final int id = info.get_spell_id();
        final int slot = InfectedSkillSlot(id);
        if (slot < 0) return false;
        if (pendingInfectedSkills == null) pendingInfectedSkills = new int[CSkillId.COMPANION_BUFFS.length];
        final int[] pending = pendingInfectedSkills;
        final boolean local = CNPCServer.getInstance().isOwnerThread(this);
        synchronized (pending) {
            // Never queue two competing grants before the owner has consumed the first.
            if (pending[slot] != 0) return false;
            for (int other : info.get_deduplications_spell_id()) {
                int index = InfectedSkillSlot(other);
                if (index >= 0 && pending[index] != 0) return false;
            }
            if (!local) {
                // The owner takes the same short lock before applying the command.
                // Reserve its existing event lease before charging. A rejected debit
                // leaves the slot cancelled (-1) until this event is consumed.
                if (!CIOThreadCallback.getInstance().trySubmitNpcSkillSet(this, id, seconds * 1000)) return false;
                pending[slot] = -1;
            }
            if (payment != null && m_master.getInventory().DeleteItemAmount(payment, 1) != 1) return false;
            if (!local) pending[slot] = seconds;
        }
        if (local) ApplyInfectedSkill(info, seconds * 1000);
        return true;
    }

    @Override public void skillEffectSetFromOwner(int id, int millis) {
        final int[] pending = pendingInfectedSkills;
        final int slot = pending == null ? -1 : InfectedSkillSlot(id);
        if (slot >= 0) {
            final int seconds;
            synchronized (pending) { seconds = pending[slot]; }
            if (seconds != 0) {
                // Never hold the handoff monitor in effect callbacks or packet
                // delivery. A concurrent save still sees the accepted command.
                try {
                    if (seconds > 0 && !isDestroyed()) ApplyInfectedSkill(CompanionBuffInfo.from_spell_id(id), seconds * 1000);
                } finally {
                    synchronized (pending) { pending[slot] = 0; }
                }
                return;
            }
        }
        super.skillEffectSetFromOwner(id, millis);
    }

    private void ApplyInfectedSkill(CompanionBuffInfo info, int millis) {
        // A single owner command replaces the whole exclusive family. A refresh
        // of the same ID must not emit a late zero-duration notification.
        final int id = info.get_spell_id();
        for (int other : info.get_deduplications_spell_id()) {
            if (other != id && hasSkillEffect(other)) super.skillEffectRemoveFromOwner(other, true);
        }
        skillEffectRefreshFromOwner(id, millis);
    }

    public void update_skill_effect(){
        if(m_skill_effect != null){
            addAc(-m_skill_effect.get_ac());
            AddMDefend(-m_skill_effect.get_mr());
        }
        
        CompanionSkillEffect buff_effect = CompanionSkillEffect.newInstance();
        for(Skill skInfo : get_non_exercise_skills()){
            CompanionSkillInfo cskInfo = CompanionSkillInfo.get_companion_skills(skInfo.get_id(), skInfo.get_enchant());
            if(cskInfo == null)
                continue;
            
            buff_effect.add_melee_dmg(cskInfo.get_melee_dmg())
            .add_melee_hit(cskInfo.get_melee_hit())
            .add_melee_cri_hit(cskInfo.get_melee_cri_hit())
            .add_ignore_reduction(cskInfo.get_ignore_reduction())
            .add_blood_suck_hit(cskInfo.get_blood_suck_hit())
            .add_blood_suck_heal(cskInfo.get_blood_suck_heal())
            .add_regen_hp(cskInfo.get_regen_hp())
            .add_ac(cskInfo.get_ac())
            .add_mr(cskInfo.get_mr())
            .add_potion_hp(cskInfo.get_potion_hp())
            .add_dmg_reduction(cskInfo.get_dmg_reduction())
            .add_max_hp(cskInfo.get_max_hp())
            .add_spell_dmg_multi(cskInfo.get_spell_dmg_multi())
            .add_spell_hit(cskInfo.get_spell_hit())
            .add_move_delay_reduce(cskInfo.get_move_delay_reduce())
            .add_attack_delay_reduce(cskInfo.get_attack_delay_reduce())
            .add_fire_elemental_dmg(cskInfo.get_fire_elemental_dmg())
            .add_water_elemental_dmg(cskInfo.get_water_elemental_dmg())
            .add_air_elemental_dmg(cskInfo.get_air_elemental_dmg())
            .add_earth_elemental_dmg(cskInfo.get_earth_elemental_dmg())
            .add_light_elemental_dmg(cskInfo.get_light_elemental_dmg())
            .add_combo_dmg_multi(cskInfo.get_combo_dmg_multi())
            .add_spell_dmg_add(cskInfo.get_spell_dmg_add());
        }
        m_skill_effect = buff_effect;
        clampCurrentHp();
        addAc(m_skill_effect.get_ac());
        AddMDefend(m_skill_effect.get_mr());
    }
    
    public void update_stats(){
        if(m_stat_effect != null){
            addAc(-m_stat_effect.get_ac());
            AddMDefend(-m_stat_effect.get_mr());
        }
        var ability = this;
        m_stat_effect = CompanionStatEffect.createInstance(ability.GetTotalStatStr(), ability.GetTotalStatCon(), ability.GetTotalStatInt());
        addAc(m_stat_effect.get_ac());
        AddMDefend(m_stat_effect.get_mr());
    }
    
    public synchronized boolean update_buffs() {
        if (retiring || isDestroyed()) return false;
        try {
            CTransaction.persistEconomy(GameRandom.receiptId(), getId(), 0,
                    new CTransaction.Mutation[]{connection -> {
                CTransaction.requireTransactionalTables(connection, "companion_instance", "companion_instance_buff");
                lockPetRow(connection);
                SaveInfectedSkills(connection, false);
            }});
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "SaveInfectedSkills", failure);
            return false;
        }
    }

    /** Detached duration snapshot shared by the initial notification and DB save. */
    public int[] GetInfectedSkillsToDBSave() {
        final int[] seconds = new int[CSkillId.COMPANION_BUFFS.length];
        final int[] pending = pendingInfectedSkills;
        synchronized (pending == null ? this : pending) {
            final var snapshot = snapshotSkillEffects(id -> InfectedSkillSlot(id) >= 0, -1, -1);
            for (long effect : snapshot.effects()) {
                seconds[InfectedSkillSlot((int) (effect >>> 32))] = (int) effect;
            }
            if (pending != null) {
                for (int i = 0; i < pending.length; i++) {
                    if (pending[i] <= 0) continue;
                    final var info = CompanionBuffInfo.from_spell_id(CSkillId.COMPANION_BUFFS[i]);
                    for (int other : info.get_deduplications_spell_id()) {
                        int slot = InfectedSkillSlot(other);
                        if (slot >= 0) seconds[slot] = 0;
                    }
                    seconds[i] = pending[i];
                }
            }
        }
        return seconds;
    }

    private void SaveInfectedSkills(Connection connection, boolean reset) throws SQLException {
        SaveSummonInfectedSkills(connection, reset ? null : GetInfectedSkillsToDBSave());
    }

    // The parent row is locked first. Even an empty set replaces the old rows.
    private void SaveSummonInfectedSkills(Connection connection, int[] seconds) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM companion_instance_buff WHERE object_id=?")) {
            delete.setInt(1, getId());
            delete.executeUpdate();
        }
        if (seconds == null) return;
        int count = 0;
        for (int time : seconds) if (time > 0) count++;
        if (count == 0) return;
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO companion_instance_buff (object_id,spell_id,remain_seconds) VALUES (?,?,?)")) {
            for (int i = 0; i < seconds.length; i++) {
                if (seconds[i] <= 0) continue;
                insert.setInt(1, getId());
                insert.setInt(2, CSkillId.COMPANION_BUFFS[i]);
                insert.setInt(3, seconds[i]);
                insert.addBatch();
            }
            int[] result = insert.executeBatch();
            checkBatch(result, count);
            for (int n : result) {
                if (n != 1 && n != java.sql.Statement.SUCCESS_NO_INFO)
                    throw new SQLException("Incomplete companion effect insert");
            }
        }
    }

    public synchronized void update_elixir_use_count(){
        if (retiring || isDestroyed()) return;
        CPetDB.update_cache(this, true);
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set elixir_use_count=?, str=?, con=?, intel=? where control_object_id=?")) {
            pstm.setInt(1, get_elixir_use_count());
            pstm.setInt(2, getNonSkillAddedStatStr());
            pstm.setInt(3, getNonSkillAddedStatCon());
            pstm.setInt(4, getNonSkillAddedStatInt());
            pstm.setInt(5, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_elixir_use_count", failure);
        }
    }
    
    public synchronized void update_friend_ship_marble(){
        if (retiring || isDestroyed()) return;
        if (trainingClaim != null) {
            trainingClaim.friendshipSaveRequested = true;
            return;
        }
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set friend_ship_marble=? where control_object_id=?")) {
            pstm.setInt(1, get_friend_ship_marble());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_friend_ship_marble", failure);
        }
    }
    
    public synchronized void update_name(){
        if (retiring || isDestroyed()) return;
        CPetDB.update_cache(this, true);
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set companion_name=?, name_changed_count=? where control_object_id=?")) {
            pstm.setString(1, getName());
            pstm.setInt(2, get_name_changed_count());
            pstm.setInt(3, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_name", failure);
        }
    }
    
    public synchronized void update_tier(){
        if (retiring || isDestroyed()) return;
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set tier=? where control_object_id=?")) {
            pstm.setInt(1, get_tier());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_tier", failure);
        }
    }
    
    public synchronized void update_name_changed_count(){
        if (retiring || isDestroyed()) return;
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set name_changed_count=? where control_object_id=?")) {
            pstm.setInt(1, get_keep_exp());
            pstm.setInt(2, get_name_changed_count());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_name_changed_count", failure);
        }
    }
    
    public synchronized void update_keep_exp(){
        if (retiring || isDestroyed()) return;
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set keep_exp=? where control_object_id=?")) {
            pstm.setInt(1, get_keep_exp());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_keep_exp", failure);
        }
    }
    
    private static final String INSERT_PET = "insert into companion_instance set object_id=?, control_object_id=?, class_name=?, companion_name=?, friend_ship_guage=?, friend_ship_marble=?, level=?, exp=?, keep_exp=?, current_hp=?, current_mp=?, max_hp=?, max_mp=?, lawful=?, tier=?, str=?, con=?, intel=?, elixir_use_count=?, is_oblivion=?, name_changed_count=?";
    private static final String UPSERT_PET = INSERT_PET + " on duplicate key update companion_name=?, friend_ship_guage=?, friend_ship_marble=?, level=?, exp=?, keep_exp=?, current_hp=?, current_mp=?, max_hp=?, max_mp=?, lawful=?, tier=?, str=?, con=?, intel=?, elixir_use_count=?, is_oblivion=?, name_changed_count=?";

    private void bindPet(PreparedStatement pstm, boolean upsert) throws SQLException {
        CompanionClassInfo cInfo = get_class_info();
        final int currentHp = getCurrentHp(), currentMp = getCurrentMp();
        final int maxHp = getBaseAndAddedMaxHp(), maxMp = getBaseAndAddedMaxMp();
        final int growthStr = getNonSkillAddedStatStr(), growthCon = getNonSkillAddedStatCon();
        final int growthInt = getNonSkillAddedStatInt();
        int idx = 0;
        pstm.setInt(++idx, getId());
        pstm.setInt(++idx, get_control_object_id());
        pstm.setString(++idx, cInfo.get_class_name());
        pstm.setString(++idx, getName());
        pstm.setInt(++idx, get_friend_ship_guage());
        pstm.setInt(++idx, get_friend_ship_marble());
        pstm.setInt(++idx, getLevel());
        pstm.setInt(++idx, getExp());
        pstm.setInt(++idx, get_keep_exp());
        pstm.setInt(++idx, currentHp);
        pstm.setInt(++idx, currentMp);
        pstm.setInt(++idx, maxHp);
        pstm.setInt(++idx, maxMp);
        pstm.setInt(++idx, getLawful());
        pstm.setInt(++idx, get_tier());
        pstm.setInt(++idx, growthStr);
        pstm.setInt(++idx, growthCon);
        pstm.setInt(++idx, growthInt);
        pstm.setInt(++idx, get_elixir_use_count());
        pstm.setInt(++idx, get_is_oblivion() ? 1 : 0);
        pstm.setInt(++idx, get_name_changed_count());
        if (upsert) {
            pstm.setString(++idx, getName());
            pstm.setInt(++idx, get_friend_ship_guage());
            pstm.setInt(++idx, get_friend_ship_marble());
            pstm.setInt(++idx, getLevel());
            pstm.setInt(++idx, getExp());
            pstm.setInt(++idx, get_keep_exp());
            pstm.setInt(++idx, currentHp);
            pstm.setInt(++idx, currentMp);
            pstm.setInt(++idx, maxHp);
            pstm.setInt(++idx, maxMp);
            pstm.setInt(++idx, getLawful());
            pstm.setInt(++idx, get_tier());
            pstm.setInt(++idx, growthStr);
            pstm.setInt(++idx, growthCon);
            pstm.setInt(++idx, growthInt);
            pstm.setInt(++idx, get_elixir_use_count());
            pstm.setInt(++idx, get_is_oblivion() ? 1 : 0);
            pstm.setInt(++idx, get_name_changed_count());
        }
    }

    private boolean create_instance() {
        try (Connection connection = DatabaseFactory.getInstance().getConnection()) {
            CTransaction.requireTransactionalTables(connection, "companion_instance", "companion_instance_skills");
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement row = connection.prepareStatement(INSERT_PET)) {
                    bindPet(row, false);
                    if (row.executeUpdate() != 1) throw new SQLException("Pet INSERT did not create one row");
                }
                try (PreparedStatement skills = connection.prepareStatement(
                        "insert into companion_instance_skills set object_id=?, skill_id=?, enchant=?")) {
                    for (Skill skill : get_all_skills()) {
                        skills.setInt(1, getId());
                        skills.setInt(2, skill.get_id());
                        skills.setInt(3, skill.get_enchant());
                        skills.addBatch();
                    }
                    for (int count : skills.executeBatch()) {
                        if (count != 1 && count != java.sql.Statement.SUCCESS_NO_INFO)
                            throw new SQLException("Pet initial skill INSERT failed");
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try { connection.rollback(); }
                catch (SQLException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                try { DatabaseFactory.discardConnection(connection); }
                catch (SQLException | RuntimeException discardFailure) { failure.addSuppressed(discardFailure); }
                throw failure;
            }
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "create_instance", failure);
            return false;
        }
    }

    /** Lock/validate the persistent necklace identity before touching children. */
    private void lockPetRow(Connection connection) throws SQLException {
        try (PreparedStatement row = connection.prepareStatement(
                "SELECT object_id FROM companion_instance WHERE control_object_id=? FOR UPDATE")) {
            row.setInt(1, get_control_object_id());
            try (ResultSet rs = row.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != getId() || rs.next())
                    throw new SQLException("Missing or mismatched companion row: " + get_control_object_id());
            }
        }
    }

    private boolean persistBinding() {
        try (Connection connection = DatabaseFactory.getInstance().getConnection();
             PreparedStatement row = connection.prepareStatement(
                     "UPDATE companion_instance SET is_oblivion=0 WHERE control_object_id=? AND object_id=?")) {
            row.setInt(1, get_control_object_id());
            row.setInt(2, getId());
            if (row.executeUpdate() == 0) {
                // Drivers may report changed rows only. Verify the unchanged
                // row and its exact binding instead of creating a new row.
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT object_id, is_oblivion FROM companion_instance WHERE control_object_id=?")) {
                    check.setInt(1, get_control_object_id());
                    try (ResultSet rs = check.executeQuery()) {
                        if (!rs.next() || rs.getInt(1) != getId() || rs.getInt(2) != 0 || rs.wasNull() || rs.next())
                            throw new SQLException("Companion binding not confirmed");
                    }
                }
            }
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "persistBinding", failure);
            return false;
        }
    }

    /** Both ordinary retirement and oblivion use one database transaction.
     * The reset removes all old skill/buff rows and inserts exactly tier one;
     * the normal path keeps learned skills and replaces the buff set. */
    private boolean saveRetirement(boolean reset) {
        try (Connection connection = DatabaseFactory.getInstance().getConnection()) {
            CTransaction.requireTransactionalTables(connection, "companion_instance",
                    "companion_instance_skills", "companion_instance_buff");
            connection.setAutoCommit(false);
            try {
                lockPetRow(connection);
                SaveInfectedSkills(connection, reset);
                if (reset) {
                    try (PreparedStatement skills = connection.prepareStatement(
                            "DELETE FROM companion_instance_skills WHERE object_id=?")) {
                        skills.setInt(1, getId());
                        skills.executeUpdate();
                    }
                }
                final ArrayList<Skill> learned = get_all_skills();
                if (!learned.isEmpty()) {
                    try (PreparedStatement skills = connection.prepareStatement(
                            "INSERT INTO companion_instance_skills SET object_id=?, skill_id=?, enchant=?"
                            + (reset ? "" : " ON DUPLICATE KEY UPDATE enchant=VALUES(enchant)"))) {
                        for (Skill skill : learned) {
                            skills.setInt(1, getId());
                            skills.setInt(2, skill.get_id());
                            skills.setInt(3, skill.get_enchant());
                            skills.addBatch();
                        }
                        int[] result = skills.executeBatch();
                        checkBatch(result, learned.size());
                        if (reset) for (int count : result)
                            if (count != 1 && count != java.sql.Statement.SUCCESS_NO_INFO)
                                throw new SQLException("Incomplete initial skill insert");
                    }
                }
                try (PreparedStatement row = connection.prepareStatement(UPSERT_PET)) {
                    bindPet(row, true);
                    row.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try { connection.rollback(); }
                catch (SQLException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                // Even a successful rollback after COMMIT response loss does
                // not prove rollback of the original transaction. Discard the
                // connection; reconciliation performs a new locking read.
                try { DatabaseFactory.discardConnection(connection); }
                catch (SQLException | RuntimeException discardFailure) { failure.addSuppressed(discardFailure); }
                throw failure;
            }
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "saveRetirement", failure);
            return false;
        }
    }

    private static void checkBatch(int[] result, int expected) throws SQLException {
        if (result.length != expected) throw new SQLException("Incomplete companion batch");
        for (int count : result) {
            if (count < 0 && count != java.sql.Statement.SUCCESS_NO_INFO)
                throw new SQLException("Companion batch failed");
        }
    }

    public synchronized boolean update_instance(){
        if (retiring || isDestroyed()) return false;
        if (trainingClaim != null) {
            trainingClaim.fullSaveRequested = true;
            return true;
        }
        try (var connection = DatabaseFactory.getInstance().getConnection();
             var pstm = connection.prepareStatement(UPSERT_PET)) {
            bindPet(pstm, true);
            pstm.executeUpdate();
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPet.class, "update_instance", failure);
            return false;
        }
    }
}
