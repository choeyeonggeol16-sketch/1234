// NPC 대화창 선택과 아이템 사용 요청에 맞는 동작을 실행한다.
package l1j.server.server.model.npc.action;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

import l1j.server.server.model.CNeigeSaveChar;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.SeasonRewardHandler;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.item.Card.CCardCollection;
import l1j.server.server.model.item.Card.CCardFusion;
import l1j.server.server.model.item.Card.CSkillTree;
import l1j.server.server.model.item.Card.command.NeigeMorph;
import l1j.server.server.model.item.teleport.NeigeTower;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.community.CCommunity;
import l1j.server.server.model.world.event.CFieldCycleSystem;
import l1j.server.server.shared.GameRandom;

public class ActionControlHandler {

    private static final ActionControlHandler instance = new ActionControlHandler();
    public static ActionControlHandler getInstance() { return instance; }

    private final Map<String, GameAction> _actionMap = new HashMap<>();

    @FunctionalInterface
    interface GameAction {
        boolean run(User pc);
    }

    private ActionControlHandler() {
        init();
    }

    private void init() {
        _actionMap.put("neiyuilm", pc -> { CCardFusion.showUnique(pc, false); return true; });
        _actionMap.put("neigemenu01", pc -> { SC_NPCTalkReturn.send(pc, pc.getId(), "neigetele1"); return true; });
        _actionMap.put("neigemenu02", this::handleScheduleMenu);
        _actionMap.put("neigemenu03", pc -> { SC_NPCTalkReturn.send(pc, pc.getId(), "neigetele3", new String[0]); return true; });
        _actionMap.put("neigemenu04", pc -> { SC_NPCTalkReturn.send(pc, pc.getId(), "neigetele4"); return true; });
        _actionMap.put("neigesce", pc -> { SC_NPCTalkReturn.send(pc, pc.getId(), "rudcia4"); return true; });
        _actionMap.put("neifirla", pc -> { SC_NPCTalkReturn.send(pc, pc.getId(), "neiffsa"); return true; });

        _actionMap.put("neifirl", pc -> { if (pc.isItemTransferBusy()) return true; CCardFusion.reset(pc.getAccount()); CCardFusion.LEGEND.open(pc); return true; });
        _actionMap.put("neifirmy", pc -> { if (pc.isItemTransferBusy()) return true; CCardFusion.reset(pc.getAccount()); CCardFusion.MYTH.open(pc); return true; });

        _actionMap.put("savecharm1", pc -> { CNeigeSaveChar.CharInfo(pc, pc.getFindchar()); return true; });
        _actionMap.put("savecharm2", pc -> { CNeigeSaveChar.CharInventory(pc, pc.getFindchar()); return true; });
        _actionMap.put("savecharm3", pc -> { CNeigeSaveChar.CharSkill(pc, pc.getFindchar()); return true; });
        _actionMap.put("request oman book", pc -> { NeigeTower.Create(pc); return false; });

        _actionMap.put("neikir", this::handleKirPolyAction);
        _actionMap.put("neicen", pc -> { pc.CancelTransform(); return false; });

        _actionMap.put("neibapo", pc -> applySimplePoly(pc, pc.getAccount().getInfo_bapo_poly(), 13863));
        _actionMap.put("neids",   pc -> applySimplePoly(pc, pc.getAccount().getInfo_ds_poly(), 19094));
        _actionMap.put("neidru",  pc -> applySimplePoly(pc, pc.getAccount().getInfo_dru_poly(), 19168));
        _actionMap.put("neiga",   pc -> applySimplePoly(pc, pc.getAccount().getInfo_ga_poly(), 19995));
        _actionMap.put("neiger",  pc -> applySimplePoly(pc, pc.getAccount().getInfo_ger_poly(), 19955));
        _actionMap.put("neidev",  pc -> applySimplePoly(pc, pc.getAccount().getInfo_dev_poly(), 18291));
        _actionMap.put("neipen",  pc -> applySimplePoly(pc, pc.getAccount().getInfo_pen_poly(), 18273));
        _actionMap.put("neiatun", pc -> applySimplePoly(pc, pc.getAccount().getInfo_atun_poly(), 18269));
        _actionMap.put("neimoon", pc -> applySimplePoly(pc, pc.getAccount().getInfo_moon_poly(), 19510));
        _actionMap.put("neimar",  pc -> applySimplePoly(pc, pc.getAccount().getInfo_mar_poly(), 18295));
        _actionMap.put("classmythm", pc -> { NeigeMorph.myth(pc); return false; });

        _actionMap.put("neigea1", pc -> directTele(pc, 33488, 32782, 4));
        _actionMap.put("neigea2", pc -> directTele(pc, 33469, 32780, 4));
        _actionMap.put("neigea3", pc -> directTele(pc, 33457, 32782, 4));
        _actionMap.put("neigea4", pc -> directTele(pc, 33497, 32785, 4));
        _actionMap.put("neigea5", pc -> directTele(pc, 33479, 32783, 4));
        _actionMap.put("neigea6", pc -> directTele(pc, 33444, 32758, 4));
        _actionMap.put("neigea7", pc -> directTele(pc, 33416, 32776, 4));
        _actionMap.put("neigea8", pc -> directTele(pc, 33445, 32768, 4));
        _actionMap.put("neigea9", pc -> directTele(pc, 33447, 32773, 4));
        _actionMap.put("neigea11",pc -> directTele(pc, 33444, 32745, 4));
        _actionMap.put("neigea12",pc -> directTele(pc, 33444, 32764, 4));
        _actionMap.put("neigea13",pc -> directTele(pc, 32736, 32798, 16896));

        _actionMap.put("neiget01", pc -> rndTele(pc, 33054, 32984, 4, 3));
        _actionMap.put("neiget02", pc -> rndTele(pc, 32732, 32768, 812, 3));
        _actionMap.put("neiget03", pc -> rndTele(pc, 32777, 32942, 420, 3));
        _actionMap.put("neiget04", pc -> directTele(pc, 33430, 32821, 4));
        _actionMap.put("neiget05", pc -> rndTele(pc, 34251, 33452, 4, 2));
        _actionMap.put("neiget06", pc -> rndTele(pc, 32703, 32820, 36, 3));
        _actionMap.put("neiget07", pc -> rndTele(pc, 32937, 32277, 4, 2));
        _actionMap.put("neiget08", pc -> rndTele(pc, 32671, 32794, 284, 2));
        _actionMap.put("neiget09", pc -> directTele(pc, 32735, 32446, 4));
        _actionMap.put("neiget10", pc -> directTele(pc, 32863, 32915, 304));
        _actionMap.put("neiget11", pc -> directTele(pc, 33693, 32495, 4));
        _actionMap.put("neilava",  pc -> directTele(pc, 32833, 32889, 320));
        _actionMap.put("neiget12", pc -> {
            if(pc.getLevel() < 60) { SC_SystemMessage.send(pc, "60레벨부터 입장이 가능합니다."); return false; }
            return directTele(pc, 32538, 32958, 777);
        });
        _actionMap.put("neiget13", pc -> {
            if(pc.getLevel() < 83) { SC_SystemMessage.send(pc, "83레벨부터 입장이 가능합니다."); return false; }
            return directTele(pc, 34001, 32330, 4);
        });

        _actionMap.put("neiger01", pc -> configTele(pc, 70086, 32785, 32762, 1710, "잊혀진 섬", 3));
        _actionMap.put("neiger02", pc -> configTele(pc, 77103, 32769, 32877, 624, "고대인의 무덤", 2));
        _actionMap.put("neiger05", pc -> configTele(pc, 7320177, 34150, 32793, 15410, "풍룡의 둥지", 3));
        _actionMap.put("neiger06", pc -> configTele(pc, 7320179, 34139, 32190, 15420, "오렌 설벽", 3));
        _actionMap.put("neiger07", pc -> configTele(pc, 7320183, 33664, 32400, 15440, "화룡의 둥지", 3));
        _actionMap.put("neiger08", pc -> configTele(pc, 7320190, 33332, 32445, 15430, "용의 계곡", 3));
        _actionMap.put("neiger09", pc -> configTele(pc, 50000020, 32692, 32893, 10502, "테베라스", 3));

        _actionMap.put("neigeguide", pc -> { openBoardUI(pc, 4200015); return false; });
        _actionMap.put("neitrees",   pc -> { CSkillTree.Info4(pc); return true; });
        _actionMap.put("neiherot",   pc -> { CCardFusion.HERO.showCollection(pc); return false; });
        _actionMap.put("neilegendt", pc -> { CCardFusion.LEGEND.showCollection(pc); return false; });
        _actionMap.put("neimytht",   pc -> { CCardFusion.MYTH.showCollection(pc); return false; });
        _actionMap.put("neiyuilt",   pc -> { CCardFusion.showUnique(pc, true); return false; });
        _actionMap.put("neicolle",   pc -> { CCardCollection.Info(pc); return true; });
        _actionMap.put("neicolle2",  pc -> { CCardCollection.Info2(pc); return true; });
        _actionMap.put("neihelp",    pc -> { SeasonRewardHandler.showSeasonInfo(pc); return true; });
        _actionMap.put("prisondef5", pc -> { SeasonRewardHandler.claimLevelReward(pc); return true; });
        _actionMap.put("prisondef6", pc -> { SC_SkillSound.send(pc, pc.getId(), 21178); openBoardUI(pc, 4200013); return true; });
        _actionMap.put("a1-1",       pc -> { openBoardUI(pc, 4200015); return false; });

        _actionMap.put("neigetreem01", pc -> { CSkillTree.Info(pc); return true; });
        _actionMap.put("neigetreem02", pc -> { CSkillTree.Info2(pc); return true; });
        _actionMap.put("neigetreem03", pc -> { CSkillTree.Info3(pc); return true; });
        _actionMap.put("neigetreem04", pc -> { CSkillTree.Info5(pc); return true; });
    }

    public boolean handleAction(User pc, String actionStr) {
        if (pc == null) return false;
        if (pc.isGm()) SC_SystemMessage.send(pc, "실행 명령: " + actionStr);

        GameAction action = _actionMap.get(actionStr);
        if (action != null) {
            SC_SkillSound.send(pc, pc.getId(), 21174);
            return action.run(pc);
        }
        return false;
    }

    private boolean applySimplePoly(User pc, int authCheck, int polyId) {
        if (authCheck != 0 && pc.Transform(polyId, 7200, TransformType.ITEM_MAGIC, true))
            soundAndBroadcast(pc, 6082);
        return false;
    }

    private boolean handleKirPolyAction(User pc) {
        if (!pc.getInventory().HaveItemByClassId(875640379, 1)) {
            SC_ChatPacket.sendDirect(pc, pc, "변신주문서가 부족합니다.");
            return false;
        }
        if (pc.isInvisble()) {
            return false;
        }
        if (pc.getAccount().getInfo_kir_poly() != 0) {
            int polyId = (pc.getCurrentSpriteId() != 21140) ? 21140 : 19514;
            CTransform.TransformWithCost(pc, polyId, -1, TransformType.ITEM_MAGIC, true,
                    875640379, 1, () -> soundAndBroadcast(pc, 6082));
        }
        return false;
    }

    private boolean directTele(User pc, int x, int y, int map) {
        pc.TeleportToLocation(x, y, map, pc.getHeading(), 169, true, pc.getAutoHunt());
        return false;
    }

    private boolean rndTele(User pc, int x, int y, int map, int range) {
        int tx = x + GameRandom.nextInt(range);
        int ty = y + GameRandom.nextInt(range);
        pc.TeleportToLocation(tx, ty, map, pc.getHeading(), 169, true, pc.getAutoHunt());
        return false;
    }

    private boolean configTele(User pc, int timedNpc, int x, int y, int map, String name, int range) {
        if (CFieldCycleSystem.IsOpen(timedNpc)) {
            CFieldCycleSystem.Enter(pc, timedNpc, x + GameRandom.nextInt(range),
                    y + GameRandom.nextInt(range), map);
        } else {
            pc.sendPackets(name + "은(는) 현재 준비 중입니다.");
        }
        return false;
    }

    private void openBoardUI(User pc, int npcId) {
        CNPC board = CWorld.getInstance().findNpcByNpcId(npcId);
        if (board != null) CCommunity.RequestBBSOpenRemote(pc, board);
    }

    private void soundAndBroadcast(User pc, int soundId) {
        SC_SkillSound.send(pc, pc.getId(), soundId);
        SC_SkillSound.broadcast(pc, pc.getId(), soundId);
    }

    private boolean handleScheduleMenu(User pc) {
        ArrayList<String> res = new ArrayList<>();
        int day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);

        String[][] timeTable = {
            {},
            {"00/09/18시", "01/10/19시", "02/11/20시", "03/12/21시", "04/13/22시", "05/14/23시", "06/15시", "07/16시", "08/17시"},
            {"06/15/21시", "07/16/22시", "08/17/23시", "00/09/18시", "01/10/19시", "02/11/20시", "03/12시", "04/13시", "05/14시"},
            {"03/12/18시", "04/13/19시", "05/14/20시", "06/15/21시", "07/16/22시", "08/17/23시", "00/09시", "01/10시", "02/11시"},
            {"00/09/15시", "01/10/16시", "02/11/17시", "03/12/18시", "04/13/19시", "05/14/20시", "06/21시", "07/22시", "08/23시"},
            {"06/12/21시", "07/13/22시", "08/14/23시", "00/09/15시", "01/10/16시", "02/11/17시", "03/18시", "04/19시", "05/20시"},
            {"03/09/18시", "04/10/19시", "05/11/20시", "06/12/21시", "07/13/22시", "08/14/23시", "00/15시", "01/16시", "02/17시"},
            {"00/06/15시", "01/07/16시", "02/08/17시", "03/09/18시", "04/10/19시", "05/11/20시", "12/21시", "13/22시", "14/23시"}
        };

        for (String t : timeTable[day]) res.add("   [" + t + "]");

        int[] fieldNpcIds = {70086, 77108, 7320177, 7320179, 7320183, 7320190, 50000020, 7320148, 77103};
        for (int npcId : fieldNpcIds) res.add(CFieldCycleSystem.IsOpen(npcId) ? "401" : "399");

        SC_NPCTalkReturn.sendList(pc, pc.getId(), "neigetele2", res);
        return true;
    }
}
