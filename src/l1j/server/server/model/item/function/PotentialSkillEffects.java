package l1j.server.server.model.item.function;

import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import java.util.logging.Logger;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import l1j.server.Config;
import l1j.server.server.utils.CommonUtil;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Domain-specific item handler; original transaction ordering preserved. */
final class PotentialSkillEffects {
    private PotentialSkillEffects() {}

    static void applyPotentialSkill(User pc, int skill) {
        switch (skill) {

            case CSkillId.hp300: pc.hp300(true); break;
            case CSkillId.mp300: pc.mp300(true); break;
            case CSkillId.ac5: pc.ac5(true); break;
            case CSkillId.mr15: pc.mr15(true); break;
            case CSkillId.경험치10: pc.경험치10(true); break;
            case CSkillId.모든속성저항20: pc.모든속성저항20(true); break;
            case CSkillId.힘3: pc.힘3(true); break;
            case CSkillId.덱3: pc.덱3(true); break;
            case CSkillId.콘3: pc.콘3(true); break;
            case CSkillId.위즈3: pc.위즈3(true); break;
            case CSkillId.인트3: pc.인트3(true); break;
            case CSkillId.pvp대미지7: pc.pvp대미지7(true); break;
            case CSkillId.pvp감소7: pc.pvp감소7(true); break;
            case CSkillId.근거리대미지5: pc.근거리대미지5(true); break;
            case CSkillId.근거리명중5: pc.근거리명중5(true); break;
            case CSkillId.원거리명중5: pc.원거리명중5(true); break;
            case CSkillId.sp5: pc.sp5(true); break;
            case CSkillId.마법적중5: pc.마법적중5(true); break;
            case CSkillId.기술내성8: pc.기술내성8(true); break;
            case CSkillId.정령내성8: pc.정령내성8(true); break;
            case CSkillId.용언내성3: pc.용언내성3(true); break;
            case CSkillId.공포내성3: pc.공포내성3(true); break;
            case CSkillId.모든내성3: pc.모든내성3(true); break;
            case CSkillId.정령적중5: pc.정령적중5(true); break;
            case CSkillId.용언적중5: pc.용언적중5(true); break;
            case CSkillId.공포적중5: pc.공포적중5(true); break;
            case CSkillId.기술적중5: pc.기술적중5(true); break;
            case CSkillId.모든적중3: pc.모든적중3(true); break;
            case CSkillId.경험치보너스20: pc.경험치보너스20(true); break;
            case CSkillId.대미지감소5: pc.대미지감소5(true); break;

            default: throw new IllegalArgumentException("Unknown potential reward skill: " + skill);
        }
    }
}
