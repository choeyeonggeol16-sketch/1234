package l1j.server.server.model.character.effect;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;

/**
 * Passive stat changes, party refreshes and icons in their original order. 
 */
public final class PcPassiveEffects {
    
    private PcPassiveEffects() {
    }
    
    public enum Kind {
        포우브레이브 (CSkillId.포우브레이브, 3890),
        램페이지 (CSkillId.램페이지, 3891),
        래스트 (CSkillId.래스트, 3889),
        엠파이어오버로드 (CSkillId.엠파이어오버로드, 5399),
        포스스턴 (CSkillId.포스스턴, 5385),
        네메시스 (CSkillId.네메시스, 5375),
        가드피어 (CSkillId.가드피어, 5096),
        가드피어호러 (CSkillId.가드피어호러, 5097),
        에테리얼 (CSkillId.에테리얼, 5098),
        비욘드 (CSkillId.비욘드, 5124),
        어드밴스 (CSkillId.어드밴스, 5122),
        게일샷 (CSkillId.게일샷, 6913),
        세인트 (0, 0),
        레이징포스 (CSkillId.레이징포스, 6082);
        private final int skillId;
        private final int iconId;
        
        Kind(int skillId, int iconId) {
            this.skillId = skillId;
            this.iconId = iconId;
        }
    }
    
    public static void apply(User pc, Kind kind) {
        switch (kind) {
        case 비욘드 -> {
            if (pc.hasSkillEffect(CSkillId.MEDITATION)) {
                pc.removeSkillEffect(CSkillId.MEDITATION);
            }
        }
        case 어드밴스 -> {
            refreshLegacyAdvanceFromOwner(pc);
            if (pc.isInParty()) {
                pc.getParty().refreshPartyMemberStatus(pc);
            }
            SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
            SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
        }
        case 세인트 -> {
            pc.sendPackets("\\aH이뮨 투 함:세인트 PVP대미지 감소 효과 적용(술자)");
            if (pc.getLevel() == 80 || pc.getLevel() == 81) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   술자 PVP데미지감소: 1% ");
            } else if (pc.getLevel() == 82 || pc.getLevel() == 83) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 2% ");
            } else if (pc.getLevel() == 84 || pc.getLevel() == 85) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 3% ");
            } else if (pc.getLevel() == 86 || pc.getLevel() == 87) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 4% ");
            } else if (pc.getLevel() == 88 || pc.getLevel() == 89) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 5% ");
            } else if (pc.getLevel() == 90) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 6% ");
            } else if (pc.getLevel() == 91) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 7% ");
            } else if (pc.getLevel() == 92) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 8% ");
            } else if (pc.getLevel() == 93) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 9% ");
            } else if (pc.getLevel() >= 94) {
                pc.sendPackets("\\aH현재 레벨 : " + pc.getLevel() + "   PVP데미지감소: 10% ");
            }
        }
        case 레이징포스 -> {
            if (pc.getLevel() >= 80 && pc.getLevel() <= 84) {
                pc.sendPackets("\\aH레이징 포스: (Lv:80~84) PVP 대미지 감소 +1 추가");
            } else if (pc.getLevel() >= 85 && pc.getLevel() <= 88) {
                pc.sendPackets("\\aH레이징 포스: (Lv:85~88) PVP 대미지 감소 +2 추가");
            } else if (pc.getLevel() >= 89 && pc.getLevel() <= 92) {
                pc.sendPackets("\\aH레이징 포스: (Lv:89~92) PVP 대미지 감소 +3 추가");
            } else if (pc.getLevel() >= 93 && pc.getLevel() <= 96) {
                pc.sendPackets("\\aH레이징 포스: (Lv:93~96) PVP 대미지 감소 +4 추가");
            } else if (pc.getLevel() >= 97) {
                pc.sendPackets("\\aH레이징 포스: (Lv:97이상) PVP 대미지 감소 +5 추가");
            }
        }
        default -> {
        }
        }
        if (kind.iconId != 0) SC_InventoryIcon.iconNewUnLimit(pc, kind.skillId, kind.iconId, true);
    }

    /** Replace the captured bonus in its existing skill lane after base growth. */
    public static void refreshLegacyAdvanceFromOwner(User pc) {
        final int hp = pc.getBaseMaxHp() / 5;
        final int mp = pc.getBaseMaxMp() / 5;
        pc.applySkillModifierFromOwner(CSkillId.어드밴스,
                ((long) mp << 32) | Integer.toUnsignedLong(hp));
    }
}
