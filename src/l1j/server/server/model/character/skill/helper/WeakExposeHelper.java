// 약점 노출 단계를 누적하고 포우 슬레이어 시전 시 소모한다.
package l1j.server.server.model.character.skill.helper;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.CActiveMultiHit;
import l1j.server.server.model.character.combat.attack.AttackSkillChanceConfig;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.shared.GameRandom;

public final class WeakExposeHelper {

    private WeakExposeHelper() {}

    private static final int DURATION_MS = 16_000;

    private static final int[] STAGE_SKILL = {
            0,
            CSkillId.CHAINSWORD1,
            CSkillId.CHAINSWORD2,
            CSkillId.CHAINSWORD3
    };

    public static int WeakExpose(CCreature caster, CCreature target, int addChance) {
        if (!(caster instanceof User)) return 0;
        if (target == null) return 0;

        final User pc = (User) caster;

        final var controller = pc.getCreatureController();
        if (controller != null) {
            final int fouBonus = controller.ConsumeFouStrikeBonus(pc, target);
            if (fouBonus != CActiveMultiHit.NO_FOU_BONUS) return fouBonus;
        }

        if (pc.getTargetId() != target.getId()) {
            pc.setTargetId(target.getId());
            clearAllStagesAndIcon(pc);
        }

        final int probability = AttackSkillChanceConfig.get().weakExposeBaseChance() + addChance;
        if (probability <= 0 || (probability < 100
                && GameRandom.nextInt(100) > probability)) {
            return 0;
        }

        final int stage = getCurrentStage(pc);
        final int maxStage = STAGE_SKILL.length - 1;
        if (stage > 0 && stage < maxStage) pc.killSkillEffectTimer(STAGE_SKILL[stage]);
        applyStage(pc, Math.min(stage + 1, maxStage));
        return 0;
    }

    private static int getCurrentStage(User pc) {
        for (int stage = STAGE_SKILL.length - 1; stage > 0; --stage) {
            if (pc.hasSkillEffect(STAGE_SKILL[stage])) return stage;
        }
        return 0;
    }

    private static void applyStage(User pc, int stage) {
        pc.setSkillEffect(STAGE_SKILL[stage], DURATION_MS);
        SC_PacketBox.send(pc, SC_PacketBox.SPOT, stage);
    }

    public static int consumeAllNowOnFouCast(User pc) {
        if (pc == null) return 0;
        final int stage = getCurrentStage(pc);
        clearAllStagesAndIcon(pc);
        return stage;
    }

    private static void clearAllStagesAndIcon(User pc) {
        for (int stage = 1; stage < STAGE_SKILL.length; ++stage) {
            pc.removeSkillEffect(STAGE_SKILL[stage]);
        }
        SC_PacketBox.send(pc, SC_PacketBox.SPOT, 0);
    }

    public static int applyPowExposeOnHit(User pc,
                                         CCreature target,
                                         CItem weapon,
                                         int weaponType,
                                         int dmg) {
        if (pc == null || target == null) return 0;
        if (dmg <= 0) return 0;

        if (!pc.isDragonknight()) return 0;
        if (weaponType != 18) return 0;

        final int weaponId = (weapon != null ? weapon.getItemId() : 0);
        final int addChance =
                (weaponId == CItemId.섬멸자_체인소드 || weaponId == CItemId.축복_섬멸자_체인소드) ? 4 : 0;

        return WeakExpose(pc, target, addChance);
    }
}
