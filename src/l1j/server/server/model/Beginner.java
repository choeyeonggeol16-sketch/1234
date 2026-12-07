package l1j.server.server.model;

import l1j.server.server.model.item.CDefinitionScript;

import l1j.server.server.datatables.CObjectDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.L1Item;
import l1j.server.server.model.inventory.CInventory;

public class Beginner {

	private static final Logger _log = Logger.getLogger(Beginner.class.getName());

	private static volatile Beginner _instance;

	public static Beginner getInstance() {
		if (_instance == null) {
			synchronized (Beginner.class) {
				if (_instance == null) {
					_instance = new Beginner();
				}
			}
		}
		return _instance;
	}

	private record Starter(int itemId, int count, int enchant, String name, int charge, int bless, String activate) {
        boolean matches(String job) { return "A".equalsIgnoreCase(activate) || job.equalsIgnoreCase(activate); }
    }
    private record StartBookmark(String name, int x, int y, short map) {}
    public record OrbDefinition(int id, int num, String name, int x, int y, short map, int randomX, int randomY) {}
    private final java.util.List<Starter> starters;
    private final java.util.List<StartBookmark> bookmarks;
    private final java.util.Map<Integer, java.util.List<OrbDefinition>> orbs;

    private Beginner() {
        var items = new java.util.ArrayList<Starter>();
        var slots = new java.util.ArrayList<StartBookmark>();
        var groups = new java.util.HashMap<Integer, java.util.List<OrbDefinition>>();
        try (var rs = CDefinitionScript.open("beginner")) {
            while (rs.next()) items.add(new Starter(rs.getInt("item_id"), rs.getInt("count"),
                    rs.getInt("enchantlvl"), rs.getString("item_name"), rs.getInt("charge_count"),
                    rs.getInt("bless"), rs.getString("activate")));
        } catch (SQLException e) { throw new IllegalStateException("Cannot load beginner definition", e); }
        try (var rs = CDefinitionScript.open("beginner_teleport")) {
            while (rs.next()) slots.add(new StartBookmark(rs.getString("name"), rs.getInt("locx"),
                    rs.getInt("locy"), rs.getShort("mapid")));
        } catch (SQLException e) { throw new IllegalStateException("Cannot load beginner teleport definition", e); }
        try (var rs = CDefinitionScript.open("beginner_addteleport")) {
            while (rs.next()) groups.computeIfAbsent(rs.getInt("item_obj_id"), k -> new java.util.ArrayList<>())
                    .add(new OrbDefinition(rs.getInt("id"), rs.getInt("num_id"), rs.getString("name"),
                            rs.getInt("locx"), rs.getInt("locy"), rs.getShort("mapid"),
                            rs.getInt("randomX"), rs.getInt("randomY")));
        } catch (SQLException e) { throw new IllegalStateException("Cannot load bookmark orb definition", e); }
        groups.replaceAll((id, rows) -> {
            rows.sort(java.util.Comparator.comparingInt(OrbDefinition::num));
            return java.util.List.copyOf(rows);
        });
        starters = java.util.List.copyOf(items);
        bookmarks = java.util.List.copyOf(slots);
        orbs = java.util.Map.copyOf(groups);
    }

    public java.util.List<OrbDefinition> orbDefinitions(int templateId) {
        return orbs.getOrDefault(templateId, java.util.List.of());
    }
	
	public static void reload() {
		_instance = new Beginner();
	}

	/**
	 * 접속 중인 캐릭터에게 초보자 아이템 지급 (인벤토리 즉시 지급)
	 */
	public int GiveItemToActivePc(L1PcInstance pc) {
		if (pc == null) return 0;

        final String jobCode = getJobActivationCode(pc);
        for (Starter row : starters) {
            if (!row.matches(jobCode)) continue;
            int itemId = row.itemId(), count = row.count(), enchant = row.enchant();

	if (count <= 0) continue;

	L1Item temp = CObjectDB.GetItem(itemId);
	if (temp == null) continue;

	if (temp.isStackable()) {
		// 겹쳐지는 아이템 (물약, 아데나 등) 처리
		L1ItemInstance item = CObjectDB.CreateItem(itemId);
		if (item != null) {
			try {
				item.setCount(count);
				item.setEnchantLevel(enchant);
				if (pc.getInventory().CheckAddable(item, count) == CInventory.OK) {
					if (pc.getInventory().CreateOrAddItem(item) != null) {
						SC_ServerMessage.send(pc, 403, item.getLogName() + "(ID:" + itemId + ")");
					}
				}
			} finally {
				// createItem() registers in CWorld before the inventory owns it.
				// A rejection, failed insert, or stack merge must release that image.
				if (pc.getInventory().GetByServerID(item.getId()) != item) {
					CWorld.getInstance().removeObject(item);
				}
			}
		}
	} else {
		// 안 겹쳐지는 장비 아이템 처리
		for (int i = 0; i < count; i++) {
			L1ItemInstance item = CObjectDB.CreateItem(itemId);
			if (item != null) {
				try {
					item.setEnchantLevel(enchant);
					if (pc.getInventory().CheckAddable(item, 1) == CInventory.OK) {
						if (pc.getInventory().CreateOrAddItem(item) != null) {
							SC_ServerMessage.send(pc, 403, item.getLogName() + "(ID:" + itemId + ")");
						}
					} else {
						break;
					}
				} finally {
					if (pc.getInventory().GetByServerID(item.getId()) != item) {
						CWorld.getInstance().removeObject(item);
					}
				}
			}
		}
	}
        }
        return 0;
	}

	/**
	 * 캐릭터 북마크(기억 장소) 자동 등록
	 */
	public void writeBookmark(L1PcInstance pc) {
        if (pc == null || bookmarks.isEmpty()) return;
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            writeBookmark(con, pc);
        } catch (SQLException e) {
            _log.log(Level.SEVERE, "북마크의 추가로 에러가 발생했습니다.", e);
        }
    }

    /** Same connection as character creation; a failure rolls back the entire character. */
    public void writeBookmark(Connection c, L1PcInstance pc) throws SQLException {
        if (pc == null || bookmarks.isEmpty()) return;
        String insertSql = "INSERT INTO character_teleport SET id=?,char_id=?,name=?,locx=?,locy=?,mapid=?,speed_id=?,num_id=?";
        try (PreparedStatement p = c.prepareStatement(insertSql)) {
            int number = 0;
            for (StartBookmark row : bookmarks) {
                p.setInt(1, IdFactory.getInstance().nextId());
                p.setInt(2, pc.getId());
                p.setString(3, row.name());
                p.setInt(4, row.x()); p.setInt(5, row.y()); p.setShort(6, row.map());
                p.setInt(7, -1); p.setInt(8, number++);
                p.execute();
            }
        }
    }
	
	/**
	 * DB 캐릭터 인벤토리(character_items)에 직접 초보자 아이템 적재 (오프라인 지급용 등)
	 */
	public int GiveItem(L1PcInstance pc) {
        if (pc == null) return 0;
        final String jobCode = getJobActivationCode(pc);
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            giveItemRows(con, pc, jobCode);
        } catch (SQLException e) {
            _log.log(Level.SEVERE, "GiveItem error", e);
        }
        return 0;
    }

    /** Same connection as character creation; a failure rolls back the entire character. */
    public int GiveItem(Connection con, L1PcInstance pc) throws SQLException {
        if (pc == null) return 0;
        giveItemRows(con, pc, getJobActivationCode(pc));
        return 0;
    }

    /** Caller owns the connection and transaction. */
    private void giveItemRows(Connection con, L1PcInstance pc, String jobCode) throws SQLException {
		String insertSql = "INSERT INTO character_items SET id=?, item_id=?, char_id=?, item_name=?, count=?, is_equipped=?, enchantlvl=?, is_id=?, durability=?, charge_count=?, remaining_time=?, last_used=?, bless=?, attr_enchantlvl=?, special_enchant = 0";
        try (PreparedStatement pstm2 = con.prepareStatement(insertSql)) {
            for (Starter row : starters) {
                if (!row.matches(jobCode)) continue;
                int count = row.count(), equipitem = row.itemId();
					if (count <= 0) continue;

					pstm2.setInt(1, IdFactory.getInstance().nextId());
					pstm2.setInt(2, equipitem);
					pstm2.setInt(3, pc.getId());
					pstm2.setString(4, row.name());
					pstm2.setInt(5, count);
					
					// 수련자 장비류 자동 착용 판정
					if ((equipitem >= 22300 && equipitem <= 22311) || 
						equipitem == 48 || equipitem == 120 || equipitem == 147 || 
						equipitem == 156 || equipitem == 175) {
						pstm2.setInt(6, 1);
					} else {
						pstm2.setInt(6, 0);
					}
					
					pstm2.setInt(7, row.enchant());
					pstm2.setInt(8, 1);
					pstm2.setInt(9, 0);
					pstm2.setInt(10, row.charge());
					pstm2.setInt(11, 0);
					pstm2.setTimestamp(12, null);
					pstm2.setInt(13, row.bless());
					pstm2.setInt(14, 0);
					pstm2.addBatch(); // PreparedStatement 배치 처리 적용으로 DB 성능 극대화
				}
				pstm2.executeBatch(); // 일괄 실행
		}
    }

	/**
	 * 캐릭터 클래스별 활성화 코드 추출 헬퍼 메서드
	 */
	private String getJobActivationCode(L1PcInstance pc) {
		if (pc.isCrown()) return "P";
		if (pc.isKnight()) return "K";
		if (pc.isElf()) return "E";
		if (pc.isWizard()) return "W";
		if (pc.isDarkelf()) return "D";
		if (pc.isDragonknight()) return "T";
		if (pc.isBlackwizard()) return "B";
		if (pc.isWarrior()) return "J";
		return "A";
	}
}