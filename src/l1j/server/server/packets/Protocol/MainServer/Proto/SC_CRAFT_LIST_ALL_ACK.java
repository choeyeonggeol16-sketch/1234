// 전체 제작 목록을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.Craft;
import l1j.server.server.shared.arrangement.ArrangeParsee;
import l1j.server.server.shared.arrangement.ArrangeParseeFactory;
import l1j.server.server.shared.arrangement.ArrangeParser;
import l1j.server.server.utils.HexHelper;

public final class SC_CRAFT_LIST_ALL_ACK {

    private static final Logger _log = Logger.getLogger(SC_CRAFT_LIST_ALL_ACK.class.getName());

    private static final int SAFE_CHUNK_BYTES = 55300;
    private static final AtomicLong SEND_SEQUENCE = new AtomicLong();

    private static final long CRAFT_CHUNK_DELAY_MS = 50L;

    private static final AtomicInteger BATCH_TRANSACTION =
            new AtomicInteger(0);

    static int nextBatchTransaction() { return BATCH_TRANSACTION.getAndIncrement(); }
    public static final int CRAFT_ITEM_SUCCESS_MILLIONS = 1000000;

    public static final int RP_CRAFT_LOAD_START = 0;
    public static final int RP_CRAFT_LOADING = 1;
    public static final int RP_CRAFT_LOAD_FINISH = 2;
    public static final int RP_ERROR_SAME_HASH_VAL = 3;
    public static final int RP_ERROR_INVALID_HASH_VAL = 4;

    private static final byte[] SAME_HASH_REPLY = makeErrorCache(RP_ERROR_SAME_HASH_VAL);
    private record NpcCatalog(byte[] ack, int[] craftIds) {}
    private static volatile Map<Integer, NpcCatalog> npcCatalogs = Map.of();

    private SC_CRAFT_LIST_ALL_ACK() {}

    public static void buildCaches() {
        CRecipeDB.rebuildPackets();
    }

    static List<byte[]> encodeRecipes(Iterable<Craft> crafts) {
        final ArrayList<byte[]> caches = new ArrayList<>();

        try (ProtoWriter w = ProtoWriter.borrow()) {
            final int maxCount = Config.CRAFT_FLAGMENTATION_SIZE;
            int inChunk = 0;
            int resultType = RP_CRAFT_LOAD_START;

            for (Craft c : crafts) {
                if (inChunk == 0) {
                    w.enumV(1, resultType);
                    resultType = RP_CRAFT_LOADING;
                }

                w.msg(2);
                c.writeTo(w);
                w.end();
                ++inChunk;

                if (w.length() >= SAFE_CHUNK_BYTES || inChunk >= maxCount) {
                    caches.add(w.finishWithTrailer(ProtoMsg.SC_CRAFT_LIST_ALL_ACK));
                    w.reset();
                    inChunk = 0;
                }
            }

            if (inChunk != 0) {
                caches.add(w.finishWithTrailer(ProtoMsg.SC_CRAFT_LIST_ALL_ACK));
                w.reset();
            }

            w.enumV(1, RP_CRAFT_LOAD_FINISH);
            caches.add(w.finishWithTrailer(ProtoMsg.SC_CRAFT_LIST_ALL_ACK));

            return List.copyOf(caches);
        }
    }

    private static byte[] makeErrorCache(int resultCode) {
        try (ProtoWriter w = ProtoWriter.borrow()) {
            w.enumV(1, resultCode);
            return w.finishWithTrailer(ProtoMsg.SC_CRAFT_LIST_ALL_ACK);
        }
    }

    public static void send(final User pc, final byte[] hash_val) {
        if (pc == null) {
            return;
        }

        final List<byte[]> caches = CRecipeDB.packets();
        if (caches == null) {
            Proto.sendRaw(pc, SAME_HASH_REPLY);
            return;
        }

        final CUserSocket client = pc.getNetConnection();

        if (client == null || !client.isConnected()) {
            return;
        }

        if (client.isCraftListSending()) {
            return;
        }

        final long curSecond = System.currentTimeMillis() / 1000L;

        if (pc.getQuizTime() + 10 > curSecond) {
            Proto.sendRaw(pc, SAME_HASH_REPLY);
            return;
        }

        pc.setQuizTime(curSecond);

        if (HexHelper.compareArrays(Config.CRAFT_VERSION_HASH, hash_val, Config.CRAFT_VERSION_HASH.length)) {
            Proto.sendRaw(pc, SAME_HASH_REPLY);
            return;
        }

        if (Config.CRAFT_TRANSMIT_SAFELINE <= CWorld.getInstance().getAllPlayersSize()) {
            pc.sendPackets("현재 클라이언트의 제작 정보가 이전 버전임으로 모든 목록이 나오지 않을 수 있습니다.");
            pc.sendPackets("접속기에서 오류패치를 하신 후 다시 접속하면 모든 목록을 받아볼 수 있습니다.");
            Proto.sendRaw(pc, SAME_HASH_REPLY);
            return;
        }

        if (caches.isEmpty()) {
            return;
        }

        if (!client.beginCraftListSend()) {
            return;
        }

        final long sendId = SEND_SEQUENCE.incrementAndGet();

        scheduleNextChunk(pc, client, caches, sendId, pc.getSessionStamp(), 0, 0L);
    }

    private static void sendNextChunk(
            final User pc,
            final CUserSocket client,
            final List<byte[]> caches,
            final long sendId,
            final int stamp,
            final int index,
            final long sentBytes) {

        if (!client.isCurrentCharacter(pc) || pc.getSessionStamp() != stamp) {
            client.endCraftListSend();
            return;
        }

        if (index >= caches.size()) {
            client.endCraftListSend();
            return;
        }

        final byte[] bytes = caches.get(index);

        if (bytes == null || bytes.length == 0) {
            scheduleNextChunk(pc, client, caches, sendId, stamp, index + 1, sentBytes);
            return;
        }

        try {
            if (!Proto.sendRaw(client, bytes)) {
                client.endCraftListSend();
                return;
            }
        } catch (Throwable t) {
            client.endCraftListSend();
            _log.log(Level.SEVERE, String.format("[CRAFT SEND FAIL] id=%d idx=%d/%d IP=%s",
                    sendId, index, caches.size() - 1, client.getHostAddress()), t);
            return;
        }

        final long nextSentBytes = sentBytes + bytes.length;
        final int nextIndex = index + 1;

        if (nextIndex >= caches.size()) {
            final boolean registered = client.whenWriteDrained(() -> {
                client.endCraftListSend();
                _log.info(String.format("[CRAFT SEND END] id=%d bytes=%d IP=%s",
                        sendId, nextSentBytes, client.getHostAddress()));
            });

            if (!registered) {
                client.endCraftListSend();
            }
            return;
        }

        final boolean registered = client.whenWriteDrained(
                () -> scheduleNextChunk(pc, client, caches, sendId, stamp, nextIndex, nextSentBytes));

        if (!registered) {
            client.endCraftListSend();
            if (client.isConnected()) {
                _log.warning(String.format("[CRAFT BACKPRESSURE] callback 등록 실패 id=%d idx=%d IP=%s",
                        sendId, index, client.getHostAddress()));
            }
        }
    }

    private static void scheduleNextChunk(
            final User pc,
            final CUserSocket client,
            final List<byte[]> caches,
            final long sendId,
            final int stamp,
            final int index,
            final long sentBytes) {

        if (!client.isCurrentCharacter(pc) || pc.getSessionStamp() != stamp) {
            client.endCraftListSend();
            return;
        }

        final long delayMs = index == 0 ? 0L : CRAFT_CHUNK_DELAY_MS;
        CIOThreadCallback.getInstance().completeSession(client, delayMs,
                () -> sendNextChunk(pc, client, caches, sendId, stamp, index, sentBytes), failure -> {
                    if (failure != null) {
                        client.endCraftListSend();
                        _log.log(Level.WARNING, "[CRAFT ADMISSION] chunk cancelled id="
                                + sendId + " index=" + index, failure);
                    }
                });
    }

    public static synchronized boolean buildNpcCaches() {
        final HashMap<Integer, NpcCatalog> map = new HashMap<>();

        try (var rs = CDefinitionScript.open("craftlist")) {

            final ArrangeParsee<Integer> parsee = ArrangeParseeFactory.createIntArrange();

            while (rs.next()) {
                map.put(rs.getInt("npc_id"), buildNpcCatalog(rs.getString("craft_list"), parsee));
            }

            npcCatalogs = Map.copyOf(map);
            return true;

        } catch (Exception e) {
            _log.log(Level.SEVERE, "[SC_CRAFT_LIST_ALL_ACK] npc cache build failed", e);
            return false;
        }
    }

    private static NpcCatalog buildNpcCatalog(String csv, ArrangeParsee<Integer> parsee) {
        final Integer[] entries = csv == null || csv.isBlank() ? new Integer[0]
                : (Integer[]) ArrangeParser.parsing(csv, ",", parsee).result();
        final int[] craftIds = new int[entries.length];
        int count = 0;
        try (ProtoWriter w = ProtoWriter.borrow()) {
            w.enumV(1, 0);
            w.int32(3, 0);
            w.enumV(4, 0);
            for (Integer id : entries) {
                if (id == null || id <= 0) continue;
                craftIds[count++] = id;
                w.msg(2);
                w.int32(1, id);
                w.int32(2, 0);
                w.int32(3, 0);
                w.end();
            }
            final int[] allowed = Arrays.copyOf(craftIds, count);
            Arrays.sort(allowed);
            return new NpcCatalog(w.finishWithTrailer(ProtoMsg.SC_CRAFT_ID_LIST_ACK), allowed);
        }
    }

    public static byte[] getCraftIdListFromNpcId(int npcId) {
        final NpcCatalog catalog = npcCatalogs.get(npcId);
        return catalog == null ? null : catalog.ack();
    }

    static boolean offersRecipe(int npcId, int craftId) {
        final NpcCatalog catalog = npcCatalogs.get(npcId);
        return catalog != null && Arrays.binarySearch(catalog.craftIds(), craftId) >= 0;
    }

    public static void onDisconnect(CUserSocket client) {
        if (client != null) {
            client.endCraftListSend();
        }
    }
}
