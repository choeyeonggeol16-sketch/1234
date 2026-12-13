// 확장 메시지의 전송 버퍼를 준비하고 작성을 마치면 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class Proto {

	private Proto() {}

	public static void send(User pc, ProtoPacket packet) {
		if (pc == null || packet == null) return;
		pc.sendPackets(packet);
	}

    public static ProtoWriter begin(User pc, int messageId, int maxWireBytes) {
        return pc == null ? null : begin(pc.getNetConnection(), messageId, maxWireBytes);
    }

    public static ProtoWriter begin(CUserSocket client, int messageId, int maxWireBytes) {
        if (client == null || !client.isConnected()) return null;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return null;
        final CIOFrame frame = connection.beginDirectFrame(maxWireBytes);
        if (frame == null) return null;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeH(messageId);
            final ProtoWriter writer = ProtoWriter.direct(buffer);
            writer.directFrame = frame;
            writer.directConnection = connection;
            return writer;
        } catch (Throwable failure) {
            connection.abortDirectFrame(frame);
            throw failure;
        }
    }

    public static boolean commit(ProtoWriter writer) {
        if (writer == null || writer.directFrame == null) return false;
        final CUserSocket connection = writer.directConnection;
        final CIOFrame frame = writer.directFrame;
        boolean committed = false;
        try {
            writer.finishDirect(true);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            writer.detachDirect();
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static void abort(ProtoWriter writer) {
        if (writer == null || writer.directFrame == null) return;
        final CUserSocket connection = writer.directConnection;
        final CIOFrame frame = writer.directFrame;
        writer.detachDirect();
        connection.abortDirectFrame(frame);
    }

    public static int capacityBound(long bytes) {
        return (int) Math.max(7L, Math.min(65535L, bytes));
    }

    public static boolean sendBody(User pc, int messageId, byte[] body) {
        if (pc == null || body == null || body.length > 65535 - 7) return false;
        final ProtoWriter writer = begin(pc, messageId, body.length + 7);
        if (writer == null) return false;
        try {
            writer.writeBodyBytes(body);
            return commit(writer);
        } finally {
            abort(writer);
        }
    }

    public static boolean sendRaw(User pc, byte[] encoded) {
        return pc != null && sendRaw(pc.getNetConnection(), encoded);
    }

    public static boolean sendRaw(CUserSocket client, byte[] encoded) {
        if (encoded == null || encoded.length == 0 || encoded.length > 65533
                || client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(encoded.length + 2);
        if (frame == null) return false;
        boolean committed = false;
        try {
            frame.buffer().writeBytes(encoded);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
