// 대상의 속성 저항을 반영해 무기와 화살의 속성 피해를 계산한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.templates.CSkillData;

public final class CWeaponAttrEnchantHelper {

	private CWeaponAttrEnchantHelper() {}

    public static int arrowElementalBonus(int arrowItemId) {
        return arrowItemId == 3000516 ? 3 : 0;
    }

	public static double calcAttrEnchantDamage(
			final int attrLevel,
			final int arrowItemId,
			final User targetPc,
			final CNPC targetNpc
			) {
		if (attrLevel <= 0) return 0;

		final AttrType type = AttrType.fromAttrLevel(attrLevel);
		if (type == AttrType.NONE) return 0;

		int dmg = 1 + (type.offsetInBand(attrLevel) << 1);

        dmg += arrowElementalBonus(arrowItemId);

		if (targetPc != null) {
			final int resist = type.getPcResist(targetPc);
			return resistedBonus(dmg, resist);
		}

		if (targetNpc != null) {
			final int weak = targetNpc.getNpcTemplate().get_weakAttr();
			final int npcResist = type.getNpcResist(targetNpc)
					- (type.isEffectiveToNpcWeak(weak) ? 50 : 0);
			return resistedBonus(dmg, npcResist);
		}

		return 0;
	}

    private static int resistedBonus(int bonus, int resistance) {
        final long scale = 100L - Math.min(100, resistance);
        return (int) (((long) bonus * scale) / 100L);
    }

	private enum AttrType {
		FIRE(1, 5),
		WATER(6, 10),
		WIND(11, 15),
		EARTH(16, 20),
		NONE(0, 0);

		final int min;
		final int max;

		AttrType(int min, int max) {
			this.min = min;
			this.max = max;
		}

		static AttrType fromAttrLevel(int attrLevel) {
			if (attrLevel >= 1 && attrLevel <= 5) return FIRE;
			if (attrLevel >= 6 && attrLevel <= 10) return WATER;
			if (attrLevel >= 11 && attrLevel <= 15) return WIND;
			if (attrLevel >= 16 && attrLevel <= 20) return EARTH;
			return NONE;
		}

		int offsetInBand(int attrLevel) {
			return attrLevel - min;
		}

		int getPcResist(User pc) {
			switch (this) {
			case FIRE:  return pc.GetFireResist();
			case WATER: return pc.GetWaterResist();
			case WIND:  return pc.GetWindResist();
			case EARTH: return pc.GetEarthResist();
			default:    return 0;
			}
		}

		boolean isEffectiveToNpcWeak(int npcWeakAttr) {
			switch (this) {
			case FIRE:  return (npcWeakAttr & CSkillData.ATTR_FIRE) != 0;
			case WATER: return (npcWeakAttr & CSkillData.ATTR_WATER) != 0;
			case WIND:  return (npcWeakAttr & CSkillData.ATTR_WIND) != 0;
			case EARTH: return (npcWeakAttr & CSkillData.ATTR_EARTH) != 0;
			default:    return false;
			}
		}

		int getNpcResist(CNPC npc) {
			switch (this) {
			case FIRE:  return npc.GetFireResist();
			case WATER: return npc.GetWaterResist();
			case WIND:  return npc.GetWindResist();
			case EARTH: return npc.GetEarthResist();
			default:    return 0;
			}
		}
	}
}
