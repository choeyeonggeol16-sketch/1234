package l1j.server.server.model.Instance;

import l1j.server.server.storage.cached.CItem;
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
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.inventory.L1GroundInventory;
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
import l1j.server.server.model.character.companion.instance.CompanionInstanceCache;
import l1j.server.server.model.character.companion.instance.CompanionUpdateFlag;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.npc.ai.action.dFollow;
import l1j.server.server.model.npc.ai.action.dPetDefault;
import l1j.server.server.model.npc.ai.action.CGetItemAction;
import l1j.server.server.model.world.instance.shared.EffectTriggerInstance;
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
import l1j.server.server.templates.L1Npc;
public class L1CompanionInstance extends L1NpcInstance{
    private static final Logger COMPANION_LOG = Logger.getLogger(L1CompanionInstance.class.getName());
    private static final AtomicReferenceFieldUpdater<L1CompanionInstance, CIOThreadCallback.WheelTask> FOLLOW_TRANSFER =
            AtomicReferenceFieldUpdater.newUpdater(L1CompanionInstance.class, CIOThreadCallback.WheelTask.class,
                    "pendingFollowTransfer");
    
    public static void do_store_companions(){
        for(L1CompanionInstance companion : CWorld.getInstance().getAllCompanions()){
            companion.update_instance();
            companion.update_buffs();
            companion.update_skills();
        }
    }
    
    private static boolean unload_companion(L1PcInstance master, L1ItemInstance item){
        L1CompanionInstance companion = master.get_companion();
        if(companion == null)
            return false;
        
        if(companion.get_control_object_id() == item.getId()){
            master.remove_companion();		
            return true;
        }
        return false;
    }
    
    private static boolean use_stats_initialized(L1PcInstance master, L1ItemInstance item){
        if(item.getItemId() != CompanionSettings.STATS_INITIALIZED_ITEM_ID)
            return false;
        
        L1CompanionInstance companion = master.get_companion();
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
    
    private static boolean use_name_change_initialized(L1PcInstance master, L1ItemInstance item){
        if(item.getItemId() != CompanionSettings.NAME_CHANGED_ITEM_ID)
            return false;
        
        L1CompanionInstance companion = master.get_companion();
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
    
    private static boolean use_friend_ship_bonuses(L1PcInstance master, L1ItemInstance item){
        CompanionFriendShipBonus bonus = CompanionFriendShipBonus.from_item_id(item.getItemId());
        if(bonus == null)
            return false;
        
        L1CompanionInstance companion = master.get_companion();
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
    
    private static boolean use_buff_item(L1PcInstance master, L1ItemInstance item){
        CompanionBuffInfo bInfo = CompanionBuffInfo.from_item_id(item.getItemId());
        if(bInfo == null)
            return false;
        
        L1CompanionInstance companion = master.get_companion();
        if(companion == null){
            master.sendPackets("펫을 소환한 상태에서 사용해주세요.");
            return true;
        }
        if(!master.getInventory().DeleteItemInInventory(item.getItemId(), 1)){
            master.sendPackets("아이템 정보를 찾을 수 없습니다.");
            return true;
        }
        
        for(int skill_id : bInfo.get_deduplications_spell_id()){
            if(companion.hasSkillEffect(skill_id))
                companion.removeSkillEffect(skill_id);
        }
        SC_COMPANION_BUFF_NOTI.send(master, bInfo.get_spell_id(), bInfo.get_duration());
        companion.setSkillEffect(bInfo.get_spell_id(), bInfo.get_duration() * 1000);
        if(bInfo.get_pvp_offense() > 0)
            SC_COMPANION_STATUS_NOTI.send(master, companion, CompanionUpdateFlag.UPDATE_PVP_DAMAGE);
        if(bInfo.get_effect_id() > 0)
            companion.send_effect(bInfo.get_effect_id());
        if(bInfo.get_trigger_effect_id() > 0){
            EffectTriggerInstance trigger = EffectTriggerInstance.newInstance(
                    bInfo.get_spell_id(), bInfo.get_trigger_effect_id(), 0, companion.getX(), companion.getY(), companion.getMapId());
            companion.add_trigger(trigger);
        }
        return true;
    }
    
    private static boolean use_elixir(L1PcInstance master, L1ItemInstance item){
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
    
    private static void use_elixir(L1PcInstance master, int item_id, int[] added_stats){
        L1CompanionInstance companion = master.get_companion();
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
        CompanionInstanceCache.update_cache(companion, true);
        SC_COMPANION_STATUS_NOTI.send(master, companion, CompanionUpdateFlag.UPDATE_ALL);
    }
    
    public static boolean use_item(L1PcInstance master, L1ItemInstance item){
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
        
        final LoadedCompanion loaded = from_database(master, item.getId());
        L1CompanionInstance companion = loaded.companion;
        if(companion == null){
            companion = newInstance(master, cInfo, item.getId());
            companion.update_instance();
            companion.update_skills();
        }else{
            if(loaded.currentHp <= 0){
                if(!master.getInventory().HaveItemByClassId(41246, 1000)){
                    master.sendPackets("결정체가 부족합니다.");
                    return true;
                }
                master.getInventory().DeleteItemInInventory(41246, 1000);
                companion.setDead(true);
                companion.resurrect(companion.get_base_max_hp() / 4);
                companion.setResurrect(true);
            }
            companion.set_is_oblivion(false);
            companion.load_skills();
            companion.load_buffs();
        }

        companion.update_skill_effect();
        companion.update_stats();
        loaded.restoreVitals();
        master.set_companion(companion);
        companion.set_master(master);
        companion.set_master_id(master.getId());
        companion.set_master_name(master.getName());
        companion.setX(master.getX() + (GameRandom.next(3) * (GameRandom.isBoolean() ? 1 : -1)));
        companion.setY(master.getY() + (GameRandom.next(3) * (GameRandom.isBoolean() ? 1 : -1)));
        companion.setMap(master.getMapId());
        companion.setHeading(master.getHeading());
        companion.setLightSize(companion.getNpcTemplate().getLightSize());
        companion.do_store_object();			
        SC_COMPANION_SKILL_NOTI.send(master, companion);
        SC_COMPANION_BUFF_NOTI.send(master, companion);
        companion.set_command_state(eCommand.TM_Aggressive);
        CompanionInstanceCache.update_cache(companion, true);
        return true;
    }
    
    private static final class LoadedCompanion {
        L1CompanionInstance companion;
        int currentHp;
        int currentMp;

        void restoreVitals() {
            if (companion == null) return;
            // The saved current values can exceed the bare maximum until
            // learned skills and buffs are restored. Keep a fresh resurrection.
            if (currentHp > 0) companion.setCurrentHp(currentHp);
            companion.setCurrentMp(currentMp);
        }
    }

    private static LoadedCompanion from_database(final L1PcInstance master, final int control_object_id){
        final LoadedCompanion loaded = new LoadedCompanion();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("select * from companion_instance where control_object_id=?")) {
            pstm.setInt(1, control_object_id);
            try (var rs = pstm.executeQuery()) {
                if(rs.next()){
                    final L1CompanionInstance restored = newInstance(master, rs);
                    loaded.currentHp = rs.getInt("current_hp");
                    loaded.currentMp = rs.getInt("current_mp");
                    loaded.companion = restored;
                }
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "from_database", failure);
        }
        return loaded;
    }
    
    private static L1CompanionInstance newInstance(L1PcInstance master, CompanionClassInfo cInfo, int control_object_id){
        L1CompanionInstance companion = newInstance();
        companion.setId(IdFactory.getInstance().nextId());
        companion.set_control_object_id(control_object_id);
        companion.set_class_info(cInfo);
        
        L1Npc npc = companion.getNpcTemplate();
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
        companion.do_open_tier(class_skill_info);
        return companion;
    }
    
    private static L1CompanionInstance newInstance(L1PcInstance master, ResultSet rs) throws SQLException{
        L1CompanionInstance companion = newInstance();
        companion.setId(rs.getInt("object_id"));
        companion.set_control_object_id(rs.getInt("control_object_id"));
        CompanionClassInfo cInfo = CompanionClassInfo.from_class_name(rs.getString("class_name"));
        if(cInfo == null)
            throw new IllegalArgumentException(String.format("MJCompanionInstance::newInstance()...invalid class info %s", rs.getString("class_name")));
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
        companion.set_is_traning(rs.getInt("is_traning") != 0);
        companion.set_name_changed_count(rs.getInt("name_changed_count"));
        return companion;
    }
    
    private static L1CompanionInstance newInstance(){
        return new L1CompanionInstance();
    }
    
    private static final long serialVersionUID = 1L;
    private int m_control_object_id;
    private CompanionClassInfo m_class_info;
    private volatile eCommand m_command_state;
    private volatile L1PcInstance m_master;
    private volatile CIOThreadCallback.WheelTask pendingFollowTransfer;
    private volatile long companionRegenerationAt;
    private int companionRegenerationGeneration;
    private int m_master_id;
    private String m_master_name;
    private int m_tier;
    private int m_keep_exp;
    private int m_elixir_use_count;
    private int m_friend_ship_guage;
    private int m_friend_ship_marble;
    private int m_pvp_dmg_ratio;
    private boolean m_is_oblivion;
    private boolean m_is_traning;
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
    private ConcurrentHashMap<Integer, EffectTriggerInstance> m_triggers;
    private L1CompanionInstance(){
        super(null);
    
        m_exercise_skills = new ArrayList<Skill>();
        m_non_exercise_skills = new ArrayList<Skill>();
        m_is_combo_time = false;
        m_is_teleporting = false;
        m_is_traning = false;
        m_pink_name_millis = 0;
        m_combo_count = 0;
        m_name_changed_count = 0;
        m_triggers = new ConcurrentHashMap<Integer, EffectTriggerInstance>();
    }
    
    public void set_control_object_id(int control_object_id){
        m_control_object_id = control_object_id;
    }
    public int get_control_object_id(){
        return m_control_object_id;
    }
    public void set_class_info(CompanionClassInfo cInfo){
        L1Npc npc = CObjectDB.GetNPC(cInfo.get_npc_id());
        if(npc == null)
            throw new IllegalArgumentException(String.format("MJCompanionInstance::set_class_info()... found companion npc template...class name %s, npc id : %d ", cInfo.get_class_name(), cInfo.get_npc_id()));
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
            final var pending = pendingFollowTransfer;
            if (transfer.isCancelled() || (pending != null && !pending.isCancelled())) return;
            if (FOLLOW_TRANSFER.compareAndSet(this, pending, transfer)) {
                if (transfer.isCancelled()) FOLLOW_TRANSFER.compareAndSet(this, transfer, null);
                return;
            }
        }
    }

    public void repairFollowTransferRetry() {
        if (pendingFollowTransfer == null) return;
        final var transfer = FOLLOW_TRANSFER.getAndSet(this, null);
        if (transfer != null && !transfer.isCancelled()) transfer.run();
    }

    public synchronized void set_master(L1PcInstance master){
        m_master = master;
        final var pending = pendingFollowTransfer;
        if (pending != null && pending.isCancelled()) FOLLOW_TRANSFER.compareAndSet(this, pending, null);
    }
    public L1PcInstance get_master(){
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
    public void set_friend_ship_marble(int friend_ship_marble){
        m_friend_ship_marble = friend_ship_marble;
    }
    public void add_friend_ship_marble(int friend_ship_marble){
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
    public boolean get_is_traning(){
        return m_is_traning;
    }
    public void set_is_traning(boolean is_traning){
        m_is_traning = is_traning;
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
    public void add_trigger(EffectTriggerInstance trigger){
        m_triggers.put(trigger.get_identity(), trigger);
    }
    public void remove_trigger(int identity){
        EffectTriggerInstance trigger = m_triggers.remove(identity);
        if(trigger != null){
            trigger.dispose();
        }
    }
    public void remove_triggers(){
         ArrayList<EffectTriggerInstance> triggers = get_triggers();
         m_triggers.clear();
         if(triggers != null){
             for(EffectTriggerInstance trigger : triggers){
                    trigger.dispose();
                }
         }
    }
    public ArrayList<EffectTriggerInstance> get_triggers(){
        return m_triggers.size() <= 0 ? null : new ArrayList<EffectTriggerInstance>(m_triggers.values());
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
            for (L1PcInstance visible : CWorld.getInstance().getRecognizePlayer(this)) {
                CSharedBroadcast.sendRecipientBestEffort(sharedRemove, visible);
                CSharedBroadcast.sendRecipientBestEffort(sharedPut, visible);
            }
        } catch (RuntimeException noticeFailure) {
            COMPANION_LOG.log(Level.WARNING, "Companion rename visual notice failed", noticeFailure);
        }
        if(m_master != null)
            SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_NAME);
    }
    
    public void do_open_tier(CompanionClassSkillInfo class_skill_info){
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
        if(skills.size() > 0)
            update_skills(skills);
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
    
    public void set_target(L1Character target){
        if(target == null)
            return;
        
        if(m_command_state.equals(eCommand.TM_Aggressive)){
            setHate(target, 0);
            if(_target != null){
                setHate(_target, 0);
                _target = target;
            }
            if(!isAiRunning())
                startAI();
        }
    }
    
    private void set_target_by_defensive(L1Character target){
        if(target == null)
            return;
        
        if(m_command_state.equals(eCommand.TM_Defensive)){
            setHate(target, 0);
            if(_target != null){
                setHate(_target, 0);
                _target = target;
            }
            if(!isAiRunning())
                startAI();
        }
    }
    
    public void do_store_object(){
        CWorld.getInstance().storeAndEnterWorld(this);
        for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(this)) {
            onPerceive(pc);
        }
    }
    
    private void do_death_penalty() {
        int old_level = getLevel();
        if(old_level <= 30)
            return;
        
        if(m_master != null && 
                m_master.getInventory().HaveItemByClassId(CompanionSettings.EXP_SAFETY_ITEMID) &&
                m_master.getInventory().DeleteItemInInventory(CompanionSettings.EXP_SAFETY_ITEMID, 1)){
            m_master.sendPackets("가호로 인해 펫의 경험치가 보호되었습니다.");
            return;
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
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(
                         "UPDATE companion_instance SET keep_exp=? WHERE control_object_id=?")) {
                ps.setInt(1, exp);
                ps.setInt(2, controlObjectId);
                ps.executeUpdate();
            } catch (java.sql.SQLException ex) {
                throw new IllegalStateException("Companion recovery persistence failed: " + controlObjectId, ex);
            }
            });
        } catch (RejectedExecutionException rejected) {
            // Death/cleanup must still complete. Do NOT apply an XP penalty
            // if its recovery value cannot be durably queued.
            COMPANION_LOG.log(Level.SEVERE, "Companion penalty persistence admission failed: " + controlObjectId, rejected);
            return;
        }
        set_keep_exp(exp);
        update_exp(-exp);
    }
    
    public void do_restore_keep_exp(boolean is_pass_needed){
        int keep_exp = get_keep_exp();
        if(keep_exp <= 0){
            m_master.sendPackets("복구할 경험치가 없습니다.");
            return;
        }
        if(!is_pass_needed){
            if(CompanionSettings.EXP_RESTORE_NEED_ADENA > 0){
                if(!m_master.getInventory().HaveItemByClassId(L1ItemId.ADENA, CompanionSettings.EXP_RESTORE_NEED_ADENA) ||
                        !m_master.getInventory().DeleteItemInInventory(L1ItemId.ADENA, CompanionSettings.EXP_RESTORE_NEED_ADENA))
                m_master.sendPackets(String.format("경험치 복구를 위해서는 최소 아데나 %d(이)가 필요합니다.", CompanionSettings.EXP_RESTORE_NEED_ADENA));
                return;
            }
        }
        
        set_keep_exp(0);
        update_exp(getExp() + keep_exp, CompanionUpdateFlag.UPDATE_EXP);
        update_keep_exp();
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
        final L1PcInstance master;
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

    final boolean hasCompanionRegeneration(long smartId, L1Npc template, int generation) {
        return companionRegenerationGeneration == generation && getNpcTemplate() == template
                && CWorld.getInstance().smartIdOf(this) == smartId;
    }

    private boolean canRecover(L1PcInstance master) {
        return master != null && !master.isLogoutStarted()
                && !isDestroyed() && !isDead() && !isDeathProcessing() && getCurrentHp() > 0;
    }

    final void tickCompanionRegeneration(long nowMs, long smartId, L1Npc template, int generation) {
        if (companionRegenerationAt == 0L || nowMs < companionRegenerationAt
                || !hasCompanionRegeneration(smartId, template, generation)) return;
        companionRegenerationAt = nowMs + companionRegenerationIntervalMs();

        final L1PcInstance master = m_master;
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
    
    public void do_oblivion(boolean is_pass_needed){
        if(!is_pass_needed){
            if(CompanionSettings.OBLIVION_NEED_ADENA > 0){
                if(!m_master.getInventory().HaveItemByClassId(L1ItemId.ADENA, CompanionSettings.OBLIVION_NEED_ADENA) ||
                        !m_master.getInventory().DeleteItemInInventory(L1ItemId.ADENA, CompanionSettings.OBLIVION_NEED_ADENA))
                m_master.sendPackets(String.format("망각하기 위해서는 최소 아데나 %d(이)가 필요합니다.", CompanionSettings.OBLIVION_NEED_ADENA));
                return;
            }			
        }
        
        m_master.sendPackets(String.format("펫 %s(이)를 망각시켰습니다.", getName()));
        set_is_oblivion(true);
        resetAllocatedStats();
        oblivion_buffs();
        oblivion_skills();
        set_tier(1);		
        CompanionClassSkillInfo class_skill_info = CompanionClassSkillInfo.get_companion_skills(get_class_info().get_class_name(), get_tier());
        do_open_tier(class_skill_info);
        setName(m_class_info.get_class_npc_name());
        set_name_changed_count(0);
        deleteMe();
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
    
    public void do_traning(boolean is_pass_needed){
        if(m_master == null)
            return;
        
        if(get_is_traning()){
            m_master.sendPackets("오늘 이미 훈련했습니다.");
            return;
        }
        
        if(getLevel() < CompanionSettings.TRANING_MIN_LEVEL){
            m_master.sendPackets(String.format("훈련은 펫의 레벨이 최소 %d 이상 되어야 합니다.", CompanionSettings.TRANING_MIN_LEVEL));
            return;
        }
        
        if(!is_pass_needed){
            if(get_friend_ship_marble() < CompanionSettings.TRANING_NEED_FRIEND_SHIP){
                m_master.sendPackets(String.format("훈련 시키기 위해서는 %d 우정 포인트가 필요합니다.", CompanionSettings.TRANING_NEED_FRIEND_SHIP));
                return;
            }
            
            if(!m_master.getInventory().HaveItemByClassId(CompanionSettings.TRANING_NEED_ITEM_ID, CompanionSettings.TRANING_NEED_ITEM_COUNT) ||
                    !m_master.getInventory().DeleteItemInInventory(CompanionSettings.TRANING_NEED_ITEM_ID, CompanionSettings.TRANING_NEED_ITEM_COUNT)){
                m_master.sendPackets(String.format("훈련 시키기 위해서는 환생의 보석이 %d개 필요합니다.", CompanionSettings.TRANING_NEED_ITEM_COUNT));
                return;
            }
            set_friend_ship_marble(get_friend_ship_marble() - CompanionSettings.TRANING_NEED_FRIEND_SHIP);
        }
        set_is_traning(true);
        update_traning();
        double exp = CompanionSettings.TRANING_PERCENT_BY_EXP * ExpTable.getNeedExpNextLevel(CompanionSettings.TRANING_EXP_BY_LEVEL);
        update_exp((int)(getExp() + exp), CompanionUpdateFlag.UPDATE_EXP);
        m_master.sendPackets(String.format("펫 %s(을)를 훈련시켰습니다.", getName()));
    }
    
    @Override
    public void searchTargetItem() {
        if (m_master == null) return;
        CGetItemAction.searchTarget(this, 10);
    }

    private void find_items() {
        searchTargetItem();
    }
    
    private void do_drain_items(){
        final CInventory source = getInventoryIfPresent();
        if (source == null) return;
        CUserInventory master_inventory = m_master.getInventory();
        List<L1ItemInstance> items = source.getItems();
        for(L1ItemInstance item : items){
            if(master_inventory.CheckAddable(item, item.getCount()) == CInventory.OK){
                source.tradeItem(item,  item.getCount(), master_inventory);
                SC_ServerMessage.send(m_master, 143, getName(), item.getLogName());
            }else{
                source.tradeItem(item,  item.getCount(), CWorld.getInstance().getInventory(getX(), getY(), getMapId()));
            }
        }
    }
    
    private CInventory find_drop_inventory(){
        if(m_master != null){
            return m_master.getInventory();
        }
        CWorldObject obj = CWorld.getInstance().findObject(m_master_id);
        if(obj != null && obj instanceof L1PcInstance){
            L1PcInstance pc = (L1PcInstance)obj;
            if(pc.getNetConnection() != null && pc.getNetConnection().isConnected())
                return pc.getInventory();
        }
        return CUserDb.getInstance().GetCharNameById(m_master_id) != null ?
                null : 
                CWorld.getInstance().getInventory(getX(), getY(), getMapId());
    }
    
    private void do_drop_items(){
        final CInventory source = getInventoryIfPresent();
        if (source == null) return;
        List<L1ItemInstance> items = source.getItems();
        if(items == null || items.size() <= 0)
            return;

        CInventory target_inventory = find_drop_inventory();		
        if(target_inventory == null){
            for(L1ItemInstance item : items){
                try {
                    CItem.Store(m_master_id, item);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            source.clearItems();
        }else{
            for(L1ItemInstance item : items){
                source.tradeItem(item, item.getCount(), target_inventory);
            }
        }
    }
    
    public void do_pink_name(){
        update_pink_name_millis();
        send_pink_name(20);
    }
    
    public void on_master_attacked(L1PcInstance receiver){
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
    protected void onDeath(L1Character last_attacker) {
        if (!Die()) return;
        final int lifeEpoch = npcEventEpoch();
        final long smartId = CWorld.getInstance().smartIdOf(this);
        try {
            setStatus(ActionCodes.ACTION_Die);
            send_action(ActionCodes.ACTION_Die);
            releaseNpcTileNow();

            if (getZoneType() != 1 && getZoneType() != -1) {
                if (last_attacker instanceof L1PcInstance pc && get_pink_name_remain_seconds() <= 0) {
                    int lawful = CUserKillDeathInfo.calculate_lawful(pc);
                    pc.setLawful(lawful);
                    pc.send_lawful();
                }
                if (getMap().isEnabledDeathPenalty()) do_death_penalty();
            }
            if (get_is_combo_time()) set_is_combo_time(false);
            CompanionInstanceCache.update_cache(this, true);
            if (m_master != null)
                SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_ALL);
        } finally {
            DeathFinished(false);
            // Keep the existing 60-second one-shot worker: removal persists
            // companion/inventory data, so it must not block the NPC owner.
            CWorldWork.scheduleRequired(() -> {
                if (!CWorld.getInstance().contains_companion(getId())
                        || !ClaimDeathRemoval(lifeEpoch, smartId)) return;
                // Delete this exact companion, never whatever the master
                // happens to have summoned when the old deadline expires.
                deleteMe();
            }, 60000);
        }
    }

    @Override
    public synchronized void resurrect(int hp) {
        final boolean wasDead = isDead();
        super.resurrect(hp);
        if (wasDead && !isDead() && m_master != null
                && CWorld.getInstance().smartIdOf(this) != 0L) {
            CompanionInstanceCache.update_cache(this, true);
        }
    }

    @Override
    public synchronized void deleteMe(){
        if (isDestroyed()) return;
        if(get_is_combo_time()){
            set_is_combo_time(false);
        }
        CompanionInstanceCache.update_cache(this, false);
        update_instance();
        update_skills();
        update_buffs();
        do_drop_items();
        if(m_master != null){
            if (m_master.get_companion() == this) m_master.set_companion(null);
            m_master = null;
        }
        pendingFollowTransfer = null;
        remove_triggers();
        super.deleteMe();
    }
    
    @Override
    public void onPerceive(L1PcInstance perceivedFrom) {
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
        for(EffectTriggerInstance trigger : m_triggers.values())
            trigger.do_move(getX(), getY(), getHeading());
    }
    
    public void on_attacked(){
//		for(EffectTriggerInstance trigger : m_triggers.values())
//			trigger.do_action(0);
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
        if(m_master == null){
            deleteMe();
            return true;
        }
        if (m_master.getMapId() != getMapId()) {
            // A map-changing owner must not leave an obsolete follow goal.
            dPetDefault.follow(this, m_master);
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
                getTileLineDistance(m_master) > 2;
        dPetDefault.follow(this, m_master);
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
    public void receiveDamage(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    private void receiveDamage(L1Character attacker, int damage, boolean showDamageMotion) {
        if(attacker instanceof L1PcInstance){
            if(m_master == null){
                deleteMe();
                return;
            }
            L1PcInstance.OnVioletAction(m_master, attacker);
        }
        
        if(getCurrentHp() <= 0) return;
        if(hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)){
            removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
        }else if (hasSkillEffect(L1SkillId.PHANTASM)){
            removeSkillEffect(L1SkillId.PHANTASM);
        }
        
        int reduction = get_dmg_reduction();
        damage -= reduction;
        damage -= CompanionBuffInfo.get_pvp_melee_defense_bonus(this);
        if(damage <= 0)
            return;
        
        if(attacker instanceof L1PcInstance){
            ((L1PcInstance)attacker).set_pet_target(this);
            damage = (int)(damage * CompanionSettings.MAGNIFICATION_BY_PC_TO_PET);
            set_target_by_defensive(attacker);
        }
        int new_hp = applyNpcHpDelta(-(long) damage, showDamageMotion);
        if (new_hp == 0) onDeath(attacker);
    }
    
    @Override
    public void onAction(L1PcInstance player){
        if(player == null)
            return;
        
        if(m_master == null){
            deleteMe();
            return;
        }
        
        if(m_master.get_teleport())
            return;
        
        if (getZoneType() == 1) {
            CAttackAction.swingOnly(player, this);
            return;
        }
        if (player.checkNonPvP(player, this))
            return;
        
        CAttackAction.attackPcNpc(player, this, false);
    }
    @Override
    public void onGetItem(L1ItemInstance item){
        if(item == null || item.getItem() == null || m_master == null)
            return;
        final CInventory source = getInventoryIfPresent();
        if (source == null) return;
        CUserInventory master_inventory = m_master.getInventory();
        if(master_inventory.CheckAddable(item, item.getCount()) == CInventory.OK){
            source.tradeItem(item,  item.getCount(), master_inventory);
            SC_ServerMessage.send(m_master, 143, getName(), item.getLogName());
        }else{
            source.tradeItem(item,  item.getCount(), CWorld.getInstance().getInventory(getX(), getY(), getMapId()));
        }
    }
    
    @Override
    public boolean checkCondition(){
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
    
    public void update_exp(int exp){
        if(m_master == null)
            return;
        
        if(exp > 0){
            double bonus_percent = CompanionBuffInfo.get_exp_bonus_percent(this);
            if(bonus_percent > 0)
                exp += (exp * bonus_percent);
            exp *= CompanionExpPenalty.get_companion_penalty_rate(getLevel());
        }
        
        int update_flag = CompanionUpdateFlag.UPDATE_EXP;
        int total_exp = calculate_total_exp(exp);
        if(exp > 0){
            update_flag |= CompanionUpdateFlag.UPDATE_FRIEND_SHIP;
            update_friend_ship_by_exp(exp);
            if(!get_is_combo_time() && m_friend_ship_guage >= CompanionSettings.FRIEND_SHIP_MAX_GUAGE){
                update_flag |= CompanionUpdateFlag.UPDATE_COMBO_TIME | CompanionUpdateFlag.UPDATE_DELAY_REDUCE;
                do_combo_run();
            }
        }
        update_exp(total_exp, update_flag);
    }
    
    public void update_exp(int total_exp, int update_flag){
        setExp(total_exp);
        int before_level = getLevel();
        int next_level = ExpTable.getLevelByExp(total_exp);
        if(next_level > before_level){
            setLevel(next_level);
            int gap = getLevel() - before_level;
            if(gap > 0){
                for(int i = gap - 1; i>=0; --i){
                    addMaxHp(GameRandom.next(m_stat_effect.get_add_min_hp(), m_stat_effect.get_add_max_hp()));
                    addMaxMp(GetTotalStatWis() / 2);
                }
                SC_SkillSound.broadcast(this, getId(), 6353);
                SC_ServerMessage.send(m_master, 320, getName());
                update_instance();
                CompanionInstanceCache.update_cache(this, true);
                SC_COMPANION_STATUS_NOTI.send(m_master, this, CompanionUpdateFlag.UPDATE_ALL | update_flag);
                SC_UPDATE_INVENTORY_NOTI.send_companion_control_item_name(m_master, get_control_object_id(), get_class_info().get_class_npc_name_id(), getLevel());
            }
        }else{
            SC_COMPANION_STATUS_NOTI.send(m_master, this, update_flag);
        }
    }
    public void load_skills(){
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
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "load_skills", failure);
        }
        set_exercise_skills(exercise);
        set_non_exercise_skills(non_exercise);
    }
    
    private void oblivion_skills(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("delete from companion_instance_skills where object_id=?")) {
            pstm.setInt(1, getId());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "oblivion_skills", failure);
        }
        m_exercise_skills.clear();
        m_non_exercise_skills.clear();
    }
    
    public void update_skills(){
        final ArrayList<Skill> skills = get_all_skills();
        update_skills(skills);
    }
    
    public void update_skills(ArrayList<Skill> skills){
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
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_skills", failure);
        }
    }
    
    public void load_buffs(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("select * from companion_instance_buff where object_id=?")) {
            pstm.setInt(1, getId());
            try (var rs = pstm.executeQuery()) {
                while(rs.next()){
                    int spell_id = rs.getInt("spell_id");
                    int remain_seconds = rs.getInt("remain_seconds");
                    if(remain_seconds > 0)
                        setSkillEffect(spell_id, remain_seconds * 1000);
                }
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "load_buffs", failure);
        }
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
    
    private void oblivion_buffs(){
        for(int spell_id : L1SkillId.COMPANION_BUFFS){
            if(!hasSkillEffect(spell_id))
                continue;
            
            removeSkillEffect(spell_id);
        }
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("delete from companion_instance_buff where object_id=?")) {
            pstm.setInt(1, getId());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "oblivion_buffs", failure);
        }
    }
    
    public void update_buffs(){
        ArrayList<Integer[]> store_items = new ArrayList<Integer[]>(2);
        for(int spell_id : L1SkillId.COMPANION_BUFFS){
            if(!hasSkillEffect(spell_id))
                continue;
            
            store_items.add(new Integer[]{ spell_id, getSkillEffectTimeSec(spell_id)});
        }
        if(store_items.size() > 0)
            update_buffs(store_items);
    }
    
    private void update_buffs(final ArrayList<Integer[]> store_items){
        final int object_id = getId();
        try {
            DatabaseFactory.executeBatch("insert into companion_instance_buff set object_id=?, spell_id=?, remain_seconds=? "
                    + "on duplicate key update "
                    + "remain_seconds=?", store_items.size(), (pstm, callNumber) -> {
                int idx = 0;
                Integer[] integers = store_items.get(callNumber);
                pstm.setInt(++idx, object_id);
                pstm.setInt(++idx, integers[0]);
                pstm.setInt(++idx, integers[1]);
                pstm.setInt(++idx, integers[1]);
            });
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_buffs", failure);
        }
    }
    
    public void update_elixir_use_count(){
        CompanionInstanceCache.update_cache(this, true);
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set elixir_use_count=?, str=?, con=?, intel=? where control_object_id=?")) {
            pstm.setInt(1, get_elixir_use_count());
            pstm.setInt(2, getNonSkillAddedStatStr());
            pstm.setInt(3, getNonSkillAddedStatCon());
            pstm.setInt(4, getNonSkillAddedStatInt());
            pstm.setInt(5, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_elixir_use_count", failure);
        }
    }
    
    public void update_friend_ship_marble(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set friend_ship_marble=? where control_object_id=?")) {
            pstm.setInt(1, get_friend_ship_marble());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_friend_ship_marble", failure);
        }
    }
    
    public void update_name(){
        CompanionInstanceCache.update_cache(this, true);
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set companion_name=?, name_changed_count=? where control_object_id=?")) {
            pstm.setString(1, getName());
            pstm.setInt(2, get_name_changed_count());
            pstm.setInt(3, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_name", failure);
        }
    }
    
    public void update_tier(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set tier=? where control_object_id=?")) {
            pstm.setInt(1, get_tier());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_tier", failure);
        }
    }
    
    public void update_name_changed_count(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set name_changed_count=? where control_object_id=?")) {
            pstm.setInt(1, get_keep_exp());
            pstm.setInt(2, get_name_changed_count());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_name_changed_count", failure);
        }
    }
    
    public void update_keep_exp(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set keep_exp=? where control_object_id=?")) {
            pstm.setInt(1, get_keep_exp());
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_keep_exp", failure);
        }
    }
    
    public void update_traning(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("update companion_instance set is_traning=? where control_object_id=?")) {
            pstm.setInt(1, get_is_traning() ? 1 : 0);
            pstm.setInt(2, get_control_object_id());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_traning", failure);
        }
    }
    
    public void update_instance(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("insert into companion_instance set object_id=?, control_object_id=?, class_name=?, companion_name=?, friend_ship_guage=?, friend_ship_marble=?, level=?, exp=?, keep_exp=?, current_hp=?, current_mp=?, max_hp=?, max_mp=?, lawful=?, tier=?, str=?, con=?, intel=?, elixir_use_count=?, is_oblivion=?, is_traning=?, name_changed_count=? "
                    + "on duplicate key update "
                    + "companion_name=?, friend_ship_guage=?, friend_ship_marble=?, level=?, exp=?, keep_exp=?, current_hp=?, current_mp=?, max_hp=?, max_mp=?, lawful=?, tier=?, str=?, con=?, intel=?, elixir_use_count=?, is_oblivion=?, is_traning=?, name_changed_count=?")) {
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
            pstm.setInt(++idx, get_is_traning() ? 1 : 0);
            pstm.setInt(++idx, get_name_changed_count());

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
            pstm.setInt(++idx, get_is_traning() ? 1 : 0);
            pstm.setInt(++idx, get_name_changed_count());
            pstm.executeUpdate();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(L1CompanionInstance.class, "update_instance", failure);
        }
    }
}
