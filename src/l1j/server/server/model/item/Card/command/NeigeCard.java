package l1j.server.server.model.item.Card.command;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.Card.CCardAlchemy;
import l1j.server.server.model.item.Card.CCardFusion;
import l1j.server.server.model.item.Card.CCardFusion.Filter;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

import static l1j.server.server.model.item.Card.CCardFusion.*;

/** The local menu consumes a matching command even when the action itself is declined. */
public final class NeigeCard {
    private NeigeCard() {}

    private static final int[] NORMAL = {21314, 21317, 21318, 21320, 21322, 21324, 21326, 21330, 21331, 21333, 21336, 21337, 21339, 21342, 21343, 21345, 21347};
    private static final int[] RARE = {21350, 21354, 21356, 21359, 21361, 21363, 21366, 21369, 21373, 21377, 21381, 21384, 21387, 21390, 21393, 21397, 21399, 21402};

    public static boolean dispatch(L1PcInstance pc, String command) {
        if (command.contains("nenome") || command.contains("nenormal")) {
            basic(pc, command, false);
        } else if (command.contains("nelome") || command.contains("nelowp")) {
            basic(pc, command, true);
        } else if (command.contains("rnlpoly") || command.contains("rnalce")
                || command.contains("rnll") || command.contains("rnmy")) {
            SC_SkillSound.send(pc, pc.getId(), 21174);
            card(pc, command);
        } else if (command.contains("rsnmy")) {
            SC_SkillSound.send(pc, pc.getId(), 633);
            guide(pc, command);
        } else {
            return false;
        }
        return true;
    }

    private static void basic(L1PcInstance pc, String command, boolean rare) {
        SC_SkillSound.send(pc, pc.getId(), 21174);
        String prefix = rare ? "nelowp" : "nenormal";
        if (command.contains(prefix)) {
            if (rare && pc.getLevel() < 48) {
                SC_ChatPacket.sendDirect(pc, pc, "\\aG희귀 등급 변신은 48레벨 부터 변신할 수 있습니다.");
                return;
            }
            if (!NeigeMorph.canPay(pc, false)) return;
            int[] appearances = rare ? RARE : NORMAL;
            int index = number(command, prefix, 2) - 1;
            if (index >= 0 && index < appearances.length) NeigeMorph.applyPaid(pc, appearances[index]);
        } else if (command.equals(rare ? "nelome00" : "nenome00")) {
            SC_NPCTalkReturn.send(pc, pc.getId(), rare ? "2007santa4" : "2007santa6");
        }
    }

    // Match only the exact zero-padded ASCII suffixes present in the client menus.
    private static int number(String command, String prefix, int digits) {
        if (command.length() != prefix.length() + digits || !command.startsWith(prefix)) return -1;
        int value = 0;
        for (int i = prefix.length(); i < command.length(); i++) {
            int digit = command.charAt(i) - '0';
            if (digit < 0 || digit > 9) return -1;
            value = value * 10 + digit;
        }
        return value;
    }

    private static final String[] GUIDE = {
        "inshop02", "inshop03", "inshop04", "inshop05", "inshop06", "inshop07", "inshop08", "inshop09",
        "inshop10", "inshop11", "inshop12", "inshop13", "inshop14", "inshop15", "inshop16", "inshop17", "inshop18"
    };

    private static void guide(L1PcInstance pc, String command) {
        int digits = command.length() - "rsnmyguide".length();
        if (digits != 1 && digits != 2) return;
        int link = number(command, "rsnmyguide", digits);
        if (link < 1 || link > 32 || digits == 2 && link < 10) return;
        int page = (link & 1) == 0 ? link / 2 - 1 : link / 2 + 1;
        SC_NPCTalkReturn.send(pc, pc.getId(), GUIDE[page]);
    }

    private static void card(L1PcInstance pc, String command) {
        // A pending receipt owns the selected slots. Read-only and morph commands stay available.
        boolean busy = pc.isItemTransferBusy();
        switch (command) {
            case "rnlpolyshm00" -> SC_NPCTalkReturn.send(pc, pc.getId(), "2008bonus1");
            case "rnlpolyshm01" -> HERO.showFiltered(pc, Filter.MELEE, "2007rudolph2");
            case "rnlpolyshm02" -> HERO.showFiltered(pc, Filter.RANGE, "2007rudolph3");
            case "rnlpolyshm03" -> HERO.showFiltered(pc, Filter.MAGIC, "2007rudolph4");
            case "rnllm00" -> {
                SC_SkillSound.send(pc, pc.getId(), 21174);
                SC_NPCTalkReturn.send(pc, pc.getId(), "2007santa3");
            }
            case "rnllm01" -> LEGEND.showFiltered(pc, Filter.MELEE, "2007rudolph5");
            case "rnllm02" -> LEGEND.showFiltered(pc, Filter.RANGE, "2007santa1");
            case "rnllm03" -> LEGEND.showFiltered(pc, Filter.MAGIC, "2007santa2");
            case "rnmym01" -> CCardFusion.showMythList(pc);
            case "rnlll15" -> NeigeMorph.syarna(pc);
            case "rnmyl01" -> NeigeMorph.myth(pc);
            case "rnlpolyh01" -> NeigeMorph.owned(pc, 1, 20528);
            case "rnlpolyh02" -> NeigeMorph.owned(pc, 2, 21226);
            case "rnlpolyh03" -> NeigeMorph.owned(pc, 3, 21233);
            case "rnlpolyh04" -> NeigeMorph.owned(pc, 4, 21184);
            case "rnlpolyh05" -> NeigeMorph.owned(pc, 5, 21187);
            case "rnlpolyh06" -> NeigeMorph.owned(pc, 8, 21218);
            case "rnlpolyh07" -> NeigeMorph.owned(pc, 9, 21180);
            case "rnlpolyh08" -> NeigeMorph.owned(pc, 10, 21194);
            case "rnlpolyh09" -> NeigeMorph.owned(pc, 11, 18347);
            case "rnlpolyh10" -> NeigeMorph.owned(pc, 12, 21198);
            case "rnlpolyh11" -> NeigeMorph.owned(pc, 13, 21202);
            case "rnlpolyh12" -> NeigeMorph.owned(pc, 14, 18375);
            case "rnlpolyh13" -> NeigeMorph.owned(pc, 15, 21237);
            case "rnlpolyh14" -> NeigeMorph.owned(pc, 18, 21241);
            case "rnlpolyh15" -> NeigeMorph.owned(pc, 19, 18320);
            case "rnlpolyh16" -> NeigeMorph.owned(pc, 20, 18323);
            case "rnlpolyh17" -> NeigeMorph.owned(pc, 21, 18326);
            case "rnlpolyh18" -> NeigeMorph.owned(pc, 22, 18329);
            case "rnlpolyh19" -> NeigeMorph.owned(pc, 23, 18340);
            case "rnlpolyh20" -> NeigeMorph.owned(pc, 24, 18344);
            case "rnlpolyh21" -> NeigeMorph.owned(pc, 25, 21249);
            case "rnlpolyh22" -> NeigeMorph.owned(pc, 6, 21189);
            case "rnlpolyh23" -> NeigeMorph.owned(pc, 7, 21192);
            case "rnlpolyh24" -> NeigeMorph.owned(pc, 26, 21209);
            case "rnlpolyh25" -> NeigeMorph.owned(pc, 27, 21222);
            case "rnlpolyh26" -> NeigeMorph.owned(pc, 16, 18388);
            case "rnlpolyh27" -> NeigeMorph.owned(pc, 28, 18391);
            case "rnlpolyh28" -> NeigeMorph.owned(pc, 29, 18394);
            case "rnlpolyh29" -> NeigeMorph.owned(pc, 30, 18398);
            case "rnlpolyh30" -> NeigeMorph.owned(pc, 31, 21205);
            case "rnlpolyh31" -> NeigeMorph.owned(pc, 32, 21213);
            case "rnlpolyh32" -> NeigeMorph.owned(pc, 33, 21229);
            case "rnlpolyh33" -> NeigeMorph.owned(pc, 34, 21245);
            case "rnlpolyh34" -> NeigeMorph.owned(pc, 17, 18379);
            case "rnlpolyh35" -> NeigeMorph.owned(pc, 35, 18368);
            case "rnlpolyh36" -> NeigeMorph.owned(pc, 36, 18372);
            case "rnlll01" -> NeigeMorph.owned(pc, 101, 19094);
            case "rnlll02" -> NeigeMorph.owned(pc, 102, 19168);
            case "rnlll03" -> NeigeMorph.owned(pc, 105, 18291);
            case "rnlll04" -> NeigeMorph.owned(pc, 106, 18273);
            case "rnlll05" -> NeigeMorph.owned(pc, 107, 18269);
            case "rnlll06" -> NeigeMorph.owned(pc, 109, 18295);
            case "rnlll07" -> NeigeMorph.owned(pc, 110, 21262);
            case "rnlll08" -> NeigeMorph.owned(pc, 112, 21270);
            case "rnlll09" -> NeigeMorph.owned(pc, 113, 21274);
            case "rnlll10" -> NeigeMorph.owned(pc, 114, 21282);
            case "rnlll11" -> NeigeMorph.owned(pc, 115, 21286);
            case "rnlll12" -> NeigeMorph.owned(pc, 116, 21290);
            case "rnlll13" -> NeigeMorph.owned(pc, 117, 21294);
            case "rnlll14" -> NeigeMorph.owned(pc, 118, 21297);
            case "rnlll16" -> NeigeMorph.owned(pc, 120, 21310);
            case "rnlll17" -> NeigeMorph.owned(pc, 103, 19995);
            case "rnlll18" -> NeigeMorph.owned(pc, 108, 19510);
            case "rnlll19" -> NeigeMorph.owned(pc, 121, 21258);
            case "rnlll20" -> NeigeMorph.owned(pc, 111, 21266);
            case "rnlll21" -> NeigeMorph.owned(pc, 122, 21278);
            case "rnlll22" -> NeigeMorph.owned(pc, 104, 19955);
            case "rnlll23" -> NeigeMorph.owned(pc, 123, 21304);
            case "rnmyl02" -> NeigeMorph.owned(pc, 210, 21417);
            case "rnmyl03" -> NeigeMorph.owned(pc, 209, 21413);
            case "rnmyl04" -> NeigeMorph.owned(pc, 211, 21405, 21409);
            case "rnmyl05" -> NeigeMorph.owned(pc, 208, 21132, 21136);
            default -> {
                if (!busy) fusion(pc, command);
            }
        }
    }

    private static void fusion(L1PcInstance pc, String command) {
        switch (command) {
            case "rnlpolyfir" -> open(pc, HERO);
            case "rnllfir" -> open(pc, LEGEND);
            case "rnmyfir" -> open(pc, MYTH);
            case "rnlpolyph" -> HERO.autoSelect(pc);
            case "rnllpl" -> LEGEND.autoSelect(pc);
            case "rnmypl" -> MYTH.autoSelect(pc);
            case "rnlpolysh" -> synthesize(pc, HERO);
            case "rnllsh" -> synthesize(pc, LEGEND);
            case "rnmysh" -> synthesize(pc, MYTH);
            case "rnlpolych1", "rnlpolych2", "rnlpolych3", "rnlpolych4" -> HERO.cancel(pc, lastDigit(command));
            case "rnllch1", "rnllch2" -> LEGEND.cancel(pc, lastDigit(command));
            case "rnmych1", "rnmych2", "rnmych3", "rnmych4" -> MYTH.cancel(pc, lastDigit(command));
            default -> {
                if (command.startsWith("rnalce")) HERO.select(pc, number(command, "rnalce", 2));
                else if (command.startsWith("rnllsce")) LEGEND.select(pc, number(command, "rnllsce", 3));
                else if (command.startsWith("rnmysce")) MYTH.select(pc, number(command, "rnmysce", 3));
            }
        }
    }

    private static int lastDigit(String command) { return command.charAt(command.length() - 1) - '0'; }

    private static void open(L1PcInstance pc, CCardFusion grade) {
        CCardFusion.reset(pc.getAccount());
        if (grade == HERO) SC_SkillSound.send(pc, pc.getId(), 21174);
        grade.open(pc);
    }

    private static void synthesize(L1PcInstance pc, CCardFusion grade) {
        SC_SkillSound.send(pc, pc.getId(), 21174);
        if (grade == LEGEND && Config.myth_possible == 1 || grade == MYTH && Config.sole_possible == 1) {
            SC_ChatPacket.sendDirect(pc, pc, "\\aG현재 제한된 컨텐츠 입니다.");
            return;
        }
        CCardAlchemy.synthesize(pc, grade);
    }
}
