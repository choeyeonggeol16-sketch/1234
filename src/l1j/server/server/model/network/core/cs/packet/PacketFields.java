package l1j.server.server.model.network.core.cs.packet;

/** Fixed-width fields in already sized entries, in client byte order. */
final class PacketFields {
    private PacketFields() {}

    static int readH(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    static int readD(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }
}
