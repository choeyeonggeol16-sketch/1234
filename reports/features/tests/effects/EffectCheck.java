package checks;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillEffectPumpEnd;
import l1j.server.server.model.character.skill.L1SkillId;

public class EffectCheck {
    public static final StringBuilder log = new StringBuilder();
    static class Player extends L1PcInstance {
        @Override public boolean removeSkillModifierFromOwner(int id) { log.append(" removed=").append(id);return true; }
        @Override public void resetBaseMr() { log.append(" resetMr"); }
    }
    static class Other extends L1Character {
        @Override public boolean removeSkillModifierFromOwner(int id) { log.append(" removed=").append(id);return true; }
    }
    public static void main(String[] args) {
        int[] ids = {
            L1SkillId.천하장사버프,
            L1SkillId.SIDE_OF_ME_BLESSING,
            L1SkillId.RE_START_BLESSING,
            L1SkillId.NEW_START_BLESSING,
            L1SkillId.LIFE_BLESSING,
            L1SkillId.버닝샷,
            L1SkillId.FEAR,
            L1SkillId.God_buff,
            L1SkillId.PATIENCE,
            L1SkillId.DRAGON_SET,
            L1SkillId.miso2,
            L1SkillId.miso3,
            L1SkillId.격전의주문서,
            L1SkillId.루돌프의버프,
            L1SkillId.WEAKNESS,
            L1SkillId.MOB_WEAKNESS_1,
            L1SkillId.HORROR_OF_DEATH,
            L1SkillId.민첩빙수,
            L1SkillId.BOUNCE_ATTACK,
            L1SkillId.COUNTER_MIRROR,
            L1SkillId.DECREASE_WEIGHT,
            L1SkillId.REDUCE_WEIGHT,
            L1SkillId.RESIST_MAGIC,
            L1SkillId.SHADOW_ARMOR,
            L1SkillId.EARTH_WEAPON,
            L1SkillId.AQUA_SHOT,
            L1SkillId.BERSERKERS,
            L1SkillId.UNCANNY_DODGE,
            L1SkillId.MIRROR_IMAGE,
            L1SkillId.DISEASE,
            L1SkillId.MOB_DISEASE_1,
            L1SkillId.MOB_DISEASE_30,
            L1SkillId.INSIGHT,
            L1SkillId.PANIC
        };
        for (var target : new L1Character[]{new Player(), new Other()}) {
            for (int id:ids) {
                var callback = CSkillEffectPumpEnd.getHandlerOrNull(id);
                if (callback == null) throw new AssertionError("missing " + id);
                log.setLength(0);
                var result = callback.handle(target,id);
                System.out.println(target.getClass().getSimpleName()+" "+id+" "+result+log);
            }
        }
        System.out.println("PASS skills="+ids.length+" targets=2");
    }
}
