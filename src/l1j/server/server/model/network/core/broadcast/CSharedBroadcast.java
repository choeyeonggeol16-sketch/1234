// 한 번 조립한 패킷을 여러 수신자에게 전송한다.
package l1j.server.server.model.network.core.broadcast;

import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.connection.CIOBufferEx;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.types.Point;

public final class CSharedBroadcast {
    private CSharedBroadcast() {}
    private static final int FORMAT_ACTION = 1;
    private static final int FORMAT_MOVE = 2;
    public static final int FORMAT_HEADING = 3;
    public static final int FORMAT_SOUND = 4;
    public static final int FORMAT_ONLY_EFFECT = 5;
    public static final int FORMAT_REMOVE_OBJECT = 6;
    public static final int FORMAT_SKILL_SOUND = 7;
    public static final int FORMAT_EFFECT_LOCATION = 8;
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
    public static void sendExtended(
            CWorldObject anchor, int kind, int opcode,
            int p0,int p1,int p2,int p3,int p4,int p5,
            int p6,int p7,int p8,int p9,int p10,boolean fast) {
        if (anchor != null) {
            sendFixed(anchor, anchor.getId(), kind, opcode, true, p0, p1, p2, p3, p4, p5, p6, p7, p8, p9, p10,
                    -1, null, kind != FORMAT_CHANGESHAPE);
        }
    }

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

    @FunctionalInterface
    public interface NativeWireWriter {
        void write(ByteBuffer output);
    }

    private static final Charset MS949 = Charset.forName("MS949");
    private static final ThreadLocal<CharsetEncoder> MS949_ENCODER =
            ThreadLocal.withInitial(() -> MS949.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE));

    public static void writeMS949(ByteBuffer out, String text) {
        final CharsetEncoder encoder = MS949_ENCODER.get().reset();
        var result = encoder.encode(CharBuffer.wrap(text == null ? "" : text), out, true);
        if (result.isOverflow()) throw new BufferOverflowException();
        if (result.isError()) throw new IllegalArgumentException("MS949 encode error");
        result = encoder.flush(out);
        if (result.isOverflow()) throw new BufferOverflowException();
        if (result.isError()) throw new IllegalArgumentException("MS949 flush error");
    }

    public static void sendWritten(CWorldObject anchor,NativeWireWriter writer,boolean fast,
            int radius,Predicate<User> filter) {
        sendWritten(anchor, writer, radius, filter, false);
    }

    public static void sendWrittenBestEffort(CWorldObject anchor, NativeWireWriter writer, boolean fast,
            int radius, Predicate<User> filter) {
        sendWritten(anchor, writer, radius, filter, true);
    }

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
        return sendWrittenOptionalTo(shared, pc, writer, terrain, anchor, teamId, -1);
    }

    private static CAsyncSendConstBuffer sendWrittenOptionalTo(CAsyncSendConstBuffer shared,
            User pc, NativeWireWriter writer, CMap terrain, CWorldObject anchor, Integer teamId, int radius) {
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
        CAsyncSendConstBuffer first=null;
        try {
            if(shared==null) {
                first=new CAsyncSendConstBuffer(
                        writer,Integer.MIN_VALUE,Integer.MAX_VALUE);
                shared=first;
            }
            if (terrain == null && anchor == null) shared.sendBestEffort(socket, recipient);
            else shared.sendScoped(socket, pc, terrain, anchor, radius, teamId, true);
        } catch(RuntimeException failure) {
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

    public static void sendWrittenRecipientsBestEffort(
            Iterable<? extends User> recipients,NativeWireWriter writer) {
        if(recipients==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for (User pc : recipients)
                shared = sendWrittenOptionalTo(shared, pc, writer);
        } catch (UnavailableOptionalSource invalid) {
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
                return;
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
                    return;
                } catch (RuntimeException failure) {
                    logOptionalNoticeFailure(failure);
                }
            }
        } catch (RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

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
                    return;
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

    public static void sendWrittenObjectPlayersBestEffort(
            Iterable<? extends CWorldObject> objects,NativeWireWriter writer) {
        if(objects==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(CWorldObject object:objects)
                if(object instanceof User pc)
                    shared=sendWrittenOptionalTo(shared,pc,writer);
        } catch(UnavailableOptionalSource invalid) {
        } catch(RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        } finally { closeOptional(shared); }
    }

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
        sendSelfAndVisible(anchor, writer, true, false);
    }

    public static void sendWrittenSelfAndVisible(CCreature anchor, NativeWireWriter writer) {
        sendSelfAndVisible(anchor, writer, false, false);
    }

    private static CAsyncSendConstBuffer sendNeighbor(CAsyncSendConstBuffer shared, User pc,
            NativeWireWriter writer, CMap terrain, CWorldObject anchor, boolean optional) {
        return optional ? sendWrittenOptionalTo(shared, pc, writer, terrain, anchor, null)
                : sendWrittenTo(shared, pc, writer, terrain, anchor, null);
    }

    public static void BroadcastSkillEffect(CCreature target, NativeWireWriter writer) {
        if (target == null || !target.isPublishedIn(target.getMap())
                || CWorld.getInstance().findObject(target.getId()) != target) return;
        sendSelfAndVisible(target, writer, true, true);
    }

    private static int effectRadius() {
        final int range = Config.PC_RECOGNIZE_RANGE;
        return range == -1 ? Point.SCREEN_RADIUS : range;
    }

    private static boolean canSeeEffect(User viewer, CCreature target, CMap terrain) {
        return viewer != null && viewer.knownsObject(target) && viewer.canSeeObject(target)
                && target.isPublishedIn(terrain)
                && !(target instanceof User pc && pc.isGmInvis());
    }

    public static void SendSkillEffect(User viewer, CCreature target, NativeWireWriter writer) {
        final CMap terrain = target.getMap();
        if (!canSeeEffect(viewer, target, terrain)
                || CWorld.getInstance().findObject(target.getId()) != target) return;
        try {
            closeOptional(sendWrittenOptionalTo(null, viewer, writer, terrain, target, null, effectRadius()));
        } catch (UnavailableOptionalSource ignored) {
        }
    }

    private static void sendSelfAndVisible(CCreature anchor, NativeWireWriter writer,
            boolean optional, boolean knownOnly) {
        if (anchor == null || writer == null) return;
        final CMap terrain = anchor.getMap();
        CAsyncSendConstBuffer shared = null;
        try {
            if (anchor instanceof User pc)
                shared = sendNeighbor(shared, pc, writer, terrain, anchor, optional);
            final int radius = knownOnly ? effectRadius() : -1;
            try (var viewers = CWorld.getInstance().GetNeighborUsers(anchor, radius)) {
                for (int i = 0; i < viewers.size(); i++) {
                    final User viewer = viewers.get(i);
                    if (knownOnly) {
                        if (canSeeEffect(viewer, anchor, terrain))
                            shared = sendWrittenOptionalTo(shared, viewer, writer, terrain, anchor, null, radius);
                    } else {
                        shared = sendNeighbor(shared, viewer, writer, terrain, anchor, optional);
                    }
                }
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

    private static CAsyncSendConstBuffer sendWrittenTo(
            CAsyncSendConstBuffer shared,User pc,NativeWireWriter writer) {
        return sendWrittenTo(shared, pc, writer, null, null, null);
    }

    private static CAsyncSendConstBuffer sendWrittenTo(CAsyncSendConstBuffer shared, User pc,
            NativeWireWriter writer, CMap terrain, CWorldObject anchor, Integer teamId) {
        final CUserSocket socket = eligibleBroadcastSocket(pc);
        if (socket == null) return shared;
        if(shared==null) {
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

    public static int sendWrittenGroundItem(
            CItem item,
            boolean addKnownObject,NativeWireWriter writer) {
        if(item==null||writer==null)return 0;
        final CMap terrain = item.getMap();
        int viewers=0;
        CAsyncSendConstBuffer shared=null;
        final CWorld world=CWorld.getInstance();
        final int range=Config.PC_RECOGNIZE_RANGE;
        final List<User> visible=world.borrowVisiblePlayerFast(item,range<0?22:range);
        try {
            for(User pc:visible) {
                if(pc==null||pc.isLogoutStarted()||!pc.canSeeObject(item))continue;
                final int sightEpoch=pc.groundSightEpoch();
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

    public static void sendWrittenObjectPlayers(
            Iterable<? extends CWorldObject> objects, NativeWireWriter writer) {
        if(objects==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(CWorldObject obj:objects)
                if(obj instanceof User pc)shared=sendWrittenTo(shared,pc,writer);
        } finally { if(shared!=null)shared.close(); }
    }

    public static void sendWrittenArray(User[] members,NativeWireWriter writer) {
        if(members==null||writer==null)return;
        CAsyncSendConstBuffer shared=null;
        try {
            for(User pc:members)shared=sendWrittenTo(shared,pc,writer);
        } finally { if(shared!=null)shared.close(); }
    }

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

    public static void sendWrittenAll(NativeWireWriter writer) {
        if (writer == null) return;
        try {
            sendWrittenRecipientsBestEffort(CWorld.getInstance().getAllPlayers(), writer);
        } catch(RuntimeException failure) {
            logOptionalNoticeFailure(failure);
        }
    }

    public static CAsyncSendConstBuffer openRaw(byte[] encoded) {
        if (encoded == null || encoded.length == 0
                || encoded.length > CIOBufferPool.MAX_WIRE_BYTES - CIOBufferPool.HEADER_BYTES) return null;
        return fromRawSnapshot(encoded.clone());
    }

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
                        if(!source.hasFrozenSource())throw failure;
                        logOptionalNoticeFailure(failure);
                        break;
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

    public static void sendRecipient(CAsyncSendConstBuffer shared,User pc) {
        if (shared == null) return;
        final CUserSocket socket = eligibleBroadcastSocket(pc);
        if (socket != null) shared.send(socket, pc.getId());
    }

}
