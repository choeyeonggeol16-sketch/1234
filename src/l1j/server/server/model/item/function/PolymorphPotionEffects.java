// 레벨 제한을 확인하고 변신 물약에 맞는 외형을 적용한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.transform.TransformType;

final class PolymorphPotionEffects {
    private PolymorphPotionEffects() {}

    public static void usePolyPotion(User pc, int itemId) {
        if (pc.getLevel() >= 83) {
            pc.sendPackets("해당 아이템은 82 레벨까지만 사용 가능합니다.");
            return;
        }
        pc.Transform(selectSprite(pc, itemId), 1800, TransformType.ITEM_MAGIC, false);
    }

    static int selectSprite(User pc, int itemId) {
        int polyId = 0;
		if (itemId == 41143) {
			polyId = 6086;
		} else if (itemId == 41144) {
			polyId = 6087;
		} else if (itemId == 41145) {
			polyId = 6088;
		} else if (itemId == 30057) {
			polyId = 10429;
		} else if (itemId == 30058) {
			polyId = 10431;
		} else if (itemId == 30059) {
			polyId = 10430;
		} else if (itemId == 8000) {
			polyId = 12792;
		} else if (itemId == 8001) {
			polyId = 12237;
		} else if (itemId == 8002) {
			polyId = 12015;
		} else if (itemId == 42655) {
			if (pc.isKnight() || pc.isDragonknight() || pc.isWarrior() || pc.isCrown()) {
				polyId = 12283;
			} else if (pc.isDarkelf()) {
				polyId = 12280;
			} else if (pc.isWizard()) {
				polyId = 12295;
			} else if (pc.isBlackwizard()) {
				polyId = 12286;
			} else if (pc.isElf()) {
				polyId = 12314;
			}
		} else if (itemId == 4100290) {
			if (pc.isKnight() || pc.isWarrior() || pc.isCrown()) {
				polyId = 17541;
			} else if (pc.isDragonknight()) {
				polyId = 17549;
			} else if (pc.isDarkelf()) {
				polyId = 17531;
			} else if (pc.isWizard()) {
				polyId = 17515;
			} else if (pc.isBlackwizard()) {
				polyId = 12286;
			} else if (pc.isElf()) {
				polyId = 17535;
			}
		} else if (itemId == 4100284) {
			polyId = 17541;
		} else if (itemId == 4100285) {
			polyId = 17531;
		} else if (itemId == 4100286) {
			polyId = 17545;
		} else if (itemId == 4100287) {
			polyId = 17515;
		} else if (itemId == 4100288) {
			polyId = 17535;
		} else if (itemId == 4100289) {
			polyId = 17549;
		} else if (itemId == 4200100) {
			polyId = 20524;
		} else if (itemId == 4200200) {
			polyId = 18255;
		} else if (itemId == 4200300) {
			polyId = 18260;
		} else if (itemId == 4200400) {
			polyId = 14491;
		} else if (itemId == 4200500) {
			polyId = 19267;
		} else if (itemId == 5922901) {
					polyId = 18402;

	}
        return polyId;
    }
}
