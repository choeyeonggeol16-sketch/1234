package l1j.server.server.model.character.skill.acquire;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.character.skill.passive.PassiveInfo;
import l1j.server.server.model.character.skill.passive.PassiveLoader;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_AddSkill;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ADD_ACTIVE_SPELL_EX_NOTI;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;
import l1j.server.server.templates.CSkillData;

public final class CSkillMaster {
    private static final Logger LOG = Logger.getLogger(CSkillMaster.class.getName());
    private static final int[][] SKILL_RANGES = {
        {1, 16, 113, 122},
        {1, 8, 87, 94},
        {1, 48, 129, 176},
        {1, 80},
        {1, 16, 97, 112, 234, 234},
        {177, 200},
        {201, 224},
        {1, 8, 225, 240},
    };

    private CSkillMaster() {}

    public static void Grant(User gm, User target) {
        CUserSocket session = target.getNetConnection();
        CIOThreadCallback.getInstance().completeSession(session, () -> {
            if (session.getActiveChar() != target || !session.ownsReadyGameSession())
                throw new IllegalStateException("Skill grant target changed session");
            grantOnOwner(gm, target);
        }, failure -> {
            if (failure != null) {
                LOG.log(Level.WARNING, "GM skill grant owner rejected: " + target.getId(), failure);
                SC_SystemMessage.send(gm, "스킬마스터를 처리하지 못했습니다.");
            }
        });
    }

    private static void grantOnOwner(User gm, User pc) {
        int type = pc.getType();
        if (type < 0 || type >= SKILL_RANGES.length) return;
        try (CInventoryTransaction tx = CInventoryTransaction.beginCharacterStat(pc)) {
            CSkillDB definitions = CSkillDB.getInstance();
            int[] ranges = SKILL_RANGES[type];
            List<CSkillData> skills = new ArrayList<>();
            for (int i = 0; i < ranges.length; i += 2) {
                for (int id = ranges[i]; id <= ranges[i + 1]; id++) {
                    if (CSkillId.isRetiredPlayerActiveSkill(id)) continue;
                    CSkillData skill = definitions.getTemplate(id);
                    if (skill != null && !pc.HaveSkill(id)) skills.add(skill);
                }
            }
            ArrayList<PassiveInfo> classPassives = PassiveLoader.getInstance().fromClassType(type);
            List<PassiveInfo> passives = classPassives == null ? List.of()
                    : classPassives.stream().filter(info -> !pc.isPassive(info.getPassiveId())).toList();
            tx.requireTables("character_skills", "passive_user_info");
            tx.sql(con -> {
                CSkillAcquireStorage.insertBatch(con, pc.getId(), skills, true);
                CSkillAcquireStorage.insertPassives(con, pc.getId(), passives);
            });
            tx.onFailure(() -> SC_SystemMessage.send(gm, "스킬마스터를 저장하지 못했습니다."));
            tx.commit(() -> {
                CSkillAcquisition.publish(pc, skills);
                pc.addPassives(passives);
                for (PassiveInfo passive : passives) {
                    if (passive.getPassiveId() == PassiveID.DOUBLE_BREAK_DESTINY.toInt()
                            && pc.hasSkillEffect(CSkillId.DOUBLE_BRAKE)) {
                        pc.removeSkillEffect(CSkillId.DOUBLE_BRAKE);
                        break;
                    }
                }
                SC_SkillSound.send(pc, pc.getId(), 227);
                SC_SkillSound.broadcast(pc, pc.getId(), 227);
                sendLegacySpellList(pc, type);
                for (PassiveInfo info : passives) {
                    int id = info.getPassiveId();
                    SC_ADD_ACTIVE_SPELL_EX_NOTI.send(pc, id, id == PassiveID.ARMOR_GUARD.toInt() ? 10 : 0);
                }
                SC_SystemMessage.send(gm, "해당 캐릭터 스킬마스터 완료");
            });
        }
    }

    private static void sendLegacySpellList(User pc, int type) {
        int elfAttr = pc.getElfAttr();
        switch (type) {
            case 0 -> SC_AddSkill.send(pc, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            case 1 -> SC_AddSkill.send(pc, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 192,
                    7 | learnedSkillBit(pc, CSkillId.PRIDE), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            // Element group 18 keeps Clear Mind and omits retired active spell 138 (bit 2).
            case 2 -> SC_AddSkill.send(pc, 255, 255, 127, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 127, 1, 255, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, elfAttr);
            case 3 -> SC_AddSkill.send(pc, 255, 255, 127, 255, 255, 255, 255, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            // Dark Elf group 14 excludes retired active spell 108 (bit 8).
            case 4 -> SC_AddSkill.send(pc, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 119, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            case 5 -> SC_AddSkill.send(pc, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 255, 255, 0, 0, 0, 0, 0, 0);
            case 6 -> SC_AddSkill.send(pc, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 255, 255, 0, 0, 0);
            case 7 -> SC_AddSkill.send(pc, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 192, 7, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    0, 0, 0, learnedSkillBit(pc, CSkillId.GIGANTIC), 0, 0);
            default -> { }
        }
    }

    private static int learnedSkillBit(User pc, int skillId) {
        if (!pc.HaveSkill(skillId)) return 0;
        CSkillData skill = CSkillDB.getInstance().getTemplate(skillId);
        return skill == null ? 0 : skill.getId();
    }
}
