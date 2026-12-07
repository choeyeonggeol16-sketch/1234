package l1j.server.server.model.item;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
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
        if (first == null || !first.startsWith("@columns\t")) throw new IOException(source + ": missing columns");
        String[] columns = first.substring(9).split("\t", -1);
        Map<String, Integer> indexes = new HashMap<>(columns.length * 2);
        for (int i = 0; i < columns.length; i++) {
            String column = columns[i].toLowerCase(Locale.ROOT);
            if (column.isEmpty() || indexes.put(column, i) != null)
                throw new IOException(source + ": invalid or duplicate column " + columns[i]);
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
        HashSet<List<String>> seen = keys.length == 0 ? null : new HashSet<>();
        ArrayList<String[]> values = new ArrayList<>();
        String line;
        int lineNo = 2;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            String[] fields = line.split("\t", -1);
            if (fields.length != columns.length) throw new IOException(source + ":" + lineNo + " wrong field count");
            for (int i = 0; i < fields.length; i++) fields[i] = decode(fields[i], source, lineNo);
            if (seen != null) {
                ArrayList<String> key = new ArrayList<>(keys.length);
                for (int index : keyIndexes) {
                    if (fields[index] == null) throw new IOException(source + ":" + lineNo + " null primary key");
                    key.add(fields[index]);
                }
                if (!seen.add(key)) throw new IOException(source + ":" + lineNo + " duplicate primary key");
            }
            values.add(fields);
        }
        return new Rows(source, indexes, columns.length, values);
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

    /** A short-lived cursor, not a JDBC adapter. The caller retains its native data structure. */
    public static final class Rows implements AutoCloseable {
        private final String source;
        private final Map<String, Integer> columns;
        private final int width;
        private ArrayList<String[]> rows;
        private int position = -1;
        private boolean wasNull;
        private Rows(String source, Map<String, Integer> columns, int width, ArrayList<String[]> rows) {
            this.source = source; this.columns = columns; this.width = width; this.rows = rows;
        }
        public boolean next() throws SQLException {
            if (rows == null) throw new SQLException(source + ": closed definition");
            return ++position < rows.size();
        }
        private int index(String name) throws SQLException {
            Integer i = columns.get(name.toLowerCase(Locale.ROOT));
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
            return new SQLException(source + ":" + (position + 3) + " invalid value in column " + c + ": " + s, error);
        }
        private long integral(int column, long min, long max) throws SQLException {
            String s = getString(column);
            if (s == null || s.isEmpty()) return 0;
            try {
                BigDecimal d = new BigDecimal(s.trim());
                long v = d.setScale(0, java.math.RoundingMode.DOWN).longValueExact();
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
