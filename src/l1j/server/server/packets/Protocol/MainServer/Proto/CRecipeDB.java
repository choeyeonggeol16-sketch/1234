package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.Craft;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoInputStream;

/** The recipe lookup and the client list must describe the same completed load. */
public final class CRecipeDB {
    private static final Logger LOG = Logger.getLogger(CRecipeDB.class.getName());
    private record Catalog(Map<Integer, Craft> recipes, List<byte[]> packets) {}
    private static volatile Catalog current = new Catalog(Map.of(), null);

    private CRecipeDB() {}

    public static Map<Integer, Craft> all() { return current.recipes(); }

    // A send retains just its own packet list, never the recipe objects.
    static List<byte[]> packets() { return current.packets(); }

    public static synchronized boolean reload() {
        try {
            publish(readRecipes(Path.of("data", "craftinfo.dat")));
            return true;
        } catch (Exception failure) {
            LOG.log(Level.SEVERE, "Craft data reload failed; previous recipes retained", failure);
            // The original startup sequence still sent LOAD_FINISH without a data file.
            if (current.packets() == null) rebuildPackets();
            return false;
        }
    }

    static synchronized void rebuildPackets() {
        try {
            publish(current.recipes());
        } catch (Exception failure) {
            LOG.log(Level.SEVERE, "Craft packet rebuild failed; previous list retained", failure);
        }
    }

    private static void publish(Map<Integer, Craft> recipes) {
        final List<byte[]> packets = SC_CRAFT_LIST_ALL_ACK.encodeRecipes(recipes.values());
        current = new Catalog(recipes, packets);
    }

    private static Map<Integer, Craft> readRecipes(Path file) throws IOException {
        final var loaded = new HashMap<Integer, Craft>();
        final ProtoInputStream in = ProtoInputStream.newInstance(Files.readAllBytes(file));
        if (in.isAtEnd()) throw new IOException("Empty craftinfo.dat");
        while (!in.isAtEnd()) {
            int tag = in.readTag();
            if (tag == 0) throw new IOException("Invalid recipe tag in craftinfo.dat");
            switch (tag >>> 3) {
            case 1 -> in.readEnum();
            case 2 -> {
                Craft craft = Craft.parse(in.readSlice());
                loaded.put(craft.get_id(), craft);
            }
            default -> in.skipField(tag);
            }
        }
        // Keep the original HashMap iteration order, including last-wins duplicates.
        return Collections.unmodifiableMap(loaded);
    }
}
