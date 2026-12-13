// 송신 패킷의 필드를 바이트 버퍼에 조립한다.
package l1j.server.server.model.network.buffer;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

public class Assemble {

    private static final int SMALL_WIRE_LIMIT = 16 * 1024;
    private static final int MAX_WIRE_LIMIT = 0xffff;
    private static final int SMALL_SUCCESS_TO_DEMOTE = 128;

    private static final ClassValue<PacketSizeState> PACKET_SIZE_CACHE =
            new ClassValue<>() {
                @Override
                protected PacketSizeState computeValue(Class<?> type) {
                    return new PacketSizeState();
                }
            };

    private static final class PacketSizeState {
        private final AtomicInteger sizing = new AtomicInteger();

        int get() {
            return sizing.get() & 0xffff;
        }

        void overflow(int required) {
            final int candidate = Math.min(required, MAX_WIRE_LIMIT);
            int old = sizing.get();
            for (;;) {
                final int current = old & 0xffff;
                if (candidate <= current && (old >>> 16) == 0) return;
                final int next = Math.max(current, candidate);
                if (sizing.compareAndSet(old, next)) return;
                old = sizing.get();
            }
        }

        void completed(int size) {
            if (size <= 0) return;
            final int candidate = Math.min(size, MAX_WIRE_LIMIT);
            int old = sizing.get();
            for (;;) {
                final int hint = old & 0xffff;
                final int next;
                if (candidate > SMALL_WIRE_LIMIT) {
                    next = Math.max(hint, candidate);
                } else if (hint <= SMALL_WIRE_LIMIT) {
                    if (candidate <= hint) return;
                    next = candidate;
                } else {
                    final int consecutive = old >>> 16;
                    next = consecutive + 1 >= SMALL_SUCCESS_TO_DEMOTE
                            ? candidate
                            : ((consecutive + 1) << 16) | hint;
                }
                if (old == next || sizing.compareAndSet(old, next)) return;
                old = sizing.get();
            }
        }
    }

    public static int learnedPacketSize(Class<?> packetClass) {
        return packetClass == null ? 0 : PACKET_SIZE_CACHE.get(packetClass).get();
    }

    private static final Charset MS949 = Charset.forName("MS949");
    private static final int MAX_RETAINED_STRING_CHARS = 4096;
    private static final byte[] ZERO_PADDING = new byte[64];

    private static final ThreadLocal<StringCodec> STRING_CODEC =
            ThreadLocal.withInitial(StringCodec::new);

    private static final class StringCodec {

        private final CharsetEncoder ms949 =
                MS949.newEncoder()
                        .onMalformedInput(CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(CodingErrorAction.REPLACE);

        private char[] chars = new char[128];
        private CharBuffer charBuffer = CharBuffer.wrap(chars);

        private byte[] bytes = new byte[256];
        private ByteBuffer byteBuffer = ByteBuffer.wrap(bytes);

        CharBuffer prepareChars(String text) {
            final int length = text.length();

            if (length > chars.length) {
                int newSize = chars.length;
                while (newSize < length) {
                    final int next = newSize << 1;
                    if (next <= 0) {
                        newSize = length;
                        break;
                    }
                    newSize = next;
                }

                chars = new char[newSize];
                charBuffer = CharBuffer.wrap(chars);
            }

            text.getChars(0, length, chars, 0);

            charBuffer.clear();
            charBuffer.limit(length);
            return charBuffer;
        }

        ByteBuffer prepareBytes(int required) {
            if (required > bytes.length) {
                int newSize = bytes.length;
                while (newSize < required) {
                    final int next = newSize << 1;
                    if (next <= 0) {
                        newSize = required;
                        break;
                    }
                    newSize = next;
                }

                bytes = new byte[newSize];
                byteBuffer = ByteBuffer.wrap(bytes);
            }

            byteBuffer.clear();
            return byteBuffer;
        }
    }

    public static final class RegisteredCapacityExceededException
            extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private RegisteredCapacityExceededException() {
            super(
                    "registered SEND region capacity exceeded",
                    null,
                    false,
                    false);
        }
    }

    private static final RegisteredCapacityExceededException
            REGISTERED_CAPACITY_EXCEEDED =
                    new RegisteredCapacityExceededException();

    private Class<?> _packetClass;
    private PacketSizeState _packetSizeState;

    private Class<?> _sizeCacheClass0;
    private PacketSizeState _sizeCacheState0;

    private Class<?> _sizeCacheClass1;
    private PacketSizeState _sizeCacheState1;

    private Class<?> _preparedPacketClass;
    private PacketSizeState _preparedPacketSizeState;

    private ByteBuffer _buf;
    private int _base;
    private int _capacity;
    private boolean _external;

    private ByteBuffer _armedBuf;
    private int _armedBase;
    private int _armedCapacity;

    private int _position;
    private int _limit;

    public Assemble() {
        _packetClass = null;
        _packetSizeState = null;
        _sizeCacheClass0 = null;
        _sizeCacheState0 = null;
        _sizeCacheClass1 = null;
        _sizeCacheState1 = null;
        _preparedPacketClass = null;
        _preparedPacketSizeState = null;
        _buf = null;
        _base = 0;
        _capacity = 0;
        _external = false;
        _armedBuf = null;
        _armedBase = 0;
        _armedCapacity = 0;
        _position = 0;
        _limit = 0;
    }

    public int preparePacketClass(Class<?> packetClass) {
        Objects.requireNonNull(packetClass, "packetClass");

        final PacketSizeState state =
                packetSizeStateCached(packetClass);

        final int learnedSize = state.get();

        _preparedPacketClass = packetClass;
        _preparedPacketSizeState = state;

        return learnedSize;
    }

    public int preparePacket(Class<?> packetClass) {
        return preparePacketClass(packetClass);
    }

    private PacketSizeState packetSizeStateCached(Class<?> packetClass) {
        if (packetClass == _sizeCacheClass0) {
            return _sizeCacheState0;
        }

        if (packetClass == _sizeCacheClass1) {
            return _sizeCacheState1;
        }

        final PacketSizeState state = PACKET_SIZE_CACHE.get(packetClass);
        _sizeCacheClass1 = _sizeCacheClass0;
        _sizeCacheState1 = _sizeCacheState0;

        _sizeCacheClass0 = packetClass;
        _sizeCacheState0 = state;

        return state;
    }

    private void recordCompletedPacketSize(int value) {
        final PacketSizeState state = _packetSizeState;
        if (state != null) state.completed(value);
    }

    private void recordOverflowSize(int required) {
        final PacketSizeState state = _packetSizeState;
        if (state != null) state.overflow(required);
    }

    private void clearPreparedPacketClass() {
        _preparedPacketClass = null;
        _preparedPacketSizeState = null;
    }
    public void beginPrepared() {
        if (_buf != null) {
            throw new IllegalStateException(
                    "Assemble still owns a backing buffer. detach() or releaseResources() was not called.");
        }

        final Class<?> packetClass = _preparedPacketClass;
        final PacketSizeState state = _preparedPacketSizeState;

        if (packetClass == null || state == null) {
            clearPreparedPacketClass();
            throw new IllegalStateException(
                    "Assemble beginPrepared without preparePacketClass().");
        }

        _packetClass = packetClass;
        _packetSizeState = state;

        final ByteBuffer armed = _armedBuf;
        final int armedCapacity = _armedCapacity;

        if (armed == null || armedCapacity <= 0) {
            clearArm();
            clearPreparedPacketClass();
            throw new IllegalStateException(
                    "Assemble beginPrepared without registered SEND backing.");
        }

        _buf = armed;
        _base = _armedBase;
        _capacity = armedCapacity;
        _external = true;

        _buf.limit(_base + _capacity);
        _buf.position(_base);

        clearArm();
        clearPreparedPacketClass();

        _position = 0;
        _limit = _capacity;
    }

    public void reset(Class<?> packetClass) {
        Objects.requireNonNull(packetClass, "packetClass");

        if (_buf != null) {
            throw new IllegalStateException(
                    "Assemble still owns a backing buffer. detach() or releaseResources() was not called.");
        }

        _packetClass = packetClass;

        final PacketSizeState state;
        if (packetClass == _preparedPacketClass
                && _preparedPacketSizeState != null) {

            state = _preparedPacketSizeState;
        } else {
            state = packetSizeStateCached(packetClass);
        }

        clearPreparedPacketClass();
        _packetSizeState = state;

        final ByteBuffer armed =
                _armedBuf;

        final int armedCapacity =
                _armedCapacity;

        if (armed == null
                || armedCapacity <= 0) {

            clearArm();

            throw new IllegalStateException(
                    "Assemble reset without registered SEND backing.");
        }

        _buf = armed;
        _base = _armedBase;
        _capacity = armedCapacity;
        _external = true;

        _buf.limit(_base + _capacity);
        _buf.position(_base);

        clearArm();

        _position = 0;
        _limit = _capacity;
    }

    public void armExternal(
            ByteBuffer buffer,
            int base,
            int capacity) {

        Objects.requireNonNull(
                buffer,
                "buffer");

        if (_buf != null) {
            throw new IllegalStateException(
                    "Assemble already owns an active backing buffer.");
        }

        if (base < 0
                || capacity <= 0
                || base > buffer.capacity()
                || capacity
                        > buffer.capacity() - base) {

            throw new IllegalArgumentException(
                    "Invalid external region: base="
                            + base
                            + ", capacity="
                            + capacity
                            + ", bufferCapacity="
                            + buffer.capacity());
        }

        _armedBuf = buffer;
        _armedBase = base;
        _armedCapacity = capacity;
    }

    private void clearArm() {
        _armedBuf = null;
        _armedBase = 0;
        _armedCapacity = 0;
    }

    public void detach() {
        recordPacketSize();

        _buf = null;
        _base = 0;
        _capacity = 0;
        _external = false;

        clearArm();
        clearPreparedPacketClass();

        _packetClass = null;
        _packetSizeState = null;
        _position = 0;
        _limit = 0;
    }

    public boolean isAttached() {
        return _buf != null;
    }

    public boolean isExternalBacking() {
        return _buf != null
                && _external;
    }

    public boolean isExternalBacking(
            ByteBuffer expected) {

        return _buf != null
                && _external
                && _buf == expected;
    }

    public int baseOffset() {
        return _base;
    }

    public int capacity() {
        return _capacity;
    }

    private void recordPacketSize() {
        recordCompletedPacketSize(_limit);
    }

    private void ensureSize(int required) {
        if (required <= _capacity) {
            return;
        }

        ensureSizeSlow(required);
    }

    private void ensureSizeSlow(int required) {
        if (_buf == null) {
            throw new IllegalStateException(
                    "Assemble is not initialized. reset() required.");
        }
        recordOverflowSize(required);

        throw REGISTERED_CAPACITY_EXCEEDED;
    }

    private int writeMs949Direct(String text, int trailingBytes) {
        final int start = _position;
        if (text.length() > MAX_RETAINED_STRING_CHARS) {
            final byte[] bytes = text.getBytes(MS949);
            ensureSize(start + bytes.length + trailingBytes);
            writeBytes(bytes, 0, bytes.length);
            return bytes.length;
        }
        final StringCodec codec = STRING_CODEC.get();

        if ((long) start + ((long) text.length() << 1) + trailingBytes > _capacity) {
            final int actualBytes = encodeMs949Scratch(text, codec);
            ensureSize(start + actualBytes + trailingBytes);
            _buf.limit(_base + _capacity);
            _buf.position(_base + start);
            _buf.put(codec.bytes, 0, actualBytes);
            _position = start + actualBytes;
            return actualBytes;
        }

        final CharBuffer chars = codec.prepareChars(text);
        _buf.limit(_base + _capacity);
        _buf.position(_base + start);

        final CharsetEncoder encoder = codec.ms949;
        encoder.reset();

        CoderResult result = encoder.encode(chars, _buf, true);
        if (!result.isUnderflow()) {
            throw new IllegalStateException("MS949 encode failed: " + result);
        }

        result = encoder.flush(_buf);
        if (!result.isUnderflow()) {
            throw new IllegalStateException("MS949 flush failed: " + result);
        }

        _position = _buf.position() - _base;
        return _position - start;
    }

    private static int encodeMs949Scratch(String text, StringCodec codec) {
        final CharBuffer chars = codec.prepareChars(text);
        final int maxBytes = text.length() << 1;
        final ByteBuffer target = codec.prepareBytes(maxBytes);

        final CharsetEncoder encoder = codec.ms949;
        encoder.reset();

        CoderResult result = encoder.encode(chars, target, true);
        if (!result.isUnderflow()) {
            throw new IllegalStateException("MS949 encode failed: " + result);
        }

        result = encoder.flush(target);
        if (!result.isUnderflow()) {
            throw new IllegalStateException("MS949 flush failed: " + result);
        }

        return target.position();
    }

    public static int GetStringSize(String text) {
        if (text == null || text.isEmpty()) return 1;
        if (text.length() > MAX_RETAINED_STRING_CHARS) return text.getBytes(MS949).length + 1;
        return encodeMs949Scratch(text, STRING_CODEC.get()) + 1;
    }

    public void writeByte(byte value) {
        final int position = _position;

        try {
            _buf.put(_base + position, value);
        } catch (IndexOutOfBoundsException e) {
            ensureSizeSlow(position + 1);
            throw e;
        }

        _position = position + 1;
    }

    public void writeByte(int value) { writeByte((byte) value); }
    public void writeByte(boolean value) { writeByte((byte) (value ? 1 : 0)); }

    public void writeShort(short value) {
        final int position = _position;

        try {
            _buf.putShort(_base + position, value);
        } catch (IndexOutOfBoundsException e) {
            ensureSizeSlow(position + 2);
            throw e;
        }

        _position = position + 2;
    }

    public void writeShort(int value) { writeShort((short) value); }
    public void writeShort(boolean value) { writeShort((short) (value ? 1 : 0)); }

    public void writeInt(int value) {
        final int position = _position;

        try {
            _buf.putInt(_base + position, value);
        } catch (IndexOutOfBoundsException e) {
            ensureSizeSlow(position + 4);
            throw e;
        }

        _position = position + 4;
    }

    public void writeInt(boolean value) { writeInt(value ? 1 : 0); }

    public void writeLong(long value) {
        final int position = _position;

        try {
            _buf.putLong(_base + position, value);
        } catch (IndexOutOfBoundsException e) {
            ensureSizeSlow(position + 8);
            throw e;
        }

        _position = position + 8;
    }

    public void writeFloat(float value) { writeInt(Float.floatToRawIntBits(value)); }
    public void writeDouble(double value) { writeLong(Double.doubleToRawLongBits(value)); }
    public void writeChar(char value) { writeShort((short) value); }

    public void writeC(int value) { writeByte((byte) value); }
    public void writeH(int value) { writeShort((short) value); }
    public void writeD(int value) { writeInt(value); }
    public void writeL(long value) { writeLong(value); }
    public void writeF(double value) { writeDouble(value); }
    public void writeP(int value) { writeByte((byte) value); }
    public void writeB(boolean b) { writeC(b ? 0x01 : 0x00); }
    public void writeB(Object o) { writeC(o != null ? 0x01 : 0x00); }

    public void writeBytes(byte... value) {
        if (value == null || value.length == 0) return;
        writeBytes(value, 0, value.length);
    }

    public void writeBytes(byte[] value, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, value.length);
        ensureSize(_position + length);
        _buf.limit(_base + _capacity);
        _buf.position(_base + _position);
        _buf.put(value, offset, length);
        _position += length;
    }

    public int writeVarintPrefixedMs949(String text) {
        final int start = _position;
        final byte[] bytes;
        final int length;
        if (text.length() > MAX_RETAINED_STRING_CHARS) {
            bytes = text.getBytes(MS949);
            length = bytes.length;
        } else {
            final StringCodec codec = STRING_CODEC.get();
            length = encodeMs949Scratch(text, codec);
            bytes = codec.bytes;
        }
        ensureSize(start + size7B(length) + length);
        writeBit(length);
        writeBytes(bytes, 0, length);
        return _position - start;
    }

    public void writeFixedMs949(String text, int width) {
        if (width < 0) throw new IllegalArgumentException("Negative string field width");
        ensureSize(_position + width);
        if (width > 0 && text != null && !text.isEmpty()) {
            final byte[] bytes;
            final int length;
            if (text.length() > MAX_RETAINED_STRING_CHARS) {
                bytes = text.getBytes(MS949);
                length = bytes.length;
            } else {
                final StringCodec codec = STRING_CODEC.get();
                length = encodeMs949Scratch(text, codec);
                bytes = codec.bytes;
            }
            final int written = Math.min(width, length);
            writeBytes(bytes, 0, written);
            width -= written;
        }
        while (width > 0) {
            final int chunk = Math.min(width, ZERO_PADDING.length);
            writeBytes(ZERO_PADDING, 0, chunk);
            width -= chunk;
        }
    }

    public void writeByte(byte[] text) {
        if (text != null && text.length > 0) {
            writeBytes(text);
        }
    }

    public void writeS(String text) {
        if (text != null && !text.isEmpty()) {
            writeMs949Direct(text, 1);
        }
        writeByte(0);
    }

    public void writeS2(String text) {
        if (text == null || text.isEmpty()) {
            writeByte(0);
            return;
        }

        final int lengthIndex = _position;
        writeByte(0);

        final int dataStart = _position;
        writeMs949Direct(text, 0);

        final int encodedLength = _position - dataStart;

        if (encodedLength > 0xFF) {
            throw new IllegalStateException(
                    "writeS2 overflow: encoded=" + encodedLength
                            + " (max 255)");
        }

        _buf.put(_base + lengthIndex, (byte) encodedLength);
    }

    public void writeSU16(String text) {
        if (text != null && !text.isEmpty()) {
            final int length = text.length();

            ensureSize(_position + (length << 1) + 2);

            for (int i = 0; i < length; i++) {
                _buf.putChar(_base + _position, text.charAt(i));
                _position += 2;
            }
        } else {
            ensureSize(_position + 2);
        }

        _buf.putShort(_base + _position, (short) 0);
        _position += 2;
    }

    public void writeSS(String text) {
        if (text != null && !text.isEmpty()) {
            final byte[] bytes;
            final int encodedLength;
            if (text.length() > MAX_RETAINED_STRING_CHARS) {
                bytes = text.getBytes(MS949);
                encodedLength = bytes.length;
            } else {
                final StringCodec codec = STRING_CODEC.get();
                encodedLength = encodeMs949Scratch(text, codec);
                bytes = codec.bytes;
            }

            ensureSize(_position + (encodedLength << 1) + 2);

            int i = 0;
            while (i < encodedLength) {
                final byte first = bytes[i];

                final int lead = first & 0xff;
                if (lead >= 0x81 && lead <= 0xfe && i + 1 < encodedLength
                        && ((bytes[i + 1] & 0xff) >= 0x41)
                        && ((bytes[i + 1] & 0xff) <= 0xfe)
                        && ((bytes[i + 1] & 0xff) <= 0x5a
                            || ((bytes[i + 1] & 0xff) >= 0x61
                                && (bytes[i + 1] & 0xff) <= 0x7a)
                            || (bytes[i + 1] & 0xff) >= 0x81)) {
                    _buf.put(_base + _position++, bytes[i + 1]);
                    _buf.put(_base + _position++, first);
                    i += 2;
                } else {
                    _buf.put(_base + _position++, first);
                    _buf.put(_base + _position++, (byte) 0);
                    i++;
                }
            }
        } else {
            ensureSize(_position + 2);
        }

        _buf.putShort(_base + _position, (short) 0);
        _position += 2;
    }

    public void writeK(int value) {
        final int valueK = value / 128;

        if (valueK == 0) {
            writeByte(value);
        } else if (valueK <= 127) {
            writeByte((value & 0x7f) + 128);
            writeByte(valueK);
        } else if (valueK <= 16383) {
            writeByte((value & 0x7f) + 128);
            writeByte((valueK & 0x7f) + 128);
            writeByte(valueK / 128);
        } else if (valueK <= 2097151) {
            writeByte((value & 0x7f) + 128);
            writeByte((valueK & 0x7f) + 128);
            writeByte(((valueK / 128) & 0x7f) + 128);
            writeByte(valueK / 16384);
        } else {
            writeByte((value & 0x7f) + 128);
            writeByte((valueK & 0x7f) + 128);
            writeByte(((valueK / 128) & 0x7f) + 128);
            writeByte(((valueK / 16384) & 0x7f) + 128);
            writeByte(valueK / 2097152);
        }
    }

    public void write4bit(int value) {
        if (value <= 127) {
            writeByte(value & 0x7F);
        } else if (value <= 16383) {
            writeByte((value & 0x7F) | 0x80);
            writeByte((value >> 7) & 0x7F);
        } else if (value <= 2097151) {
            writeByte((value & 0x7F) | 0x80);
            writeByte(((value >> 7) & 0x7F) | 0x80);
            writeByte((value >> 14) & 0x7F);
        } else if (value <= 268435455) {
            writeByte((value & 0x7F) | 0x80);
            writeByte(((value >> 7) & 0x7F) | 0x80);
            writeByte(((value >> 14) & 0x7F) | 0x80);
            writeByte(((value >> 21) & 0x7F) | 0x80);
            writeByte((value >> 28) & 0x7F);
        } else if ((long) value <= 34359738367L) {
            writeByte((value & 0x7F) | 0x80);
            writeByte(((value >> 7) & 0x7F) | 0x80);
            writeByte(((value >> 14) & 0x7F) | 0x80);
            writeByte(((value >> 21) & 0x7F) | 0x80);
            writeByte((value >> 28) & 0x7F);
        }
    }

    public int size7B(int obj) {
        if (obj < 0) return 10;
        if (obj < (1 << 7)) return 1;
        if (obj < (1 << 14)) return 2;
        if (obj < (1 << 21)) return 3;
        if (obj < (1 << 28)) return 4;
        return 5;
    }

    public void writeBit(long value) {
        if (value < 0L) {
            value &= 0xFFFFFFFFL;
        }

        while ((value & ~0x7FL) != 0L) {
            writeByte((int) (value & 0x7F) | 0x80);
            value >>>= 7;
        }
        writeByte((int) value & 0x7F);
    }

    public void writePoint(int x, int y) {
        int pt = (y << 16) & 0xffff0000;
        pt |= (x & 0x0000ffff);
        writeBit(pt);
    }

    public int bitlengh(int obj) {
        return size7B(obj);
    }

    public void write7B(long value) {
        while ((value & ~0x7FL) != 0) {
            writeByte((int) (value & 0x7F) | 0x80);
            value >>>= 7;
        }
        writeByte((int) value & 0x7F);
    }

    public void writeByte(int index, byte value) {
        ensureSize(index + 1);
        _buf.put(_base + index, value);
    }

    public void writeShort(int index, short value) {
        ensureSize(index + 2);
        _buf.putShort(_base + index, value);
    }

    public void writeInt(int index, int value) {
        ensureSize(index + 4);
        _buf.putInt(_base + index, value);
    }

    public byte readByte(int index) { return _buf.get(_base + index); }
    public short readShort(int index) { return _buf.getShort(_base + index); }
    public int readInt(int index) { return _buf.getInt(_base + index); }

    public void expandExternalForPacking(int capacity) {
        if (!_external || _buf == null || capacity < _capacity
                || capacity > _buf.capacity() - _base)
            throw new IllegalStateException("invalid external SEND pack capacity");
        _capacity = capacity;
        _buf.limit(_base + capacity);
    }

    public int position() { return _position; }
    public void position(int pos) { _position = pos; }
    public int limit() { return _limit; }

    public void limit(int newLimit) {
        ensureSize(newLimit);
        _limit = newLimit;
    }

    public void sealToPosition() { _limit = _position; }

    public void notePacketSize() { recordCompletedPacketSize(_position); }

    public void mark() { _limit = _position; }

    public void releaseResources() {
        _buf = null;
        _base = 0;
        _capacity = 0;
        _external = false;

        clearArm();
        clearPreparedPacketClass();

        _packetClass = null;
        _packetSizeState = null;
        _position = 0;
        _limit = 0;
    }

    public void beginDirect() {
        if (_buf != null) {
            throw new IllegalStateException(
                    "Assemble still owns a backing buffer.");
        }

        final ByteBuffer armed = _armedBuf;
        final int armedCapacity = _armedCapacity;

        if (armed == null || armedCapacity <= 0) {
            clearArm();
            clearPreparedPacketClass();
            throw new IllegalStateException(
                    "Assemble beginDirect without backing.");
        }

        _packetClass = null;
        _packetSizeState = null;

        _buf = armed;
        _base = _armedBase;
        _capacity = armedCapacity;
        _external = true;

        _buf.limit(_base + _capacity);
        _buf.position(_base);

        clearArm();
        clearPreparedPacketClass();

        _position = 0;
        _limit = _capacity;
    }

    public ByteBuffer getBuffer() { return _buf; }
}
