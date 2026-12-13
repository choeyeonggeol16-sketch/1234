import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.IdentityHashMap;

import l1j.server.server.datatables.MobSkillTable;
import l1j.server.server.templates.CMobSkill;

/** Run in an empty working directory. Requires --add-opens java.base/java.lang=ALL-UNNAMED. */
public class MobSkillCheck {
    private static Instrumentation instrumentation;
    public static void premain(String options, Instrumentation agent) { instrumentation = agent; }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static final IdentityHashMap<Object,Boolean> seen = new IdentityHashMap<>();
    private static long bytes;
    private static boolean count(Object value) {
        if (value == null || seen.put(value, Boolean.TRUE) != null) return false;
        bytes += instrumentation.getObjectSize(value);
        return true;
    }

    private static void inspect(MobSkillTable table) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        Field storage = String.class.getDeclaredField("value");
        storage.setAccessible(true);
        var map = table.getMobSkills();
        check(table.isInitialized() && map.size() == 1727);
        count(table);
        count(map);
        for (Class<?> t = map.getClass(); t != null; t = t.getSuperclass()) {
            for (var field : t.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType().isArray()) {
                    field.setAccessible(true);
                    count(field.get(map));
                }
            }
        }
        int slots = 0, strings = 0;
        long nameBytes = 0;
        for (int id : map.keys()) { // Keep native order in the digest.
            CMobSkill skill = table.getTemplate(id);
            check(skill.get_mobid() == id && skill.getSkills().length == skill.getSkillSize());
            count(skill);
            count(skill.getSkills());
            String name = skill.getMobName();
            long start = bytes;
            if (count(name)) {
                strings++;
                count(storage.get(name));
            }
            nameBytes += bytes - start;
            out.writeInt(id);
            out.writeBoolean(name != null);
            if (name != null) out.writeUTF(name);
            out.writeInt(skill.getSkillSize());
            int index = 0;
            for (var entry : skill.getSkills()) {
                check(count(entry)); // Public mutable entries must be separate even for holes.
                out.writeInt(entry.type);
                out.writeInt(entry.triRnd);
                out.writeInt(entry.triHp);
                out.writeInt(entry.triCompanionHp);
                out.writeInt(entry.triRange);
                out.writeInt(entry.triCount);
                out.writeInt(entry.changeTarget);
                out.writeInt(entry.range);
                out.writeInt(entry.areaWidth);
                out.writeInt(entry.areaHeight);
                out.writeInt(entry.leverage);
                out.writeInt(entry.skillId);
                out.writeInt(entry.gfxid);
                out.writeInt(entry.actid);
                out.writeInt(entry.summon);
                out.writeInt(entry.summonMin);
                out.writeInt(entry.summonMax);
                out.writeInt(entry.polyId);
                for (int d = 0; d < 20; d++) out.writeBoolean(skill.isTriggerDistance(index, d));
                slots++;
                index++;
            }
        }
        check(slots == 3536);
        System.out.println("SIZE mobskill bytes="+bytes+" names="+strings+" nameBytes="+nameBytes);
        System.out.println("PASS mobs="+map.size()+" slots="+slots+" fields=18 sha256="+HexFormat.of().formatHex(digest.digest()));
    }

    private static void measure() {
        var allocation = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        MobSkillTable.reload();
        MobSkillTable.reload();
        long[] samples = new long[5];
        for (int i=0; i<samples.length; i++) {
            long start = allocation.getCurrentThreadAllocatedBytes();
            MobSkillTable.reload();
            samples[i] = allocation.getCurrentThreadAllocatedBytes() - start;
        }
        Arrays.sort(samples);
        System.out.println("ALLOC mobskill medianBytes="+samples[2]+" samples="+Arrays.toString(samples));
    }

    private static void fixtures(Path source) throws Exception {
        var lines = Files.readAllLines(source);
        String header = String.join("\n", lines.subList(0,3))+"\n";
        String tail = "\t2\t90\t0\t0\t-3\t0\t0\t0\t0\t0\t81\t33\t0\t0\t0\t0\t0\t0\n";
        String same = "공통 ";
        Path input = Path.of("test-mobskill.tsv").toAbsolutePath();
        System.setProperty("rkern.definition.mobskill",input.toString());
        Files.writeString(input, header + "0\t8\t"+same+tail+"-1\t1\t"+same+tail
                + "2147483647\t0\t\\N"+tail+"0\t00\t첫째"+tail+"0\t08\t"+same+tail);
        MobSkillTable.reload();
        var valid = MobSkillTable.getInstance();
        var zero = valid.getTemplate(0);
        check(zero.getSkillSize() == 9 && same.equals(zero.getMobName()));
        check(zero.getSkillId(8) == 33 && zero.getLeverage(8) == 0 && zero.getType(7) == 0);
        check(valid.getTemplate(Integer.MAX_VALUE).getMobName() == null);
        zero.setTriggerRandom(8, 99);
        zero.setMobName("다름");
        zero.setType(7, 3);
        var negative = valid.getTemplate(-1);
        check(same.equals(negative.getMobName()) && negative.getTriggerRandom(1) == 90);
        check(zero.getType(6) == 0 && zero.getType(7) == 3);
        for (String slot : new String[]{"-1", "2147483647","x"}) {
            Files.writeString(input, header+"1\t"+slot+"\tX"+tail);
            try {
                MobSkillTable.reload();
                throw new AssertionError();
            } catch (IllegalStateException expected) {
                check(MobSkillTable.getInstance() == valid && zero.getTriggerRandom(8) == 99);
            }
        }
        Files.writeString(input, header);
        MobSkillTable.reload();
        check(MobSkillTable.getInstance().getMobSkills().isEmpty());
        check(valid.getTemplate(0) == zero);
        System.out.println("PASS sparse slots, names, row isolation, invalid reloads, empty table");
    }

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0], "script/definitions/mobskill.tsv").toAbsolutePath();
        System.setProperty("rkern.definition.mobskill",source.toString());
        inspect(MobSkillTable.getInstance());
        measure();
        fixtures(source);
    }
}
