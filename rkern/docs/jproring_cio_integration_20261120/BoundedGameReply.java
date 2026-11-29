import l1j.server.server.model.network.packet.IPacketWriter;

/** The regular benchmark payload with its exact wire-size bound declared. */
final class BoundedGameReply extends GameSendBenchmark.Reply implements IPacketWriter.DirectTail {
    BoundedGameReply(int payload, long[] workerCalls) {
        super(payload, workerCalls);
    }

    @Override
    public int maximumWireBytes() {
        return body.length + 2;
    }
}
