package l1j.server.server.model;

import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;

import l1j.server.CachedMapReader;
import l1j.server.MapReader;
import l1j.server.TextMapReader;

/** Run from a fresh temporary working directory. No database is needed. */
public final class CachedMapReaderRegression {
    private static final int RETIRED_MAP = 12014;
    private static final int CUSTOM_MAP = 29999;

    public static void main(String[] args) throws Exception {
        if (Files.exists(Path.of("maps")) || Files.exists(Path.of("data"))) {
            throw new IllegalStateException("Use a temporary directory without maps or data");
        }
        WorldShapeRegression.installMapDefinitions();
        Files.createDirectory(Path.of("maps"));
        Files.createDirectories(Path.of("data", "mapcache"));
        writeCache(RETIRED_MAP);
        writeCache(CUSTOM_MAP);

        final var cached = new CachedMapReader();
        final var maps = cached.read();
        if (maps.containsKey(RETIRED_MAP) || !maps.containsKey(CUSTOM_MAP)
                || cached.read(CUSTOM_MAP).getId() != CUSTOM_MAP) {
            throw new AssertionError("Retired map must be skipped and unrelated valid cache must load");
        }
        for (MapReader reader : new MapReader[] {cached, new TextMapReader()}) {
            try {
                reader.read(RETIRED_MAP);
                throw new AssertionError("Direct lookup loaded retired terrain");
            } catch (FileNotFoundException expected) {
                if (!expected.getMessage().contains(Integer.toString(RETIRED_MAP))) throw expected;
            }
        }
        System.out.println("PASS unrelated map cache loads and retired terrain stays unavailable");
    }

    private static void writeCache(int id) throws Exception {
        final Path text = Files.writeString(Path.of("maps", id + ".txt"), "2\n");
        try (var out = new DataOutputStream(Files.newOutputStream(Path.of("data", "mapcache", id + ".map")))) {
            out.writeInt(0x4C314D50); // L1MP
            out.writeInt(1);
            out.writeLong(Files.getLastModifiedTime(text).toMillis());
            out.writeInt(id);
            out.writeInt(32768);
            out.writeInt(32832);
            out.writeInt(1);
            out.writeInt(1);
            out.writeByte(2);
        }
    }
}
