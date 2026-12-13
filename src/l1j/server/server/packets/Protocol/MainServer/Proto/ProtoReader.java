// 수신한 확장 메시지에서 필드별 값을 읽는다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.nio.charset.Charset;

public final class ProtoReader {

    private static final Charset MS949 =
            Charset.forName("MS949");

    private final byte[] _a;

    private int _p;

    private final int _end;

    private final int _origin;

    public ProtoReader(
            byte[] data,
            int offset,
            int length) {

        if (data == null) {
            throw new NullPointerException("data");
        }

        if (offset < 0
                || length < 0
                || offset > data.length
                || length > data.length - offset) {

            throw new IndexOutOfBoundsException(
                    "offset=" + offset
                    + ", length=" + length
                    + ", capacity=" + data.length);
        }

        _a = data;
        _p = offset;
        _origin = offset;
        _end = offset + length;
    }

    public boolean isAtEnd() {
        return _p >= _end;
    }

    public int remaining() {
        return _end - _p;
    }

    public long varint64() {
        long value = 0L;
        for (int shift = 0; shift < 63; shift += 7) {
            if (_p >= _end) throw malformed("truncated varint");
            final int b = _a[_p++] & 0xFF;
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
        }
        if (_p >= _end) throw malformed("truncated varint64");
        final int last = _a[_p++] & 0xFF;
        if ((last & 0xFE) != 0) throw malformed("varint64 overflow");
        return value | ((long) last << 63);
    }

    public int varint32() {
        return (int) varint64();
    }

    public int tag() {
        final long value = varint64();
        if (value <= 0L || value > 0xFFFF_FFFFL || (value >>> 3) == 0L) {
            throw malformed("invalid tag: " + value);
        }
        return (int) value;
    }

    public int next() {
        return isAtEnd()
                ? 0
                : tag();
    }

    public void skip(int wire) {

        switch (wire) {

        case 0:
            varint64();
            return;

        case 1:
            require(8);
            _p += 8;
            return;

        case 2: {
            final int len =
                    readLength();

            require(len);
            _p += len;
            return;
        }

        case 5:
            require(4);
            _p += 4;
            return;

        default:
            throw malformed(
                    "bad wire type: " + wire);
        }
    }

    public ProtoReader subReader() {

        final int len =
                readLength();

        require(len);

        final ProtoReader out =
                new ProtoReader(
                        _a,
                        _p,
                        len);

        _p += len;

        return out;
    }

    public byte[] readBytes() {

        final int len =
                readLength();

        require(len);

        final byte[] out =
                new byte[len];

        System.arraycopy(
                _a,
                _p,
                out,
                0,
                len);

        _p += len;

        return out;
    }

    public String readString() {

        final int len =
                readLength();

        require(len);

        final String out =
                new String(
                        _a,
                        _p,
                        len,
                        MS949);

        _p += len;

        return out;
    }

    private int readLength() {

        final long len =
                varint64();

        if (len < 0L
                || len > Integer.MAX_VALUE) {

            throw malformed(
                    "invalid length: " + len);
        }

        return (int) len;
    }

    private void require(int length) {

        if (length < 0
                || length > _end - _p) {

            throw malformed(
                    "truncated field"
                    + " need=" + length
                    + " remaining=" + (_end - _p));
        }
    }

    private IllegalStateException malformed(
            String reason) {

        return new IllegalStateException(
                "[ProtoReader] "
                + reason
                + " | pos=" + (_p - _origin)
                + " | length=" + (_end - _origin));
    }

    public byte[] array() {
        return _a;
    }

    public int origin() {
        return _origin;
    }

    public int frameLength() {
        return _end - _origin;
    }
}
