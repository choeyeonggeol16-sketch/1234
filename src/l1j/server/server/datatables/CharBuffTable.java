package l1j.server.server.datatables;

import static l1j.server.server.model.character.skill.CSkillId.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.list.array.TIntArrayList;
import gnu.trove.set.hash.TIntHashSet;
import gnu.trove.map.hash.TIntIntHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.SkillEffectContainer.ActiveSnapshot;
import l1j.server.server.model.Instance.User;
import l1j.server.server.storage.CacheD;

public class CharBuffTable {
	
	private CharBuffTable() { }

	private static final Logger _log = Logger.getLogger(CharBuffTable.class.getName());

	public static final int[] buffSkill = { 2, 67, // 라이트, 셰이프 체인지
			3, 151, 168, // 쉴드 어스스킨 아이언스킨
			43, 54, 1000, 1001, STATUS_ELFBRAVE, // 헤이 파업, 그레이터 헤이 파업, 치우침 이브 일부, 그린 일부, 엘븐 와퍼
			52, 101, 150, // 호-리 워크, 무빙 악 세레이션, 윈드워크
			26, 42, 109, 110, // PE:DEX, PE:STR, 드레스마이티, 드레스데크스타리티
			114, 115, 117, // 그로윙오라, 샤이닝오라, 치우침 이브 아우라
			148, 155, 163, // 파이아웨폰, 파이어 호흡, 바닝웨폰
			149, 156, 166, // 윈도우 쇼트, 스토무아이, 스톰 쇼트
			1002, // 블루 일부, 채팅 금지
			STATUS_CHAT_PROHIBITED, //채금버프
			4914, 천하장사버프, //흑사버프
			POLY_RING_MASTER, 8135, 8136, 8137,
			
			SIDE_OF_ME_BLESSING, RE_START_BLESSING, NEW_START_BLESSING, LIFE_BLESSING, 혈맹버프AC, 혈맹버프마방, 혈맹버프PVP추가, 혈맹버프PVP감소, 혈맹버프HP증가, 혈맹버프올내성, 혈맹버프올적중, 혈맹버프올스텟, 혈맹버프회복,
			
			/** 버프저장 패킷 차례 */
			DECREASE_WEIGHT, REDUCE_WEIGHT, DECAY_POTION, SILENCE, VENOM_RESIST, WEAKNESS, DISEASE,
			IllUSION_LICH, IllUSION_DIAMONDGOLEM, BURNING_SPIRIT, DRESS_EVASION, 비욘드, 무인혈맹,
			BERSERKERS, NATURES_TOUCH, WIND_SHACKLE, CYCLONE,
			ERASE_MAGIC, ADDITIONAL_FIRE, ELEMENTAL_FIRE, QUAKE, BLOW_ATTACK,
			STRIKER_GALE, SOUL_OF_FLAME, POLLUTE_WATER, 
			CONCENTRATION, INSIGHT, PANIC, COUNTER_MIRROR,
			MORTAL_BODY, HORROR_OF_DEATH, FEAR, 램페이지, 래스트, 맥시멈, 에볼루션, 버서크대기, 포스스턴, 레이징포스, 네메시스, 세인트, 가드피어, 가드피어호러, SOLID_CARRIAGE, PRIDE, 리덕션베테랑, 에테리얼, 어드밴스,
			PATIENCE, GUARD_BREAK, DRAGON_SKIN, 엠파이어오버로드, SHINING_ARMOR, MAJESTY, GIGANTIC, 카배마스터, 게일샷, hp300, mp300, ac5, mr15, 경험치10, 모든속성저항20, 힘3, 덱3, 콘3,
			위즈3, 인트3, pvp대미지7, pvp감소7, 근거리대미지5, 원거리대미지5, sp5, 마법적중5, 기술내성8, 정령내성8, 용언내성3, 공포내성3, 모든내성3, 정령적중5, 용언적중5, 공포적중5, 기술적중5, 모든적중3, 경험치보너스20, 대미지감소5, 킬1, 킬2, 킬3, 킬4, 킬5, 엘리멘탈대기,
			/** 드래곤 버프 **/
			ANTA_BUFF, FAFU_BUFF, RIND_BUFF,
			
			/** 요정 전용 버프 */
			RESIST_MAGIC, CLEAR_MIND, ELEMENTAL_PROTECTION,
			
			/** 컬러풀 패키지 아이템 및 천상의 물약 */
			EXP_POTION, EXP_BUFF,
			STATUS_BLUE_POTION2, STATUS_FRUIT,
			STATUS_CASHSCROLL, STATUS_CASHSCROLL2, STATUS_CASHSCROLL3, STATUS_CASHSCROLL4, STATUS_CASHSCROLL5, STATUS_CASHSCROLL6, STATUS_DRAGON_PEARL,
						
			/** 요리 1단계 효과 재부여 */
			COOKING_1_0_N, COOKING_1_0_S, COOKING_1_1_N, COOKING_1_1_S,
			COOKING_1_2_N, COOKING_1_2_S, COOKING_1_3_N, COOKING_1_3_S,
			COOKING_1_4_N, COOKING_1_4_S, COOKING_1_5_N, COOKING_1_5_S,
			COOKING_1_6_N, COOKING_1_6_S, COOKING_1_7_N, COOKING_1_7_S,
			
			/** 요리 2단계 효과 재부여 */
			COOKING_1_8_N, COOKING_1_8_S, COOKING_1_9_N, COOKING_1_9_S, 
			COOKING_1_10_N, COOKING_1_10_S, COOKING_1_11_N, COOKING_1_11_S, 
			COOKING_1_12_N, COOKING_1_12_S, COOKING_1_13_N, COOKING_1_13_S,
			COOKING_1_14_N, COOKING_1_14_S, COOKING_1_15_N, COOKING_1_15_S,
			
			/** 요리 3단계 효과 재부여 */
			COOKING_1_16_N, COOKING_1_16_S, COOKING_1_17_N, COOKING_1_17_S,
			COOKING_1_18_N, COOKING_1_18_S, COOKING_1_19_N, COOKING_1_19_S,
			COOKING_1_20_N, COOKING_1_20_S, COOKING_1_21_N, COOKING_1_21_S,
			COOKING_1_22_N, COOKING_1_22_S, COOKING_1_23_N, COOKING_1_23_S,
			메티스축복주문서, 메티스정성스프, 메티스정성요리,
			
			COMA_A, COMA_B, SetBuff, 나루토감사캔디,
			/** 리뉴얼 요리 */
			COOK_STR, COOK_DEX, COOK_INT, COOK_GROW,
			COOK_DEX_1, COOK_GROW_1, COOK_STR_1, COOK_INT_1, COOK_STR_12,
			
			/** 추가 버프 **/
			레벨업보너스,

			/** 드래곤의 에메랄드 */
			EMERALD_NO, EMERALD_YES, DRAGON_TOPAZ, DRAGON_PUPLE, 정상의가호,
			/** 마안 버프 & 운세 버프 **/
			ANTA_MAAN, FAFU_MAAN, VALA_MAAN, LIND_MAAN, BIRTH_MAAN, SHAPE_MAAN, LIFE_MAAN,
			FEATHER_BUFF_A, FEATHER_BUFF_B, FEATHER_BUFF_C, FEATHER_BUFF_D,
			WITCH_MANA_POTION, BUYER_COOLTIME,
			FOCUS_WAVE, HURRICANE, SAND_STORM,
			USER_WANTED, USER_WANTED1, 
			BUFF_특별한성장축복, BUFF_특별한방어축복, BUFF_특별한공격축복,
			FREEZEENG_ARMOR, ENCHANT_ACURUCY, TOGO_BUFF
	};

    private static final int[] EMPTY_SNAPSHOT = new int[0];
    // One-based links preserve every configured occurrence in the save order.
    private static final TIntIntHashMap SAVE_ORDER = new TIntIntHashMap(buffSkill.length);
    private static final int[] NEXT = new int[buffSkill.length];
    static {
        for (int i = buffSkill.length - 1; i >= 0; i--) NEXT[i] = SAVE_ORDER.put(buffSkill[i], i + 1);
    }
    private static final java.util.function.IntPredicate SAVED = SAVE_ORDER::containsKey;

    // Packing starts after the revision-stable capture. No actor or returned row
    // survives here, and no callbacks run while this worker's scratch is in use.
    private static final class SaveSlots {
        final int[] seconds = new int[buffSkill.length];
        final long[] present = new long[(buffSkill.length + 63) >>> 6];
    }
    private static final ThreadLocal<SaveSlots> SAVE_SLOTS = ThreadLocal.withInitial(SaveSlots::new);

    static int[] GetInfectedSkillsToDBSave(User pc) {
        return orderBuffRows(pc.snapshotSkillEffects(SAVED, SHAPE_CHANGE, POLY_RING_MASTER));
    }

    static int[] orderBuffRows(ActiveSnapshot active) {
        if (active.effects().length == 0) return EMPTY_SNAPSHOT;
        // Logout recovery can run on a one-shot virtual thread.
        if (Thread.currentThread().isVirtual()) return orderBySorting(active);
        final var slots = SAVE_SLOTS.get();
        Arrays.fill(slots.present, 0L);
        int size = 0;
        for (long effect : active.effects()) {
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) {
                final int index = link - 1;
                final int word = index >>> 6;
                final long bit = 1L << index;
                if ((slots.present[word] & bit) != 0) return orderBySorting(active);
                slots.present[word] |= bit;
                slots.seconds[index] = (int) effect;
                size++;
            }
        }
        if (size == 0) return EMPTY_SNAPSHOT;
        final int[] rows = new int[size * 3];
        int position = 0;
        for (int word = 0; word < slots.present.length; word++) {
            for (long bits = slots.present[word]; bits != 0; bits &= bits - 1) {
                final int index = (word << 6) + Long.numberOfTrailingZeros(bits);
                writeRow(rows, position, active, buffSkill[index], slots.seconds[index]);
                position += 3;
            }
        }
        return rows;
    }

    // A live lifetime has one slot per ID. A supplied snapshot can contain
    // repeated IDs, for which the existing wire order also sorts by duration.
    private static int[] orderBySorting(ActiveSnapshot active) {
        int size = 0;
        for (long effect : active.effects())
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) size++;
        final long[] ordered = new long[size];
        int position = 0;
        for (long effect : active.effects()) {
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) {
                ordered[position++] = ((long) (link - 1) << 32) | Integer.toUnsignedLong((int) effect);
            }
        }
        Arrays.sort(ordered);
        final int[] rows = new int[size * 3];
        for (int i = 0; i < size; i++)
            writeRow(rows, i * 3, active, buffSkill[(int) (ordered[i] >>> 32)], (int) ordered[i]);
        return rows;
    }

    private static void writeRow(int[] rows, int position, ActiveSnapshot active, int id, int seconds) {
        rows[position] = id;
        rows[position + 1] = seconds;
        // For Berserkers alone, poly_id stores the source variant, not a sprite.
        rows[position + 2] = id == BERSERKERS
                ? (active.supportBerserkers() ? CSkillInfo.BERSERKERS_SUPPORT_VARIANT : 0)
                : (id == SHAPE_CHANGE || id == POLY_RING_MASTER) ? active.spriteId() : 0;
    }

	public static void DeleteBuff(User pc) {
		String sql = "DELETE FROM character_buff WHERE char_obj_id = ?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, pc.getId());
			pstm.execute();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "CharBuffTable DeleteBuff error", e);
		}
	}
	
    public static void SaveBuff(User pc) {
        if (pc == null) return;
        final int charId = pc.getId();
        // Reserve the session's persistence position before reading effects.
        // Capture runs outside CacheD's monitor; paid buff writes ordered after
        // this reservation cannot overtake it.
        CacheD.getInstance().submitSessionDbJobOrdered(charId, pc.getCacheDSessionEpoch(), () -> {
            final int[] snapshot = GetInfectedSkillsToDBSave(pc);
            return () -> {
                try (Connection con = DatabaseFactory.getInstance().getConnection()) {
                    con.setAutoCommit(false);
                    try {
                        persistRows(con, charId, snapshot);
                        con.commit();
                    } catch (SQLException | RuntimeException e) {
                        try { con.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                        throw e;
                    }
                } catch (SQLException e) {
                    _log.log(Level.SEVERE, "CharBuffTable SaveBuff error: " + charId, e);
                    throw new IllegalStateException("Character buffs DB save failed: " + charId, e);
                }
            };
        });
    }

    static void persistRows(Connection con, int charId, int[] snapshot) throws SQLException {
        final var stored = new TIntArrayList(snapshot.length);
        try (PreparedStatement select = con.prepareStatement(
                "SELECT skill_id,remaining_time,poly_id FROM character_buff WHERE char_obj_id=? FOR UPDATE")) {
            select.setInt(1, charId);
            try (var rows = select.executeQuery()) {
                while (rows.next()) {
                    final int skill = rows.getInt(1);
                    final int duration = rows.getInt(2);
                    final boolean nullDuration = rows.wasNull();
                    final int sprite = rows.getInt(3);
                    if (nullDuration || rows.wasNull()) {
                        // An old nullable row must be replaced using the canonical image.
                        stored.clear();
                        stored.add(Integer.MIN_VALUE);
                        break;
                    }
                    stored.add(skill);
                    stored.add(duration);
                    stored.add(sprite);
                }
            }
        }
        if (sameImage(stored, snapshot)) return;
        if (sameUniqueOrder(stored, snapshot)) {
            try (PreparedStatement update = con.prepareStatement(
                    "UPDATE character_buff SET remaining_time=?,poly_id=? WHERE char_obj_id=? AND skill_id=?")) {
                for (int i = 0; i < snapshot.length; i += 3) {
                    if (stored.getQuick(i + 1) == snapshot[i + 1] && stored.getQuick(i + 2) == snapshot[i + 2]) continue;
                    update.setInt(1, snapshot[i + 1]);
                    update.setInt(2, snapshot[i + 2]);
                    update.setInt(3, charId);
                    update.setInt(4, snapshot[i]);
                    update.addBatch();
                }
                for (int count : update.executeBatch()) {
                    if (count != 1 && count != java.sql.Statement.SUCCESS_NO_INFO)
                        throw new SQLException("Character buff row changed during save");
                }
            }
            return;
        }

        // Additions, removals and duplicate IDs keep the established insertion order.
        if (!stored.isEmpty()) {
            try (PreparedStatement delete = con.prepareStatement("DELETE FROM character_buff WHERE char_obj_id=?")) {
                delete.setInt(1, charId);
                delete.executeUpdate();
            }
        }
        if (snapshot.length == 0) return;
        try (PreparedStatement insert = con.prepareStatement(
                "INSERT INTO character_buff (char_obj_id,skill_id,remaining_time,poly_id) VALUES (?,?,?,?)")) {
            for (int i = 0; i < snapshot.length; i += 3) {
                insert.setInt(1, charId);
                insert.setInt(2, snapshot[i]);
                insert.setInt(3, snapshot[i + 1]);
                insert.setInt(4, snapshot[i + 2]);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static boolean sameImage(TIntArrayList stored, int[] snapshot) {
        if (stored.size() != snapshot.length) return false;
        for (int i = 0; i < snapshot.length; i++) if (stored.getQuick(i) != snapshot[i]) return false;
        return true;
    }

    private static boolean sameUniqueOrder(TIntArrayList stored, int[] snapshot) {
        if (stored.size() != snapshot.length) return false;
        final var seen = new TIntHashSet(snapshot.length / 3);
        for (int i = 0; i < snapshot.length; i += 3) {
            if (stored.getQuick(i) != snapshot[i] || !seen.add(snapshot[i])) return false;
        }
        return true;
    }

}
