package l1j.server.server.model.character.animation;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.concurrent.atomic.AtomicReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.sql.rowset.CachedRowSet;
import javax.sql.rowset.RowSetMetaDataImpl;
import javax.sql.rowset.RowSetProvider;

import com.zaxxer.hikari.HikariDataSource;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.core.SkillDelayPolicy;
import l1j.server.server.model.character.skill.SkillDefinitionFixture;

public final class SpriteTimingRegression {
    private static final int DEFAULT = CSpriteTimingTable.DEFAULT_SPRITE_ID;
    private static final int NORMAL = 14500;
    private static final int SPECIAL = 12015;
    private static final Path XML = Path.of("data/xml/PolyFrame/polyframerate.xml");

    public static void main(String[] args) throws Exception {
        if (Files.exists(XML)) throw new IllegalArgumentException("Run from an isolated working directory.");
        Files.createDirectories(XML.getParent());
        Config.USE_ACTION_TIME_LOGGING = false;
        var factoryPool = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        factoryPool.setAccessible(true);
        var oldPool = factoryPool.get(null);
        try (var pool = new SpriteDb()) {
            factoryPool.set(null, pool);
            assertPrecomputedArithmetic();
            assertSharing();
            if (args.length > 0) assertDatabaseSharing(Path.of(args[0]));
            assertReloads(pool);
            System.out.println("PASS SPR base times, aliases, PC/NPC overloads, status changes and concurrent reloads");
        } finally {
            factoryPool.set(null, oldPool);
            Files.deleteIfExists(XML);
        }
    }

    private static void assertPrecomputedArithmetic() {
        for (EActionCodes action : EActionCodes.values()) {
            for (int fps = 1; fps <= 60; fps++) {
                double frames = action.getAmount() + 0.125;
                double expected = frames * (1000.0 / fps);
                CActionTiming timing = CActionTiming.fromRate(action.toInt(), frames, fps);
                sameBits(expected, timing.baseMillis());
                CActionTiming levels = timing.withLevelRates(new Double[]{1000.0 / 19, 1000.0 / 31});
                sameBits(frames * (1000.0 / 19), levels.baseMillis(0));
                sameBits(frames * (1000.0 / 31), levels.baseMillis(1));
                sameBits(expected, levels.baseMillis(50));
            }
        }
    }

    private static CActionTiming[] actions(CSpriteTiming sprite) throws Exception {
        var field = CSpriteTiming.class.getDeclaredField("actions");
        field.setAccessible(true);
        return (CActionTiming[]) field.get(sprite);
    }

    private static double[] levels(CActionTiming timing) throws Exception {
        var field = CActionTiming.class.getDeclaredField("levelMillis");
        field.setAccessible(true);
        return (double[]) field.get(timing);
    }

    private static void assertSharing() throws Exception {
        var interner = new CActionTiming.LoadInterner();
        var base = CActionTiming.fromRate(0, 20, 20);
        var duplicate = CActionTiming.fromRate(0, 20, 20);
        var sameBaseDifferentFrames = CActionTiming.fromRate(0, 40, 40);
        check(interner.share(base) == interner.share(duplicate), "same timing shared");
        check(interner.share(sameBaseDifferentFrames) != base, "frame count must not disappear");
        check(interner.share(CActionTiming.fromRate(1, 20, 20)) != base, "action id must not disappear");
        var rated = base.withLevelRates(new Double[]{25.0, 50.0, null});
        var ratedCopy = duplicate.withLevelRates(new Double[]{25.0, 50.0, null});
        check(interner.share(rated) == interner.share(ratedCopy), "equal levels shared");
        var anotherAction = interner.share(CActionTiming.fromRate(1, 20, 20)
                .withLevelRates(new Double[]{25.0, 50.0, null}));
        check(anotherAction != rated && levels(anotherAction) == levels(interner.share(rated)), "share equal level arrays independently");
        check(interner.share(base.withLevelRates(new Double[]{25.0, 51.0, null})) != rated,
                "different level overrides never merged");
        check(interner.share(base.withLevelRates(new Double[0])) != base, "empty level data distinct from absent");
        check(interner.share(CActionTiming.fromRate(0, -0.0, 24))
                != interner.share(CActionTiming.fromRate(0, 0.0, 24)), "signed zero preserved");
        check(interner.share(CActionTiming.fromRate(0, Double.longBitsToDouble(0x7ff8000000000001L), 24))
                != interner.share(CActionTiming.fromRate(0, Double.longBitsToDouble(0x7ff8000000000002L), 24)),
                "raw NaN frame bits preserved");
        var left = new CSpriteTiming(21, 1, 1, 1, new int[128], List.of(base));
        var right = new CSpriteTiming(22, 1, 1, 1, new int[128], List.of(duplicate));
        left.shareLoadedTimings(interner);
        right.shareLoadedTimings(interner);
        check(actions(left)[0] == actions(right)[0], "two sprite tables share action");
        right.registerLevelRates(0, new Double[]{13.0});
        check(actions(left)[0] == base && actions(right)[0] != base
                && actions(right)[0].baseMillis(0) == 260.0, "copy-on-write preserves other sprite");
        check(new CActionTiming.LoadInterner().share(duplicate) == duplicate, "independent load generations");
        System.out.println("PASS immutable action sharing, level array sharing, exact keys, isolated overrides and load generations");
    }

    /** Audit the real installer, not a manufactured duplicate distribution. */
    private static void assertDatabaseSharing(Path database) throws Exception {
        Map<Integer, List<CActionTiming>> bySprite = new HashMap<>();
        Pattern row = Pattern.compile("^\\s*\\((-?\\d+),(-?\\d+),.*?,(-?\\d+|NULL),(-?\\d+|NULL),(-?\\d+|NULL)\\)[,;]?\\s*$");
        int count = 0;
        boolean inAction = false;
        try (var reader = Files.newBufferedReader(database)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("INSERT INTO `spr_action` VALUES")) {
                    inAction = true;
                    continue;
                }
                if (!inAction) continue;
                if (line.isBlank()) continue;
                var m = row.matcher(line);
                check(m.matches(), "unexpected SPR installer row");
                int sprite = Integer.parseInt(m.group(1));
                int action = Integer.parseInt(m.group(2));
                double frames = m.group(3).equals("NULL") ? 0.0 : Double.parseDouble(m.group(3));
                double fps = m.group(4).equals("NULL") ? 0.0 : Double.parseDouble(m.group(4));
                if (action >= 0 && action < 256) {
                    bySprite.computeIfAbsent(sprite, k -> new ArrayList<>()).add(CActionTiming.fromRate(action, frames, fps));
                    count++;
                }
                if (line.endsWith(";")) inAction = false;
            }
        }
        check(!inAction && count > 50000, "complete installer SPR action data");
        var interner = new CActionTiming.LoadInterner();
        var identities = new IdentityHashMap<CActionTiming, Boolean>();
        int[] levelIndices = new int[128];
        for (var entry : bySprite.entrySet()) {
            var sprite = new CSpriteTiming(entry.getKey(), 0, 0, entry.getValue().size(), levelIndices, entry.getValue());
            sprite.shareLoadedTimings(interner);
            CActionTiming[] shared = actions(sprite);
            for (var original : entry.getValue()) {
                CActionTiming actual = shared[original.actionId()];
                sameBits(original.baseMillis(), actual.baseMillis());
                check(original.actionId() == actual.actionId() && !actual.usesLevelRates(), "base action identity fields");
                // Applying an independent rate proves that frame counts were not merged by base time alone.
                sameBits(original.withLevelRates(new Double[]{13.0}).baseMillis(0),
                        actual.withLevelRates(new Double[]{13.0}).baseMillis(0));
                identities.put(actual, Boolean.TRUE);
            }
        }
        check(identities.size() < count, "installer has real deduplication");
        System.out.println("PASS installer spr_action rows=" + count + " unique shared timings=" + identities.size()
                + " removed duplicate objects=" + (count - identities.size()));
    }

    private static void assertReloads(SpriteDb pool) throws Exception {
        var table = CSpriteTimingTable.getInstance();
        writeXml(50, 20, 40);
        check(table.reloadSprites() && CSpriteLevelBoundary.reload() && table.reloadSpellDelayInformation(), "initial loader");
        check(actions(table.get(NORMAL))[0] == actions(table.get(SPECIAL))[0], "loader shares final XML timings");
        var actor = new Player();
        actor.setCurrentSprite(DEFAULT);
        check(actor.getCurrentSprite() != null, "default is initialized on a fresh actor");
        actor.setCurrentSprite(NORMAL);
        var old = actor.getCurrentSprite();
        check(actor.getCurrentSpriteInterval(EActionCodes.walk) == 500L, "PC level bucket");
        check(actor.getCurrentSpriteInterval(0) == 1000L, "compatibility int overload uses generic path");

        actor.haste = true;
        check(actor.getCurrentSpriteInterval(EActionCodes.walk) == (long)(500.0 * (1.0 / 1.33)), "haste applied immediately");
        actor.haste = false;
        actor.slow = true;
        check(actor.getCurrentSpriteInterval(EActionCodes.walk) == (long)(500.0 * 1.33), "expiry and slow use live state");
        actor.slow = false;
        check(actor.getCurrentSpriteInterval(EActionCodes.attack) == 800L, "unmodified attack interval");
        var spell = SkillDefinitionFixture.definition(java.util.Map.of("target", "attack", "skill_id", 15));
        Config.SPELL_NETWORK_TOLERANCE = 50;
        check(SkillDelayPolicy.calcGateMs(actor, spell) == 550, "directed spell interval");
        spell = SkillDefinitionFixture.definition(java.util.Map.of("target", "attack", "skill_id", 18));
        check(SkillDelayPolicy.calcGateMs(actor, spell) == 300, "skill 18 uses non-directed interval");
        actor.haste = true;
        check(actor.getCurrentSpriteInterval(EActionCodes.attack) == (long)(800.0 * (1.0 / 1.33))
                && SkillDelayPolicy.calcGateMs(actor, spell) == (long)(350.0 * (1.0 / 1.33)) - 50,
                "attack and spell use the live haste effect");
        actor.haste = false;
        actor.setCurrentSprite(SPECIAL);
        check(actor.getCurrentSpriteInterval(EActionCodes.walk_bow) == 500L, "special sprite maps armed motion to basic");
        actor.setCurrentSprite(NORMAL);

        var npc = new L1Character();
        npc.setCurrentSprite(NORMAL);
        long firstAlias = npc.getCurrentSpriteInterval(EActionCodes.attack_kiringku);
        check(firstAlias == (long)(22.0 * (1000.0 / 24.0))
                && npc.getCurrentSpriteInterval(EActionCodes.attack_claw) == firstAlias,
                "numeric aliases share the first-use fallback");

        pool.fail = "FROM spr_action";
        writeXml(70, 10, 5);
        check(!table.reloadSprites() && actor.getCurrentSprite() == old, "failed SQL keeps prior generation");
        pool.fail = "";
        check(table.reloadSprites() && actor.getCurrentSprite() != old, "same sprite id refreshes after reload");
        check(actor.getCurrentSpriteInterval(EActionCodes.walk) == 2000L, "new rates and level indices published together");
        check(actions(table.get(NORMAL))[0] == actions(table.get(SPECIAL))[0], "new generation shares final XML timings");
        check(actions(old)[0] != actions(table.get(NORMAL))[0], "changed timing not shared with old generation");
        check((long) old.getInterval(actor, EActionCodes.walk) == 500L, "in-flight reader may still use previous SPR");

        pool.boundary = 99;
        check(CSpriteLevelBoundary.reload()
                && actor.getCurrentSpriteInterval(EActionCodes.walk) == 4000L, "boundary-only reload");
        pool.fail = "FROM spr_boundary";
        pool.boundary = 0;
        check(!CSpriteLevelBoundary.reload()
                && actor.getCurrentSpriteInterval(EActionCodes.walk) == 4000L, "failed boundary refresh retains overrides");
        pool.fail = "";
        pool.boundary = -1;
        check(CSpriteLevelBoundary.reload(), "restore level boundary");

        pool.spell = 792;
        check(table.getUseSpellInterval(actor, 18) == 640L, "SPR reload leaves spell data independent");
        check(table.reloadSpellDelayInformation() && table.getUseSpellInterval(actor, 18) == 792L, "spell-only refresh");
        pool.fail = "FROM tb_magicdelay";
        check(!table.reloadSpellDelayInformation() && table.getUseSpellInterval(actor, 18) == 792L, "old spell data survives failure");
        pool.fail = "";

        var readFailure = new AtomicReference<Throwable>();
        Thread worker = Thread.ofPlatform().start(() -> {
            try {
                for (int i = 0; i < 200_000; i++) {
                    long time = actor.getCurrentSpriteInterval(EActionCodes.walk);
                    check(time == 500L || time == 2000L, "reader must not mix SPR generations");
                }
            } catch (Throwable error) {
                readFailure.set(error);
            }
        });
        for (int i = 0; i < 12; i++) {
            if ((i & 1) == 0) writeXml(50, 20, 40);
            else writeXml(70, 10, 5);
            check(table.reloadSprites(), "concurrent reload");
        }
        worker.join();
        if (readFailure.get() != null) throw new AssertionError("concurrent timing lookup", readFailure.get());
    }

    private static void writeXml(int level, int fast, int slow) throws Exception {
        Files.writeString(XML, """
                <Configuration>
                    <Level range="0,%d"/>
                    <Target>14500</Target><Target>12015</Target>
                    <PolyFrameRate><Frame action="0" rate="%d,%d"/></PolyFrameRate>
                    <Sprite target="12015"/>
                    <PolyFrameException/>
                </Configuration>
                """.formatted(level, fast, slow));
    }

    private static void sameBits(double expected, double observed) {
        check(Double.doubleToLongBits(expected) == Double.doubleToLongBits(observed), "bit-exact frame arithmetic");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Player extends L1PcInstance {
        boolean haste;
        boolean slow;

        @Override
        public int getLevel() { return 55; }

        @Override
        public boolean isHaste() { return haste; }

        @Override
        public boolean hasSkillEffect(int skillId) { return skillId == L1SkillId.SLOW && slow; }
    }

    private static final class SpriteDb extends HikariDataSource {
        String fail = "";
        int boundary = -1;
        int spell = 640;

        @Override
        public Connection getConnection() {
            return proxy(Connection.class, (instance, method, args) -> {
                if ("prepareStatement".equals(method.getName())) return statement((String) args[0]);
                return closeOnly(method);
            });
        }

        private PreparedStatement statement(String query) {
            return proxy(PreparedStatement.class, (instance, method, args) -> {
                if ("executeQuery".equals(method.getName())) {
                    if (!fail.isEmpty() && query.contains(fail)) throw new SQLException("fixture read error");
                    if (query.contains("FROM spr_action")) return rows("spr_id act_id framecount framerate",
                            new int[]{NORMAL, 0, 20, 20}, new int[]{NORMAL, 1, 16, 20},
                            new int[]{NORMAL, 18, 12, 20}, new int[]{NORMAL, 19, 7, 20},
                            new int[]{SPECIAL, 0, 20, 20});
                    if (query.contains("FROM spr_info")) return rows("spr_id width height action_count",
                            new int[]{DEFAULT, 1, 1, 0}, new int[]{NORMAL, 1, 1, 1}, new int[]{SPECIAL, 1, 1, 1});
                    if (query.contains("FROM spr_boundary")) return boundary < 0 ? rows("sprite_id boundary_level")
                            : rows("sprite_id boundary_level", new int[]{NORMAL, boundary});
                    if (query.contains("FROM tb_magicdelay")) return rows("skill_id delay", new int[]{18, spell});
                    throw new AssertionError(query);
                }
                return closeOnly(method);
            });
        }

        private static Object closeOnly(Method method) {
            if ("close".equals(method.getName())) return null;
            throw new UnsupportedOperationException(method.getName());
        }

        private static <T> T proxy(Class<T> type, InvocationHandler handler) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
        }

        private static CachedRowSet rows(String columns, int[]... values) throws SQLException {
            String[] names = columns.split(" ");
            var metadata = new RowSetMetaDataImpl();
            metadata.setColumnCount(names.length);
            for (int i = 0; i < names.length; i++) {
                metadata.setColumnName(i + 1, names[i]);
                metadata.setColumnType(i + 1, Types.INTEGER);
            }
            CachedRowSet rows = RowSetProvider.newFactory().createCachedRowSet();
            rows.setMetaData(metadata);
            for (int[] row : values) {
                rows.moveToInsertRow();
                for (int i = 0; i < row.length; i++) rows.updateInt(i + 1, row[i]);
                rows.insertRow();
                rows.moveToCurrentRow();
            }
            rows.beforeFirst();
            return rows;
        }
    }
}
