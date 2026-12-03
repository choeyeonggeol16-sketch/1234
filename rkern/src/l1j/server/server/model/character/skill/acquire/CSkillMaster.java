package l1j.server.server.model.character.skill.acquire;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.character.skill.passive.PassiveInfo;
import l1j.server.server.model.character.skill.passive.PassiveLoader;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_AddSkill;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ADD_ACTIVE_SPELL_EX_NOTI;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;
import l1j.server.server.templates.L1Skills;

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

    public static void Grant(L1PcInstance gm, L1PcInstance target) {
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

    private static void grantOnOwner(L1PcInstance gm, L1PcInstance pc) {
        int type = pc.getType();
        if (type < 0 || type >= SKILL_RANGES.length) return;
        try (L1InventoryTransaction tx = L1InventoryTransaction.beginCharacterStat(pc)) {
            CSkillDB definitions = CSkillDB.getInstance();
            int[] ranges = SKILL_RANGES[type];
            List<L1Skills> skills = new ArrayList<>();
            for (int i = 0; i < ranges.length; i += 2) {
                for (int id = ranges[i]; id <= ranges[i + 1]; id++) {
                    if (L1SkillId.isRetiredPlayerActiveSkill(id)) continue;
                    L1Skills skill = definitions.getTemplate(id);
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
                            && pc.hasSkillEffect(L1SkillId.DOUBLE_BRAKE)) {
                        pc.removeSkillEffect(L1SkillId.DOUBLE_BRAKE);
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

    private static void sendLegacySpellList(L1PcInstance pc, int type) {
        int elfAttr = pc.getElfAttr();
        switch (type) {
            case 0 -> SC_AddSkill.send(pc, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            case 1 -> SC_AddSkill.send(pc, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 192,
                    7 | learnedSkillBit(pc, L1SkillId.PRIDE), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            // Element group 18 keeps Clear Mind and omits retired active spell 138 (bit 2).
            case 2 -> SC_AddSkill.send(pc, 255, 255, 127, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 127, 1, 255, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, elfAttr);
            case 3 -> SC_AddSkill.send(pc, 255, 255, 127, 255, 255, 255, 255, 255, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            // Dark Elf group 14 excludes retired active spell 108 (bit 8).
            case 4 -> SC_AddSkill.send(pc, 255, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 119, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            case 5 -> SC_AddSkill.send(pc, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 255, 255, 0, 0, 0, 0, 0, 0);
            case 6 -> SC_AddSkill.send(pc, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 255, 255, 255, 0, 0, 0);
            case 7 -> SC_AddSkill.send(pc, 255, 0, 0, 0, 0, 0, 0, 0, 0, 0, 192, 7, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    0, 0, 0, learnedSkillBit(pc, L1SkillId.GIGANTIC), 0, 0);
            default -> { }
        }
    }

    private static int learnedSkillBit(L1PcInstance pc, int skillId) {
        if (!pc.HaveSkill(skillId)) return 0;
        L1Skills skill = CSkillDB.getInstance().getTemplate(skillId);
        return skill == null ? 0 : skill.getId();
    }
}
