// 전사 기술서에 맞는 스킬과 습득 레벨을 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.acquire.CSkillBook;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.CSkillData;

public final class WarriorSkillBookItems {
    private WarriorSkillBookItems() {}
	public static void 전사스킬(User pc, CItem item, boolean ispassibe) {
		final CSkillDB table = CSkillDB.getInstance();
		CSkillData skill = table.acquireDB().findWarriorBook(item.getItemId());
		if (skill == null) {
			SC_SystemMessage.send(pc, "습득할 수 있는 스킬을 찾지 못했습니다.");
			return;
		}
        int skillLevel = skill.getSkillLevel();
        int id = skill.getId();
        if (skillLevel < 1 || skillLevel > 29) {
            SC_SystemMessage.send(pc, "습득할 수 있는 스킬 레벨이 아닙니다.");
            return;
        }
        final int skillId = skill.getSkillId();
        if (pc.HaveSkill(skillId)) {
            SC_SystemMessage.send(pc, "이미 배운 마법입니다.");
            return;
        }
        int[] levels = new int[29];
        levels[skillLevel - 1] = id;
        CSkillBook.commitLearning(pc, item, skill, levels, 224);
	}
}
