package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.GameRandom;

/** Shared cast handling for raid skills that apply an effect to each eligible target. */
abstract class TargetedRaidBossSkill extends RaidBossSkill {
    @Override
    public void action(CNPC owner, ArrayList<User> targets) {
        cast(owner, targets, true);
    }

    @Override
    public void actionNoDelay(CNPC owner, ArrayList<User> targets) {
        cast(owner, targets, false);
    }

    private void cast(CNPC owner, ArrayList<User> targets, boolean paralyze) {
        if (owner == null || targets == null || targets.isEmpty() || (paralyze && owner.isParalyzed())) return;
        if (!owner.tryBeginCast()) return;

        final int size = targets.size();
        try {
            if (paralyze) owner.setParalyzed(true);
            if (_actid >= 0) SC_DoActionGFX.broadcast(owner, getSafeActId());

            if ((_type & BSRTYPE_ONCE) != 0) {
                final User target = targets.get(GameRandom.nextInt(size));
                if (isSkillSet(owner, target)) processAction(owner, target);
            } else {
                for (int index = 0; index < size; index++) {
                    final User target = targets.get(index);
                    if (isSkillSet(owner, target)) processAction(owner, target);
                }
            }
            sleepAction(owner, _actid);
        } catch (Exception failure) {
            failure.printStackTrace();
        } finally {
            if (paralyze) owner.setParalyzed(false);
            owner.endCast();
        }
    }

    protected abstract void processAction(CNPC owner, User target);
}
