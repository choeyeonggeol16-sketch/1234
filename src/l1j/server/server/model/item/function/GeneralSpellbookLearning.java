// 일반 마법서에 해당하는 스킬을 캐릭터에게 가르친다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.acquire.CSkillAcquireDB.Book;
import l1j.server.server.model.character.skill.acquire.CSkillBook;

final class GeneralSpellbookLearning {
    private GeneralSpellbookLearning() {}

    static void SpellBook(User pc, CItem item, boolean isLawful) {
        CSkillBook.learn(pc, item, Book.GENERAL, isLawful ? 224 : 231);
    }
}
