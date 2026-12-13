package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.combat.arena.dogfight.instance.CDogFightFighter;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject.WorldPutBuilder;
import l1j.server.server.model.world.instance.shared.CEffectTrigger;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;
import l1j.server.server.templates.CNPCClassConst;

import static l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI.*;

public final class PacketCheck {
    static final CUserSocket socket = new CUserSocket();
    static final Random random = new Random(896048);
    static MessageDigest hash;
    static int frames;

    static void check(boolean ok) { if (!ok) throw new AssertionError("frame " + frames); }
    static void number(int n) {
        for (int i = 0; i < 32; i += 8) hash.update((byte) (n >>> i));
    }

    static void record(byte[] body) {
        number(body.length);
        hash.update(body);
        ++frames;
    }

    static void compare(byte[] expected, boolean sent) {
        check(sent && expected != null && socket.body != null && Arrays.equals(expected, socket.body));
        number(socket.capacity);
        record(socket.body);
        socket.body = null;
        socket.empty();
    }

    static byte[] nativeBody(String suffix, Class<?> type, Object source, Object... tail) throws Exception {
        boolean pc = suffix.equals("PcFull");
        Method m = pc ? SC_WorldPutObject.class.getDeclaredMethod("writeNativePcFull",
                ByteBuffer.class, User.class, String.class, boolean.class)
                : SC_WorldPutObject.class.getDeclaredMethod("writeNative" + suffix, ByteBuffer.class, type);
        m.setAccessible(true);
        ByteBuffer out = ByteBuffer.allocateDirect(65535);
        out.position(2);
        if (pc) m.invoke(null, out, source, tail[0], tail[1]);
        else m.invoke(null, out, source);
        var payload = new byte[out.position() - 2];
        out.get(2, payload);
        return payload;
    }

    static void simple() {
        for (int i : new int[]{-1, 0, 1, 2, 3, 4}) {
            var r1 = SC_ACHIEVEMENT_TELEPORT_ACk.eResultCode.fromInt(i);
            var r2 = SC_MONSTER_BOOK_V2_TELEPORT_ACK.eResultCode.fromInt(i);
            var mapped = SC_MONSTER_BOOK_V2_TELEPORT_ACK.eResultCode.from(r1);
            check(mapped.toInt() == (r1 == null ? 1 : i));
            for (int id : new int[]{0, 1, 128, -1, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
                byte[] a = new SC_ACHIEVEMENT_TELEPORT_ACk(r1, id).encode();
                check(Arrays.equals(a, SC_ACHIEVEMENT_TELEPORT_ACk.encodeFields(r1 == null ? 0 : i, id)));
                compare(a, SC_ACHIEVEMENT_TELEPORT_ACk.sendConstructed(socket, r1, id));
                byte[] b = SC_MONSTER_BOOK_V2_TELEPORT_ACK.newInstance(id, ~id, r2).encode();
                check(Arrays.equals(b, SC_MONSTER_BOOK_V2_TELEPORT_ACK.encodeFields(id, ~id, r2)));
                compare(b, SC_MONSTER_BOOK_V2_TELEPORT_ACK.sendNewInstance(socket, id, ~id, r2));
            }
        }
        compare(SC_MONSTER_BOOK_V2_TELEPORT_ACK.newInstance().encode(),
                SC_MONSTER_BOOK_V2_TELEPORT_ACK.sendConstructed(socket));
        for (int i = 0; i < 48; i++) {
            int id = random.nextInt();
            var box = SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box.of(i, -i, id, ~id);
            byte[] a = SC_BOX_ATTR_CHANGE_NOTI_PACKET.createBox(id, box, i);
            check(Arrays.equals(a, SC_BOX_ATTR_CHANGE_NOTI_PACKET.encodeFields(id, box, i)));
            compare(a, SC_BOX_ATTR_CHANGE_NOTI_PACKET.sendConstructed(socket, id, box, i));
        }
        for (int i = 0; i < 3; i++) {
            var v = SC_MONSTER_BOOK_V2_INFO_NOTI.newInstance();
            if (i > 0) v.set_info(MonsterBookV2Info.newInstance());
            if (i > 1) {
                var sys = MonsterBookV2Info.SystemT.newInstance();
                sys.set_min_level(72);
                v.get_info().set_system(sys);
            }
            byte[] a = v.encode();
            check(Arrays.equals(a, SC_MONSTER_BOOK_V2_INFO_NOTI.encodeFields(v.get_info())));
            compare(a, SC_MONSTER_BOOK_V2_INFO_NOTI.sendFields(socket, v.get_info()));
        }
        compare(SC_MONSTER_BOOK_V2_INFO_NOTI.newInstance().encode(), SC_MONSTER_BOOK_V2_INFO_NOTI.sendNewInstance(socket));
        System.out.println("PASS teleports, null enums, box coordinates and nested info");
    }

    static void optionalFields() throws Exception {
        Method[] setters = Arrays.stream(SC_WORLD_PUT_OBJECT_NOTI.class.getDeclaredMethods())
                .filter(m -> m.getName().startsWith("set_"))
                .sorted(java.util.Comparator.comparing(Method::getName)).toArray(Method[]::new);
        check(setters.length == 40);
        for (int round = 0; round < 132; round++) {
            var p = newInstance();
            for (int i = 0; i < setters.length; i++) {
                if (round < 40 ? round != i : round > 40 && random.nextBoolean()) continue;
                var m = setters[i];
                Class<?> type = m.getParameterTypes()[0];
                Object value;
                if (type == int.class) value = random.nextInt();
                else if (type == boolean.class) value = random.nextBoolean();
                else if (type == String.class) value = round % 5 == 0 ? null : "대상" + i;
                else value = new Companion().set_move_delay_reduce(1.25)
                            .set_attack_delay_reduce(-0.004).set_pvp_dmg_ratio(7311);
                m.invoke(p, value);
            }
            record(p.encode());
        }
        compare(newInstance().encode(), sendConstructed(socket));
        System.out.println("PASS all 40 field masks, optional fields and companion");
    }

    static <T extends CNPC> T npc(T n) throws Exception {
        var template = new CNPCClassConst();
        template.set_npcId(9001);
        var f = CNPC.class.getDeclaredField("_npcTemplate");
        f.setAccessible(true);
        f.set(n, template);
        n.setId(1511);
        n.setName("도전자");
        n.setNameId("$339");
        n.setTitle("표식");
        n.setX(32787);
        n.setY(32788);
        n.setHeading(3);
        n.setTempLawful(-200);
        return n;
    }

    static void objects() throws Exception {
        var ctor = CEffectTrigger.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        var t = ctor.newInstance();
        t.setId(90);
        t.setX(36000); t.setY(33001); t.set_action(3); t.set_sprite(123456);
        compare(newInstance(t).encode(), sendNewInstance(socket, t));
        CNPC n = npc(new CNPC(null));
        for (String name : new String[]{null, "", "상점😃", "A".repeat(432)}) {
            for (boolean ghost : new boolean[]{true, false})
                compare(newNameChat(n, name, ghost).encode(), sendNameChat(socket, n, name, ghost));
        }
        compare(newInstance(n).encode(), sendNewInstance(socket, n));
        compare(nativeBody("Npc", CNPC.class, n), SC_WorldPutObject.sendNpc(socket, n));
        var dog = npc(new CDogFightFighter());
        for (int time : new int[]{-1, 0, 1, 123456789}) {
            dog.set_explosion_time_millis(time);
            compare(newInstance(dog).encode(), sendNewInstance(socket, dog));
        }
        var owner = new User();
        owner.setId(87);
        owner.setName("주인");
        var doll = new CMagicDoll();
        doll.master = owner; doll.setId(123); doll.setX(30000); doll.setY(30001);
        for (boolean fail : new boolean[]{false, true}) {
            doll.fail = fail;
            compare(newInstance(doll).encode(), sendNewInstance(socket, doll));
        }
        compare(newInstance().encode(), sendNewInstance(socket, (CMagicDoll) null));
        var summon = npc(new CSummon());
        summon.setMaster(owner);
        for (User viewer : new User[]{null, owner, new User()})
            compare(newInstance(summon, viewer).encode(), sendNewInstance(socket, summon, viewer));
        compare(newInstance().encode(), sendNewInstance(socket, (CSummon) null, owner));
        System.out.println("PASS trigger, NPC, name/ghost, fighter timer, doll and summon ownership");
    }

    static final class Player extends User {
        boolean hasted, hidden, fail;
        final StringBuilder events = new StringBuilder();
        @Override public boolean isHaste() {
            events.append('h');
            if (fail) throw new IllegalStateException("speed read");
            return hasted;
        }
        @Override public boolean isBrave() { events.append('b'); return true; }
        @Override public boolean isGhost() { events.append('g'); return false; }
        @Override public boolean isInvisble() { return hidden; }
    }

    static void direct() throws Exception {
        var pc = new Player();
        pc.setId(19831); pc.setName("테스트"); pc.setTitle("칭호");
        pc.setX(27844); pc.setY(30001); pc.setHeading(5);
        for (boolean reveal : new boolean[]{false, true}) {
            for (boolean hidden : new boolean[]{false, true}) {
                pc.hidden = hidden;
                pc.hasted = true;
                pc.events.setLength(0);
                byte[] expected = nativeBody("PcFull", User.class, pc, "이름", reveal);
                check(pc.events.toString().equals("hbg"));
                pc.hasted = false;
                pc.events.setLength(0);
                socket.onReserve = () -> {
                    pc.events.append('r');
                    pc.hasted = true;
                };
                compare(expected, SC_WorldPutObject.sendPcFull(socket, pc, "이름", reveal));
                check(pc.events.toString().equals("grhb"));
                socket.onReserve = null;
            }
        }
        var builder = new WorldPutBuilder();
        for (int i = 0; i < 128; i++) {
            builder.set_object_id(i).set_x(random.nextInt()).set_y(random.nextInt()).set_h(i & 7)
                    .set_action(i % 21).set_sprid(256 + i).set_right_size(i).set_law_full(-i)
                    .set_name(i % 3 == 0 ? null : "김" + i).set_title("Tx" + i)
                    .set_move_speed(i % 5).set_brave_speed(i % 3).set_is_paralyzed((i & 1) != 0)
                    .set_is_use((i & 2) != 0).set_is_invisible((i & 4) != 0).set_poisoned((i & 8) != 0);
            compare(nativeBody("Builder", WorldPutBuilder.class, builder),
                    SC_WorldPutObject.sendBuilder(socket, builder));
        }
        int begins = socket.begins;
        builder.set_name("A".repeat(33000));
        check(!SC_WorldPutObject.sendBuilder(socket, builder));
        try {
            nativeBody("Builder", WorldPutBuilder.class, builder);
            throw new AssertionError("native oversized name accepted");
        } catch (InvocationTargetException e) {
            check(e.getCause() instanceof IllegalStateException && e.getCause().getMessage().contains("33000"));
        }
        builder.set_name("복원");
        check(!SC_WorldPutObject.sendNpc(socket, new CNPC(null)));
        check(!SC_WorldPutObject.sendPcFull(socket, new Player()));
        socket.connected = false;
        check(!SC_WorldPutObject.sendBuilder(socket, builder));
        socket.connected = true;
        check(socket.begins == begins);
        int aborted = socket.aborts;
        socket.reserve = false;
        check(!SC_WorldPutObject.sendBuilder(socket, builder));
        check(socket.aborts == aborted);
        socket.reserve = true;
        socket.commit = false;
        check(!SC_WorldPutObject.sendBuilder(socket, builder));
        check(!SC_WorldPutObject.sendPcFull(socket, pc));
        check(!SC_WorldPutObject.sendNpc(socket, npc(new CNPC(null))));
        check(!sendConstructed(socket));
        check(socket.aborts == aborted + 4);
        socket.commit = true;
        pc.fail = true;
        check(!SC_WorldPutObject.sendPcFull(socket, pc));
        check(socket.aborts == aborted + 5);
        try {
            nativeBody("PcFull", User.class, pc, null, false);
            throw new AssertionError("native error suppressed");
        } catch (InvocationTargetException e) {
            check(e.getCause() instanceof IllegalStateException && "speed read".equals(e.getCause().getMessage()));
        }
        pc.fail = false;
        socket.empty();
        compare(nativeBody("Builder", WorldPutBuilder.class, builder),
                SC_WorldPutObject.sendBuilder(socket, builder));
        System.out.println("PASS speed timing, visibility, 128 builders, oversized reserve, rejected writes and recovery");
    }

    public static void main(String[] args) throws Exception {
        hash = MessageDigest.getInstance("SHA-256");
        simple(); optionalFields(); objects(); direct();
        System.out.println("PASS frames=" + frames + " admitted=" + socket.commits + " aborts=" + socket.aborts
                + " sha256=" + HexFormat.of().formatHex(hash.digest()));
    }
}
