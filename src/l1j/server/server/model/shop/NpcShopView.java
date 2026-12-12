package l1j.server.server.model.shop;

import java.util.Arrays;
import java.util.List;

import l1j.server.Config;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistoryInfo;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.templates.CShopItem;

/** A server-issued NPC shop list, scoped to one character session. */
public final class NpcShopView {
    private enum Source { NPC, ADEN, GM_SEARCH, DOG_FIGHT, EQUIPMENT_EXCHANGE }

    private final Source source;
    private final int ownerId;
    private final int sessionStamp;
    private final int dialogueVersion;
    private final CMap map;
    private final long npcIdentity;
    private final int resultId;
    private final int shopId;
    private final boolean buying;
    private final boolean dynamic;
    private final long catalogRevision;
    private final CShopItem[] offers;
    private final int[] saleIds;
    private final DogFightHistoryInfo dogFightRound;
    private final int ticketOptions;
    private final CEquipmentExchange.Selection equipmentExchange;

    private NpcShopView(Source source, CUserSocket client, User pc, CNPC npc,
            int resultId, CBuySell shop, boolean buying, CShopItem[] offers, int[] saleIds,
            DogFightHistoryInfo dogFightRound, int ticketOptions, CEquipmentExchange.Selection equipmentExchange) {
        this.source = source;
        ownerId = pc.getId();
        sessionStamp = pc.getSessionStamp();
        dialogueVersion = client.npcDialogueVersion();
        map = pc.getMap();
        npcIdentity = npc == null ? 0L : CWorld.getInstance().smartIdOf(npc);
        this.resultId = resultId;
        shopId = shop == null ? (npc == null ? 0 : npc.getNpcId()) : shop.getNpcId();
        this.buying = buying;
        dynamic = npc instanceof CMerchant;
        catalogRevision = shop == null ? 0 : shop.revision();
        this.offers = offers;
        this.saleIds = saleIds;
        if (saleIds != null) Arrays.sort(saleIds);
        this.dogFightRound = dogFightRound;
        this.ticketOptions = ticketOptions;
        this.equipmentExchange = equipmentExchange;
    }

    public static NpcShopView purchase(CUserSocket client, User pc, CNPC npc,
            int resultId, CBuySell shop, CShopItem[] offers) {
        return new NpcShopView(Source.NPC, client, pc, npc, resultId, shop, true, offers, null, null, 0, null);
    }

    public static NpcShopView equipmentExchange(CUserSocket client, User pc, int resultId,
            CBuySell shop, CShopItem[] offers, CEquipmentExchange.Selection selection) {
        return new NpcShopView(Source.EQUIPMENT_EXCHANGE, client, pc, null, resultId,
                shop, true, offers, null, null, 0, selection);
    }

    public static NpcShopView sale(CUserSocket client, User pc, CNPC npc,
            CBuySell shop, int[] saleIds) {
        return new NpcShopView(Source.NPC, client, pc, npc, npc.getId(), shop, false, null, saleIds, null, 0, null);
    }

    public static NpcShopView aden(CUserSocket client, User pc, int resultId, CBuySell shop, CShopItem[] offers) {
        return new NpcShopView(Source.ADEN, client, pc, null, resultId, shop, true, offers, null, null, 0, null);
    }

    public static NpcShopView gmSearch(CUserSocket client, User pc, int resultId, CBuySell shop, CShopItem[] offers) {
        return new NpcShopView(Source.GM_SEARCH, client, pc, null, resultId, shop, true, offers, null, null, 0, null);
    }

    public static NpcShopView dogFight(CUserSocket client, User pc, CNPC npc,
            boolean buying, DogFightHistoryInfo round, int ticketOptions, int[] saleIds) {
        return new NpcShopView(Source.DOG_FIGHT, client, pc, npc, npc.getId(), null,
                buying, null, saleIds, round, ticketOptions, null);
    }

    public int resultId() { return resultId; }
    public int shopId() { return shopId; }
    public CEquipmentExchange.Selection equipmentExchange() { return equipmentExchange; }
    public boolean buying() { return buying; }
    public boolean dynamic() { return dynamic; }
    public boolean dogFight() { return source == Source.DOG_FIGHT; }

    public CNPC npc() {
        return npcIdentity != 0L && CWorld.getInstance().findObjectBySmartId(npcIdentity) instanceof CNPC npc
                ? npc : null;
    }

    public boolean currentFor(CUserSocket client, User pc) {
        if (pc == null || pc.getId() != ownerId || pc.getSessionStamp() != sessionStamp
                || !client.ownsReadyGameSession() || client.getActiveChar() != pc || pc.getOnlineStatus() == 0
                || client.npcDialogueVersion() != dialogueVersion || pc.getMap() != map
                || pc.isDead() || pc.isGhost() || pc.get_teleport()
                || pc.isPrivateShop() || pc.is무인상점() || pc.isAutoClanjoin()) return false;
        if (source == Source.ADEN)
            return !Config.Arden && Config.아덴상점타입 != Config.아덴상점엔샵아덴샵설정;
        if (source == Source.GM_SEARCH) return pc.isGm();
        if (source == Source.EQUIPMENT_EXCHANGE) return true;
        final CNPC npc = npc();
        return npc != null && !npc.isDead() && npc.getMap() == map
                && Math.abs((long) pc.getX() - npc.getX()) <= 12
                && Math.abs((long) pc.getY() - npc.getY()) <= 12;
    }

    public CBuySell currentShop() {
        final CBuySell current = dynamic ? NpcShopManager.getInstance().getShop(shopId) : ShopTable.getInstance().get(shopId);
        return current != null && current.revision() == catalogRevision ? current : null;
    }

    public boolean isCurrentDogFightRound() {
        return source == Source.DOG_FIGHT && dogFightRound == DogFightHistory.getInstance().get_current_history();
    }

    public boolean includesTicket(int row) { return row >= 0 && row < ticketOptions; }

    public boolean includesSale(int id) { return saleIds != null && Arrays.binarySearch(saleIds, id) >= 0; }

    public CShopItem offer(int row) {
        return offers != null && row >= 0 && row < offers.length ? offers[row] : null;
    }

    public int catalogIndex(List<CShopItem> items, int row, CShopItem offer) {
        if (row >= 0 && row < items.size() && items.get(row) == offer) return row;
        // Only the Aden packet numbers displayed rows densely when some catalog rows are omitted.
        return source == Source.ADEN ? items.indexOf(offer) : -1;
    }
}
