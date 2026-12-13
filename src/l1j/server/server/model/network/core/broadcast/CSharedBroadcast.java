package l1j.server.server.model.network.core.broadcast;

import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.Opcodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.connection.CIOBufferEx;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.types.Point;

/** One immutable encoded frame, shared across every eligible recipient.
 * Packet-specific old serializers are never invoked during broadcast.
 */
public final class CSharedBroadcast {
    private CSharedBroadcast() {}
    // L1-specific formatting selectors for the existing Native Assemble bridge.
    private static final int FORMAT_ACTION = 1;
    private static final int FORMAT_MOVE = 2;
    public static final int FORMAT_HEADING = 3;
    public static final int FORMAT_SOUND = 4;
    public static final int FORMAT_ONLY_EFFECT = 5;
    public static final int FORMAT_REMOVE_OBJECT = 6;
    public static final int FORMAT_SKILL_SOUND = 7;
    public static final int FORMAT_EFFECT_LOCATION = 8;
    // Additional fixed L1 formats.
    public static final int FORMAT_LIGHT = 9;
    public static final int FORMAT_POISON = 10;
    public static final int FORMAT_HP_METER = 11;
    public static final int FORMAT_CHAR_SPEED = 12;
    public static final int FORMAT_INVIS = 13;
    public static final int FORMAT_FISHING = 14;
    public static final int FORMAT_DOOR = 15;
    public static final int FORMAT_LAWFUL = 16;
    public static final int FORMAT_LIQUOR = 17;
    public static final int FORMAT_PINKNAME = 18;
    public static final int FORMAT_SKILLBRAVE = 19;
    public static final int FORMAT_SKILLHASTE = 20;
    public static final int FORMAT_SKILLICONAURA = 21;
    public static final int FORMAT_SKILLICONBLESSOFEVA = 22;
    public static final int FORMAT_SKILLICONSHIELD = 23;
    public static final int FORMAT_SKILLICONWINDSHACKLE = 24;
    public static final int FORMAT_SKILLICONWISDOMPOTION = 25;
    public static final int FORMAT_RESURRECTION = 26;
    public static final int FORMAT_DEXUP = 27;
    public static final int FORMAT_STRUP = 28;
    public static final int FORMAT_CHARVISUALUPDATE = 29;
    public static final int FORMAT_TRUETARGETNEW = 30;
    public static final int FORMAT_CHANGESHAPE = 31;
    public static final int FORMAT_ATTACKMISS = 32;
    public static final int FORMAT_ATTACKNPC = 33;
    public static final int FORMAT_ATTACKSTATUS = 34;
    public static final int FORMAT_ATTACK = 35;
    public static final int FORMAT_CRITICAL1 = 36;
    public static final int FORMAT_CRITICAL2 = 37;
    public static final int FORMAT_ATTACKPACKET1 = 38;
    public static final int FORMAT_ATTACKPACKET2 = 39;
    public static final int FORMAT_ATTACKPACKET3 = 40;
    public static final int FORMAT_ARROWSKILL = 41;
    public static final int FORMAT_ATTACKSKILL = 42;
    public static final int FORMAT_KEYLINK_TARGET = 43;
    /**
     * L1 combat variants need up to eleven integer fields, still assembled
     * directly into one Native pool slab without any Java wire array.
     */
    public static void sendExtended(
            CWorldObject anchor, int kind, int opcode,
            int p0,int p1,int p2,int p3,int p4,int p5,
            int p6,int p7,int p8,int p9,int p10,boolean fast) {
        if (anchor != null) {
            sendFixed(anchor, anchor.getId(), kind, opcode, true, p0, p1, p2, p3, p4, p5, p6, p7, p8, p9, p10,
                    -1, null, kind != FORMAT_CHANGESHAPE);
        }
    }

    /** Encode once in a pooled plaintext slot after finding a connected viewer. */
    public static void sendFormatted(
            CWorldObject anchor, int format, int opcode,
            int p0, int p1, int p2, int p3,
            boolean fast, int radius, Predicate<User> filter) {
        sendFormatted(anchor, format, opcode, p0, p1, p2, p3, radius, filter, false);
    }

    public static void sendMovementSpeed(CCreature anchor, int format, int opcode,
            int objectId, int mode, int time, boolean fast) {
        if (anchor instanceof User player && !player.isGmInvis()) {
            final int configuredRange = Config.PC_RECOGNIZE_RANGE;
            final int radius = configuredRange == -1 ? Point.SCREEN_RADIUS : configuredRange;
            // The viewport can be asymmetric. Check visibility from the receiver's position.
            sendFormatted(anchor, format, opcode, objectId, mode, time, 0, fast, radius,
                    viewer -> viewer.canSeeObject(anchor));
        } else {
            sendFormatted(anchor, format, opcode, objectId, mode, time, 0, fast, -1, null);
        }
    }

    public static void sendFormattedBestEffort(
            CWorldObject anchor, int format, int opcode,
            int p0, int p1, int p2, int p3,
            boolean fast, int radius, Predicate<User> filter) {
        sendFormatted(anchor, format, opcode, p0, p1, p2, p3, radius, filter, true);
    }

    private static void sendFormatted(
            CWorldObject anchor, int format, int opcode,
            int p0, int p1, int p2, int p3,
            int radius, Predicate<User> filter, boolean optional) {
        if (anchor != null) {
            sendFixed(anchor, anchor.getId(), format, opcode, false, p0, p1, p2, p3, 0, 0, 0, 0, 0, 0, 0,
                    radius, filter, optional);
        }
    }

    private static void sendFixed(CWorldObject anchor, int senderId, int format, int opcode, boolean extended,
            int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9, int p10,
            int radius, Predicate<User> filter, boolean optional) {
        if (anchor == null) return;
        final CMap terrain = anchor.getMap();
        final CWorld world = CWorld.getInstance();
        final int scopeRadius = Math.max(-1, radius);
        final boolean pcMove = !extended && format == FORMAT_MOVE && opcode == Opcodes.S_MOVE_OBJECT
                && anchor instanceof User;
        final List<User> recipients = pcMove
                ? world.borrowMoveBroadcastPlayers(anchor)
                : world.borrowVisiblePlayerFast(anchor, scopeRadius);
        CUserSocket sourceOwner = null;
        CIOBufferEx source = null;
        try {
            for (int i = 0, size = recipients.size(); i < size; i++) {
                final User pc = recipients.get(i);
                final CUserSocket socket;
                try {
                    if (!CTLMFilter.sameWorldOther(anchor, pc)
                            || filter != null && !filter.test(pc)) continue;
                    socket = eligibleBroadcastSocket(pc);
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if (socket == null) continue;
                if (source == null) {
                    source = socket.borrowFixedBroadcast(format, opcode, extended,
                            p0, p1, p2, p3, p4, p5, p6, p7, p8, p9, p10);
                    if (source == null) {
                        if (!optional) throw new IllegalStateException("Shared packet source unavailable: " + format);
                        continue;
                    }
                    sourceOwner = socket;
                }
                try {
                    if (pc.getId() == senderId || !socket.isClientConnected()
                            || !matchesScope(socket, pc, terrain, anchor, scopeRadius, null, 0)) continue;
                    // The FIFO admission copies the bytes before returning.
                    if (optional) socket.sendFrozenWireBestEffort(source.buffer());
                    else socket.sendFrozenWire(source.buffer());
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                }
            }
        } finally {
            try {
                if (source != null) sourceOwner.releaseFixedBroadcast(source);
            } finally {
                world.releaseVisiblePlayerFast(recipients);
            }
        }
    }

    public static void sendAction(CWorldObject anchor, int objectId, int actionId) {
        sendFixed(anchor, objectId, FORMAT_ACTION, Opcodes.S_ACTION, false, objectId, actionId, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                -1, null, true);
    }

    public static void sendMove(CWorldObject anchor, int objectId, int x, int y, int heading) {
        if (anchor != null) {
            sendFixed(anchor, anchor.getId(), FORMAT_MOVE, Opcodes.S_MOVE_OBJECT, false, objectId, x, y, heading,
                    0, 0, 0, 0, 0, 0, 0, -1, null, false);
        }
    }

    /**
     * Encodes once directly into an reference design Native pooled CIOBufferEx.
     * The encoder is invoked only after a connected viewer is eligible.
     * A failed source acquire/encode/commit never silently drops a broadcast.
     */
    @FunctionalInterface
    public interface NativeWireWriter {
        void write(ByteBuffer output);
    }

    private static final Charset MS949 =
            Charset.forName("MS949");

    /** Exact MS949 replacement behavior of legacy String.getBytes(MS949). */
    public static void writeMS949(ByteBuffer out,String text) {
        final var encoder=MS949.newEncoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        var result=encoder.encode(CharBuffer.wrap(text==null?"":text),out,true);
        if(result.isOverflow())throw new BufferOverflowException();
        if(result.isError())throw new IllegalArgumentException("MS949 encode error");
        result=encoder.flush(out);
        if(result.isOverflow())throw new BufferOverflowException();
        if(result.isError())throw new IllegalArgumentException("MS949 flush error");
    }

    public static void sendWritten(CWorldObject anchor,NativeWireWriter writer,boolean fast,
            int radius,Predicate<User> filter) {
        sendWritten(anchor, writer, radius, filter, false);
    }

    public static void sendWrittenBestEffort(CWorldObject anchor, NativeWireWriter writer, boolean fast,
            int radius, Predicate<User> filter) {
        sendWritten(anchor, writer, radius, filter, true);
    }

    // Both legacy modes share the same neighbor query. No filter or encoder
    // executes under a world cell lock.
    private static void sendWritten(CWorldObject anchor, NativeWireWriter writer,
            int radius, Predicate<User> filter, boolean optional) {
        if (anchor == null || writer == null) return;
        final CMap terrain = anchor.getMap();
        final int scopeRadius = Math.max(-1, radius);
        final var recipients = CWorld.getInstance().GetNeighborUsers(anchor, scopeRadius);
        CAsyncSendConstBufferExceptSelf shared = null;
        try {
            for (int i = 0; i < recipients.size(); i++) {
                final User pc = recipients.get(i);
                final CUserSocket socket;
                try {
                    if(!CTLMFilter.sameWorldOther(anchor,pc)
                            ||filter!=null&&!filter.test(pc))continue;
                    socket=eligibleBroadcastSocket(pc);
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if(socket==null)continue;
                if(shared==null) {
                    shared = new CAsyncSendConstBufferExceptSelf(writer, anchor.getId(), Integer.MAX_VALUE);
                }
                try { shared.sendScoped(socket, pc, terrain, anchor, scopeRadius, null, optional); }
                catch (RuntimeException failure) {
                    if (!shared.hasFrozenSource()) {
                        if (!optional) throw failure;
                        logOptionalNoticeFailure(failure);
                        break;
                    }
                    logOptionalNoticeFailure(failure);
                }
            }
        } finally {
            try {
                if(shared!=null)shared.close();
            } finally {
                recipients.close();
            }
        }
    }

    /** Recipient socket lookup for the reference design visual fanouts. */
    private static CUserSocket eligibleBroadcastSocket(User pc) {
        if (pc == null) return null;
        final CUserSocket socket = pc.getNetConnection();
        return socket != null && socket.isConnected() && socket.isClientConnected() ? socket : null;
    }

    static boolean matchesScope(CUserSocket socket, User pc, CMap terrain, CWorldObject anchor,
            int radius, Integer teamId, int groundSightEpoch) {
        if (terrain == null || !socket.isCurrentCharacter(pc) || pc.isLogoutStarted()
                || !pc.isPublishedIn(terrain) || pc.getMap() != terrain
                || CWorld.getInstance().findObject(pc.getId()) != pc
                || (teamId != null && pc.get_current_combat_team_id() != teamId.intValue())) return false;
        if (anchor == null) return currentTerrain(terrain);
        if (anchor.getMap() != terrain) return false;
        if (groundSightEpoch != 0) {
            return pc.groundSightEpoch() == groundSightEpoch && anchor.isPublishedIn(terrain) && pc.canSeeObject(anchor);
        }
        return anchor == pc || CTLMFilter.nearby(anchor, pc, radius, radius < 0);
    }

    private static boolean currentTerrain(CMap terrain) {
        return terrain != null && CWorldMap.getInstance().findMap(terrain.getId()) == terrain;
    }

    /**
     * Visual/notificational SEND boundary for paths whose game-state progress
     * must not depend on optional socket delivery. Normal sendRecipient keeps
     * its strict error contract. No alternate serializer or SEND route.
     * Rate-limit exceptional logs during global Native-pool pressure.
     */
    private static final Logger OPTIONAL_NOTICE_LOG =
            Logger.getLogger(CSharedBroadcast.class.getName());
    private static final AtomicLong OPTIONAL_NOTICE_FAILURES =
            new AtomicLong();

    public static void sendRecipientBestEffort(CAsyncSendConstBuffer shared,User pc) {
        if (shared == null) return;
        try {
            final CUserSocket socket = eligibleBroadcastSocket(pc);
            if (socket != null) shared.sendBestEffort(socket, pc.getId());
        } catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        }
    }

    private static void logOptionalNoticeFailure(RuntimeException failure) {
        final long failures=OPTIONAL_NOTICE_FAILURES.incrementAndGet();
        if(failures==1 || (failures&1023L)==0L)
            OPTIONAL_NOTICE_LOG.log(Level.WARNING,
                    "Optional shared broadcast failed (count="+failures+")",failure);
    }

    /**
     * Per-recipient failure isolation for optional, identical visual notices.
     * Do not stop the remaining recipients when one disconnected/failed socket
     * raises.  Keep one lazily encoded Native source and the original traversal
     * order (including duplicates), with no alternate serialization path.
     */
    /** One invalid source is a broadcast-wide failure, not 5,000 independent
     * recipient failures.  Allocated only on the exceptional slow path.
     */
    private static final class UnavailableOptionalSource extends RuntimeException {
        private static final long serialVersionUID = 1L;
        UnavailableOptionalSource(RuntimeException cause) { super(cause); }
    }

    private static CAsyncSendConstBuffer sendWrittenOptionalTo(
            CAsyncSendConstBuffer shared,User pc,NativeWireWriter writer) {
        return sendWrittenOptionalTo(shared, pc, writer, null, null, null);
    }

    private static CAsyncSendConstBuffer sendWrittenOptionalTo(CAsyncSendConstBuffer shared,
            User pc, NativeWireWriter writer, CMap terrain, CWorldObject anchor, Integer teamId) {
        final CUserSocket socket;
        final int recipient;
        try {
            socket = eligibleBroadcastSocket(pc);
            if (socket == null) return shared;
            recipient = pc.getId();
        } catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
            return shared;
        }
        // The caller owns a source only after this helper returns it. If a
        // fatal failure escapes the FIRST send, its newly allocated Native
        // source would otherwise be lost without a matching producer release.
        CAsyncSendConstBuffer first=null;
        try {
            if(shared==null) {
                first=new CAsyncSendConstBuffer(
                        writer,Integer.MIN_VALUE,Integer.MAX_VALUE);
                shared=first;
            }
            if (terrain == null && anchor == null) shared.sendBestEffort(socket, recipient);
            else shared.sendScoped(socket, pc, terrain, anchor, -1, teamId, true);
        } catch(RuntimeException failure) {
            // No frozen plaintext exists after an encoder/acquire/seal error.
            // Trying the same broken writer on every later recipient multiplies
            // Native pool traffic and can stall a whole-world broadcast.
            if(shared!=null && !shared.hasFrozenSource()) {
                if(first!=null) {
                    try { first.close(); }
                    catch(RuntimeException|Error releaseFailure) {
                        if(releaseFailure!=failure)failure.addSuppressed(releaseFailure);
                    }
                }
                logOptionalNoticeFailure(failure);
                throw new UnavailableOptionalSource(failure);
            }
            logOptionalNoticeFailure(failure);
        } catch(Error failure) {
            if(first!=null) {
                try {first.close();}
                catch(RuntimeException|Error releaseFailure) {
                    if(releaseFailure!=failure)failure.addSuppressed(releaseFailure);
                }
            }
            throw failure;
        }
        return shared;
    }

    /** Optional visual-only broadcast. No fallback or packet duplication. */
    public static void sendWrittenRecipientsBestEffort(
            Iterable<? extends User> recipients,NativeWireWriter writer) {
        if(recipients==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for (User pc : recipients)
                shared = sendWrittenOptionalTo(shared, pc, writer);
        } catch (UnavailableOptionalSource invalid) {
            // Already logged once at the failed source. Do not retry it.
        } catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

    public static void sendWrittenArrayBestEffort(User[] members,NativeWireWriter writer) {
        if(members==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:members)
                shared=sendWrittenOptionalTo(shared,pc,writer);
        } catch (UnavailableOptionalSource invalid) {
            // Source has already been released by the helper.
        } finally { closeOptional(shared); }
    }

    public static void sendWrittenGroupsBestEffort(
            Iterable<? extends User> first,
            Iterable<? extends User> second,NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            if (first != null) try {
                for (User pc : first)
                    shared = sendWrittenOptionalTo(shared, pc, writer);
            } catch (UnavailableOptionalSource invalid) {
                return; // Do not retry a broken writer in the next group.
            } catch (RuntimeException failure) {
                logOptionalNoticeFailure(failure);
            }
            if (second != null) try {
                for (User pc : second)
                    shared = sendWrittenOptionalTo(shared, pc, writer);
            } catch (UnavailableOptionalSource invalid) {
                return;
            } catch (RuntimeException failure) {
                logOptionalNoticeFailure(failure);
            }
        } finally { closeOptional(shared); }
    }

    public static void sendWrittenAllPlayableBestEffort(NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for (User pc : CWorld.getInstance().getAllPlayers()) {
                if (pc == null) continue;
                try {
                    if (pc.isPrivateShop() || !pc.is_world()) continue;
                    shared = sendWrittenOptionalTo(shared, pc, writer);
                } catch (UnavailableOptionalSource invalid) {
                    return; // A broken writer has no valid packet for later recipients.
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                }
            }
        } catch (RuntimeException failure) {
            // Includes a failure to obtain or traverse the world collection.
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

    /** Failure of one GM notification never skips the next GM. */
    public static void sendWrittenAllGmsBestEffort(NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for (User pc : CWorld.getInstance().getGameMasters()) {
                if (pc == null) continue;
                try {
                    if (pc.isGm())
                        shared = sendWrittenOptionalTo(shared, pc, writer);
                } catch (UnavailableOptionalSource invalid) {
                    return; // A broken writer has no valid packet for later recipients.
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                }
            }
        } catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

    public static void closeOptional(CAsyncSendConstBuffer shared) {
        if(shared==null)return;
        try { shared.close(); }
        catch (RuntimeException failure) { logOptionalNoticeFailure(failure); }
    }

    /** Optional object-list notice. Keep the input's order, PC filtering and
     * duplicates; one bad socket does not suppress the next participant.
     */
    public static void sendWrittenObjectPlayersBestEffort(
            Iterable<? extends CWorldObject> objects,NativeWireWriter writer) {
        if(objects==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(CWorldObject object:objects)
                if(object instanceof User pc)
                    shared=sendWrittenOptionalTo(shared,pc,writer);
        } catch(UnavailableOptionalSource invalid) {
            // Broken plaintext; no valid frame to fan out.
        } catch(RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

    /** Identical unscoped notices to the original visible-player list. */
    public static void BroadcastToNeighbor(CWorldObject anchor, int radius, NativeWireWriter writer) {
        if (anchor == null || writer == null || radius < -1) return;
        final CWorld world = CWorld.getInstance();
        final List<User> users = world.borrowVisiblePlayerFast(anchor, radius);
        try {
            sendWrittenRecipientsBestEffort(users, writer);
        } finally {
            world.releaseVisiblePlayerFast(users);
        }
    }

    public static void sendWrittenSelfAndVisibleBestEffort(CCreature anchor, NativeWireWriter writer) {
        sendSelfAndVisible(anchor, writer, true);
    }

    public static void sendWrittenSelfAndVisible(CCreature anchor, NativeWireWriter writer) {
        sendSelfAndVisible(anchor, writer, false);
    }

    private static CAsyncSendConstBuffer sendNeighbor(CAsyncSendConstBuffer shared, User pc,
            NativeWireWriter writer, CMap terrain, CWorldObject anchor, boolean optional) {
        return optional ? sendWrittenOptionalTo(shared, pc, writer, terrain, anchor, null)
                : sendWrittenTo(shared, pc, writer, terrain, anchor, null);
    }

    // A self-send can run the writer, so take the neighbor snapshot after it.
    private static void sendSelfAndVisible(CCreature anchor, NativeWireWriter writer, boolean optional) {
        if (anchor == null || writer == null) return;
        final CMap terrain = anchor.getMap();
        CAsyncSendConstBuffer shared = null;
        try {
            if (anchor instanceof User pc)
                shared = sendNeighbor(shared, pc, writer, terrain, anchor, optional);
            try (var viewers = CWorld.getInstance().GetNeighborUsers(anchor, -1)) {
                for (int i = 0; i < viewers.size(); i++)
                    shared = sendNeighbor(shared, viewers.get(i), writer, terrain, anchor, optional);
            }
        } catch (UnavailableOptionalSource invalid) {
            if (!optional) throw invalid;
        } catch (RuntimeException failure) {
            if (!optional) throw failure;
            logOptionalNoticeFailure(failure);
        } finally {
            if (optional) closeOptional(shared);
            else if (shared != null) shared.close();
        }
    }

    public static void sendWrittenNestedVisibleBestEffort(CWorldObject origin, NativeWireWriter writer) {
        sendNestedVisible(origin, writer, true);
    }

    public static void sendWrittenNestedVisible(CWorldObject origin, NativeWireWriter writer) {
        sendNestedVisible(origin, writer, false);
    }

    // Keep recipient order and repeats across anchors. Neither list is shared
    // with a writer that re-enters the broadcast path.
    private static void sendNestedVisible(CWorldObject origin, NativeWireWriter writer, boolean optional) {
        if (origin == null || writer == null) return;
        final CMap terrain = origin.getMap();
        final CWorld world = CWorld.getInstance();
        CAsyncSendConstBuffer shared = null;
        try (var anchors = world.GetNeighborUsers(origin, -1)) {
            if (anchors.size() == 0) return;
            try (var recipients = world.GetNeighborUsers()) {
                for (int i = 0; i < anchors.size(); i++) {
                    User anchor = anchors.get(i);
                    if (!isNestedAnchor(world, origin, anchor, terrain)) continue;
                    recipients.Collect(anchor, -1);
                    for (int j = 0; j < recipients.size(); j++) {
                        User recipient = recipients.get(j);
                        try {
                            if (!CTLMFilter.sameWorldOther(anchor, recipient)) continue;
                            shared = sendNeighbor(shared, recipient, writer, terrain, anchor, optional);
                        } catch (UnavailableOptionalSource invalid) {
                            if (!optional) throw invalid;
                            return;
                        } catch (RuntimeException failure) {
                            if (!optional) throw failure;
                            logOptionalNoticeFailure(failure);
                        }
                    }
                }
            }
        } catch (RuntimeException failure) {
            if (!optional) throw failure;
            logOptionalNoticeFailure(failure);
        } finally {
            if (optional) closeOptional(shared);
            else if (shared != null) shared.close();
        }
    }

    private static boolean isNestedAnchor(CWorld world, CWorldObject origin, User anchor, CMap terrain) {
        return anchor != null && origin.getMap() == terrain && anchor.isPublishedIn(terrain)
                && world.findObject(anchor.getId()) == anchor && CTLMFilter.nearby(origin, anchor, -1, true);
    }

    /** Optional team notice: identical recipient-major order and team filter. */
    public static void sendWrittenMapTeamBestEffort(
            int mapId,int teamId,NativeWireWriter writer) {
        if (writer != null) sendWrittenMapTeamBestEffort(CWorldMap.getInstance().findMap(mapId), teamId, writer);
    }

    public static void sendWrittenMapTeamBestEffort(CMap terrain, int teamId, NativeWireWriter writer) {
        sendWrittenMapBestEffort(terrain, teamId, writer);
    }

    public static void sendWrittenMapBestEffort(CMap terrain, NativeWireWriter writer) {
        sendWrittenMapBestEffort(terrain, null, writer);
    }

    private static void sendWrittenMapBestEffort(CMap terrain, Integer teamId, NativeWireWriter writer) {
        if (writer == null || !currentTerrain(terrain)) return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:CWorld.getInstance().getVisiblePlayers(terrain)) {
                if(pc==null)continue;
                try {
                    if (teamId != null && pc.get_current_combat_team_id() != teamId.intValue()) continue;
                    shared=sendWrittenOptionalTo(shared,pc,writer,terrain,null,teamId);
                } catch(UnavailableOptionalSource invalid) {
                    return;
                } catch(RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                }
            }
        } catch(RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

    /** Literal recipient order, including duplicates and self: no AOI override. */
    public static void sendWrittenRecipients(
            Iterable<? extends User> recipients,NativeWireWriter writer) {
        if(recipients==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:recipients) {
                final CUserSocket socket = eligibleBroadcastSocket(pc);
                if (socket == null) continue;
                if(shared==null) {
                    shared=new CAsyncSendConstBuffer(
                            writer,Integer.MIN_VALUE,Integer.MAX_VALUE);
                }
                shared.send(socket,pc.getId());
            }
        } finally {
            if(shared!=null)shared.close();
        }
    }

    /** writeS2 exact MS949 byte count, with Native pooled direct output. */
    public static void writeMS949S2(ByteBuffer out,String msg) {
        final int lenPos=out.position();
        out.put((byte)0);
        writeMS949(out,msg);
        final int encoded=out.position()-lenPos-1;
        if(encoded>255)throw new IllegalArgumentException(
                "Native writeS2 encoded length "+encoded+" exceeds 255");
        out.put(lenPos,(byte)encoded);
    }

    public static void sendWrittenClanBestEffort(CPledge clan, NativeWireWriter writer) {
        sendClan(clan, writer, true);
    }

    public static void sendWrittenClan(CPledge clan, NativeWireWriter writer) {
        sendClan(clan, writer, false);
    }

    private static void sendClan(CPledge clan, NativeWireWriter writer, boolean optional) {
        if (clan == null || writer == null) return;
        try (var members = clan.onlinePlayers()) {
            var it = members.iterator();
            if (!it.hasNext()) return;
            try (var shared = new CAsyncSendConstBuffer(writer, Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                while (it.hasNext()) {
                    User pc = it.next();
                    final CUserSocket socket;
                    try {
                        socket = eligibleBroadcastSocket(pc);
                        if (socket == null || !socket.isCurrentCharacter(pc)) continue;
                    } catch (RuntimeException failure) {
                        if (!optional) throw failure;
                        logOptionalNoticeFailure(failure);
                        continue;
                    }
                    try {
                        shared.sendClanMember(socket, pc, clan, optional);
                    } catch (RuntimeException failure) {
                        if (!optional || !shared.hasFrozenSource()) throw failure;
                        logOptionalNoticeFailure(failure);
                    }
                }
            }
        } catch (RuntimeException failure) {
            if (!optional) throw failure;
            logOptionalNoticeFailure(failure);
        }
    }

    // One Native pool source across explicit CWorldObject recipients. Reuse the
    // phase76 combat formatter; no AOI/self filter or duplicate suppression.
    public static void sendExtendedObjects(Iterable<? extends CWorldObject> objects,
            int kind,int opcode,int p0,int p1,int p2,int p3,int p4,int p5,
            int p6,int p7,int p8,int p9,int p10) {
        if(objects==null)return;
        final boolean optional = kind != FORMAT_CHANGESHAPE;
        CAsyncSendConstBufferExceptSelf shared=null;
        try {
            for(CWorldObject object:objects) {
                if(!(object instanceof User pc))continue;
                final CUserSocket socket;
                try { socket=eligibleBroadcastSocket(pc); }
                catch(RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if(socket==null)continue;
                if(shared==null) {
                    shared=CAsyncSendConstBufferExceptSelf.forExtended(
                            socket,Integer.MIN_VALUE,kind,opcode,
                            p0,p1,p2,p3,p4,p5,p6,p7,p8,p9,p10);
                    if (shared == null) {
                        if (!optional) throw new IllegalStateException("Shared packet source unavailable: " + kind);
                        continue;
                    }
                }
                try {
                    if (optional) shared.sendBestEffort(socket, pc.getId());
                    else shared.send(socket, pc.getId());
                }
                catch(RuntimeException failure) { logOptionalNoticeFailure(failure); }
            }
        } finally {
            if(shared!=null)shared.close();
        }
    }

    // One lazily assembled immutable source; self is sent first, then every
    // original AOI member (including duplicates). No ExceptSelf suppression.
    private static CAsyncSendConstBuffer sendWrittenTo(
            CAsyncSendConstBuffer shared,User pc,NativeWireWriter writer) {
        return sendWrittenTo(shared, pc, writer, null, null, null);
    }

    private static CAsyncSendConstBuffer sendWrittenTo(CAsyncSendConstBuffer shared, User pc,
            NativeWireWriter writer, CMap terrain, CWorldObject anchor, Integer teamId) {
        final CUserSocket socket = eligibleBroadcastSocket(pc);
        if (socket == null) return shared;
        if(shared==null) {
            // If the first recipient raises after Native allocation, the
            // caller cannot yet own this just-created source. Release it here
            // before rethrowing; subsequent shared sources remain caller-owned.
            final CAsyncSendConstBuffer first=new CAsyncSendConstBuffer(
                    writer,Integer.MIN_VALUE,Integer.MAX_VALUE);
            try {
                if (terrain == null && anchor == null) first.send(socket,pc.getId());
                else first.sendScoped(socket,pc,terrain,anchor,-1,teamId,false);
                return first;
            } catch(RuntimeException|Error failure) {
                try {first.close();}
                catch(RuntimeException|Error releaseFailure) {
                    if(releaseFailure!=failure)failure.addSuppressed(releaseFailure);
                }
                throw failure;
            }
        }
        if (terrain == null && anchor == null) shared.send(socket,pc.getId());
        else shared.sendScoped(socket,pc,terrain,anchor,-1,teamId,false);
        return shared;
    }

    // Ground item AOI: do not make the item 'known' until SEND was admitted.
    // Preserve the visible-list borrow, all duplicate entries and recipient FIFO.
    public static int sendWrittenGroundItem(
            CItem item,
            boolean addKnownObject,NativeWireWriter writer) {
        if(item==null||writer==null)return 0;
        final CMap terrain = item.getMap();
        int viewers=0;
        CAsyncSendConstBuffer shared=null;
        final CWorld world=CWorld.getInstance();
        final int range=Config.PC_RECOGNIZE_RANGE;
        // L1's screen test is directional: user -> item, not item -> user.
        final List<User> visible=world.borrowVisiblePlayerFast(item,range<0?22:range);
        try {
            for(User pc:visible) {
                if(pc==null||pc.isLogoutStarted()||!pc.canSeeObject(item))continue;
                final int sightEpoch=pc.groundSightEpoch();
                // Do not send ground sprites before the client's map/self
                // initialization has completed or during a teleport reset.
                if((sightEpoch&1)==0)continue;
                final CUserSocket socket;
                try { socket=eligibleBroadcastSocket(pc); }
                catch(RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if(socket==null)continue;
                if(shared==null) {
                    shared=new CAsyncSendConstBuffer(
                            writer,item.getId(),Integer.MAX_VALUE);
                }
                final boolean admitted;
                if(pc.groundSightEpoch()!=sightEpoch)continue;
                try {
                    admitted = shared.sendGroundScoped(socket, pc, terrain, item, sightEpoch, addKnownObject);
                }
                catch(RuntimeException failure) {
                    // The writer is lazy: failure before source freeze is
                    // a broadcast-wide invalid packet, not a bad recipient.
                    if(!shared.hasFrozenSource())throw failure;
                    if(addKnownObject&&pc.groundSightEpoch()==sightEpoch)pc.markGroundSightRetry();
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if(admitted) {
                    if (addKnownObject && matchesScope(socket, pc, terrain, item, 0, null, sightEpoch))
                        pc.addKnownObject(item);
                    viewers++;
                } else if (addKnownObject && matchesScope(socket, pc, terrain, item, 0, null, sightEpoch))
                    pc.markGroundSightRetry();
            }
        } finally {
            try {if(shared!=null)shared.close();}
            finally {world.releaseVisiblePlayerFast(visible);}
        }
        return viewers;
    }


    /** Native-pooled fanout to the original explicit CWorldObject sequence. */
    public static void sendWrittenObjectPlayers(
            Iterable<? extends CWorldObject> objects, NativeWireWriter writer) {
        if(objects==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(CWorldObject obj:objects)
                if(obj instanceof User pc)shared=sendWrittenTo(shared,pc,writer);
        } finally { if(shared!=null)shared.close(); }
    }

    /** Array traversal without an allocating adapter. */
    public static void sendWrittenArray(User[] members,NativeWireWriter writer) {
        if(members==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:members)shared=sendWrittenTo(shared,pc,writer);
        } finally { if(shared!=null)shared.close(); }
    }

    /** The first recipient list is drained before the second, including duplicates. */
    public static void sendWrittenGroups(
            Iterable<? extends User> first,
            Iterable<? extends User> second,NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            if(first!=null)for(User pc:first)
                shared=sendWrittenTo(shared,pc,writer);
            if(second!=null)for(User pc:second)
                shared=sendWrittenTo(shared,pc,writer);
        } finally { if(shared!=null)shared.close(); }
    }

    public static void sendWrittenAllPlayable(NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:CWorld.getInstance().getAllPlayers()) {
                if(pc==null||pc.isPrivateShop()||!pc.is_world())continue;
                shared=sendWrittenTo(shared,pc,writer);
            }
        } finally { if(shared!=null)shared.close(); }
    }

    public static void sendWrittenAllGms(NativeWireWriter writer) {
        if(writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:CWorld.getInstance().getAllPlayers()) {
                if(pc!=null&&pc.isGm())shared=sendWrittenTo(shared,pc,writer);
            }
        } finally { if(shared!=null)shared.close(); }
    }

    /** Rare >16KiB area attack: freeze ONE immutable off-heap wire frame.
     * Source is copied into the existing direct CIO FIFO lease per socket;
     * no Java byte[] broadcaster, no worker, no duplicate-suppression.
     * This preserves self-first followed by exact visible-player traversal.
     */
    public static void sendWrittenLargeSelfAndVisible(
            CCreature anchor,
            int length,NativeWireWriter writer) {
        if(anchor==null||writer==null)return;
        if(length<=16384||length>0xFFFF)
            throw new IllegalArgumentException("large SC area frame length "+length);
        final CMap terrain = anchor.getMap();
        try (var shared = new CAsyncSendConstBuffer(writer, anchor.getId(), Integer.MAX_VALUE, length)) {
            if (anchor instanceof User pc) sendLargeTo(pc, shared, terrain, anchor);
            try (var viewers = CWorld.getInstance().GetNeighborUsers(anchor, -1)) {
                for (int i = 0; i < viewers.size(); i++) sendLargeTo(viewers.get(i), shared, terrain, anchor);
            }
        }
    }

    private static void sendLargeTo(User pc, CAsyncSendConstBuffer shared, CMap terrain, CWorldObject anchor) {
        final CUserSocket socket;
        try { socket = eligibleBroadcastSocket(pc); }
        catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
            return;
        }
        if (socket == null) return;
        try { shared.sendScoped(socket, pc, terrain, anchor, -1, null, true); }
        catch (RuntimeException failure) {
            // Only a frozen frame can safely be reused for the remaining recipients.
            if (!shared.hasFrozenSource()) throw failure;
            logOptionalNoticeFailure(failure);
        }
    }

    public static void sendWrittenLarge(
            CWorldObject anchor,int length,NativeWireWriter writer) {
        if(anchor==null||writer==null)return;
        if(length<=16384||length>0xFFFF)
            throw new IllegalArgumentException("large SC wire length "+length);
        final CMap terrain = anchor.getMap();
        final CWorld world=CWorld.getInstance();
        final List<User> visible=world.borrowVisiblePlayerFast(anchor);
        try (var shared = new CAsyncSendConstBuffer(writer, anchor.getId(), Integer.MAX_VALUE, length)) {
            for(User pc:visible) {
                try {
                    if(!CTLMFilter.sameWorldOther(anchor,pc))continue;
                } catch(RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                sendLargeTo(pc, shared, terrain, anchor);
            }
        } finally {
            world.releaseVisiblePlayerFast(visible);
        }
    }

    /** World-wide public notices: isolate one socket's enqueue failure, not
     * a broken packet writer. All successful recipients retain their original
     * order and share a single frozen Native source. No alternate SEND route.
     */
    public static void sendWrittenAll(NativeWireWriter writer) {
        if (writer == null) return;
        try {
            sendWrittenRecipientsBestEffort(CWorld.getInstance().getAllPlayers(), writer);
        } catch(RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        }
    }

    /** Proto.sendRaw payload already has its opcode and trailer but no
     * 2-byte framing. Freeze it once, write straight into the Native slab.
     * Protocol-valid >16KiB payload uses existing direct FIFO.
     */
    public static CAsyncSendConstBuffer openRaw(byte[] encoded) {
        if (encoded == null || encoded.length == 0
                || encoded.length > CIOBufferPool.MAX_WIRE_BYTES - CIOBufferPool.HEADER_BYTES) return null;
        return fromRawSnapshot(encoded.clone());
    }

    /** Transfers an exclusively owned, finished payload. The caller must never mutate it again. */
    public static CAsyncSendConstBuffer openOwnedRaw(byte[] encoded) {
        if (encoded == null || encoded.length == 0
                || encoded.length > CIOBufferPool.MAX_WIRE_BYTES - CIOBufferPool.HEADER_BYTES) return null;
        return fromRawSnapshot(encoded);
    }

    private static CAsyncSendConstBuffer fromRawSnapshot(byte[] snapshot) {
        final int wireLength = snapshot.length + CIOBufferPool.HEADER_BYTES;
        return new CAsyncSendConstBuffer(
                b -> b.put(snapshot), Integer.MIN_VALUE, Integer.MAX_VALUE,
                wireLength > CIOBufferPool.SMALL_SEND_BYTES ? wireLength : 0);
    }

    /** Array fanout without an iterable adapter, one frame for all members. */
    public static void sendRawArray(User[] recipients,byte[] encoded) {
        if(recipients==null || recipients.length==0)return;
        sendRawArray(recipients, openRaw(encoded));
    }

    public static void sendOwnedRawArray(User[] recipients, byte[] encoded) {
        if (recipients == null || recipients.length == 0) return;
        sendRawArray(recipients, openOwnedRaw(encoded));
    }

    private static void sendRawArray(User[] recipients, CAsyncSendConstBuffer shared) {
        if (shared == null) return;
        try (shared) {
            for (User pc : recipients) sendRecipient(shared, pc);
        }
    }

    public static void sendRawRecipients(Iterable<? extends User> recipients,
            byte[] encoded) {
        if(recipients==null)return;
        try(var shared=openRaw(encoded)) {
            if(shared==null)return;
            for(User pc:recipients)sendRecipient(shared,pc);
        }
    }

    public static void sendRawSelfAndVisible(User self,byte[] encoded) {
        if(self==null)return;
        final CMap terrain = self.getMap();
        try(var shared=openRaw(encoded)) {
            if(shared==null)return;
            sendRawVisibleRecipient(shared, self, terrain, self);
            try (var viewers = CWorld.getInstance().GetNeighborUsers(self, -1)) {
                for (int i = 0; i < viewers.size(); i++) sendRawVisibleRecipient(shared, viewers.get(i), terrain, self);
            }
        }
    }

    private static void sendRawVisibleRecipient(CAsyncSendConstBuffer shared, User pc,
            CMap terrain, CWorldObject anchor) {
        final CUserSocket socket = eligibleBroadcastSocket(pc);
        if (socket != null) shared.sendScoped(socket, pc, terrain, anchor, -1, null, false);
    }

            /**
     * Send identical frames in recipient-major order. Previous behavior was
     * for each visible PC: send all display effects in input array order.
     * Team filtering, map iteration order, and socket FIFO are unchanged.
     * This method never serializes inside the recipient iteration.
     */
    public static void sendWrittenMapTeam(int mapId,int teamId,NativeWireWriter writer) {
        if (writer != null) sendWrittenMapTeam(CWorldMap.getInstance().findMap(mapId), teamId, writer);
    }

    public static void sendWrittenMapTeam(CMap terrain, int teamId, NativeWireWriter writer) {
        if (writer == null || !currentTerrain(terrain)) return;
        final Integer expectedTeam = teamId;
        CAsyncSendConstBuffer shared=null;
        try{
            for(User pc:CWorld.getInstance().getVisiblePlayers(terrain)){
                if(pc==null||pc.get_current_combat_team_id()!=teamId)continue;
                shared=sendWrittenTo(shared,pc,writer,terrain,null,expectedTeam);
            }
        }finally{if(shared!=null)shared.close();}
    }

    public static void sendWrittenMapTeamFrames(int mapId,int teamId,boolean teamOnly,
                                                 NativeWireWriter[] writers){
        if (writers != null && writers.length != 0)
            sendWrittenMapTeamFrames(CWorldMap.getInstance().findMap(mapId), teamId, teamOnly, writers);
    }

    public static void sendWrittenMapTeamFrames(CMap terrain, int teamId, boolean teamOnly,
            NativeWireWriter[] writers) {
        if (writers == null || writers.length == 0 || !currentTerrain(terrain)) return;
        final Integer expectedTeam = teamOnly ? teamId : null;
        final CAsyncSendConstBuffer[] shared=new CAsyncSendConstBuffer[writers.length];
        Throwable primaryFailure = null;
        try{
            for(int i=0;i<writers.length;i++){
                if(writers[i]==null)return;
                shared[i]=new CAsyncSendConstBuffer(writers[i],Integer.MIN_VALUE,Integer.MAX_VALUE);
            }
            for(User pc:CWorld.getInstance().getVisiblePlayers(terrain)){
                final CUserSocket socket;
                try {
                    if(pc==null||(teamOnly&&pc.get_current_combat_team_id()!=teamId))continue;
                    socket=eligibleBroadcastSocket(pc);
                } catch(RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                    continue;
                }
                if(socket==null)continue;
                for(CAsyncSendConstBuffer source:shared) {
                    try {
                        if (!source.sendScoped(socket,pc,terrain,null,-1,expectedTeam,true)) break;
                    }
                    catch(RuntimeException failure) {
                        // Invalid source is fatal for the entire effect set;
                        // a single failed recipient must not skip the next team member.
                        if(!source.hasFrozenSource())throw failure;
                        logOptionalNoticeFailure(failure);
                        break; // stop this recipient's remaining frames only
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            closeAllFrameSources(shared, primaryFailure);
        }
    }

    /** Always release every Native source; a failed release must not strand
     * the remaining frames or conceal an earlier SEND/encode failure. */
    private static void closeAllFrameSources(
            CAsyncSendConstBuffer[] sources, Throwable pending) {
        Throwable failure = pending;
        for (CAsyncSendConstBuffer source : sources) {
            if (source == null) continue;
            try { source.close(); }
            catch (RuntimeException | Error closeFailure) {
                if (failure == null) failure = closeFailure;
                else if (failure != closeFailure) failure.addSuppressed(closeFailure);
            }
        }
        if (pending == null && failure != null) {
            if (failure instanceof RuntimeException runtime) throw runtime;
            throw (Error) failure;
        }
    }

            /** One recipient of an already opened native shared frame. Allows
     * side effects or other packets between fanout recipients without
     * changing per-client FIFO ordering or allocating new lists.
     */
    public static void sendRecipient(CAsyncSendConstBuffer shared,User pc) {
        if (shared == null) return;
        final CUserSocket socket = eligibleBroadcastSocket(pc);
        if (socket != null) shared.send(socket, pc.getId());
    }

}
