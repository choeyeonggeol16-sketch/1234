// 레벨 달성 패키지별로 지급할 아이템과 수량을 준비한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.PackageRewardStaging.stageReward;

import java.util.ArrayList;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;

final class LevelMilestonePackages {
    private LevelMilestonePackages() {}
    static void stage(User pc, int itemId, CInventoryTransaction tx, ArrayList<String> messages) {
        switch (itemId) {
            case 714 -> stageLevel82(pc, tx, messages);
            case 715 -> stageLevel84(pc, tx, messages);
            case 716 -> stageLevel86(pc, tx, messages);
            case 717 -> stageLevel88(pc, tx, messages);
            case 721 -> stageLevel89(pc, tx, messages);
            case 722 -> stageLevel90(pc, tx, messages);
            default -> { }
        }
    }

    private static void stageLevel82(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(714, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 3, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 50021, 20, 0, 129, 0, true);
					stageReward(tx, messages, 400254, 1, 0, 129, 0, true);
				}
			}
			    }

    private static void stageLevel84(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(715, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 400254, 5, 0, 129, 0, true);
					stageReward(tx, messages, 4100044, 2, 0, 129, 0, true);
				}
			}
			    }

    private static void stageLevel86(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(716, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 400254, 7, 0, 129, 0, true);
					stageReward(tx, messages, 4100045, 3, 0, 129, 0, true);
				}
			}
			    }

    private static void stageLevel88(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(717, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
					stageReward(tx, messages, 4100164, 1, 0, 129, 0, true);
				}
			}
			    }

    private static void stageLevel89(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(721, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 400254, 10, 0, 129, 0, true);
					stageReward(tx, messages, 4100046, 1, 0, 129, 0, true);
				}
			}
			    }

    private static void stageLevel90(User pc, CInventoryTransaction tx, ArrayList<String> messages) {
			if (pc.getInventory().HaveItemByClassId(722, 1)) {

				if (pc.isWarrior()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isKnight()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isDragonknight()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isCrown()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isWizard()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isBlackwizard()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
				if (pc.isElf()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
				}
				if (pc.isDarkelf()) {
					stageReward(tx, messages, 400254, 30, 0, 129, 0, true);
					stageReward(tx, messages, 4100165, 1, 0, 129, 0, true);
				}
			}
			    }
}
