// 송신 버퍼에 패킷을 기록하는 규약을 정의한다.
package l1j.server.server.model.network.packet;

import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CUserSocket;

public abstract class IPacketWriter<T extends CUserSocket> {

    public interface DirectTail {
        int maximumWireBytes();
    }

    protected IPacketWriter() {
    }

    public Assemble writeData(T client, Assemble buffer) throws Exception {
        if (buffer == null) {
            throw new IllegalArgumentException("Assemble is null");
        }

        buffer.reset(getClass());
        buffer.position(CIOConfig.HEADER_SIZE);

        try {
            if (write(client, buffer)) {
                buffer.mark();
                return buffer;
            }

            buffer.releaseResources();
            throw new Exception(
                    "IPacketWriter.write() returned false for "
                            + getClass().getSimpleName());

        } catch (RuntimeException e) {
            buffer.releaseResources();
            throw e;
        }
    }

    public void writeHeader(Assemble buffer, int header) {
        buffer.writeShort(0, (short) header);
    }

    public boolean canBeDropped(T client) {
        return false;
    }

    protected abstract boolean write(T client, Assemble buffer);

    @Override
    public String toString() {
        return getClass().getSimpleName();
    }
}
