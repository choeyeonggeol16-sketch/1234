package l1j.server.server.model.network.core.transport.selector;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;

import static java.lang.foreign.MemorySegment.NULL;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/** Windows x64 completion ports for the actual CIO connection owners. */
final class CIOCP implements AutoCloseable {
    private static final int AF_INET = 2, WSA_IO_PENDING = 997, WAIT_TIMEOUT = 258;
    private static final int SOL_SOCKET = 0xffff, SO_UPDATE_ACCEPT_CONTEXT = 0x700b;
    private static final int ADDRESS_LENGTH = 32, ACCEPT_DEPTH = 8;
    private static final int ENTRY_LENGTH = 32, OVERLAPPED_LENGTH = 32, MAX_BATCH = 32;
    private static final int WSA_BUF_LENGTH = 16, GATHER_LIMIT = 8;
    private static final long INVALID_SOCKET = -1;
    private static final System.Logger LOG = System.getLogger(CIOCP.class.getName());

    private final Arena arena = Arena.ofShared();
    private final Native api;
    private final boolean singleDequeue;

    CIOCP(boolean singleDequeue) throws IOException {
        this.singleDequeue = singleDequeue;
        if (!System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")
                || !System.getProperty("os.arch").matches("(?i)amd64|x86_64")) {
            arena.close();
            throw new IOException("Java FFM IOCP requires Windows x64");
        }
        try (Arena scratch = Arena.ofConfined()) {
            api = new Native(arena);
            int status = (int) api.startup.invokeExact(0x0202, scratch.allocate(512, 8));
            if (status != 0) throw winError("WSAStartup", status);
        } catch (Throwable error) {
            arena.close();
            throw io(error);
        }
    }

    String dequeueApi() { return singleDequeue ? "GetQueuedCompletionStatus" : "GetQueuedCompletionStatusEx"; }

    Port openPort() throws IOException { return new Port(); }

    Listener listen(InetSocketAddress address, int backlog, Port port) throws IOException {
        return new Listener(address, backlog, port);
    }

    @Override public void close() throws IOException {
        try {
            int status = (int) api.cleanup.invokeExact();
            if (status != 0) throw new IOException("WSACleanup failed");
        } catch (Throwable error) { throw io(error); }
        finally { arena.close(); }
    }

    record Accepted(long socket, InetSocketAddress address) {}

    enum Kind { ACCEPT, READ, WRITE }

    static final class Operation {
        final Kind kind;
        final Object target;
        final MemorySegment overlapped;
        final MemorySegment buffers, scratch;
        final Long address;
        boolean busy, queued;
        int bytes, status, requested;
        long child = INVALID_SOCKET;

        Operation(Arena memory, Kind kind, Object target, int bufferCount) {
            this.kind = kind;
            this.target = target;
            overlapped = memory.allocate(OVERLAPPED_LENGTH, 8);
            buffers = kind == Kind.ACCEPT ? memory.allocate(2 * ADDRESS_LENGTH, 8)
                    : memory.allocate(bufferCount * WSA_BUF_LENGTH, 8);
            scratch = memory.allocate(JAVA_INT);
            address = overlapped.address();
        }

        void buffer(int index, ByteBuffer data) throws IOException {
            if (!data.isDirect()) throw new IOException("IOCP requires the CIO direct buffer pool");
            long offset = (long) index * WSA_BUF_LENGTH;
            buffers.set(JAVA_INT, offset, data.remaining());
            buffers.set(ADDRESS, offset + 8, MemorySegment.ofBuffer(data));
            requested += data.remaining();
        }

        void prepare() {
            if (busy || queued) throw new IllegalStateException("OVERLAPPED operation is still owned by IOCP");
            overlapped.fill((byte) 0);
            requested = 0;
        }
    }

    final class Port implements AutoCloseable {
        private final Arena memory = Arena.ofShared();
        private final MemorySegment handle, error, entries, count, singleKey, singleAddress;
        private final HashMap<Long, Operation> operations = new HashMap<>();
        private final ArrayDeque<Operation> completions = new ArrayDeque<>(MAX_BATCH);
        private boolean wakePosted;
        private boolean closed;
        private int pending;
        private long calls, operationCalls, operationPackets;

        Port() throws IOException {
            try {
                error = memory.allocate(api.state);
                entries = singleDequeue ? NULL : memory.allocate(MAX_BATCH * ENTRY_LENGTH, 8);
                count = memory.allocate(JAVA_INT);
                singleKey = singleDequeue ? memory.allocate(JAVA_LONG) : NULL;
                singleAddress = singleDequeue ? memory.allocate(JAVA_LONG) : NULL;
                handle = (MemorySegment) api.completionPort.invokeExact(error,
                        MemorySegment.ofAddress(-1), NULL, 0L, 1);
                if (handle.address() == 0) throw api.winFailure("CreateIoCompletionPort", error);
            } catch (Throwable error) {
                memory.close();
                throw io(error);
            }
        }

        void attach(long socket) throws Throwable {
            var result = (MemorySegment) api.completionPort.invokeExact(error, MemorySegment.ofAddress(socket),
                    handle, 1L, 0);
            if (result.address() != handle.address()) throw api.winFailure("Associate IOCP socket", error);
        }

        Peer attach(Accepted accepted, Object connection, int sendBuffer) throws IOException {
            return new Peer(this, accepted.socket(), connection, sendBuffer);
        }

        void discard(Accepted accepted) throws IOException {
            try { api.closeSocket(error, accepted.socket()); }
            catch (Throwable error) { throw io(error); }
        }

        void poll(int timeout) throws IOException {
            if (!completions.isEmpty()) return;
            try {
                if (singleDequeue) pollSingle(timeout);
                else pollBatch(timeout);
            } catch (Throwable error) { throw io(error); }
        }

        private void pollSingle(int timeout) throws Throwable {
            // Match the owner's 32-packet budget. Only the first call can block.
            for (int i = 0; i < MAX_BATCH; i++) {
                calls++;
                int result = (int) api.dequeueSingle.invokeExact(error, handle, count, singleKey,
                        singleAddress, i == 0 ? timeout : 0);
                long address = singleAddress.get(JAVA_LONG, 0);
                int failure = result == 0 ? api.winCode(error) : 0;
                if (result == 0 && address == 0) {
                    if (failure != WAIT_TIMEOUT) throw winError("GetQueuedCompletionStatus", failure);
                    return;
                }
                if (collect(singleKey.get(JAVA_LONG, 0), address, count.get(JAVA_INT, 0), failure))
                    operationCalls++;
            }
        }

        private void pollBatch(int timeout) throws Throwable {
            calls++;
            int result = (int) api.dequeueBatch.invokeExact(error, handle, entries, MAX_BATCH, count, timeout, 0);
            if (result == 0) {
                int code = api.winCode(error);
                if (code != WAIT_TIMEOUT) throw winError("GetQueuedCompletionStatusEx", code);
                return;
            }
            int size = count.get(JAVA_INT, 0);
            if (size < 1 || size > MAX_BATCH) throw new IOException("Invalid IOCP batch size: " + size);
            boolean hasOperation = false;
            for (int index = 0; index < size; index++) {
                long offset = (long) index * ENTRY_LENGTH;
                hasOperation |= collect(entries.get(JAVA_LONG, offset), entries.get(JAVA_LONG, offset + 8),
                        entries.get(JAVA_INT, offset + 24), 0);
            }
            if (hasOperation) operationCalls++;
        }

        private boolean collect(long key, long address, int bytes, int failure) throws IOException {
            if (address == 0 && key == 0 && failure == 0) {
                synchronized (this) { wakePosted = false; }
                return false;
            }
            Operation op = operations.get(address);
            if (key != 1 || op == null || !op.busy || op.queued)
                throw new IOException("Unexpected or stale IOCP operation " + address);
            op.bytes = bytes;
            // A failed dequeue can still carry a real operation and a nonzero byte count.
            int status = (int) op.overlapped.get(JAVA_LONG, 0);
            op.status = status != 0 ? status : failure;
            op.queued = true;
            completions.addLast(op);
            operationPackets++;
            return true;
        }

        boolean hasCompletions() { return !completions.isEmpty(); }
        boolean hasPending() { return pending != 0; }

        Operation take() {
            Operation operation = completions.pollFirst();
            if (operation != null) {
                operation.queued = operation.busy = false;
                pending--;
            }
            return operation;
        }

        void submitted(Operation operation) {
            operation.busy = true;
            pending++;
        }

        synchronized void wakeup() {
            if (closed || wakePosted) return;
            try {
                // A bounded await also provides a recovery path if this fails.
                wakePosted = (int) api.post.invokeExact(handle, 0, 0L, NULL) != 0;
            } catch (Throwable error) { throw new IllegalStateException("IOCP wake", error); }
        }

        @Override public synchronized void close() throws IOException {
            if (closed) return;
            if (!operations.isEmpty() || hasPending()) throw new IOException("IOCP operations are still live");
            try {
                if ((int) api.closeHandle.invokeExact(handle) == 0) throw new IOException("CloseHandle failed");
                closed = true;
                memory.close();
                LOG.log(System.Logger.Level.INFO, "FFM IOCP " + dequeueApi()
                        + " calls=" + calls + " operationCalls=" + operationCalls + " packets=" + operationPackets);
            } catch (Throwable error) { throw io(error); }
        }
    }

    final class Peer {
        private final Arena memory = Arena.ofShared();
        final Operation read, write;
        private final Port port;
        private final long handle;

        Peer(Port port, long handle, Object connection, int sendBuffer) throws IOException {
            this.port = port;
            this.handle = handle;
            try {
                api.setInt(port.error, handle, 6, 1, port.count, 1); // TCP_NODELAY
                if (sendBuffer > 0) api.setInt(port.error, handle, SOL_SOCKET, 0x1001, port.count, sendBuffer);
                port.attach(handle);
                read = new Operation(memory, Kind.READ, connection, 1);
                write = new Operation(memory, Kind.WRITE, connection, GATHER_LIMIT);
                port.operations.put(read.address, read);
                port.operations.put(write.address, write);
            } catch (Throwable error) {
                memory.close();
                throw io(error);
            }
        }

        void read(ByteBuffer target) throws IOException {
            read.prepare();
            read.buffer(0, target);
            read.scratch.set(JAVA_INT, 0, 0);
            try {
                int result = (int) api.recv.invokeExact(port.error, handle, read.buffers, 1,
                        NULL, read.scratch, read.overlapped, NULL);
                api.requireSubmitted("WSARecv", result == 0, port.error);
                port.submitted(read);
            } catch (Throwable error) { throw io(error); }
        }

        void write(ByteBuffer single, ByteBuffer[] gather, int offset, int count) throws IOException {
            write.prepare();
            int used = 0;
            if (single != null) {
                write.buffer(used++, single);
            } else {
                for (int i = offset; i < offset + count && used < GATHER_LIMIT; i++) {
                    if (gather[i].hasRemaining()) write.buffer(used++, gather[i]);
                }
            }
            if (used == 0) throw new IOException("Empty IOCP write");
            try {
                int result = (int) api.send.invokeExact(port.error, handle, write.buffers, used,
                        NULL, 0, write.overlapped, NULL);
                api.requireSubmitted("WSASend", result == 0, port.error);
                port.submitted(write);
            } catch (Throwable error) { throw io(error); }
        }

        void closeSocket(boolean graceful) throws IOException {
            try {
                if (graceful) {
                    int ignored = (int) api.shutdown.invokeExact(handle, 1); // SD_SEND
                }
                api.closeSocket(port.error, handle);
            } catch (Throwable error) { throw io(error); }
        }

        boolean idle() { return !read.busy && !write.busy; }

        void release() {
            if (!idle()) throw new IllegalStateException("Cannot release an active socket's OVERLAPPED");
            port.operations.remove(read.address);
            port.operations.remove(write.address);
            memory.close();
        }
    }

    final class Listener implements AutoCloseable {
        private final Port port;
        private final Arena memory = Arena.ofShared();
        private final MemorySegment error, sockaddr, length, listenerOption;
        private final Operation[] slots = new Operation[ACCEPT_DEPTH];
        private final long handle;
        private final MethodHandle acceptEx;
        final InetSocketAddress address;
        private volatile boolean open = true;

        Listener(InetSocketAddress bindAddress, int backlog, Port port) throws IOException {
            this.port = port;
            long created = INVALID_SOCKET;
            try {
                error = memory.allocate(api.state);
                sockaddr = memory.allocate(16, 4);
                length = memory.allocate(JAVA_INT);
                listenerOption = memory.allocate(JAVA_LONG);
                created = api.newSocket(error);
                handle = created;
                byte[] ipv4 = bindAddress.getAddress().getAddress();
                if (ipv4.length != 4) throw new IOException("IOCP experimental listener requires an IPv4 bind");
                sockaddr.set(JAVA_SHORT, 0, (short) AF_INET);
                sockaddr.set(JAVA_SHORT.withOrder(ByteOrder.BIG_ENDIAN), 2, (short) bindAddress.getPort());
                MemorySegment.copy(MemorySegment.ofArray(ipv4), 0, sockaddr, 4, 4);
                api.requireZero("bind", (int) api.bind.invokeExact(error, handle, sockaddr, 16), error);
                api.requireZero("listen", (int) api.listen.invokeExact(error, handle, backlog), error);
                length.set(JAVA_INT, 0, 16);
                api.requireZero("getsockname", (int) api.local.invokeExact(error, handle, sockaddr, length), error);
                address = decodeAddress();
                port.attach(handle);
                acceptEx = api.acceptEx(memory, error, handle, length);
                for (int i = 0; i < slots.length; i++) {
                    slots[i] = new Operation(memory, Kind.ACCEPT, this, 0);
                    port.operations.put(slots[i].address, slots[i]);
                }
            } catch (Throwable failure) {
                if (created != INVALID_SOCKET) {
                    try { api.closeSocket(port.error, created); }
                    catch (Throwable closeError) { failure.addSuppressed(closeError); }
                }
                for (var slot : slots) if (slot != null) port.operations.remove(slot.address);
                memory.close();
                throw io(failure);
            }
        }

        synchronized void start() throws IOException {
            try { for (var slot : slots) post(slot); }
            catch (Throwable error) { throw io(error); }
        }

        boolean isOpen() { return open; }

        synchronized Accepted accept(Operation slot) throws IOException {
            try {
                long child = slot.child;
                slot.child = INVALID_SOCKET;
                if (!open) {
                    api.closeSocket(error, child);
                    return null;
                }
                Accepted accepted = null;
                try {
                    if (slot.status == 0) {
                        listenerOption.set(JAVA_LONG, 0, handle);
                        int context = (int) api.setsockopt.invokeExact(error, child, SOL_SOCKET,
                                SO_UPDATE_ACCEPT_CONTEXT, listenerOption, 8);
                        length.set(JAVA_INT, 0, 16);
                        if (context == 0 && (int) api.remote.invokeExact(error, child, sockaddr, length) == 0)
                            accepted = new Accepted(child, decodeAddress());
                    }
                    post(slot);
                    return accepted;
                } catch (Throwable error) {
                    accepted = null;
                    throw error;
                } finally {
                    if (accepted == null) api.closeSocket(error, child);
                }
            } catch (Throwable error) { throw io(error); }
        }

        private void post(Operation slot) throws Throwable {
            slot.prepare();
            long child = api.newSocket(error);
            try {
                int result = (int) acceptEx.invokeExact(error, handle, child, slot.buffers, 0,
                        ADDRESS_LENGTH, ADDRESS_LENGTH, slot.scratch, slot.overlapped);
                api.requireSubmitted("AcceptEx", result != 0, error);
                slot.child = child;
                port.submitted(slot);
            } catch (Throwable error) {
                api.closeSocket(this.error, child);
                throw error;
            }
        }

        private InetSocketAddress decodeAddress() throws IOException {
            byte[] ipv4 = sockaddr.asSlice(4, 4).toArray(JAVA_BYTE);
            return new InetSocketAddress(InetAddress.getByAddress(ipv4),
                    Short.toUnsignedInt(sockaddr.get(JAVA_SHORT.withOrder(ByteOrder.BIG_ENDIAN), 2)));
        }

        @Override public synchronized void close() throws IOException {
            if (!open) return;
            try { api.closeSocket(error, handle); }
            catch (Throwable error) { throw io(error); }
            open = false;
        }

        synchronized void release() {
            if (open) throw new IllegalStateException("Closing the memory of a live listener");
            for (var slot : slots) {
                if (slot.busy) throw new IllegalStateException("AcceptEx is still pending");
                port.operations.remove(slot.address);
            }
            memory.close();
        }
    }

    private static IOException io(Throwable failure) {
        if (failure instanceof Error error) throw error;
        return failure instanceof IOException io ? io : new IOException("Windows IOCP", failure);
    }

    private static IOException winError(String operation, int code) {
        return new IOException(operation + " failed with Windows error " + code);
    }

    private static final class Native {
        private static final Linker LINKER = Linker.nativeLinker();
        private static final Linker.Option WSA_ERROR = Linker.Option.captureCallState("WSAGetLastError");
        private static final Linker.Option WIN_ERROR = Linker.Option.captureCallState("GetLastError");
        final MemoryLayout state = Linker.Option.captureStateLayout();
        private final long wsaOffset = state.byteOffset(MemoryLayout.PathElement.groupElement("WSAGetLastError"));
        private final long winOffset = state.byteOffset(MemoryLayout.PathElement.groupElement("GetLastError"));
        final MethodHandle startup, cleanup, socket, bind, listen, local, remote, ioctl, setsockopt, shutdown,
                recv, send, closeSocket, completionPort, dequeueSingle, dequeueBatch, post, closeHandle;

        Native(Arena memory) {
            var ws = SymbolLookup.libraryLookup("Ws2_32.dll", memory);
            var kernel = SymbolLookup.libraryLookup("Kernel32.dll", memory);
            startup = link(ws, "WSAStartup", null, JAVA_INT, JAVA_INT, ADDRESS);
            cleanup = link(ws, "WSACleanup", null, JAVA_INT);
            socket = link(ws, "WSASocketW", WSA_ERROR, JAVA_LONG, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT);
            bind = link(ws, "bind", WSA_ERROR, JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT);
            listen = link(ws, "listen", WSA_ERROR, JAVA_INT, JAVA_LONG, JAVA_INT);
            local = link(ws, "getsockname", WSA_ERROR, JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS);
            remote = link(ws, "getpeername", WSA_ERROR, JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS);
            ioctl = link(ws, "WSAIoctl", WSA_ERROR, JAVA_INT,
                    JAVA_LONG, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
            setsockopt = link(ws, "setsockopt", WSA_ERROR, JAVA_INT, JAVA_LONG, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT);
            shutdown = link(ws, "shutdown", null, JAVA_INT, JAVA_LONG, JAVA_INT);
            recv = link(ws, "WSARecv", WSA_ERROR, JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT,
                    ADDRESS, ADDRESS, ADDRESS, ADDRESS);
            send = link(ws, "WSASend", WSA_ERROR, JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT,
                    ADDRESS, JAVA_INT, ADDRESS, ADDRESS);
            closeSocket = link(ws, "closesocket", WSA_ERROR, JAVA_INT, JAVA_LONG);
            completionPort = link(kernel, "CreateIoCompletionPort", WIN_ERROR, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG, JAVA_INT);
            dequeueSingle = link(kernel, "GetQueuedCompletionStatus", WIN_ERROR, JAVA_INT,
                    ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT);
            dequeueBatch = link(kernel, "GetQueuedCompletionStatusEx", WIN_ERROR, JAVA_INT,
                    ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT);
            post = link(kernel, "PostQueuedCompletionStatus", null, JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG, ADDRESS);
            closeHandle = link(kernel, "CloseHandle", null, JAVA_INT, ADDRESS);
        }

        long newSocket(MemorySegment error) throws Throwable {
            long value = (long) socket.invokeExact(error, AF_INET, 1, 6, NULL, 0, 1);
            if (value == INVALID_SOCKET) throw wsaFailure("WSASocketW", error);
            return value;
        }

        void closeSocket(MemorySegment error, long socket) throws Throwable {
            requireZero("closesocket", (int) closeSocket.invokeExact(error, socket), error);
        }

        void setInt(MemorySegment error, long socket, int level, int option, MemorySegment value, int setting)
                throws Throwable {
            value.set(JAVA_INT, 0, setting);
            requireZero("setsockopt", (int) setsockopt.invokeExact(error, socket, level, option, value, 4), error);
        }

        MethodHandle acceptEx(Arena memory, MemorySegment error, long socket, MemorySegment length) throws Throwable {
            MemorySegment guid = memory.allocate(16, 4);
            guid.set(JAVA_INT, 0, 0xb5367df1);
            guid.set(JAVA_SHORT, 4, (short) 0xcbac);
            guid.set(JAVA_SHORT, 6, (short) 0x11cf);
            MemorySegment.copy(MemorySegment.ofArray(new byte[]{
                    (byte) 0x95, (byte) 0xca, 0, (byte) 0x80, 0x5f, 0x48, (byte) 0xa1, (byte) 0x92
            }), 0, guid, 8, 8);
            MemorySegment pointer = memory.allocate(ADDRESS);
            requireZero("WSAIoctl(AcceptEx)", (int) ioctl.invokeExact(error, socket, 0xc8000006,
                    guid, 16, pointer, 8, length, NULL, NULL), error);
            MemorySegment target = pointer.get(ADDRESS, 0);
            if (target.address() == 0 || length.get(JAVA_INT, 0) != 8) throw new IOException("Invalid AcceptEx entry");
            return LINKER.downcallHandle(target, FunctionDescriptor.of(JAVA_INT,
                    JAVA_LONG, JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS), WSA_ERROR);
        }

        void requireSubmitted(String operation, boolean immediate, MemorySegment error) throws IOException {
            if (!immediate && error.get(JAVA_INT, wsaOffset) != WSA_IO_PENDING) throw wsaFailure(operation, error);
        }

        void requireZero(String operation, int result, MemorySegment error) throws IOException {
            if (result != 0) throw wsaFailure(operation, error);
        }

        int winCode(MemorySegment error) { return error.get(JAVA_INT, winOffset); }
        IOException winFailure(String operation, MemorySegment error) { return winError(operation, winCode(error)); }
        IOException wsaFailure(String operation, MemorySegment error) {
            return winError(operation, error.get(JAVA_INT, wsaOffset));
        }

        private static MethodHandle link(SymbolLookup library, String name, Linker.Option state,
                MemoryLayout result, MemoryLayout... parameters) {
            var address = library.find(name).orElseThrow();
            var descriptor = FunctionDescriptor.of(result, parameters);
            return state == null ? LINKER.downcallHandle(address, descriptor)
                    : LINKER.downcallHandle(address, descriptor, state);
        }
    }
}
