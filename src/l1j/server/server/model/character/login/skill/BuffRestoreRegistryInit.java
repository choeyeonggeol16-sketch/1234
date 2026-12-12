package l1j.server.server.model.character.login.skill;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.network.core.sc.packet.SC_ElfIcon;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Liquor;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eDurationShowType;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;
/**
 * 스킬 로그인 복구 핸들러 등록부
 */
public final class BuffRestoreRegistryInit {

    private static boolean _loaded = false;

    public static synchronized void init() {
        if (_loaded) return;
        _loaded = true;
        registerAll();
     //   System.out.println(String.format("[BuffRegistry] 로그인 복구 핸들러 등록 완료: %d개 (원본 121개)", BuffRestoreRegistry.size()));
    }

    private static void registerAll() {
        // ================= 1. USER_WANTED 계열 =================
        BuffRestoreRegistry.register(CSkillId.USER_WANTED1,
                (pc, sid, polyId, rt, icon) -> pc.doWanted1(true));
        BuffRestoreRegistry.register(CSkillId.USER_WANTED,
                (pc, sid, polyId, rt, icon) -> pc.doWanted(true));

        // ================= 2. God_buff =================
        BuffRestoreRegistry.register(CSkillId.God_buff, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
            SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 4914, rt);
        });

        // ================= 3. SHAPE_CHANGE =================
        BuffRestoreRegistry.register(CSkillId.SHAPE_CHANGE,
                (pc, sid, polyId, rt, icon) -> {
                    if (pc.Transform(polyId, rt, TransformType.LOGIN, false))
                        l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX.send(pc, 35, -1, false);
                });

        // ================= 4. STATUS_BRAVE / ELFBRAVE / HASTE =================
        BuffRestoreRegistry.register(CSkillId.STATUS_BRAVE, (pc, sid, polyId, rt, icon) -> {
            pc.setStatusBraveMode(1);
            SC_SkillBrave.send(pc, pc.getId(), 1, rt);
            SC_SkillBrave.broadcast(pc, pc.getId(), 1, 0);
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_ELFBRAVE, (pc, sid, polyId, rt, icon) -> {
            pc.setBraveSpeed(1);
            SC_SkillBrave.send(pc, pc.getId(), 3, rt);
            SC_SkillBrave.broadcast(pc, pc.getId(), 3, 0);
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_HASTE, (pc, sid, polyId, rt, icon) -> {
            pc.setMoveSpeed(1);
            SC_SkillHaste.send(pc, pc.getId(), 1, rt);
            SC_SkillHaste.broadcast(pc, pc.getId(), 1, 0);
        });

        // ================= 5. STATUS_BLUE_POTION(공유) / CHAT_PROHIBITED =================
        BuffRestoreRegistry.register(CSkillId.STATUS_BLUE_POTION,
                (pc, sid, polyId, rt, icon) -> SC_SkillIconGFX.send(pc, 34, rt, true));
        BuffRestoreRegistry.register(CSkillId.STATUS_BLUE_POTION2,
                (pc, sid, polyId, rt, icon) -> SC_SkillIconGFX.send(pc, 34, rt, true));
        BuffRestoreRegistry.register(CSkillId.STATUS_CHAT_PROHIBITED,
                (pc, sid, polyId, rt, icon) -> SC_SkillIconGFX.send(pc, 36, rt));

        // ================= 6. COUNTER_MIRROR =================
        BuffRestoreRegistry.register(CSkillId.COUNTER_MIRROR,
                (pc, sid, polyId, rt, icon) -> pc.applySkillModifierFromOwner(sid, 0));

        // ================= 7. DECREASE_WEIGHT / REDUCE_WEIGHT (공유 로직) =================
        BuffRestoreRegistry.register(CSkillId.DECREASE_WEIGHT, (pc, sid, polyId, rt, icon) -> {
            icon[0] = rt / 16;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.REDUCE_WEIGHT, (pc, sid, polyId, rt, icon) -> {
            icon[0] = rt / 16;
            pc.applySkillModifierFromOwner(sid, 0);
        });

        // ================= 8. 단순 아이콘 — icon[N] = rt/4 =================
        registerIconDiv(CSkillId.DECAY_POTION,     1, 4);
        registerIconDiv(CSkillId.SILENCE,          2, 4);
        registerIconDiv(CSkillId.VENOM_RESIST,     3, 4);
        registerIconDiv(CSkillId.NATURES_TOUCH,    8, 4);
        registerIconDiv(CSkillId.WIND_SHACKLE,     9, 4);
        registerIconDiv(CSkillId.ERASE_MAGIC,     10, 4);
        registerIconDiv(CSkillId.ADDITIONAL_FIRE, 11, 4);
        registerIconDiv(CSkillId.MORTAL_BODY,     23, 4);
        BuffRestoreRegistry.register(CSkillId.FEAR, (pc, sid, polyId, rt, icon) -> {
            icon[25] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });
        BuffRestoreRegistry.register(CSkillId.PATIENCE, (pc, sid, polyId, rt, icon) -> {
            icon[26] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });
        registerIconDiv(CSkillId.DRAGON_SKIN,     28, 16);
        registerIconDiv(CSkillId.CONCENTRATION,   20, 16);
        registerIconDiv(CSkillId.ELEMENTAL_FIRE,  13, 4);
        registerIconDiv(CSkillId.STRIKER_GALE,    14, 4);
        registerIconDiv(CSkillId.SOUL_OF_FLAME,   15, 4);
        registerIconDiv(CSkillId.POLLUTE_WATER,   16, 4);

        // ================= 9. WEAKNESS / DISEASE / BERSERKERS / GUARD_BREAK =================
        BuffRestoreRegistry.register(CSkillId.WEAKNESS, (pc, sid, polyId, rt, icon) -> {
            icon[4] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });
        BuffRestoreRegistry.register(CSkillId.DISEASE, (pc, sid, polyId, rt, icon) -> {
            icon[5] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });
        BuffRestoreRegistry.register(CSkillId.BERSERKERS, (pc, sid, polyId, rt, icon) -> {
            icon[7] = rt / 4;
            // Old rows (poly_id=0) retain their legacy normal-spell interpretation.
            pc.applyBerserkersFromOwner((int) Math.min(Integer.MAX_VALUE, rt * 1000L),
                    polyId == CSkillInfo.BERSERKERS_SUPPORT_VARIANT);
        });
        BuffRestoreRegistry.register(CSkillId.GUARD_BREAK, (pc, sid, polyId, rt, icon) -> {
            icon[27] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });

        // ================= 10. 혈맹버프 8종 + 회복 =================
        BuffRestoreRegistry.register(CSkillId.혈맹버프AC, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프AC(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프AC, 5538, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프마방, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프마방(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프마방, 5539, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프PVP추가, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프PVP추가(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프PVP추가, 5540, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프PVP감소, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프PVP감소(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프PVP감소, 5541, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프HP증가, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프HP증가(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프HP증가, 5542, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프올내성, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프올내성(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프올내성, 5543, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프올적중, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프올적중(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프올적중, 5544, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프올스텟, (pc, sid, polyId, rt, icon) -> {
            pc.혈맹버프올스텟(true);
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프올스텟, 5545, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.혈맹버프회복,
                (pc, sid, polyId, rt, icon) ->
            SC_InventoryIcon.icoNew(pc, CSkillId.혈맹버프회복, 5546, rt, true));

        // ================= 11. 빈 case 5개 =================
        BuffRestoreRegistry.register(CSkillId.버서크대기,    NO_OP);
        BuffRestoreRegistry.register(CSkillId.리덕션베테랑,   NO_OP);
        BuffRestoreRegistry.register(CSkillId.카배마스터,    NO_OP);
        BuffRestoreRegistry.register(CSkillId.세인트,       NO_OP);

        // ================= 12. pc.setXxx(true) 단일 호출 계열 =================
        registerSetTrue(CSkillId.램페이지,        pc -> pc.램페이지(true));
        registerSetTrue(CSkillId.에테리얼,        pc -> pc.에테리얼(true));
        registerSetTrue(CSkillId.게일샷,         pc -> pc.게일샷(true));
        registerSetTrue(CSkillId.어드밴스,        pc -> pc.어드밴스(true));
        registerSetTrue(CSkillId.엠파이어오버로드,   pc -> pc.엠파이어오버로드(true));
        registerSetTrue(CSkillId.포스스턴,        pc -> pc.포스스턴(true));
        registerSetTrue(CSkillId.레이징포스,      pc -> pc.레이징포스(true));
        registerSetTrue(CSkillId.래스트,         pc -> pc.래스트(true));
        registerSetTrue(CSkillId.네메시스,        pc -> pc.네메시스(true));
        registerSetTrue(CSkillId.hp300,          pc -> pc.hp300(true));
        registerSetTrue(CSkillId.mp300,          pc -> pc.mp300(true));
        registerSetTrue(CSkillId.대미지감소5,      pc -> pc.대미지감소5(true));
        registerSetTrue(CSkillId.ac5,           pc -> pc.ac5(true));
        registerSetTrue(CSkillId.mr15,          pc -> pc.mr15(true));
        registerSetTrue(CSkillId.경험치10,        pc -> pc.경험치10(true));
        registerSetTrue(CSkillId.모든속성저항20,    pc -> pc.모든속성저항20(true));
        registerSetTrue(CSkillId.힘3,           pc -> pc.힘3(true));
        registerSetTrue(CSkillId.덱3,           pc -> pc.덱3(true));
        registerSetTrue(CSkillId.콘3,           pc -> pc.콘3(true));
        registerSetTrue(CSkillId.위즈3,         pc -> pc.위즈3(true));
        registerSetTrue(CSkillId.인트3,         pc -> pc.인트3(true));
        registerSetTrue(CSkillId.pvp대미지7,      pc -> pc.pvp대미지7(true));
        registerSetTrue(CSkillId.pvp감소7,        pc -> pc.pvp감소7(true));
        registerSetTrue(CSkillId.근거리대미지5,     pc -> pc.근거리대미지5(true));
        registerSetTrue(CSkillId.원거리대미지5,     pc -> pc.원거리대미지5(true));
        registerSetTrue(CSkillId.sp5,           pc -> pc.sp5(true));
        registerSetTrue(CSkillId.마법적중5,       pc -> pc.마법적중5(true));
        registerSetTrue(CSkillId.기술내성8,       pc -> pc.기술내성8(true));
        registerSetTrue(CSkillId.정령내성8,       pc -> pc.정령내성8(true));
        registerSetTrue(CSkillId.용언내성3,       pc -> pc.용언내성3(true));
        registerSetTrue(CSkillId.공포내성3,       pc -> pc.공포내성3(true));
        registerSetTrue(CSkillId.모든내성3,       pc -> pc.모든내성3(true));
        registerSetTrue(CSkillId.정령적중5,       pc -> pc.정령적중5(true));
        registerSetTrue(CSkillId.용언적중5,       pc -> pc.용언적중5(true));
        registerSetTrue(CSkillId.공포적중5,       pc -> pc.공포적중5(true));
        registerSetTrue(CSkillId.기술적중5,       pc -> pc.기술적중5(true));
        registerSetTrue(CSkillId.모든적중3,       pc -> pc.모든적중3(true));
        registerSetTrue(CSkillId.가드피어,        pc -> pc.가드피어(true));
        registerSetTrue(CSkillId.비욘드,         pc -> pc.비욘드(true));
        registerSetTrue(CSkillId.가드피어호러,      pc -> pc.가드피어호러(true));

        // ================= 13. 경험치보너스20 (이중 setSkillEffect 특수) =================
        BuffRestoreRegistry.register(CSkillId.경험치보너스20, (pc, sid, polyId, rt, icon) -> {
            if (rt > 0) {
                pc.setSkillEffect(CSkillId.경험치보너스20, rt * 1000);
            }
            pc.경험치보너스20(true);
        });

        // ================= 15. COMA_A / COMA_B =================
        BuffRestoreRegistry.register(CSkillId.COMA_A, (pc, sid, polyId, rt, icon) -> {
            icon[30] = (rt + 16) / 32;
            icon[31] = 40;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.COMA_B, (pc, sid, polyId, rt, icon) -> {
            icon[30] = (rt + 16) / 32;
            icon[31] = 41;
            pc.applySkillModifierFromOwner(sid, 0);
        });

        // ================= 16. EXP_POTION / EXP_BUFF =================
        BuffRestoreRegistry.register(CSkillId.EXP_POTION, (pc, sid, polyId, rt, icon) -> {
            if (pc.getSafetyZone()) {
                SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.EXP_POTION + 1, 4973, true);
            } else {
                SC_InventoryIcon.icoNew(pc, CSkillId.EXP_POTION, 4973, rt, true);
            }
        });
        BuffRestoreRegistry.register(CSkillId.EXP_BUFF, (pc, sid, polyId, rt, icon) -> {
            long hasad = pc.getAccount().getBlessOfAin();
            if (hasad < 10000) {
                SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.EXP_BUFF + 1, 5087, true);
            } else {
                SC_InventoryIcon.icoNew(pc, CSkillId.EXP_BUFF, 5087, rt, true);
            }
        });

        // ================= 17. STATUS_CASHSCROLL 1~6 =================
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 61;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
            SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
            if (pc.isInParty()) {
                pc.getParty().refreshPartyMemberStatus(pc);
            }
            SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL2, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 62;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
            SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL3, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 63;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL4, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 63;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL5, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 63;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.STATUS_CASHSCROLL6, (pc, sid, polyId, rt, icon) -> {
            icon[18] = cashTime(rt);
            icon[19] = 63;
            icon[38] = (rt <= 1020) ? 0 : 1;
            pc.applySkillModifierFromOwner(sid, 0);
        });

        // ================= 18. INSIGHT / PANIC / HORROR_OF_DEATH =================
        BuffRestoreRegistry.register(CSkillId.INSIGHT, (pc, sid, polyId, rt, icon) -> {
            icon[21] = rt / 16;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            pc.resetBaseMr();
        });
        BuffRestoreRegistry.register(CSkillId.PANIC, (pc, sid, polyId, rt, icon) -> {
            icon[22] = rt / 16;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            pc.resetBaseMr();
        });
        BuffRestoreRegistry.register(CSkillId.HORROR_OF_DEATH, (pc, sid, polyId, rt, icon) -> {
            icon[24] = rt / 4;
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
        });

        // ================= 19. STATUS_FRUIT (다크호스 분기) =================
        BuffRestoreRegistry.register(CSkillId.STATUS_FRUIT, (pc, sid, polyId, rt, icon) -> {
            icon[29] = rt / 4;
            if (pc.isPassive(PassiveID.DARK_HORSE.toInt())) {
                pc.setBraveSpeed(3);
                SC_SkillBrave.send(pc, pc.getId(), 3, rt);
                SC_SkillBrave.broadcast(pc, pc.getId(), 3, 0);
            } else {
                pc.setBraveSpeed(4);
                SC_SkillBrave.send(pc, pc.getId(), 4, rt);
                SC_SkillBrave.broadcast(pc, pc.getId(), 4, 0);
            }
        });

        // ================= 20. RESIST 계열 =================
        BuffRestoreRegistry.register(CSkillId.RESIST_MAGIC, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            SC_ElfIcon.send(pc, rt / 16, 0, 0, 0);
        });
        BuffRestoreRegistry.register(CSkillId.ELEMENTAL_PROTECTION, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            SC_ElfIcon.send(pc, 0, 0, 0, rt / 16);
        });

        // ================= 21. MAAN 7종 =================
        BuffRestoreRegistry.register(CSkillId.ANTA_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 46;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.FAFU_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 47;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.LIND_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 48;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.VALA_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 49;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.BIRTH_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 50;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.SHAPE_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 51;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.LIFE_MAAN, (pc, sid, polyId, rt, icon) -> {
            icon[34] = rt / 30;
            icon[35] = 52;
            pc.applySkillModifierFromOwner(sid, 0);
        });

        // ================= 22. FEATHER_BUFF A~D =================
        BuffRestoreRegistry.register(CSkillId.FEATHER_BUFF_A, (pc, sid, polyId, rt, icon) -> {
            icon[36] = rt / 16;
            icon[37] = 70;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.FEATHER_BUFF_B, (pc, sid, polyId, rt, icon) -> {
            icon[36] = rt / 16;
            icon[37] = 71;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.FEATHER_BUFF_C, (pc, sid, polyId, rt, icon) -> {
            icon[36] = rt / 16;
            icon[37] = 72;
            pc.applySkillModifierFromOwner(sid, 0);
        });
        BuffRestoreRegistry.register(CSkillId.FEATHER_BUFF_D, (pc, sid, polyId, rt, icon) -> {
            icon[36] = rt / 16;
            icon[37] = 73;
            pc.applySkillModifierFromOwner(sid, 0);
        });

        // ================= 23. DRAGON_BLOOD 3종 =================
        BuffRestoreRegistry.register(CSkillId.ANTA_BUFF, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_OwnCharStatus.send(pc);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, 82, rt / 60);
        });
        BuffRestoreRegistry.register(CSkillId.FAFU_BUFF, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_OwnCharStatus.send(pc);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, 85, rt / 60);
        });
        BuffRestoreRegistry.register(CSkillId.RIND_BUFF, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_OwnCharStatus.send(pc);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, 88, rt / 60);
        });

        // ================= 24. STATUS_DRAGON_PEARL =================
        BuffRestoreRegistry.register(CSkillId.STATUS_DRAGON_PEARL, (pc, sid, polyId, rt, icon) -> {
            SC_Liquor.send(pc, pc.getId(), 8);
            SC_Liquor.broadcast(pc, pc.getId(), 8);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGON_PEARL, 8, rt / 4);
            pc.setPearl(1);
        });

        // ================= 25. 레벨업보너스 / DRAGON_TOPAZ / PUPLE =================
        BuffRestoreRegistry.register(CSkillId.레벨업보너스,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, rt, true, true));
        BuffRestoreRegistry.register(CSkillId.DRAGON_TOPAZ, (pc, sid, polyId, rt, icon) -> {
            SC_PacketBox.send(pc, rt, 2, true, true);
            SC_REST_EXP_INFO_NOTI.send(pc);
        });
        BuffRestoreRegistry.register(CSkillId.DRAGON_PUPLE,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, rt, 1, true, true));

        // ================= 26. EMERALD_NO / YES / 정상의가호 =================
        BuffRestoreRegistry.register(CSkillId.EMERALD_NO,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.EMERALD_ICON, 0x01, rt));
        BuffRestoreRegistry.register(CSkillId.EMERALD_YES,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.EMERALD_ICON, 0x02, rt));
        BuffRestoreRegistry.register(CSkillId.정상의가호,
                (pc, sid, polyId, rt, icon) -> {
                    CSkillInfo.pumpStartFromOwner(pc, sid, rt);
                    SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 12536, rt);
                });

        // ================= 27. POLY_RING_MASTER =================
        BuffRestoreRegistry.register(CSkillId.POLY_RING_MASTER,
                (pc, sid, polyId, rt, icon) ->
            pc.Transform(polyId, rt, TransformType.LOGIN, true));

        // ================= 28. 축복 계열 4종 =================
        BuffRestoreRegistry.register(CSkillId.SIDE_OF_ME_BLESSING,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 14646, rt));
        BuffRestoreRegistry.register(CSkillId.RE_START_BLESSING,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 14647, rt));
        BuffRestoreRegistry.register(CSkillId.NEW_START_BLESSING,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 14648, rt));
        BuffRestoreRegistry.register(CSkillId.LIFE_BLESSING,
                (pc, sid, polyId, rt, icon) -> SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 14649, rt));

        // ================= 29. FREEZEENG_ARMOR =================
        BuffRestoreRegistry.register(CSkillId.FREEZEENG_ARMOR, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
            sendScBuff(pc, CSkillId.FREEZEENG_ARMOR, rt, 9490, 5889);
        });

        // ================= 30. miso 1~3 =================
        BuffRestoreRegistry.register(CSkillId.miso1,
                (pc, sid, polyId, rt, icon) ->
            SC_InventoryIcon.icoNew(pc, CSkillId.miso1, 4995, rt, true));
        BuffRestoreRegistry.register(CSkillId.miso2, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_SPMR.send(pc);
            SC_OwnCharAttrDef.send(pc);
            SC_InventoryIcon.icoNew(pc, CSkillId.miso2, 4996, rt, true);
        });
        BuffRestoreRegistry.register(CSkillId.miso3, (pc, sid, polyId, rt, icon) -> {
            pc.applySkillModifierFromOwner(sid, 0);
            SC_SPMR.send(pc);
            SC_OwnCharAttrDef.send(pc);
            SC_InventoryIcon.icoNew(pc, CSkillId.miso3, 4997, rt, true);
        });

        // ================= 31. ENCHANT_ACURUCY / CLEAR_MIND / MAJESTY / SHINING_ARMOR =================
        BuffRestoreRegistry.register(CSkillId.ENCHANT_ACURUCY, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            sendScBuff(pc, CSkillId.ENCHANT_ACURUCY, rt, 9487, 5888);
        });
        BuffRestoreRegistry.register(CSkillId.CLEAR_MIND, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            sendScBuff(pc, CSkillId.CLEAR_MIND, rt, 745, 861, 5279);
        });
        BuffRestoreRegistry.register(CSkillId.MAJESTY,
                (pc, sid, polyId, rt, icon) -> sendScBuff(pc, CSkillId.MAJESTY, rt, 9518, 5893));
        BuffRestoreRegistry.register(CSkillId.SHINING_ARMOR, (pc, sid, polyId, rt, icon) -> {
            CSkillInfo.applyFixedModifierFromOwner(pc, sid);
            SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
            sendScBuff(pc, CSkillId.SHINING_ARMOR, rt, 9483, 5892);
        });
        
    }

    // ==================================================================
    // 헬퍼
    // ==================================================================

    private static final BuffRestoreHandler NO_OP = (pc, sid, polyId, rt, icon) -> {};

    private interface SetTrueInvoker { void invoke(User pc); }
    private static void registerSetTrue(int skillId, SetTrueInvoker invoker) {
        BuffRestoreRegistry.register(skillId, (pc, sid, polyId, rt, icon) -> invoker.invoke(pc));
    }
    /** icon[N] = rt/div 단순 아이콘 등록 */
    private static void registerIconDiv(int skillId, int slot, int div) {
        BuffRestoreRegistry.register(skillId,
                (pc, sid, polyId, rt, icon) -> icon[slot] = rt / div);
    }

    /** S_UnityIcon 캐시시간 계산: (rt/4)-255, 0 이하면 +255 */
    private static int cashTime(int rt) {
        int t = (rt / 4) - 255;
        if (t <= 0) t += 255;
        return t;
    }

    /** SC_SPELL_BUFF_NOTI 공통 전송 */
    private static void sendScBuff(User pc, int spellId, int rt, int iconId, int tooltipId) {
        sendScBuff(pc, spellId, rt, iconId, tooltipId, tooltipId);
    }
    private static void sendScBuff(User pc, int spellId, int rt, int iconId, int tooltipId, int offIconId) {
        l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
        int notiWire_spellId = 0;
        int notiWire_duration = 0;
        l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eDurationShowType notiWire_durationShowType = null;
        int notiWire_onIconId = 0;
        int notiWire_offIconId = 0;
        int notiWire_tooltipStrId = 0;
        int notiWire_newStrId = 0;
        boolean notiWire_isGood = false;
        int notiWire_bit = 0;


        { notiWire_bit |= 1; notiWire_notiType = eNotiType.RESTAT; }
        { notiWire_bit |= 2; notiWire_spellId = spellId; }
        { notiWire_bit |= 4; notiWire_duration = rt; }
        { notiWire_bit |= 8; notiWire_durationShowType = eDurationShowType.TYPE_EFF_AUTO_DAY_HOUR_MIN_SEC; }
        { notiWire_bit |= 16; notiWire_onIconId = iconId; }
        { notiWire_bit |= 32; notiWire_offIconId = offIconId; }
        notiWire_bit |= 64; // icon_priority = 10, same as the live buff packet
        { notiWire_bit |= 128; notiWire_tooltipStrId = tooltipId; }
        { notiWire_bit |= 256; notiWire_newStrId = tooltipId; }
        { notiWire_bit |= 1024; notiWire_isGood = true; }
        SC_SPELL_BUFF_NOTI.sendFields(
                pc, notiWire_notiType, notiWire_spellId, notiWire_duration, notiWire_durationShowType, notiWire_onIconId,
                notiWire_offIconId, 10, notiWire_tooltipStrId, notiWire_newStrId, 0, notiWire_isGood, 0, 0, 0, notiWire_bit);
    }
}
