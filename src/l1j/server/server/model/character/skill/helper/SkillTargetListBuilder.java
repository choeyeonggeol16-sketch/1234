package l1j.server.server.model.character.skill.helper;

import java.util.List;
import java.util.function.BiPredicate;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.templates.CSkillData;

public enum SkillTargetListBuilder {
    INSTANCE;

    private static final BiPredicate<CSkillUse, CCreature> AREA_TARGET = INSTANCE::addAreaTarget;

    public void build(CSkillUse su) {
        if (su == null) return;

        final CSkillData skill = su.tlSkill();
        if (skill == null) return;

        // ===== TYPE_LOGIN: 무조건 자기 자신 =====
        if (su.tlType() == CSkillUse.TYPE_LOGIN) {
            su.tlAddTarget(su.tlUser(), true);
            return;
        }

        // ===== TARGET_TO_ME + 공격스킬 아니면 자기 자신 =====
        if (skill.getTargetTo() == CSkillData.TARGET_TO_ME
                && (skill.getType() & CSkillData.TYPE_ATTACK) != CSkillData.TYPE_ATTACK) {
            su.tlAddTarget(su.tlUser(), true);
            return;
        }

        final CCreature user = su.tlUser();
        final CCreature target = su.tlTarget();
        if (user == null || target == null) return;

        // ===== 사거리/스크린 체크 =====
        if (!isInRangeOrScreen(su, user, target)) return;

        // ===== 단일 타겟 스킬에서 타겟 유효성 =====
        final String skillTarget = skill.getTarget();
        if (!su.tlIsTarget(target) && !"none".equals(skillTarget)) {
            return;
        }

        // ===== 공성전 중 광역공격 단일화 =====
        if (shouldAoEBecomeSingleInSiege(su)) {
            if (isSpecialAreaTargetAllowed(su.tlSkillId(), target)) {
                su.tlAddTarget(target, true);
            }
            return;
        }

        // ===== LIGHTNING: 선형 타겟 =====
        if (su.tlSkillId() == CSkillId.LIGHTNING) {
            final CWorld world = CWorld.getInstance();
            final List<CWorldObject> objects = world.borrowVisibleLineObjects(user, target);
            if (objects == null) return;

            try {
                for (int i = 0, n = objects.size(); i < n; i++) {
                    if (objects.get(i) instanceof CCreature character && su.tlIsTarget(character))
                        su.tlAddTarget(character, true);
                }
            } finally {
                world.releaseVisibleLineObjects(objects);
            }
            return;
        }

        // ===== IMMUNE_TO_HARM: glance 필수 =====
        if (su.tlSkillId() == CSkillId.IMMUNE_TO_HARM) {
            if (!user.glanceCheck(target.getX(), target.getY())) return;
        }

        // ===== 단일(AREA==0) =====
        if (skill.getArea() == 0) {
            if (!user.glanceCheck(target.getX(), target.getY())) {
                if ((skill.getType() & CSkillData.TYPE_ATTACK) == CSkillData.TYPE_ATTACK) {
                    su.tlAddTarget(target, false);
                    return;
                }
            }
            su.tlAddTarget(target, true);
            return;
        }

        // ===== 광역 =====
        final boolean isAttackSkill = su.tlIsAttackSkill();
        buildAreaTargets(su, skill.getArea(), isAttackSkill);
    }

    private static int aoeCap(CSkillUse su) {
        final int sid = su.tlSkillId();
        if (sid == CSkillId.LIGHTNING_STORM) return 48;
        return 64;
    }

    private void buildAreaTargets(CSkillUse su, int area, boolean isAttackSkill) {
        final CSkillData skill = su.tlSkill();
        if (skill == null) return;

        final CCreature user = su.tlUser();
        final CCreature target = su.tlTarget();
        if (user == null || target == null) return;

        final int skillId = su.tlSkillId();

        if (!"none".equals(skill.getTarget())
                && isSpecialAreaTargetAllowed(skillId, target)) {
            su.tlAddTarget(target, true);
        }

        if (skillId != 49
                && !isAttackSkill
                && isSpecialAreaTargetAllowed(skillId, user)) {
            su.tlAddTarget(user, true);
        }

        if (su.exTargetCount() >= aoeCap(su)) return;
        CWorld.getInstance().getClusterGrid().visitNearbyCharacters(
                area == -1 ? user : target, area, su, AREA_TARGET);
    }

    private boolean addAreaTarget(CSkillUse su, CCreature candidate) {
        if (!isSpecialAreaTargetAllowed(su.tlSkillId(), candidate)
                || su.tlAlreadyInList(candidate) || !su.tlIsTarget(candidate)) return false;
        su.tlAddTarget(candidate, true);
        return su.exTargetCount() >= aoeCap(su);
    }

    private boolean isSpecialAreaTargetAllowed(int skillId, CCreature cha) {
        if (cha == null) {
            return false;
        }

        // 블리자드: 몬스터만
        if (skillId == CSkillId.BLIZZARD) {
            return cha instanceof CMonster;
        }

        // 카운터 디텍션
        if (skillId == CSkillId.COUNTER_DETECTION) {
            // 세이프존은 타겟 포함 안 함
            if (AreaBasedRule.isSafetyZone(cha)) {
                return false;
            }

            // 인비 상태일 때만
            if (cha instanceof User) {
                return ((User) cha).isInvisble();
            }

            // 일반 NPC 제외
            if (!(cha instanceof CMonster)) {
                return false;
            }

            // 몬스터: 숨은(SINK) 상태만
            final CNPC npc = (CNPC) cha;
            return npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_SINK;
        }

        return true;
    }

    private boolean isInRangeOrScreen(CSkillUse su, CCreature from, CCreature to) {
        try {
            final int ranged = su.tlSkill().getRanged();
            if (ranged != -1) {
                return from.getTileLineDistance(to) <= ranged;
            }
            return from.isInScreen(to);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean shouldAoEBecomeSingleInSiege(CSkillUse su) {
        final CSkillData skill = su.tlSkill();
        if (skill == null) return false;
        if (skill.getArea() <= 0) return false;
        if (!su.tlIsAttackSkill()) return false;

        final CCreature user = su.tlUser();
        if (!(user instanceof User)) return false;

        final User pc = (User) user;

        final int castleId;
        try {
            castleId = CCastleLocation.getCastleIdByArea(pc);
        } catch (Throwable t) {
            return false;
        }
        if (castleId == 0) return false;

        try {
            return CCastleSiegeManager.getInstance().isNowWar(castleId);
        } catch (Throwable t) {
            return false;
        }
    }
}
