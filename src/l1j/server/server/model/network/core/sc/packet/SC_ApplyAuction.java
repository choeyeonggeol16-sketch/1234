package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.world.residence.AuctionBoardTable;
import l1j.server.server.model.world.residence.L1AuctionBoard;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.Opcodes;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_ApplyAuction {

    private SC_ApplyAuction() {}

    public static boolean send(L1PcInstance receiver, int objectId, String houseNumber) {
        if (receiver == null) return false;
        final CUserSocket client = receiver.getNetConnection();
        if (client == null || !client.isCurrentCharacter(receiver)) return false;
        final int houseId;
        try { houseId = Integer.parseInt(houseNumber); }
        catch (NumberFormatException invalid) { return false; }
        final L1AuctionBoard board = AuctionBoardTable.getInstance().getAuctionBoardTable(houseId);
        if (board == null) return false;
        final long round;
        final long deadline;
        final int price;
        synchronized (board) {
            if (board.getDeadline() == null || board.getPrice() >= CInventory.MAX_AMOUNT) return false;
            price = board.getPrice() + 1; // Every bid must exceed the current price.
            round = board.getAuctionId();
            deadline = board.getDeadline().getTimeInMillis();
        }
        // Use the same committed board image for the packet and its one-use
        // acknowledgement. A delayed SQL response cannot replace a later offer.
        synchronized (client) {
            if (!client.offerAuction(receiver, objectId, houseId, round, deadline)) return false;
            boolean sent = false;
            try {
                sent = sendPrepared(client, objectId, houseNumber, price);
                return sent;
            } finally {
                if (!sent) client.takeAuctionOffer(receiver, objectId, houseId);
            }
        }
    }

    private static int bytesOf(String s) {
        return (s == null ? 0 : s.getBytes(java.nio.charset.Charset.forName("MS949")).length) + 1;
    }

    private static boolean sendPrepared(CUserSocket conn, int objectId, String houseNumber, int targetPrice) {
        final String label = "agapply " + houseNumber;
        final long needed = 2L + 1L + 4L * 5L + 2L + bytesOf("agapply") + bytesOf(label);
        if (needed > Integer.MAX_VALUE) return false;
        final CIOFrame frame = conn.beginDirectFrame((int) needed);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_HYPERTEXT_INPUT);
            buffer.writeD(objectId);
            buffer.writeD(0);
            buffer.writeD(targetPrice);
            buffer.writeD(targetPrice);
            buffer.writeD(CInventory.MAX_AMOUNT);
            buffer.writeH(0);
            buffer.writeS("agapply");
            buffer.writeS(label);
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }
    }
}
