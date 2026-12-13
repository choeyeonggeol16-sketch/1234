// 토마호크의 출혈 피해를 주기적으로 적용하고 종료한다.
package l1j.server.server.model.character.skill;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;

public final class TomahawkBleedService {

    private static final TomahawkBleedService INSTANCE =
            new TomahawkBleedService();

    public static TomahawkBleedService getInstance() {
        return INSTANCE;
    }

    private TomahawkBleedService() {
    }

    public void start(
            final CSkillUse su,
            final User caster,
            final CCreature target) {

        if (su == null || caster == null || target == null) {
            return;
        }

        final int casterLv = caster.getLevel();
        if (casterLv <= 0) {
            return;
        }

        final int ticks = 2 + su.hdRandom().nextInt(5);

        startResolvedFromOwner(target, caster.getId(), casterLv, ticks);
    }

    void startResolvedFromOwner(final CCreature target, final int attackerId,
            final int attackerLevel, final int ticks) {
        if (target == null || attackerLevel <= 0 || ticks < 2 || ticks > 6) return;
        final int totalBleed = Math.max(1, attackerLevel * 2);
        final int baseDamage = totalBleed / ticks;
        final int remainder = totalBleed % ticks;
        final long token = target.beginTomahawkState();
        if (target instanceof User pc) sendIconOn(pc);
        CIOThreadCallback.getInstance().markTomahawkActive(
                target, attackerId, target.getMapId(), ticks,
                baseDamage, remainder, token);
    }

    public void cancel(final int targetId) {
        if (targetId <= 0) {
            return;
        }

        final CWorldObject obj =
                CWorld.getInstance().findObject(targetId);

        if (obj instanceof CCreature) {
            cancel((CCreature) obj);
        }
    }

    public void cancel(final CCreature target) {
        if (target == null) {
            return;
        }

        if (!target.cancelTomahawkState()) {
            return;
        }

        if (target instanceof User) {
            sendIconOff((User) target);
        }
    }

    public boolean processWheelTick(
            final CCreature target,
            final int attackerId,
            final int mapId,
            final int tickIndex,
            final int totalTicks,
            final int baseDamage,
            final int remainder,
            final long token) {

        if (target == null) {
            return false;
        }

        if (!target.isTomahawkState(token)) {
            return false;
        }

        final CWorldObject live =
                CWorld.getInstance().findObject(target.getId());

        if (live != target) {
            finish(target, token);
            return false;
        }

        if (target.isDead() || target.getMapId() != mapId) {
            finish(target, token);
            return false;
        }

        if (isTomaHowk(target)) {
            finish(target, token);
            return false;
        }

        User attacker = null;
        if (attackerId != 0) {
            final CWorldObject ao =
                    CWorld.getInstance().findObject(attackerId);

            if (ao instanceof User) {
                attacker = (User) ao;
            }
        }

        if (!target.isTomahawkState(token)) {
            return false;
        }

        final int damage =
                baseDamage + (tickIndex <= remainder ? 1 : 0);

        final boolean showMotion = tickIndex >= 2;

        if (damage > 0) {
            applyBleed(attacker, target, damage, showMotion);
        }

        if (tickIndex >= totalTicks) {
            finish(target, token);
            return false;
        }

        return target.isTomahawkState(token);
    }

    private static void finish(
            final CCreature target,
            final long token) {

        if (target == null) {
            return;
        }

        if (!target.finishTomahawkState(token)) {
            return;
        }

        if (target instanceof User) {
            sendIconOff((User) target);
        }
    }

    private static void sendIconOn(final User pc) {
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.버프창, true);
        SC_ServerMessage.send(pc, 3992);
    }

    private static void sendIconOff(final User pc) {
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.버프창, false);
        SC_ServerMessage.send(pc, 3993);
    }

    private static void applyBleed(
            final User caster,
            final CCreature target,
            int dmg,
            final boolean showMotion) {

        if (target == null || dmg <= 0) {
            return;
        }

        if (target instanceof User) {
            final User targetPc =
                    (User) target;

            dmg -= targetPc.getDamageReductionByArmor();

            final double rate = targetPc.getImmuneReduction();
            if (rate > 0.0D) {
                dmg -= (int) Math.round(dmg * rate);
            }

            if (dmg < 0) {
                dmg = 0;
            }

            targetPc.receivePeriodicDamage(caster, dmg, showMotion);
            return;
        }

        if (target instanceof CNPC npc) {
            if (showMotion) npc.receiveDamageWithMotion(caster, dmg);
            else npc.receiveDamage(caster, dmg);
            return;
        }

        try {
            if (showMotion) target.receiveDamageWithMotion(caster, dmg);
            else target.receiveDamage(caster, dmg);
        } catch (Throwable ignore) {
        }
    }
	public static boolean isTomaHowk(CCreature body){
		return body.hasSkillEffect(CSkillId.EARTH_BIND) ||
				body.hasSkillEffect(CSkillId.ICE_LANCE) ||
				body.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER) ||
				body.hasSkillEffect(CSkillId.MOB_BASILL)||
				body.hasSkillEffect(CSkillId.MOB_COCA);
	}
}
