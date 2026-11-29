import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static java.lang.foreign.MemorySegment.NULL;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

public final class WinIocpEx32Smoke {
    private static final int BATCH = 32, ENTRY_SIZE = 32, OVERLAPPED_SIZE = 32;
    private static final int WAIT_TIMEOUT = 258, WSA_IO_PENDING = 997;
    private static final int STATUS_CANCELLED = 0xc0000120;
    private static final int STATUS_CONNECTION_ABORTED = 0xc0000241;
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int SOL_SOCKET = 0xffff, SO_SNDBUF = 0x1001, SO_UPDATE_ACCEPT_CONTEXT = 0x700b;
    private static final int SIO_GET_EXTENSION_FUNCTION_POINTER = 0xc8000006;
    private static final int ACCEPT_ADDRESS_LENGTH = 16 + 16;
    private static final long LISTENER_KEY = 0x100000001L, WAKE_KEY = 0x300000003L;
    private static final int CONNECTIONS = 128, PAYLOAD_SIZE = 16_391, SEND_LIMIT = 4_096;
    private static final int STALLED_WRITE_SIZE = 8 * 1024 * 1024;

    private final Arena arena = Arena.ofConfined();
    private final WinIocpCore.Native api = new WinIocpCore.Native(arena);
    private final MemorySegment error = arena.allocate(api.state);
    private final MemorySegment entries = arena.allocate(BATCH * ENTRY_SIZE, 8);
    private final MemorySegment count = arena.allocate(JAVA_INT);
    private final MemorySegment addressBuffer = arena.allocate(2 * ACCEPT_ADDRESS_LENGTH, 8);
    private final MemorySegment payload = arena.allocate(PAYLOAD_SIZE, 8);
    private final MemorySegment readBuffer = arena.allocate(256, 8);
    private final MemorySegment acceptOvl = arena.allocate(OVERLAPPED_SIZE, 8);
    private final MemorySegment readOvl = arena.allocate(OVERLAPPED_SIZE, 8);
    private final MemorySegment writeOvl = arena.allocate(OVERLAPPED_SIZE, 8);
    private final MemorySegment readWsaBuf = arena.allocate(16, 8);
    private final MemorySegment writeWsaBuf = arena.allocate(16, 8);
    private final MemorySegment flags = arena.allocate(JAVA_INT);
    private final MemorySegment length = arena.allocate(JAVA_INT);
    private final MemorySegment listenerOption = arena.allocate(JAVA_LONG);
    private final MethodHandle getEx, wsaIoctl;
    private final Map<Long, Submission> outstanding = new HashMap<>();
    private final ArrayDeque<Completion> ready = new ArrayDeque<>();
    private MemorySegment port;
    private MethodHandle acceptEx;
    private int immediate, queued, succeeded, cancelled, nativeShortWrites, sends, forcedSendSegments;
    private int aborted, mixedBatches;

    private record Submission(long key, MemorySegment overlapped) {}
    private record Completion(long key, long pointer, int bytes, int status) {}

    private WinIocpEx32Smoke() {
        var k32 = SymbolLookup.libraryLookup("Kernel32.dll", arena);
        var winsock = SymbolLookup.libraryLookup("Ws2_32.dll", arena);
        getEx = captured(k32, "GetQueuedCompletionStatusEx", "GetLastError",
                ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT);
        wsaIoctl = captured(winsock, "WSAIoctl", "WSAGetLastError",
                JAVA_LONG, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
    }

    public static void main(String[] args) throws Throwable {
        testSendCursor();
        if (args.length == 1 && "--cursor-only".equals(args[0])) return;
        new WinIocpEx32Smoke().run();
    }

    private void run() throws Throwable {
        // Keep native memory alive on assertion failure. The process exits with the pending I/O.
        var startupData = arena.allocate(512, 8);
        int startup = (int) api.startup.invokeExact(0x0202, startupData);
        check(startup == 0, "WSAStartup failed: " + startup);
        port = (MemorySegment) api.iocp.invokeExact(error, MemorySegment.ofAddress(-1), NULL, 0L, 1);
        check(port.address() != 0, "CreateIoCompletionPort failed: " + api.winError(error));

        long listener = newSocket();
        int localPort = listen(listener);
        associate(listener, LISTENER_KEY);
        acceptEx = resolveAcceptEx(listener);
        testBatchLimit();
        for (int round = 0; round < CONNECTIONS; round++) {
            testConnection(listener, localPort, round);
        }
        testPendingWriteClose(listener, localPort);

        long orphan = newSocket();
        postAccept(listener, orphan);
        api.closeSocket(error, listener);
        expectCancelled(LISTENER_KEY, acceptOvl);
        api.closeSocket(error, orphan);
        checkIdle();
        check(immediate > 0 && queued > 0, "Both synchronous and pending submissions must be observed");
        check(cancelled + aborted == CONNECTIONS / 2 + 3, "Wrong number of close completions");
        check(immediate + queued == succeeded + cancelled + aborted, "Submission/completion totals differ");
        check(forcedSendSegments == CONNECTIONS, "Segmented sends were not exercised on every connection");
        check(mixedBatches > 0, "No batch contained both a native and a posted completion");
        api.closeHandle(port);
        check((int) api.cleanup.invokeExact() == 0, "WSACleanup failed");
        arena.close();
        check(!payload.scope().isAlive(), "Native buffers still live after closing the arena");
        System.out.printf("PASS connections=%d sends=%d nativeShortWrites=%d immediate=%d pending=%d "
                        + "successfulCompletions=%d statusCancelled=%d statusConnectionAborted=%d "
                        + "mixedBatches=%d arenaClosed=true%n",
                CONNECTIONS, sends, nativeShortWrites, immediate, queued, succeeded, cancelled, aborted, mixedBatches);
    }

    private long newSocket() throws Throwable {
        long socket = (long) api.socket.invokeExact(error, 2, 1, 6, NULL, 0, 1);
        check(socket != -1, "WSASocketW failed: " + api.wsaError(error));
        return socket;
    }

    private int listen(long listener) throws Throwable {
        var address = arena.allocate(16, 4);
        address.set(JAVA_SHORT, 0, (short) 2);
        address.set(JAVA_BYTE, 4, (byte) 127);
        address.set(JAVA_BYTE, 7, (byte) 1);
        wsa((int) api.bind.invokeExact(error, listener, address, 16), "bind");
        length.set(JAVA_INT, 0, 16);
        wsa((int) api.getsockname.invokeExact(error, listener, address, length), "getsockname");
        wsa((int) api.listen.invokeExact(error, listener, 32), "listen");
        return Short.toUnsignedInt(address.get(JAVA_SHORT.withOrder(ByteOrder.BIG_ENDIAN), 2));
    }

    private void associate(long socket, long key) throws Throwable {
        var result = (MemorySegment) api.iocp.invokeExact(error, MemorySegment.ofAddress(socket), port, key, 0);
        check(result.address() == port.address(), "Associate socket with port failed: " + api.winError(error));
    }

    private MethodHandle resolveAcceptEx(long listener) throws Throwable {
        var guid = arena.allocate(16, 4);
        guid.set(JAVA_INT, 0, 0xb5367df1);
        guid.set(JAVA_SHORT, 4, (short) 0xcbac);
        guid.set(JAVA_SHORT, 6, (short) 0x11cf);
        MemorySegment.copy(MemorySegment.ofArray(new byte[] {
                (byte) 0x95, (byte) 0xca, 0, (byte) 0x80, 0x5f, 0x48, (byte) 0xa1, (byte) 0x92
        }), 0, guid, 8, 8);
        var pointer = arena.allocate(ADDRESS);
        wsa((int) wsaIoctl.invokeExact(error, listener, SIO_GET_EXTENSION_FUNCTION_POINTER,
                guid, 16, pointer, 8, length, NULL, NULL), "WSAIoctl(AcceptEx)");
        var target = pointer.get(ADDRESS, 0);
        check(target.address() != 0 && length.get(JAVA_INT, 0) == 8, "Invalid AcceptEx pointer");
        return Linker.nativeLinker().downcallHandle(target, FunctionDescriptor.of(JAVA_INT,
                        JAVA_LONG, JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS),
                Linker.Option.captureCallState("WSAGetLastError"));
    }

    private void testBatchLimit() throws Throwable {
        for (int index = 0; index < 40; index++) postWake(index);
        check(poll(CONNECT_TIMEOUT_MS) == BATCH, "Expected the first batch to fill all 32 entries");
        for (int index = 0; index < BATCH; index++) expectWake(index);
        check(poll(CONNECT_TIMEOUT_MS) == 8, "Expected 8 entries after the first full batch");
        for (int index = BATCH; index < 40; index++) expectWake(index);
        checkIdle();
        System.out.println("PASS batch-cap=32 queued-packets=40 dequeued=32+8");
    }

    private void testConnection(long listener, int localPort, int round) throws Throwable {
        long server = newSocket();
        long clientKey = 0x200000000L + round;
        postAccept(listener, server);
        try (var client = new Socket()) {
            client.connect(new InetSocketAddress("127.0.0.1", localPort), CONNECT_TIMEOUT_MS);
            client.setSoTimeout(CONNECT_TIMEOUT_MS);
            finishAccept(listener, server, clientKey);

            postRead(server, clientKey);
            client.getOutputStream().write(round);
            expect(clientKey, readOvl, 1, 0);
            check(Byte.toUnsignedInt(readBuffer.get(JAVA_BYTE, 0)) == round, "Received byte mismatch");

            var expected = new byte[PAYLOAD_SIZE];
            for (int index = 0; index < expected.length; index++) expected[index] = (byte) (index * 31 + round);
            MemorySegment.copy(MemorySegment.ofArray(expected), 0, payload, 0, expected.length);
            int operations = sendPayload(server, clientKey, mixedBatches == 0);
            if (operations > 1) forcedSendSegments++;
            check(Arrays.equals(client.getInputStream().readNBytes(PAYLOAD_SIZE), expected), "Sent bytes mismatch");

            postRead(server, clientKey);
            if ((round & 1) == 0) {
                api.closeSocket(error, server);
                expectCancelled(clientKey, readOvl);
            } else {
                client.shutdownOutput();
                expect(clientKey, readOvl, 0, 0);
                api.closeSocket(error, server);
            }
        }
        // The next connection reuses all three OVERLAPPED addresses and both traffic buffers.
        checkIdle();
    }

    private void testPendingWriteClose(long listener, int localPort) throws Throwable {
        long server = newSocket();
        long key = 0x200000000L + CONNECTIONS;
        postAccept(listener, server);
        try (var client = new Socket()) {
            client.setReceiveBufferSize(4_096);
            client.connect(new InetSocketAddress("127.0.0.1", localPort), CONNECT_TIMEOUT_MS);
            finishAccept(listener, server, key);
            length.set(JAVA_INT, 0, 0);
            wsa((int) api.setsockopt.invokeExact(error, server, SOL_SOCKET, SO_SNDBUF,
                    length, 4), "setsockopt(SO_SNDBUF)");

            // Leave both operations pending: the peer neither sends nor consumes the large write.
            postRead(server, key);
            postWrite(server, key, arena.allocate(STALLED_WRITE_SIZE, 8));
            check(poll(25) == 0 && outstanding.size() == 2, "Expected pending read and write before close");
            api.closeSocket(error, server);
            var first = next();
            var second = next();
            var read = first.pointer() == readOvl.address() ? first : second;
            var write = first.pointer() == writeOvl.address() ? first : second;
            check(read.key() == key && read.pointer() == readOvl.address() && read.bytes() == 0,
                    "Unexpected read completion during close: " + read);
            check(write.key() == key && write.pointer() == writeOvl.address()
                            && write.bytes() >= 0 && write.bytes() <= STALLED_WRITE_SIZE,
                    "Unexpected write completion during close: " + write);
            recordCloseStatus(read.status());
            recordCloseStatus(write.status());
            checkIdle();
            System.out.printf("PASS stalled-write-request=%d write-completion-bytes=%d "
                            + "read-close-status=0x%08x write-close-status=0x%08x%n",
                    STALLED_WRITE_SIZE, write.bytes(), read.status(), write.status());
        }
    }

    private int sendPayload(long socket, long key, boolean mixWake) throws Throwable {
        int operations = 0;
        int sent = 0;
        while (sent < PAYLOAD_SIZE) {
            int lengthToSend = Math.min(SEND_LIMIT, PAYLOAD_SIZE - sent);
            // A queued wake can share the native write batch without using an OVERLAPPED pointer.
            if (mixWake && sent == 0) postWake(42);
            postWrite(socket, key, payload.asSlice(sent, lengthToSend));
            if (mixWake && sent == 0) expectWake(42);
            int bytes = expect(key, writeOvl, -1, 0).bytes();
            sent = advance(sent, lengthToSend, bytes);
            if (bytes < lengthToSend) nativeShortWrites++;
            operations++;
            sends++;
        }
        return operations;
    }

    private void postAccept(long listener, long server) throws Throwable {
        prepare(acceptOvl);
        int result = (int) acceptEx.invokeExact(error, listener, server, addressBuffer, 0,
                ACCEPT_ADDRESS_LENGTH, ACCEPT_ADDRESS_LENGTH, length, acceptOvl);
        submit(LISTENER_KEY, acceptOvl, result != 0);
    }

    private void finishAccept(long listener, long server, long key) throws Throwable {
        expect(LISTENER_KEY, acceptOvl, 0, 0);
        listenerOption.set(JAVA_LONG, 0, listener);
        wsa((int) api.setsockopt.invokeExact(error, server, SOL_SOCKET, SO_UPDATE_ACCEPT_CONTEXT,
                listenerOption, 8), "setsockopt(SO_UPDATE_ACCEPT_CONTEXT)");
        associate(server, key);
    }

    private void postRead(long socket, long key) throws Throwable {
        prepare(readOvl);
        flags.set(JAVA_INT, 0, 0);
        setBuffer(readWsaBuf, readBuffer);
        int result = (int) api.recv.invokeExact(error, socket, readWsaBuf, 1, NULL, flags, readOvl, NULL);
        submit(key, readOvl, result == 0);
    }

    private void postWrite(long socket, long key, MemorySegment data) throws Throwable {
        prepare(writeOvl);
        setBuffer(writeWsaBuf, data);
        int result = (int) api.send.invokeExact(error, socket, writeWsaBuf, 1, NULL, 0, writeOvl, NULL);
        submit(key, writeOvl, result == 0);
    }

    private static void setBuffer(MemorySegment wsabuf, MemorySegment buffer) {
        wsabuf.set(JAVA_INT, 0, Math.toIntExact(buffer.byteSize()));
        wsabuf.set(ADDRESS, 8, buffer);
    }

    private void prepare(MemorySegment overlapped) {
        check(!outstanding.containsKey(overlapped.address()), "OVERLAPPED still submitted");
        check(ready.isEmpty(), "A completion is still unconsumed");
        overlapped.fill((byte) 0);
    }

    private void submit(long key, MemorySegment overlapped, boolean completedImmediately) {
        if (completedImmediately) {
            immediate++;
        } else {
            int code = api.wsaError(error);
            check(code == WSA_IO_PENDING, "Overlapped submission failed: " + code);
            queued++;
        }
        outstanding.put(overlapped.address(), new Submission(key, overlapped));
    }

    private void postWake(int value) throws Throwable {
        int posted = (int) api.wake.invokeExact(error, port, value, WAKE_KEY, NULL);
        check(posted != 0, "PostQueuedCompletionStatus failed: " + api.winError(error));
    }

    private int poll(int timeout) throws Throwable {
        int result = (int) getEx.invokeExact(error, port, entries, BATCH, count, timeout, 0);
        if (result == 0) {
            int code = api.winError(error);
            check(code == WAIT_TIMEOUT, "GetQueuedCompletionStatusEx failed: " + code);
            return 0;
        }
        int size = count.get(JAVA_INT, 0);
        check(size > 0 && size <= BATCH, "Invalid Ex32 batch size: " + size);
        boolean foundWake = false;
        boolean foundNative = false;
        for (int index = 0; index < size; index++) {
            long offset = (long) index * ENTRY_SIZE;
            long key = entries.get(JAVA_LONG, offset);
            long pointer = entries.get(ADDRESS, offset + 8).address();
            int bytes = entries.get(JAVA_INT, offset + 24);
            int status = 0;
            if (pointer != 0) {
                var submission = outstanding.remove(pointer);
                check(submission != null && submission.key() == key, "Unexpected native completion: " + key);
                // Read the operation's status, not the reserved OVERLAPPED_ENTRY.Internal field.
                status = (int) submission.overlapped().get(JAVA_LONG, 0);
                if (status == 0) succeeded++;
                foundNative = true;
            } else {
                check(key == WAKE_KEY, "Unexpected completion with a null OVERLAPPED");
                foundWake = true;
            }
            ready.add(new Completion(key, pointer, bytes, status));
        }
        if (foundWake && foundNative) mixedBatches++;
        return size;
    }

    private Completion next() throws Throwable {
        if (ready.isEmpty()) check(poll(CONNECT_TIMEOUT_MS) > 0, "Timed out waiting for a completion");
        return ready.remove();
    }

    private void expectWake(int value) throws Throwable {
        var completion = next();
        check(completion.key() == WAKE_KEY && completion.pointer() == 0 && completion.bytes() == value,
                "Unexpected wake completion: " + completion);
    }

    private Completion expect(long key, MemorySegment overlapped, int bytes, int status) throws Throwable {
        var completion = expectOperation(key, overlapped, bytes);
        check(completion.status() == status, "Unexpected status 0x" + Integer.toHexString(completion.status())
                + "; expected 0x" + Integer.toHexString(status));
        return completion;
    }

    private void expectCancelled(long key, MemorySegment overlapped) throws Throwable {
        recordCloseStatus(expectOperation(key, overlapped, 0).status());
    }

    private void recordCloseStatus(int status) {
        // A socket closed with an outstanding operation can complete with either status.
        switch (status) {
            case STATUS_CANCELLED -> cancelled++;
            case STATUS_CONNECTION_ABORTED -> aborted++;
            default -> throw new IllegalStateException("Unexpected close status 0x" + Integer.toHexString(status));
        }
    }

    private Completion expectOperation(long key, MemorySegment overlapped, int bytes) throws Throwable {
        var completion = next();
        check(completion.key() == key && completion.pointer() == overlapped.address()
                        && (bytes < 0 || completion.bytes() == bytes),
                "Unexpected completion " + completion + "; expected key=" + key + " bytes=" + bytes);
        return completion;
    }

    private void checkIdle() throws Throwable {
        check(outstanding.isEmpty() && ready.isEmpty(), "Completions remain unconsumed");
        check(poll(0) == 0, "Unexpected duplicate or stale completion");
    }

    private void wsa(int result, String name) {
        check(result == 0, name + " failed: " + api.wsaError(error));
    }

    private static int advance(int sent, int requested, int completed) {
        check(completed > 0 && completed <= requested, "Invalid send completion size: " + completed);
        return sent + completed;
    }

    private static void testSendCursor() {
        int sent = advance(0, 8, 3);
        check(sent == 3 && advance(sent, 8 - sent, 5) == 8, "Short-send cursor advanced incorrectly");
        for (int invalid : new int[] { -1, 0, 9 }) {
            try {
                advance(0, 8, invalid);
            } catch (IllegalStateException expected) {
                continue;
            }
            throw new IllegalStateException("Accepted invalid completion size: " + invalid);
        }
        System.out.println("PASS injected-short-send=3+5 rejected-byte-counts=-1,0,9");
    }

    private static MethodHandle captured(SymbolLookup library, String name, String errorName, MemoryLayout... args) {
        return Linker.nativeLinker().downcallHandle(library.find(name).orElseThrow(),
                FunctionDescriptor.of(JAVA_INT, args), Linker.Option.captureCallState(errorName));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
