// 혈맹 버프의 능력치와 아이콘을 갱신한다.
package l1j.server.server.model.character.effect;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.utils.ItemPresentOutStream;

public final class PcClanBuffEffects {

    private PcClanBuffEffects() {}

    public enum Kind {
        혈맹버프AC(CSkillId.혈맹버프AC, 5538),
        혈맹버프마방(CSkillId.혈맹버프마방, 5539),
        혈맹버프PVP추가(CSkillId.혈맹버프PVP추가, 5540),
        혈맹버프PVP감소(CSkillId.혈맹버프PVP감소, 5541),
        혈맹버프HP증가(CSkillId.혈맹버프HP증가, 5542),
        혈맹버프올내성(CSkillId.혈맹버프올내성, 5543),
        혈맹버프올적중(CSkillId.혈맹버프올적중, 5544),
        혈맹버프올스텟(CSkillId.혈맹버프올스텟, 5545),
        혈맹버프회복(CSkillId.혈맹버프회복, 5546);

        private static final Kind[] BY_ITEM_ORDER = values();
        private final int skillId;
        private final int icon;
        private final CSkillInfo.FixedItemBonuses tooltipBonuses;

        Kind(int skillId, int icon) {
            this.skillId = skillId;
            this.icon = icon;
            tooltipBonuses = CSkillInfo.fixedItemBonuses(skillId);
        }

        public int skillId() { return skillId; }

        public static Kind fromItemId(int itemId) {
            final int index = itemId - 145001;
            return index >= 0 && index < BY_ITEM_ORDER.length ? BY_ITEM_ORDER[index] : null;
        }
    }

    public static void writeItemTooltip(int itemId, ItemPresentOutStream out) {
        final Kind kind = Kind.fromItemId(itemId);
        if (kind == null) return;
        if (kind == Kind.혈맹버프회복) {
            out.writeNativePair(65, 0, Config.혈맹버프회복);
            return;
        }
        final var stats = kind.tooltipBonuses;
        out.writeAddAc(-stats.ac());
        out.writeAddMR(stats.mr());
        out.writePVPAddDMG(stats.pvpDamage());
        out.writePVPAddDMGdown(stats.pvpReduction());
        out.writeAddMaxHP(stats.hp());
        out.writeaAll_resis(stats.allResistance());
        out.writeaAll_pierce(stats.allPierce());
        final long primary = stats.primaryStats();
        out.writeaSTR_Bu((byte) primary);
        out.writeaDEX_Bu((byte) (primary >>> 8));
        out.writeaINT_Bu((byte) (primary >>> 16));
        out.writeaWIS_Bu((byte) (primary >>> 24));
        out.writeaCON_Bu((byte) (primary >>> 32));
        out.writeaCHA_Bu((byte) (primary >>> 40));
    }

    public static void apply(User pc, Kind kind) {
        if (kind == Kind.혈맹버프회복) return;
        pc.applySkillModifierFromOwner(kind.skillId, 0);
        notifyChange(pc, kind.skillId);
    }

    public static void notifyChange(User pc, int skillId) {
        switch (skillId) {
            case CSkillId.혈맹버프AC -> SC_OwnCharAttrDef.send(pc);
            case CSkillId.혈맹버프마방 -> SC_SPMR.send(pc);
            case CSkillId.혈맹버프HP증가 -> SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
            case CSkillId.혈맹버프올스텟 -> SC_OwnCharStatus2.send(pc);
            default -> { }
        }
    }

    public static void startScrollFromOwner(User pc, int skillId, int seconds, int clanId,
            int itemId, boolean unused) {
        if (pc.getClanid() != clanId) return;
        final Kind kind = Kind.fromItemId(itemId);
        if (kind == null || kind.skillId != skillId) return;
        final boolean refreshing = pc.hasSkillEffect(skillId);
        apply(pc, kind);
        pc.skillEffectRefreshFromOwner(skillId, (int) Math.clamp(seconds * 1000L, 0, Integer.MAX_VALUE));
        if (refreshing) SC_InventoryIcon.icoReset(pc, skillId, kind.icon, seconds, true);
        else SC_InventoryIcon.icoNew(pc, skillId, kind.icon, seconds, true);
        SC_SkillSound.send(pc, pc.getId(), 13566);
        SC_SkillSound.broadcast(pc, pc.getId(), 13566);
    }
}
