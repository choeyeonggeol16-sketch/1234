package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.world.residence.HouseTable;
import l1j.server.server.datatables.NpcActionTable;
import l1j.server.server.model.Instance.CAuctionBoard;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.residence.CAuctionTransaction;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.npc.action.CNpcAction;
import l1j.server.server.model.world.instance.inn.loader.InnHelperLoader;
import l1j.server.server.model.world.residence.CHouse;

public final class CS_Amount {
    private CS_Amount() {}

    public static void handle(CUserSocket client, int objectId, int amount, String actionName) {
        if (client == null || actionName == null || amount <= 0 || amount > CInventory.MAX_AMOUNT) return;
        final User pc = client.getActiveChar();
        if (!HtmlCmdHandler.canInteractWithNpc(client, pc)) return;
        final CWorldObject object = CWorld.getInstance().findObject(objectId);
        if (!(object instanceof CNPC npc) || !HtmlCmdHandler.isNpcTargetInRange(pc, npc)) return;
        HtmlCmdHandler.trackDialogue(client, npc, false);

        if (InnHelperLoader.getInstance().onResult(npc, pc, actionName, amount)) return;

        // Preserve the old StringTokenizer whitespace and case rules without
        // allocating a tokenizer or throwing on ordinary one-word XML actions.
        final int len = actionName.length();
        int start = 0;
        while (start < len && separator(actionName.charAt(start))) start++;
        int end = start;
        while (end < len && !separator(actionName.charAt(end))) end++;
        boolean bid = end - start == 7 && actionName.regionMatches(true, start, "agapply", 0, 7);
        boolean sell = end - start == 6 && actionName.regionMatches(true, start, "agsell", 0, 6);
        if (bid || sell) {
            int numberStart = end;
            while (numberStart < len && separator(actionName.charAt(numberStart))) numberStart++;
            int numberEnd = numberStart;
            while (numberEnd < len && !separator(actionName.charAt(numberEnd))) numberEnd++;
            if (numberStart == numberEnd) return;
            final int houseId;
            try { houseId = Integer.parseInt(actionName, numberStart, numberEnd, 10); }
            catch (NumberFormatException invalid) { return; }
            if (houseId <= 0) return;
            if (bid) {
                if (npc instanceof CAuctionBoard) {
                    long round = client.takeAuctionOffer(pc, objectId, houseId);
                    if (round > 0) CAuctionTransaction.bid(pc, houseId, amount, round);
                }
            } else {
                if (amount < 100000) return; // SC_SellHouse advertised minimum
                CHouse house = HouseTable.getInstance().getHouseTable(houseId);
                if (house != null && house.getKeeperId() == npc.getNpcId())
                    CAuctionTransaction.list(pc, house, amount);
            }
            return;
        }

        final CNpcAction npcAction = NpcActionTable.getInstance().get(actionName, pc, npc);
        if (npcAction != null) npcAction.dispatch(actionName, pc, npc, null, amount);
    }

    private static boolean separator(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f';
    }
}
