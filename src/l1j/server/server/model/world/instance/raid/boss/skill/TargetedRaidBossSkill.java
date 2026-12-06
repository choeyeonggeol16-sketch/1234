package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.GameRandom;

/** Shared cast handling for raid skills that apply an effect to each eligible target. */
abstract class TargetedRaidBossSkill extends RaidBossSkill {
    @Override
    public void action(L1NpcInstance owner, ArrayList<L1PcInstance> targets) {
        cast(owner, targets, true);
    }

    @Override
    public void actionNoDelay(L1NpcInstance owner, ArrayList<L1PcInstance> targets) {
        cast(owner, targets, false);
    }

    private void cast(L1NpcInstance owner, ArrayList<L1PcInstance> targets, boolean paralyze) {
        if (owner == null || targets == null || targets.isEmpty() || (paralyze && owner.isParalyzed())) return;
        if (!owner.tryBeginCast()) return;

        final int size = targets.size();
        try {
            if (paralyze) owner.setParalyzed(true);
            if (_actid >= 0) SC_DoActionGFX.broadcast(owner, getSafeActId());

            if ((_type & BSRTYPE_ONCE) != 0) {
                final L1PcInstance target = targets.get(GameRandom.nextInt(size));
                if (isSkillSet(owner, target)) processAction(owner, target);
            } else {
                for (int index = 0; index < size; index++) {
                    final L1PcInstance target = targets.get(index);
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

    protected abstract void processAction(L1NpcInstance owner, L1PcInstance target);
}
