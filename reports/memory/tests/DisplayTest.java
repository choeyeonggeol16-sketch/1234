import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.HexFormat;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.item.collection.CollectionSpell;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_CTPacket;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.SC_WAREHOUSE_ITEM_LIST_NOTI;

public class DisplayTest {
    private static ArrayDeque<CollectionSpell> spells(int n) {
        if (n < 0) return null;
        var queue = new ArrayDeque<CollectionSpell>();
        for (int i = 0; i < n; i++) {
            var spell = new CollectionSpell();
            spell.name = "테스트 spell " + i;
            spell.xicon = 256 + i;
            queue.add(spell);
        }
        return queue;
    }

    public static void main(String[] args) throws Exception {
        int expectedPerList = Integer.parseInt(args[0]);
        CWorld world = CWorld.getInstance();
        CompanionClassInfo.do_load();
        if (CObjectDB.GetItem(40005) == null) throw new AssertionError("Missing template");
        int start = world.objectCount();
        MessageDigest proto = MessageDigest.getInstance("SHA-256");
        MessageDigest legacy = MessageDigest.getInstance("SHA-256");
        Method serialize = SC_CTPacket.Data.class.getDeclaredMethod("writeImpl", CUserSocket.class, Assemble.class);
        serialize.setAccessible(true);
        int[] cases = {-1, 0, 1, 5};
        int loops = 1000;
        int first = IdFactory.getInstance().nextId() + 1;
        for (int i = 0; i < loops; i++) {
            var queue = spells(cases[i % cases.length]);
            byte[] wire = SC_WAREHOUSE_ITEM_LIST_NOTI.create_ct_sp_info(queue).encode();
            proto.update(wire);
            if (queue != null && !queue.isEmpty()) throw new AssertionError("consume");
        }
        int protoDelta = world.objectCount() - start;
        var buffer = new Assemble();
        var out = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < loops; i++) {
            int size = cases[i % cases.length];
            var queue = spells(size);
            var data = SC_CTPacket.getSpellList(queue);
            if (queue != null && queue.size() != size) throw new AssertionError("snapshot");
            buffer.armExternal(out, 0, out.capacity());
            buffer.reset(SC_CTPacket.Data.class);
            serialize.invoke(data, null, buffer);
            legacy.update(out.array(), 0, buffer.position());
            buffer.detach();
        }
        int legacyDelta = world.objectCount() - start - protoDelta;
        int after = IdFactory.getInstance().nextId();
        if (after - first != loops * 2) throw new AssertionError("ID sequence");
        int found = 0;
        for (int id = first; id < after; id++) if (world.findObject(id) != null) found++;
        System.out.printf("runs=%d per path, protoDelta=%d legacyDelta=%d findObject=%d idConsumption=%d%n",loops,protoDelta,legacyDelta,found,after-first);
        System.out.println("proto SHA256 " + HexFormat.of().formatHex(proto.digest()));
        System.out.println("legacy SHA256 " + HexFormat.of().formatHex(legacy.digest()));
        if (protoDelta != expectedPerList * loops || legacyDelta != expectedPerList * loops || found != expectedPerList * loops * 2) throw new AssertionError("Registry count");
    }
}
