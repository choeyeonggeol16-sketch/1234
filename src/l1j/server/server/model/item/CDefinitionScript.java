package l1j.server.server.model.item;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Editable UTF-8 table definitions. SQL is not executed; rows are temporary loader input. */
public final class CDefinitionScript {
    private CDefinitionScript() {}

    private static final String[] DIGITS = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};

    public static Rows open(String name) throws SQLException {
        if (name == null || !name.matches("[a-z0-9_]+")) throw new SQLException("Invalid definition name");
        try {
            return ItemScript.load("definitions/" + name + ".tsv", "rkern.definition." + name,
                    CDefinitionScript::parse);
        } catch (RuntimeException invalid) {
            throw new SQLException("Cannot load definition " + name, invalid);
        }
    }

    private static Rows parse(String source, BufferedReader reader) throws IOException {
        String first = reader.readLine();
        if (first != null && first.startsWith("\uFEFF")) first = first.substring(1);
        String displayHeader = null;
        if (first != null && first.startsWith("# 한글 항목\t")) {
            displayHeader = first;
            first = reader.readLine();
        }
        if (first == null || !first.startsWith("@columns\t")) throw new IOException(source + ": missing columns");
        String[] columns = first.substring(9).split("\t", -1);
        if (displayHeader != null && displayHeader.split("\t", -1).length != columns.length + 1)
            throw new IOException(source + ": 한글 항목 수 불일치");
        Map<String, Integer> indexes = new HashMap<>(columns.length * 2);
        for (int i = 0; i < columns.length; i++) {
            String column = columns[i].toLowerCase(Locale.ROOT);
            if (column.isEmpty() || indexes.put(column, i) != null)
                throw new IOException(source + ": invalid or duplicate column " + columns[i]);
            // Loaders often use the original mixed-case spelling on every row.
            if (!column.equals(columns[i])) indexes.put(columns[i], i);
        }
        String keyLine = reader.readLine();
        if (keyLine == null || !(keyLine.equals("@keys") || keyLine.startsWith("@keys\t")))
            throw new IOException(source + ": missing primary key header");
        String[] keys = keyLine.equals("@keys") ? new String[0] : keyLine.substring(6).split("\t", -1);
        int[] keyIndexes = new int[keys.length];
        HashSet<Integer> keyColumns = new HashSet<>();
        for (int i = 0; i < keys.length; i++) {
            Integer index = indexes.get(keys[i].toLowerCase(Locale.ROOT));
            if (index == null || !keyColumns.add(index)) throw new IOException(source + ": invalid primary key");
            keyIndexes[i] = index;
        }
        // Every row in this file uses the same key shape. Keep the decoded
        // strings as-is so "01" and "1" remain distinct primary keys.
        HashSet<Object> seen = keys.length == 0 ? null : new HashSet<>();
        ArrayList<String[]> values = new ArrayList<>();
        String line;
        int lineNo = displayHeader == null ? 2 : 3;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            String[] fields = readFields(line, columns.length, values.isEmpty() ? null : values.getLast(),
                    source, lineNo);
            if (seen != null) {
                for (int index : keyIndexes) {
                    if (fields[index] == null) throw new IOException(source + ":" + lineNo + " null primary key");
                }
                Object key = switch (keyIndexes.length) {
                    case 1 -> fields[keyIndexes[0]];
                    case 2 -> List.of(fields[keyIndexes[0]], fields[keyIndexes[1]]);
                    default -> {
                        var parts = new ArrayList<String>(keyIndexes.length);
                        for (int index : keyIndexes) parts.add(fields[index]);
                        yield parts;
                    }
                };
                if (!seen.add(key)) throw new IOException(source + ":" + lineNo + " duplicate primary key");
            }
            values.add(fields);
        }
        return new Rows(source, indexes, columns, keys, values, displayHeader);
    }

    // Each row owns its slots. Reuse immutable text only when the raw field is
    // identical to the preceding value, with no dictionary retained by the cursor.
    private static String[] readFields(String line, int width, String[] previous,
                                       String source, int lineNo) throws IOException {
        String[] fields = new String[width];
        boolean escaped = line.indexOf('\\') >= 0;
        int start = 0;
        for (int i = 0; i < width; i++) {
            int tab = line.indexOf('\t', start);
            if ((tab < 0) != (i == width - 1))
                throw new IOException(source + ":" + lineNo + " wrong field count");
            int end = tab < 0 ? line.length() : tab;
            int length = end - start;
            String last = previous == null ? null : previous[i];
            if (length == 0) {
                fields[i] = "";
            } else if (length == 1 && line.charAt(start) >= '0' && line.charAt(start) <= '9') {
                fields[i] = DIGITS[line.charAt(start) - '0'];
            } else if (!escaped && last != null && length == last.length() && line.startsWith(last, start)) {
                fields[i] = last;
            } else {
                fields[i] = line.substring(start, end);
            }
            start = end + 1;
        }
        // Validate width before decoding, as for split("\t", -1), including trailing empties.
        if (escaped) {
            for (int i = 0; i < width; i++) fields[i] = decode(fields[i], source, lineNo);
        }
        return fields;
    }


    // Administrative changes are infrequent. Serialize file replacement, validate
    // the complete candidate first, and publish with one atomic rename.
    private static Path editablePath(Rows rows) throws SQLException {
        Path path = Path.of(rows.source).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) throw new SQLException("Install external script before editing: " + rows.source);
        return path;
    }

    private static String encode(String s) {
        if (s == null) return "\\N";
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r")
                .replace("\n", "\\n").replace("\0", "\\0").replace("\b", "\\b").replace("\u001a", "\\Z");
    }

    private static void save(Rows rows) throws SQLException {
        Path path = editablePath(rows), temp = null;
        try {
            temp = Files.createTempFile(path.getParent(), ".definition-", ".tmp");
            try (BufferedWriter out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                if (rows.displayHeader != null) {
                    out.write(rows.displayHeader); out.newLine();
                }
                out.write("@columns\t" + String.join("\t", rows.columnNames)); out.newLine();
                out.write("@keys"); if (rows.keyNames.length != 0) out.write("\t" + String.join("\t", rows.keyNames));
                out.newLine();
                for (String[] row : rows.rows) {
                    for (int i = 0; i < row.length; i++) {
                        if (i != 0) out.write('\t');
                        out.write(encode(row[i]));
                    }
                    out.newLine();
                }
            }
            try (var reader = Files.newBufferedReader(temp, StandardCharsets.UTF_8);
                 Rows verified = parse(temp.toString(), reader)) {
                if (verified.rows.size() != rows.rows.size()) throw new IOException("Definition row count mismatch");
            }
            try (var channel = java.nio.channels.FileChannel.open(temp, java.nio.file.StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } catch (IOException | RuntimeException failure) {
            throw new SQLException("Cannot replace definition " + path, failure);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
        }
    }

    public static synchronized void updateItemId(String table, int itemId, boolean add) throws SQLException {
        if (!(table.equals("autoloot") || table.equals("nodropitem") || table.equals("notradable") || table.equals("noshopandware")))
            throw new SQLException("Not an editable item restriction: " + table);
        if (itemId <= 0) throw new SQLException("Invalid item ID");
        try (Rows rows = open(table)) {
            final int id = rows.index("item_id") - 1;
            boolean found = false;
            for (String[] row : rows.rows) if (Integer.parseInt(row[id]) == itemId) { found = true; break; }
            if (found == add) return;
            if (add) {
                String[] row = new String[rows.width];
                row[id] = Integer.toString(itemId);
                rows.rows.add(row);
            } else {
                rows.rows.removeIf(row -> Integer.parseInt(row[id]) == itemId);
            }
            save(rows);
        }
    }

    public static synchronized void replaceSearchShop(int[] itemIds) throws SQLException {
        try (Rows rows = open("shop")) {
            int npc = rows.index("npc_id") - 1;
            rows.rows.removeIf(row -> Integer.parseInt(row[npc]) == 8);
            for (int itemId : itemIds) {
                if (itemId < 0) throw new SQLException("Invalid search item ID");
                String[] row = new String[rows.width];
                put(rows, row, "npc_id", 8); put(rows, row, "item_id", itemId);
                put(rows, row, "order_id", 0); put(rows, row, "selling_price", 1);
                put(rows, row, "pack_count", 0); put(rows, row, "purchasing_price", -1);
                put(rows, row, "enchant", 0); put(rows, row, "time_limit", "false");
                rows.rows.add(row);
            }
            save(rows);
        }
    }

    private static void put(Rows rows, String[] row, String column, Object value) throws SQLException {
        row[rows.index(column) - 1] = value == null ? null : value.toString();
    }

    // The sequence file preserves the DB's high-water mark, including deleted
    // IDs. Reserve before writing the spawn; an interrupted write only leaves a gap.
    private static int reserveSpawnId(Rows rows) throws SQLException {
        final Path path = editablePath(rows);
        final Path sequence = path.resolveSibling(path.getFileName().toString() + ".next-id");
        long next = 1L;
        int idColumn = rows.index("id") - 1;
        for (String[] row : rows.rows) next = Math.max(next, Long.parseLong(row[idColumn]) + 1L);
        Path temp = null;
        try {
            if (Files.exists(sequence)) next = Math.max(next, Long.parseLong(Files.readString(sequence).strip()));
            if (next > Integer.MAX_VALUE || next <= 0L) throw new SQLException("Spawn definition ID space exhausted");
            temp = Files.createTempFile(path.getParent(), ".spawn-sequence-", ".tmp");
            Files.writeString(temp, Long.toString(next + 1L), StandardCharsets.US_ASCII);
            try (var channel = java.nio.channels.FileChannel.open(temp, java.nio.file.StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, sequence, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
            return (int) next;
        } catch (IOException | RuntimeException failure) {
            throw new SQLException("Cannot reserve spawn definition ID", failure);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
        }
    }

    public static synchronized void addSpawn(String table, Map<String, ?> values) throws SQLException {
        if (!(table.equals("spawnlist") || table.equals("spawnlist_npc"))) throw new SQLException("Not a spawn definition");
        try (Rows rows = open(table)) {
            String[] row = new String[rows.width];
            java.util.Arrays.fill(row, "0");
            put(rows, row, "location", "");
            if (table.equals("spawnlist")) put(rows, row, "respawn_screen", 1);
            for (Map.Entry<String, ?> value : values.entrySet()) {
                if ("id".equalsIgnoreCase(value.getKey())) throw new SQLException("ID is allocated by the definition file");
                put(rows, row, value.getKey(), value.getValue());
            }
            put(rows, row, "id", reserveSpawnId(rows));
            rows.rows.add(row);
            save(rows);
        }
    }

    public static synchronized int removeNpcSpawn(int npcId, int map, int x, int y, Integer id) throws SQLException {
        try (Rows rows = open("spawnlist_npc")) {
            int a = rows.index("npc_templateid") - 1, b = rows.index("mapid") - 1;
            int c = rows.index("locx") - 1, d = rows.index("locy") - 1, e = rows.index("id") - 1;
            int before = rows.rows.size();
            rows.rows.removeIf(row -> Integer.parseInt(row[a]) == npcId && Integer.parseInt(row[b]) == map
                    && Integer.parseInt(row[c]) == x && Integer.parseInt(row[d]) == y
                    && (id == null || Integer.parseInt(row[e]) == id.intValue()));
            int removed = before - rows.rows.size();
            if (removed != 0) save(rows);
            return removed;
        }
    }

    private static String decode(String s, String source, int line) throws IOException {
        if (s.equals("\\N")) return null;
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') { out.append(c); continue; }
            if (++i == s.length()) throw new IOException(source + ":" + line + " incomplete escape");
            switch (s.charAt(i)) {
                case '\\' -> out.append('\\');
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'n' -> out.append('\n');
                case '0' -> out.append('\0');
                case 'b' -> out.append('\b');
                case 'Z' -> out.append('\u001a');
                default -> throw new IOException(source + ":" + line + " invalid escape");
            }
        }
        return out.toString();
    }

    /** Typed column access only. The loader retains ownership of the cursor. */
    public interface Row {
        int getInt(String column) throws SQLException;
        long getLong(String column) throws SQLException;
        short getShort(String column) throws SQLException;
        double getDouble(String column) throws SQLException;
        boolean getBoolean(String column) throws SQLException;
        String getString(String column) throws SQLException;

        static Row jdbc(ResultSet result) {
            return new JdbcRow(result);
        }
    }

    private record JdbcRow(ResultSet result) implements Row {
        public int getInt(String column) throws SQLException { return result.getInt(column); }
        public long getLong(String column) throws SQLException { return result.getLong(column); }
        public short getShort(String column) throws SQLException { return result.getShort(column); }
        public double getDouble(String column) throws SQLException { return result.getDouble(column); }
        public boolean getBoolean(String column) throws SQLException { return result.getBoolean(column); }
        public String getString(String column) throws SQLException { return result.getString(column); }
    }

    /** A short-lived cursor, not a JDBC adapter. The caller retains its native data structure. */
    public static final class Rows implements AutoCloseable, Row {
        private final String source;
        private final Map<String, Integer> columns;
        private final int width;
        private final String[] columnNames, keyNames;
        private final String displayHeader;
        private ArrayList<String[]> rows;
        private int position = -1;
        private boolean wasNull;
        private Rows(String source, Map<String, Integer> columns, String[] names, String[] keys, ArrayList<String[]> rows, String displayHeader) {
            this.source = source; this.columns = columns; this.width = names.length; this.rows = rows;
            this.columnNames = names; this.keyNames = keys;
            this.displayHeader = displayHeader;
        }
        public boolean next() throws SQLException {
            if (rows == null) throw new SQLException(source + ": closed definition");
            return ++position < rows.size();
        }
        private int index(String name) throws SQLException {
            Integer i = columns.get(name);
            if (i == null) i = columns.get(name.toLowerCase(Locale.ROOT));
            if (i == null) throw new SQLException(source + ": missing column " + name);
            return i + 1;
        }
        public String getString(int column) throws SQLException {
            if (rows == null || position < 0 || position >= rows.size() || column < 1 || column > width)
                throw new SQLException(source + ": invalid row or column");
            String s = rows.get(position)[column - 1];
            wasNull = s == null;
            return s;
        }
        public String getString(String column) throws SQLException { return getString(index(column)); }
        public boolean wasNull() { return wasNull; }
        public boolean hasColumn(String name) { return columns.containsKey(name.toLowerCase(Locale.ROOT)); }
        public void rewind() throws SQLException {
            if (rows == null) throw new SQLException(source + ": closed definition");
            position = -1; wasNull = false;
        }
        /** Numeric ordering is explicit for former ORDER BY queries. */
        /** Former ORDER BY npc_id, action_name, opened_hour/minute/second. */
        public void orderByEventTime() throws SQLException {
            if (rows == null || position != -1) throw new SQLException(source + ": invalid sort state");
            final int npc = index("npc_id") - 1, action = index("action_name") - 1;
            final int hour = index("opened_hour") - 1, minute = index("opened_minute") - 1, second = index("opened_second") - 1;
            try {
                rows.sort((a, b) -> {
                    int c = Integer.compare(Integer.parseInt(a[npc]), Integer.parseInt(b[npc]));
                    if (c == 0) c = a[action].compareToIgnoreCase(b[action]);
                    if (c == 0) c = Integer.compare(Integer.parseInt(a[hour]), Integer.parseInt(b[hour]));
                    if (c == 0) c = Integer.compare(Integer.parseInt(a[minute]), Integer.parseInt(b[minute]));
                    if (c == 0) c = Integer.compare(Integer.parseInt(a[second]), Integer.parseInt(b[second]));
                    return c;
                });
            } catch (RuntimeException e) { throw new SQLException(source + ": invalid event order", e); }
        }
        public void orderByInt(boolean descending, String... names) throws SQLException {
            if (rows == null || position != -1 || names.length == 0)
                throw new SQLException(source + ": invalid sort state");
            final int[] indexes = new int[names.length];
            for (int i = 0; i < indexes.length; i++) indexes[i] = index(names[i]) - 1;
            try {
                rows.sort((left, right) -> {
                    for (int i : indexes) {
                        int a = Integer.parseInt(left[i]), b = Integer.parseInt(right[i]);
                        int order = descending ? Integer.compare(b, a) : Integer.compare(a, b);
                        if (order != 0) return order;
                    }
                    return 0;
                });
            } catch (RuntimeException e) { throw new SQLException(source + ": invalid numeric sort key", e); }
        }
        public byte getByte(int c) throws SQLException { return (byte) integral(c, Byte.MIN_VALUE, Byte.MAX_VALUE); }
        public byte getByte(String c) throws SQLException { return getByte(index(c)); }
        public float getFloat(int c) throws SQLException {
            float v = (float) getDouble(c);
            if (!Float.isFinite(v)) throw new SQLException(source + ": float overflow");
            return v;
        }
        public float getFloat(String c) throws SQLException { return getFloat(index(c)); }
        private SQLException invalid(int c, String s, RuntimeException error) {
            return new SQLException(source + ":" + (position + (displayHeader == null ? 3 : 4)) + " invalid value in column " + c + ": " + s, error);
        }
        private static long parseIntegral(String value) {
            // Up to 18 decimal digits always fit in a signed long. Let the
            // original conversion handle signs alone, fractions and overflow.
            boolean negative = value.startsWith("-");
            int start = negative || value.startsWith("+") ? 1 : 0;
            int digits = value.length() - start;
            if (digits > 0 && digits <= 18) {
                long number = 0;
                for (int i = start; i < value.length(); i++) {
                    int digit = value.charAt(i) - '0';
                    if (digit < 0 || digit > 9) break;
                    number = number * 10 + digit;
                    if (i == value.length() - 1) return negative ? -number : number;
                }
            }
            return new BigDecimal(value).setScale(0, java.math.RoundingMode.DOWN).longValueExact();
        }

        private long integral(int column, long min, long max) throws SQLException {
            String s = getString(column);
            if (s == null || s.isEmpty()) return 0;
            try {
                long v = parseIntegral(s.trim());
                if (v < min || v > max) throw new ArithmeticException("range");
                return v;
            } catch (RuntimeException e) { throw invalid(column, s, e); }
        }
        public int getInt(int c) throws SQLException { return (int) integral(c, Integer.MIN_VALUE, Integer.MAX_VALUE); }
        public int getInt(String c) throws SQLException { return getInt(index(c)); }
        public short getShort(int c) throws SQLException { return (short) integral(c, Short.MIN_VALUE, Short.MAX_VALUE); }
        public short getShort(String c) throws SQLException { return getShort(index(c)); }
        public long getLong(int c) throws SQLException { return integral(c, Long.MIN_VALUE, Long.MAX_VALUE); }
        public long getLong(String c) throws SQLException { return getLong(index(c)); }
        public double getDouble(int c) throws SQLException {
            String s = getString(c);
            if (s == null || s.isEmpty()) return 0;
            try {
                double v = Double.parseDouble(s);
                if (!Double.isFinite(v)) throw new NumberFormatException("non-finite");
                return v;
            } catch (RuntimeException e) { throw invalid(c, s, e); }
        }
        public double getDouble(String c) throws SQLException { return getDouble(index(c)); }
        public boolean getBoolean(int c) throws SQLException {
            String s = getString(c);
            if (s == null || s.isEmpty() || s.equalsIgnoreCase("false") || s.equalsIgnoreCase("n")) return false;
            if (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("y")) return true;
            try { return new BigDecimal(s.trim()).signum() != 0; }
            catch (RuntimeException e) { throw invalid(c, s, e); }
        }
        public boolean getBoolean(String c) throws SQLException { return getBoolean(index(c)); }
        @Override public void close() { rows = null; }
    }
}
