package l1j.server.server.model.character.action;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.regex.Pattern;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.templates.CSkillData;

/** Real server code, empty terrain and local IDs. Never start NPC workers or connect a client. */
public final class GameplayCheck {
    static final int TEMPLATE = 41000, IMMUNE = 8500138, SKILL = 4;
    static final int ITERATIONS = 4096;
    static void check(boolean b) { if (!b) throw new AssertionError(); }

    static CNPCClassConst template(int id) {
        var t = new CNPCClassConst();
        t.set_npcId(id);
        t.set_name("Fixture");
        t.set_nameid("Fixture");
        t.setImpl("CNPC");
        t.set_hp(100);
        t.set_level(10);
        return t;
    }
    static final class Target extends CNPC {
        int rolls;
        Runnable callback;
        Target() { super(template(IMMUNE)); }
        @Override public int getHiddenStatus() {
            ++rolls;
            var r = callback;
            if (r != null) { callback = null; r.run(); }
            return super.getHiddenStatus();
        }
    }

    static final class Spell extends CSkillUse {
        final CSkillData data = CSkillDB.getInstance().getTemplate(SKILL);
        final CNPC caster;
        int effects;
        Spell(CNPC npc) { caster = npc; check(data != null); }
        @Override public int hdSkillId() { return SKILL; }
        @Override public CSkillData exSkill() { return data; }
        @Override public CCreature hdUser() { return caster; }
        @Override public void exSetCounterMagicEnabled(boolean value) {
            ++effects;
            super.exSetCounterMagicEnabled(value);
        }
        void cast() {
            setCheckedUseSkill(true);
            handleCommands(null, SKILL, 0, 0, 0, null, 0, TYPE_LOGIN, caster);
        }
    }

    final CNPC npc = new CNPC(template(TEMPLATE));
    final Target target = new Target();
    final Spell spell = new Spell(npc);
    final User player = new User();
    final CMoveAction move = new CMoveAction(null);
    final Object shard;
    final MethodHandle schedule, process;
    final VarHandle cursor;

    GameplayCheck() throws Throwable {
        npc.setId(100);
        target.setId(101);
        var terrain = CWorldMap.getInstance().getMap((short)0);
        npc.SetPos(32768, 32768, terrain);
        target.SetPos(32769, 32768, terrain);
        npc.setAiRunning(true);
        npc.npcActionClaimCadence();
        var cls = Class.forName(CNPCServer.class.getName() + "$Shard");
        var lookup = MethodHandles.privateLookupIn(cls, MethodHandles.lookup());
        shard = lookup.findConstructor(cls, MethodType.methodType(void.class, CNPCServer.class, int.class))
                .invoke(CNPCServer.getInstance(), 0);
        schedule = lookup.findVirtual(cls, "schedule", MethodType.methodType(void.class, CNPC.class, long.class)).bindTo(shard);
        process = lookup.findVirtual(cls, "processBucket", MethodType.methodType(boolean.class, int.class, long.class)).bindTo(shard);
        cursor = lookup.findVarHandle(cls, "_cursorTick", long.class);
    }

    void batch() throws Throwable {
        int effects = spell.effects, rolls = target.rolls;
        for (int i = 0; i < ITERATIONS; i++) {
            long now = System.currentTimeMillis();
            cursor.set(shard, now / CNPCServer.TIMER_RESOLUTION_MS);
            schedule.invokeExact(npc, now - 80L);
            cursor.set(shard, (long)cursor.get(shard) + 1);
            check((boolean)process.invokeExact(npc.aiEngineWheelBucket(), now));
            check(npc.aiEngineDeadlineMs() == 0 && npc.aiEngineWheelBucket() == -1);
            check(move.moveStep(player, 32768, 32768, 0, now, 0, true) == CMoveAction.BLOCKED);
            spell.cast();
            CAttackAction.attackNpcTarget(npc, target);
        }
        check(spell.effects - effects == ITERATIONS && target.rolls - rolls == ITERATIONS);
        check(target.getCurrentHp() == 100 && npc.getCurrentHp() == 100 && npc.aiEngineIsRunning());
    }

    void nested() {
        int rolls = target.rolls;
        target.callback = () -> CAttackAction.attackNpcTarget(npc, target);
        CAttackAction.attackNpcTarget(npc, target);
        check(target.rolls == rolls + 2);
        var expected = new IllegalArgumentException("test");
        target.callback = () -> { throw expected; };
        try { CAttackAction.attackNpcTarget(npc, target); throw new AssertionError(); }
        catch (IllegalArgumentException failure) { check(failure == expected); }
        CAttackAction.attackNpcTarget(npc, target);
        check(target.rolls == rolls + 4 && target.getCurrentHp() == 100);
    }

    static final com.sun.management.ThreadMXBean meter =
            ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    void measure(String label) throws Throwable {
        var samples = new long[7];
        var bytes = new long[7];
        for (int pass = -5; pass < samples.length; pass++) {
            long start = meter.getCurrentThreadCpuTime();
            long allocated = meter.getCurrentThreadAllocatedBytes();
            batch();
            allocated = meter.getCurrentThreadAllocatedBytes() - allocated;
            long cost = meter.getCurrentThreadCpuTime() - start;
            if (pass >= 0) {
                samples[pass] = cost;
                bytes[pass] = allocated;
            }
        }
        Arrays.sort(samples);
        Arrays.sort(bytes);
        System.out.println("OBSERVATION gameplay " + label + " sets=" + ITERATIONS
                + " cpuNsPerSet=" + samples[3] / ITERATIONS + " bytesPerSet=" + bytes[3] / ITERATIONS);
    }
    void run() throws Throwable {
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        measure("off");
        nested();
        System.out.println("PASS AI wheel dispatch, rejected step, skill dispatch, immune target, nested hits and exception propagation");
        Class<?> profile;
        try { profile = Class.forName("l1j.server.diagnostics.CProfile"); }
        catch (ClassNotFoundException before) { return; }
        check((boolean)profile.getMethod("StartProfile").invoke(null));
        measure("on");
        nested();
        String report = (String)profile.getMethod("StopProfile").invoke(null);
        check(!(boolean)profile.getMethod("IsActive").invoke(null));
        System.out.println(report);
        check(report.contains("NPC " + TEMPLATE) && report.contains("스킬 " + SKILL));
        var late = Pattern.compile("예약 지연 평균 (\\d+) ms").matcher(report);
        check(late.find() && Long.parseLong(late.group(1)) >= 80);
        for (String name : new String[] {"NPC AI", "이동", "공격", "스킬"}) {
            var count = Pattern.compile(name + "\\s+호출 (\\d+)건").matcher(report);
            check(count.find() && Integer.parseInt(count.group(1)) == 12 * ITERATIONS + (name.equals("공격") ? 4 : 0));
        }
        batch();
        check(profile.getMethod("ReportProfile").invoke(null).equals(report));
        System.out.println("PASS template and skill keys, AI dispatch delay, exact call counts and no recording after stop");
    }
    public static void main(String[] args) {
        try { new GameplayCheck().run(); }
        catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
