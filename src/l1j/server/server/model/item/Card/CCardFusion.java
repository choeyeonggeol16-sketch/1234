package l1j.server.server.model.item.Card;

import java.util.ArrayList;
import java.util.List;

import l1j.server.Config;
import l1j.server.server.Account;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

/** Card IDs are contiguous within each client menu. Reward draws have their own order. */
public enum CCardFusion {
    HERO(2, 1, "2007hallo2",
            new Card(Filter.ALL, 176, 875640315, "[영웅]천상의 기사"),
            new Card(Filter.ALL, 26, 875640358, "[영웅]사이하"),
            new Card(Filter.ALL, 30, 875640360, "[영웅]에바의 수호자"),
            new Card(Filter.MELEE, 4, 875640347, "[영웅]경비병(창)그린"),
            new Card(Filter.MELEE, 6, 875640348, "[영웅]경비병(창)레드"),
            new Card(Filter.RANGE, 8, 875640349, "[영웅]경비병(활)그린"),
            new Card(Filter.RANGE, 10, 875640350, "[영웅]경비병(활)레드"),
            new Card(Filter.MELEE, 0, 875640345, "[영웅]아이비"),
            new Card(Filter.MELEE, 2, 875640346, "[영웅]각성 켄라우헬"),
            new Card(Filter.MELEE, 12, 875640351, "[영웅]금빛 블레이즈"),
            new Card(Filter.MELEE, 190, 875640322, "[영웅]어쌔신 마스터"),
            new Card(Filter.MELEE, 14, 875640352, "[영웅]랜스 마스터"),
            new Card(Filter.MELEE, 16, 875640353, "[영웅]로즈마리"),
            new Card(Filter.MELEE, 196, 875640325, "[영웅]유니크 나이트"),
            new Card(Filter.MELEE, 32, 875640361, "[영웅]유니크 랜서"),
            new Card(Filter.RANGE, 200, 875640327, "[영웅]유니크 레인저"),
            new Card(Filter.MAGIC, 198, 875640326, "[영웅]유니크 매지션"),
            new Card(Filter.MELEE, 34, 875640362, "[영웅]질서의 연금술사"),
            new Card(Filter.MELEE, 178, 875640316, "[영웅]발키리 에이르"),
            new Card(Filter.MELEE, 180, 875640317, "[영웅]필리아"),
            new Card(Filter.MELEE, 182, 875640318, "[영웅]군터"),
            new Card(Filter.MELEE, 184, 875640319, "[영웅]데포로쥬"),
            new Card(Filter.MELEE, 186, 875640320, "[영웅]진 데스나이트"),
            new Card(Filter.MELEE, 188, 875640321, "[영웅]이실로테"),
            new Card(Filter.MELEE, 38, 875640364, "[영웅]크라켄"),
            new Card(Filter.RANGE, 20, 875640355, "[영웅]메이드 안나"),
            new Card(Filter.RANGE, 24, 875640357, "[영웅]사단장 하퍼"),
            new Card(Filter.RANGE, 202, 875640328, "[영웅]질리언"),
            new Card(Filter.RANGE, 204, 875640329, "[영웅]오웬"),
            new Card(Filter.RANGE, 206, 875640330, "[영웅]헬바인"),
            new Card(Filter.MAGIC, 18, 875640354, "[영웅]메르키오르"),
            new Card(Filter.MAGIC, 22, 875640356, "[영웅]발터자르"),
            new Card(Filter.MAGIC, 28, 875640359, "[영웅]세마"),
            new Card(Filter.MAGIC, 36, 875640363, "[영웅]카스파"),
            new Card(Filter.MAGIC, 192, 875640323, "[영웅]케레니스"),
            new Card(Filter.MAGIC, 194, 875640324, "[영웅]조우")),
    LEGEND(1, 101, "2007rudolph1",
            new Card(Filter.ALL, 162, 875640306, "[전설]드래곤 슬레이어"),
            new Card(Filter.MELEE, 156, 875640307, "[전설]드루가"),
            new Card(Filter.RANGE, 158, 875640308, "[전설]가드리아"),
            new Card(Filter.MAGIC, 160, 875640309, "[전설]게렝"),
            new Card(Filter.MELEE, 164, 875640310, "[전설]디바인 크루세이더"),
            new Card(Filter.MELEE, 166, 875640311, "[전설]팬텀 나이트"),
            new Card(Filter.MELEE, 168, 875640312, "[전설]아툰"),
            new Card(Filter.RANGE, 170, 875640313, "[전설]달의 질리언"),
            new Card(Filter.MELEE, 172, 875640314, "[전설]공작 마커스"),
            new Card(Filter.MELEE, 44, 875640366, "[전설]경비병(창)대장"),
            new Card(Filter.RANGE, 46, 875640367, "[전설]경비병(활)대장"),
            new Card(Filter.MELEE, 48, 875640368, "[전설]과거의 나이트발드"),
            new Card(Filter.MELEE, 50, 875640369, "[전설]국왕 에오딘"),
            new Card(Filter.MELEE, 54, 875640371, "[전설]로데마이"),
            new Card(Filter.MELEE, 56, 875640372, "[전설]베리스"),
            new Card(Filter.MELEE, 58, 875640373, "[전설]암살의 아리아 울프"),
            new Card(Filter.MELEE, 60, 875640374, "[전설]젠"),
            new Card(Filter.MELEE, 62, 875640375, "[전설]지옥의 데스나이트"),
            new Card(Filter.ALL, 64, 875640376, "[전설]샤르나"),
            new Card(Filter.MELEE, 68, 875640378, "[전설]화염의 데스나이트"),
            new Card(Filter.RANGE, 42, 875640365, "[전설]Mr.스모커"),
            new Card(Filter.RANGE, 52, 875640370, "[전설]군단장 엑스터"),
            new Card(Filter.MAGIC, 66, 875640377, "[전설]하딘의 영혼")),
    MYTH(3, 201, "2007hallo1",
            new Card(144, 146, 875640296, "[신화]군주"),
            new Card(2858, 2860, 875640297, "[신화]기사"),
            new Card(2862, 2864, 875640298, "[신화]요정"),
            new Card(2866, 2868, 875640299, "[신화]마법사"),
            new Card(2870, 2872, 875640300, "[신화]다크엘프"),
            new Card(2874, 2874, 875640301, "[신화]광전사", "[신화]전사"),
            new Card(2876, 2876, 875640303, "[신화]투사", "[신화]용기사"),
            new Card(140, 142, 875640302, "[신화]도플갱어"),
            new Card(148, 148, 875640304, "[신화]데스나이트"),
            new Card(150, 150, 875640305, "[신화]바포메트"),
            new Card(70, 72, 875640380, "[신화]총사"));

    public enum Filter { ALL, MELEE, RANGE, MAGIC }

    record Face(String off, String on, int itemId, String name) {
        Face(int off, int itemId, String name) {
            this(Integer.toString(off), Integer.toString(off + 1), itemId, name);
        }

        String icon(boolean active) { return active ? on : off; }
    }

    private record Card(Filter filter, Face male, Face female) {
        Card(Filter filter, int off, int itemId, String name) {
            this(filter, new Face(off, itemId, name), null);
        }

        Card(int maleOff, int femaleOff, int itemId, String name) {
            this(maleOff, femaleOff, itemId, name, name);
        }

        Card(int maleOff, int femaleOff, int itemId, String name, String femaleName) {
            this(Filter.ALL, new Face(maleOff, itemId, name), new Face(femaleOff, itemId, femaleName));
        }

        Face face(int sex) { return sex == 0 || female == null ? male : female; }
    }

    private static final String EMPTY = "174";
    final int tier;
    private final int first;
    private final String html;
    private final Card[] cards;

    CCardFusion(int tier, int first, String html, Card... cards) {
        this.tier = tier;
        this.first = first;
        this.html = html;
        this.cards = cards;
    }

    int cost() {
        return switch (this) {
            case HERO -> Config.hero_cost;
            case LEGEND -> Config.legend_cost;
            case MYTH -> Config.myth_cost;
        };
    }

    Face face(int id, int sex) { return cards[id - first].face(sex); }

    private String selected(int id, int sex) {
        return id < first || id >= first + cards.length ? EMPTY : face(id, sex).on();
    }

    static String countText(int count) { return count == 0 ? "[ 0장 ]" : "[ " + count + "장 ]"; }

    public static void reset(Account acc) {
        acc.setInfo_card_a(0);
        acc.setInfo_card_b(0);
        acc.setInfo_card_c(0);
        acc.setInfo_card_d(0);
    }

    public void open(L1PcInstance pc) {
        if (pc == null || pc.getAccount() == null) return;
        render(pc, pc.getAccount(), false, null);
    }

    public void cancel(L1PcInstance pc, int slot) {
        Account acc = pc.getAccount();
        switch (slot) {
            case 1 -> acc.setInfo_card_a(0);
            case 2 -> acc.setInfo_card_b(0);
            case 3 -> acc.setInfo_card_c(0);
            case 4 -> acc.setInfo_card_d(0);
            default -> throw new IllegalArgumentException("Card slot " + slot);
        }
        showSelection(pc);
    }

    public boolean select(L1PcInstance pc, int id) {
        // Legend 124..134 have count text and manual selection only, with no menu icon.
        if (id < first || id > (this == LEGEND ? 134 : first + cards.length - 1)) return false;
        Account acc = pc.getAccount();
        if (acc.getTransformCard(id) < 2) return true;
        if (acc.getInfo_card_a() == id || acc.getInfo_card_b() == id
                || this != LEGEND && (acc.getInfo_card_c() == id || acc.getInfo_card_d() == id)) return false;
        if (acc.getInfo_card_a() == 0) acc.setInfo_card_a(id);
        else if (this == LEGEND || acc.getInfo_card_b() == 0) acc.setInfo_card_b(id);
        else if (acc.getInfo_card_c() == 0) acc.setInfo_card_c(id);
        else acc.setInfo_card_d(id);
        showSelection(pc);
        return true;
    }

    public void autoSelect(L1PcInstance pc) {
        if (pc == null || pc.getAccount() == null || pc.isItemTransferBusy()) return;
        Account acc = pc.getAccount();
        int[] eligible = new int[cards.length];
        int count = 0;
        for (int id = first; id < first + cards.length; id++) {
            if (acc.getTransformCard(id) >= 2) eligible[count++] = id;
        }
        int required = this == LEGEND ? 2 : 4;
        if (count < required) {
            SC_SystemMessage.send(pc, "보유한 카드가 " + required + "종류 이상이어야 자동 등록이 가능합니다.");
            return;
        }
        if (this == LEGEND) reset(acc);
        GameRandom.shufflePrefix(eligible, count, required);
        acc.setInfo_card_a(eligible[0]);
        acc.setInfo_card_b(eligible[1]);
        if (required == 4) {
            acc.setInfo_card_c(eligible[2]);
            acc.setInfo_card_d(eligible[3]);
        }
        showSelection(pc);
    }

    private void showSelection(L1PcInstance pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;
        render(pc, pc.getAccount(), true, null);
    }

    void showResult(L1PcInstance pc, Face result) {
        render(pc, pc.getAccount(), false, result);
    }

    private void render(L1PcInstance pc, Account acc, boolean selecting, Face result) {
        int sex = this == MYTH ? pc.get_sex() : 0;
        var args = new ArrayList<String>(this == LEGEND ? 62 : this == HERO ? 78 : 28);
        args.add(result == null ? EMPTY : result.on());
        args.add(selecting ? selected(acc.getInfo_card_a(), sex) : EMPTY);
        args.add(selecting ? selected(acc.getInfo_card_b(), sex) : EMPTY);
        args.add(selecting && this != LEGEND ? selected(acc.getInfo_card_c(), sex) : EMPTY);
        String fourth = selecting && this != LEGEND ? selected(acc.getInfo_card_d(), sex) : EMPTY;

        int rows = this == MYTH ? 10 : cards.length;
        appendRows(args, acc, sex, true, selecting ? rows : 0);
        if (this == LEGEND) {
            if (selecting || result != null) {
                for (int id = 124; id <= 134; id++) args.add(countText(acc.getTransformCard(id)));
            }
        } else {
            args.add(fourth);
        }
        args.add(cost() + "원");
        if (this == MYTH) {
            int count = acc.getTransformCard(211);
            args.add(face(211, sex).icon(count >= 2));
            // The result page checks for zero separately before reading the displayed count.
            if (result != null) count = acc.getTransformCard(211) == 0 ? 0 : acc.getTransformCard(211);
            args.add(countText(count));
        }
        SC_NPCTalkReturn.sendList(pc, pc.getId(), html, args);
    }

    // Selection and some collection pages snapshot counts once. Other pages read icons and
    // texts in two separate passes. Keep the same reads without per-page getter tables.
    private void appendRows(List<String> args, Account acc, int sex, boolean fusion, int snapshotSize) {
        int rows = this == MYTH ? 10 : cards.length;
        int[] snapshot = snapshotSize == 0 ? null : new int[snapshotSize];
        for (int i = 0; i < rows; i++) {
            int count = acc.getTransformCard(first + i);
            if (i < snapshotSize) snapshot[i] = count;
            args.add(cards[i].face(sex).icon(fusion ? count >= 2 : count != 0));
        }
        for (int i = 0; i < rows; i++) {
            args.add(countText(i < snapshotSize ? snapshot[i] : acc.getTransformCard(first + i)));
        }
    }

    public void showCollection(L1PcInstance pc) {
        if (pc == null || this == MYTH && pc.isDead() || pc.getAccount() == null) return;
        Account acc = pc.getAccount();
        int sex = this == MYTH ? pc.get_sex() : 0;
        var args = new ArrayList<String>(cards.length * 2);
        appendRows(args, acc, sex, false, this == HERO ? cards.length : this == MYTH ? 8 : 0);
        if (this == MYTH) {
            args.add(face(211, sex).icon(acc.getTransformCard(211) != 0));
            args.add(countText(acc.getTransformCard(211)));
        }
        String page = switch (this) {
            case HERO -> "neiherot";
            case LEGEND -> "neilegendt";
            case MYTH -> sex == 0 ? "neimytht" : "neimytht2";
        };
        SC_NPCTalkReturn.sendList(pc, pc.getId(), page, args);
    }

    public void showFiltered(L1PcInstance pc, Filter filter, String page) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;
        Account acc = pc.getAccount();
        var args = new ArrayList<String>(cards.length);
        for (int i = 0; i < cards.length; i++) {
            Card card = cards[i];
            boolean matches = card.filter() == Filter.ALL || card.filter() == filter;
            if (!matches && this == LEGEND) continue;
            int count = acc.getTransformCard(first + i);
            if (matches) args.add(card.male().icon(count != 0));
        }
        SC_NPCTalkReturn.sendList(pc, pc.getId(), page, args);
    }

    public static void showMythList(L1PcInstance pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;
        Account acc = pc.getAccount();
        int sex = pc.get_sex();
        int id = pc.isCrown() ? 201 : pc.isKnight() ? 202 : pc.isElf() ? 203 : pc.isWizard() ? 204
                : pc.isDarkelf() ? 205 : pc.isWarrior() ? 206 : pc.isDragonknight() ? 207
                : pc.isBlackwizard() ? 208 : 0;
        var args = new ArrayList<String>(5);
        args.add(id == 0 ? "0" : MYTH.face(id, sex).icon(acc.getTransformCard(id) != 0));
        for (int card = 209; card <= 211; card++) {
            args.add(MYTH.face(card, sex).icon(acc.getTransformCard(card) != 0));
        }
        args.add(MYTH.face(208, sex).icon(acc.getTransformCard(208) != 0));
        SC_NPCTalkReturn.sendList(pc, pc.getId(), "2007santa5", args);
    }

    public static void showUnique(L1PcInstance pc, boolean detailed) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;
        int count = pc.getAccount().getInfo_kir_poly();
        var args = new ArrayList<String>(detailed ? 2 : 1);
        args.add(CCardAlchemy.UNIQUE.icon(count != 0));
        if (detailed) args.add(countText(count));
        SC_NPCTalkReturn.sendList(pc, pc.getId(), detailed ? "neiyuilt" : "2007santa7", args);
    }
}
