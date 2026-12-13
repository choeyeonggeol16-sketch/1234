// 이동 책에서 선택한 지역으로 캐릭터를 이동시킨다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class TelBook {
    public static final int DOMINATION_AMULET_ID = 4100135;
    private static final int[][] TOWN_BOOK = {
						{ 34060, 32281, 4 },
						{ 33079, 33390, 4 },
						{ 32750, 32439, 4 },
						{ 32612, 33188, 4 },
						{ 33720, 32492, 4 },
						{ 32872, 32912, 304 },
						{ 32612, 32781, 4 },
						{ 33067, 32803, 4 },
						{ 33933, 33358, 4 },
						{ 33601, 33232, 4 },
						{ 32574, 32942, 0 },
						{ 33430, 32815, 4 }, };

    private static final int[][] DUNGEON_BOOK = {
						{ 34266, 32190, 4 },
						{ 32507, 32924, 9 },
						{ 32491, 32854, 9 },
						{ 32409, 32938, 9 },
						{ 32883, 32647, 4 },
						{ 32875, 32927, 4 },
						{ 32726, 32928, 4 },
						{ 32764, 32840, 77 },
						{ 32708, 33150, 9 },
						{ 32599, 32289, 4 },
						{ 32908, 33222, 4 },
						{ 32761, 33167, 4 },
						{ 32806, 32726, 19 },
						{ 32796, 32753, 809 },
						{ 33429, 32826, 4 },
						{ 32809, 32729, 25 },
						{ 32745, 32427, 4 },
						{ 33764, 33314, 4 },
						{ 33804, 32966, 4 },
						{ 32710, 32790, 59 },
						{ 34251, 33453, 4 },
						{ 32811, 32909, 4 },
						{ 32766, 32798, 20 },
						{ 32726, 32808, 61 },
						{ 32809, 32808, 30 },
						{ 32809, 32767, 27 },
						{ 32801, 32928, 800 },
						{ 32705, 32822, 32 },
						{ 33436, 33475, 4 },
						{ 33182, 33006, 4 },
						{ 34126, 32799, 4 },
						{ 34126, 32192, 4 },
						{ 33331, 32459, 4 },
						{ 34051, 32561, 4 },
						{ 33643, 32419, 4 },
				};
    private static final int[][] OMAN_BOOK = {
						{ 32735, 32798, 101 },
						{ 32727, 32803, 102 },
						{ 32726, 32803, 103 },
						{ 32620, 32859, 104 },
						{ 32601, 32866, 105 },
						{ 32611, 32863, 106 },
						{ 32618, 32866, 107 },
						{ 32602, 32867, 108 },
						{ 32613, 32866, 109 },
						{ 32730, 32803, 110 },
						{ 32646, 32808, 111 },
						{ 32801, 32963, 111 },};

    private static final int[][] ENCOUNTER_BOOK = {
						{ 0, 0, 0 },
						{ 32643, 32841, 9 },
						{ 32477, 32855, 9 },
						{ 32437, 32911, 9 },
						{ 32874, 32653, 4 },
						{ 32879, 32895, 4 },
						{ 32724, 32925, 4 },
						{ 32764, 32841, 77 },
						{ 32706, 33153, 9 },
						{ 32723, 32398, 4 },
						{ 32895, 33242, 4 },
						{ 32767, 33164, 4 },
						{ 32937, 32277, 4 },
						{ 32798, 32754, 809 },
						{ 33430, 32825, 4 },
						{ 32808, 32730, 25 },

						{ 0, 0, 0 },
						{ 33768, 33312, 4 },
						{ 33800, 32844, 4 },
						{ 33628, 33505, 4 },
						{ 34247, 33453, 4 },
						{ 32900, 32909, 4 },
						{ 32766, 32796, 20 },
						{ 32726, 32807, 61 },
						{ 32809, 32808, 30 },
						{ 32809, 32767, 27 },

						{ 0, 0, 0 },
						{ 32706, 32821, 32 },
						{ 33432, 33497, 4 },
						{ 33159, 32969, 4 },
						{ 34125, 32799, 4 },
						{ 34127, 32192, 4 },
						{ 33330, 32458, 4 },
						{ 34056, 32547, 4 },
						{ 33645, 32418, 4 },  };

    private static final int[][] RULE_TALISMAN = {
						{ 32728, 32800, 12852 },
						{ 32721, 32803, 12853 },
						{ 32724, 32802, 12854 },
						{ 32597, 32863, 12855 },
						{ 32592, 32866, 12856 },
						{ 32602, 32865, 12857 },
						{ 32604, 32866, 12858 },
						{ 32593, 32866, 12859 },
						{ 32602, 32866, 12860 },
						{ 32732, 32802, 12861 },
						};
    private TelBook() {}

    public static void clickItem(User pc, int itemId, int bookTel, CItem item) {
        if (pc == null || item == null || item.getItemId() != itemId
                || CCreatureSkillMod.IsParalyzedOrAsleep(pc) || pc.isDead()) return;
        if (!pc.getMap().isEscapable()) {
            SC_SystemMessage.send(pc, "주위의 알수없는 마력에의해 텔레포트를 할 수 없습니다.");
            return;
        }
        if (CCreatureSkillMod.HasSpellbookTeleportRestriction(pc)) return;
        if (pc.hasSkillEffect(CSkillId.버닝샷)) {
            SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
            return;
        }

        final int[][] destinations;
        final boolean consumable;
        switch (itemId) {
        case 560025: destinations = TOWN_BOOK; consumable = true; break;
        case 560027: destinations = DUNGEON_BOOK; consumable = true; break;
        case 560028: destinations = OMAN_BOOK; consumable = false; break;
        case 560029: destinations = ENCOUNTER_BOOK; consumable = true; break;
        case DOMINATION_AMULET_ID: destinations = RULE_TALISMAN; consumable = false; break;
        default: return;
        }
        if (bookTel < 0 || bookTel >= destinations.length) return;
        final int[] dest = destinations[bookTel];
        if (dest[0] == 0 && dest[1] == 0) return;
        if (consumable) {
            TeleportItemPayment.use(pc, item, dest[0], dest[1], dest[2], true, null, true);
        } else if (pc.getInventory().GetByServerID(item.getId()) == item) {
            pc.TeleportToLocation(dest[0], dest[1], dest[2],
                    pc.getHeading(), 169, true, true);
        }
    }
}
