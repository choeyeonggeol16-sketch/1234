// 마법서의 습득 레벨과 조건을 확인하고 스킬을 등록한다.
package l1j.server.server.model.character.skill.acquire;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.acquire.CSkillAcquireDB.Book;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_AddSkill;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;
import l1j.server.server.templates.CSkillData;

public final class CSkillBook {
    private static final Logger LOG = Logger.getLogger(CSkillBook.class.getName());

    private CSkillBook() {}

    public static int minimumLearningLevel(int skillId) {
        return switch (skillId) {
            case CSkillId.FREEZEENG_ARMOR, CSkillId.ENCHANT_ACURUCY -> 56;
            case CSkillId.GIGANTIC -> 60;
            case CSkillId.BLOW_ATTACK, CSkillId.FOCUS_SPRITS, CSkillId.POWERRIP -> 75;
            case CSkillId.ICE_METEOR_STRIKE, CSkillId.EMPIRE, CSkillId.COUNTER_BARRIER,
                    CSkillId.INFERNO, CSkillId.ARMOR_BRAKE, CSkillId.LUCIFER,
                    CSkillId.SCALES_RINDVIOR_DRAGON, CSkillId.DESPERADO -> 80;
            case CSkillId.ABSOLUTE_BLADE, CSkillId.MOEBIUS -> 85;
            default -> 0;
        };
    }

    public static boolean meetsLearningRequirement(User pc, int skillId) {
        final int minimumLevel = minimumLearningLevel(skillId);
        if (minimumLevel == 0) return true;
        if (pc.getLevel() < minimumLevel) return false;
        return switch (skillId) {
            case CSkillId.FREEZEENG_ARMOR, CSkillId.ENCHANT_ACURUCY, CSkillId.ICE_METEOR_STRIKE -> pc.isWizard();
            case CSkillId.EMPIRE -> pc.isCrown();
            case CSkillId.BLOW_ATTACK, CSkillId.COUNTER_BARRIER, CSkillId.ABSOLUTE_BLADE -> pc.isKnight();
            case CSkillId.INFERNO -> pc.isElf();
            case CSkillId.ARMOR_BRAKE, CSkillId.LUCIFER -> pc.isDarkelf();
            case CSkillId.SCALES_RINDVIOR_DRAGON -> pc.isDragonknight();
            case CSkillId.FOCUS_SPRITS, CSkillId.MOEBIUS -> pc.isBlackwizard();
            case CSkillId.GIGANTIC, CSkillId.POWERRIP, CSkillId.DESPERADO -> pc.isWarrior();
            default -> true;
        };
    }

    public static void commitLearning(User pc, CItem book, CSkillData skill, int[] levels, int sound) {
        if (pc.HaveSkill(skill.getSkillId()) || pc.getInventory().GetByServerID(book.getId()) != book) return;
        if (!meetsLearningRequirement(pc, skill.getSkillId())) {
            SC_SystemMessage.send(pc, "이 스킬을 배울 수 없는 직업 또는 레벨입니다.");
            return;
        }
        int playerId = pc.getId();
        try {
            if (book.getRecordingColumns() != 0)
                pc.getInventory().saveItem(book, CUserInventory.COL_SAVE_ALL);
            try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                    CacheD.accountOrderKey("item-use:", playerId))) {
                if (pc.HaveSkill(skill.getSkillId()) || !tx.debit(book, 1)) return;
                tx.requireTables("character_skills");
                tx.sql(con -> CSkillAcquireStorage.insert(con, playerId, skill));
                tx.onFailure(() -> SC_SystemMessage.send(pc,
                        "스킬 습득을 저장하지 못했습니다. 스킬북을 확인해 주세요."));
                tx.commit(() -> {
                    pc.AcquireSkill(skill.getSkillId());
                    try { SC_AddSkill.send(pc, levels); }
                    catch (RuntimeException ex) { LOG.log(Level.WARNING, "Skill list packet failed after commit", ex); }
                    final long packed = SC_SkillSound.pack(playerId, sound);
                    try { SC_SkillSound.sendPacked(pc, packed); }
                    catch (RuntimeException ex) { LOG.log(Level.WARNING, "Skill sound packet failed after commit", ex); }
                    try { SC_SkillSound.broadcastPacked(pc, packed); }
                    catch (RuntimeException ex) { LOG.log(Level.WARNING, "Skill sound broadcast failed after commit", ex); }
                });
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Skill book receipt prepare failed: " + playerId + "/" + skill.getSkillId(), ex);
            SC_SystemMessage.send(pc, "스킬북 사용을 처리하지 못했습니다.");
        }
    }

    public static void learn(User pc, CItem item, Book book) {
        learn(pc, item, book, book.sound);
    }

    public static void learn(User pc, CItem item, Book book, int sound) {
        List<CSkillData> matches = CSkillDB.getInstance().acquireDB().findBook(book, item.getItem());
        if (matches.isEmpty()) {
            SC_SystemMessage.send(pc, "습득할 수 있는 스킬을 찾지 못했습니다.");
            return;
        }
        CSkillData learned = matches.getLast();
        if (book == Book.ELF && !canLearnElfBook(pc, matches)) return;
        if (pc.HaveSkill(learned.getSkillId())) {
            SC_SystemMessage.send(pc, "이미 배운 마법입니다.");
            return;
        }
        int[] levels = new int[30];
        for (CSkillData skill : matches) {
            int level = skill.getSkillLevel();
            if (level >= 1 && level <= 28) levels[level - 1] = skill.getId();
            else if (level == 29 && book.level29Slot >= 0) levels[book.level29Slot] = skill.getId();
        }
        commitLearning(pc, item, learned, levels, sound);
    }

    private static boolean canLearnElfBook(User pc, List<CSkillData> matches) {
        if (pc.isGm()) return true;
        int attr = pc.getElfAttr();
        if (attr != 0 && attr != 1 && attr != 2 && attr != 4 && attr != 8) return true;
        for (CSkillData skill : matches) {
            if (skill.getAttr() != 0 && attr != skill.getAttr()) {
                SC_ServerMessage.send(pc, 79);
                return false;
            }
        }
        return true;
    }
}
