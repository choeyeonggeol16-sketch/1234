package l1j.server.server.model.item.function;

import l1j.server.server.model.character.skill.acquire.CSkillBook;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.skill.acquire.CSkillAcquireDB.Book;

final class GeneralSpellbookLearning {
    private GeneralSpellbookLearning() {}

    static void SpellBook(User pc, CItem item, boolean isLawful) {
        CSkillBook.learn(pc, item, Book.GENERAL, isLawful ? 224 : 231);
    }
}
