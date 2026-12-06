package l1j.server.server.model.character.skill.passive;
import static l1j.server.server.model.character.skill.L1SkillId.STATUS_FRUIT;

import java.util.ArrayList;
import java.util.HashMap;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.User;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ADD_ACTIVE_SPELL_EX_NOTI;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;

public class PassiveLoader{
    private static volatile PassiveLoader _instance;
    public static PassiveLoader getInstance(){
        PassiveLoader current = _instance;
        if (current != null) return current;
        synchronized (PassiveLoader.class) {
            current = _instance;
            if (current == null) _instance = current = new PassiveLoader();
        }
        return current;
    }

	public static void release(){
		_instance = null;
	}

	public static void reload(){
		// A login already using the previous loader can finish with the same definitions.
		_instance = new PassiveLoader();
	}

	private final HashMap<Integer, PassiveInfo> m_passives;
    private final TIntObjectHashMap<PassiveInfo> passivesByBook;

	private PassiveLoader(){
		m_passives = load();
        passivesByBook = new TIntObjectHashMap<>(m_passives.size());
        for (PassiveInfo passive : m_passives.values())
            passivesByBook.putIfAbsent(passive.getSpellBookId(), passive);
	}
	
	private HashMap<Integer, PassiveInfo> load(){
		HashMap<Integer, PassiveInfo> passives = new HashMap<Integer, PassiveInfo>();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from passive_book_mapped");
				var rs = statement.executeQuery()) {
			while(rs.next()){
				try{
					PassiveInfo pInfo = PassiveInfo.newInstance(rs);
					passives.put(pInfo.getPassiveId(), pInfo);
				}catch(Exception e){
					e.printStackTrace();
				}
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(PassiveLoader.class, "load", failure);
		}
		return passives;
	}

	public PassiveInfo fromPassiveId(int passiveId){
		return m_passives.get(passiveId);
	}
	
	public PassiveInfo fromBookId(int bookId){
		return passivesByBook.get(bookId);
	}

    public static PassiveInfo findLoadedBook(int bookId) {
        final PassiveLoader loaded = _instance;
        return loaded == null ? null : loaded.fromBookId(bookId);
    }
	
	public ArrayList<PassiveInfo> fromClassType(int type){
		ArrayList<PassiveInfo> passives = values();
		if(passives == null)
			return null;
		
		ArrayList<PassiveInfo> result = new ArrayList<PassiveInfo>();
		for(PassiveInfo pInfo : passives){
			if(pInfo.getClassType() == type)
				result.add(pInfo);
		}
		return result;
	}
	
	public ArrayList<PassiveInfo> values(){
		return new ArrayList<PassiveInfo>(m_passives.values());
	}
	
    private static final String[] CLASS_NAMES = {
        "군주", "기사", "요정", "마법사", "다크엘프", "용기사", "환술사", "전사"
    };

    public boolean useItem(L1PcInstance pc, L1ItemInstance book) {
        final PassiveInfo passive = fromBookId(book.getItemId());
        if (passive == null) return false;
        if (pc.isPassive(passive.getPassiveId())) {
            pc.sendPackets("이미 배운 마법입니다.");
            return true;
        }
        if (pc.getClassNumber() != passive.getClassType()) {
            pc.sendPackets(String.format("해당 아이템은 %s만 사용할 수 있습니다.", CLASS_NAMES[passive.getClassType()]));
            return true;
        }
        final int requiredLevel = requiredLearningLevel(passive);
        if (requiredLevel > 0 && pc.getLevel() < requiredLevel) {
            pc.sendPackets(passive.getPassiveName() + "은 " + requiredLevel + "레벨부터 배울 수 있습니다.");
            return true;
        }
        if (pc.getInventory().GetByServerID(book.getId()) != book) return true;

        final int charId = pc.getId();
        try {
            if (book.getRecordingColumns() != 0)
                pc.getInventory().saveItem(book, CUserInventory.COL_SAVE_ALL);
            try (L1InventoryTransaction tx = User.CheckAndSetPendingUseETCItem(
                    pc, CacheD.accountOrderKey("item-use:", charId))) {
                if (pc.isPassive(passive.getPassiveId()) || !tx.debit(book, 1)) return true;
                tx.requireTables("passive_user_info");
                tx.sql(con -> CSkillAcquireStorage.insertPassive(con, charId, passive));
                tx.onFailure(() -> SC_SystemMessage.send(pc, "패시브 습득을 저장하지 못했습니다."));
                tx.commit(() -> applyLearned(pc, passive));
            }
        } catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(PassiveLoader.class, "useItem", failure);
            SC_SystemMessage.send(pc, "패시브 스킬북 사용을 처리하지 못했습니다.");
        }
        return true;
    }

    public static int requiredLearningLevel(PassiveInfo passive) {
        final int floor = switch (PassiveID.fromInt(passive.getPassiveId())) {
            case RESIST_ELEMENT -> 30;
            case FINAL_BURN, ARMOR_GUARD -> 60;
            case TITAN_ROCK -> 75;
            case TITAN_BLITZ, DOUBLE_BREAK_DESTINY, THUNDER_GRAP_BRAVE, AURAKIA, DARK_HORSE -> 80;
            case COUNTER_BARRIER_VETERAN, ARMOR_BREAK_DESTINY, DESPERADO_ABSOLUTE, FOU_SLAYER_BRAVE -> 85;
            case null, default -> 0;
        };
        return floor == 0 ? 0 : Math.max(floor, passive.getUseMinLevel());
    }

    private static void applyLearned(L1PcInstance pc, PassiveInfo passive) {
        final int passiveId = passive.getPassiveId();
        pc.addPassive(passive);
        if (passiveId == PassiveID.FOU_SLAYER_BRAVE.toInt())
            SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.포우브레이브, 3890, true);
        if (passiveId == PassiveID.DOUBLE_BREAK_DESTINY.toInt() && pc.hasSkillEffect(L1SkillId.DOUBLE_BRAKE))
            pc.removeSkillEffect(L1SkillId.DOUBLE_BRAKE);
        SC_ADD_ACTIVE_SPELL_EX_NOTI.send(pc, passiveId, passiveId == PassiveID.ARMOR_GUARD.toInt() ? 10 : 0);
        final long sound = SC_SkillSound.pack(pc.getId(), 231);
        SC_SkillSound.sendPacked(pc, sound);
        SC_SkillSound.broadcastPacked(pc, sound);
        if (passiveId == PassiveID.DARK_HORSE.toInt() && pc.hasSkillEffect(STATUS_FRUIT)) {
            final int seconds = pc.getSkillEffectTimeSec(STATUS_FRUIT);
            pc.removeSkillEffect(STATUS_FRUIT);
            pc.setSkillEffect(STATUS_FRUIT, seconds * 1000);
            SC_SkillBrave.send(pc, pc.getId(), 3, pc.getSkillEffectTimeSec(STATUS_FRUIT));
            SC_SkillBrave.broadcast(pc, pc.getId(), 3, 0);
        } else if (passiveId == PassiveID.RESIST_ELEMENT.toInt()) {
            SC_OwnCharAttrDef.send(pc);
            SC_SPMR.send(pc);
        }
    }

    public void applyLoaded(L1PcInstance pc, int[] ids) {
        if (ids == null) return;
        if (ids.length != 0) {
            var loaded = new ArrayList<PassiveInfo>(ids.length);
            for (int id : ids) {
                PassiveInfo info = fromPassiveId(id);
                if (info != null) loaded.add(info);
            }
            pc.addPassives(loaded);
        }
        pc.sendAcquiredPassives();
    }

}
