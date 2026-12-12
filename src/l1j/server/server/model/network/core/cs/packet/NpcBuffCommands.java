package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.CItem;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_UNDERWATER_BREATH;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconBlessOfEva;

final class NpcBuffCommands {
    private NpcBuffCommands() {}
    private static final int[] CLAN_BUFF_SKILLS = { 14, 26, 42, 54, 48, 79, 160, 206, 211, 216, 158, 168 };
    private static final int[] BASIC_BUFF_SKILLS = { 26, 42, 48, 158 };

	static String birthday(User pc, String s, String htmlid, CWorldObject obj) {
				CNPC npc = (CNPC) obj;
				if (pc.isInvisble()) {
					SC_NpcChatPacket.sendNpc(pc, npc, "투명 상태에서 받을 수 없습니다.", 0);
					return htmlid;
				}
				if (s.equalsIgnoreCase("a")) {
					htmlid = "birthday6";
				}
				if (s.equalsIgnoreCase("b")) {
					if (pc.getInventory().DeleteItemInInventory(3000048, 1)) {
						CSkillUse.cast(pc, CSkillId.COMA_B, pc.getId(), pc.getX(), pc.getY(), null, 0,
								CSkillUse.TYPE_SPELLSC);
						
						htmlid = "birthday4";
					} else {
						htmlid = "birthday6";
					}
				}
				/** 세실리아 */
		return htmlid;
	}

	static String lawfulBook(User pc, String s, String htmlid) {
				int lawful;
				byte count = 0;
				lawful = 0;
				switch (s) {
				case "0":
					count = 1;
					lawful = 3000;
					break;
				case "1":
					count = 3;
					lawful = 9000;
					break;
				case "2":
					count = 5;
					lawful = 15000;
					break;
				case "3":
					count = 10;
					lawful = 30000;
					break;
				}

				if (count == 0) return "yuris3";
				if (pc.getInventory().DeleteItemInInventory(3000155, count)) {
					pc.addLawful(lawful);
					SC_ServerMessage.send(pc, 674);
					SC_SkillSound.send(pc, pc.getId(), 8473);
					SC_SkillSound.broadcast(pc, pc.getId(), 8473);
					htmlid = "yuris2";
				} else {
					htmlid = "yuris3";
				}
		return htmlid;
	}

	static String dragonHunter(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("a")) {
					if (pc.getInventory().HaveItemByClassId(40308, 300000)
                            && pc.getInventory().DeleteItemInInventory(40308, 300000)) {
						CSkillUse.cast(pc, CSkillId.DRAGON_HUNTER_BLESS, pc.getId(), pc.getX(), pc.getY(), null, 0,
								CSkillUse.TYPE_GMBUFF);
						SC_SkillSound.broadcast(pc, pc.getId(), 3944);
						SC_SkillSound.send(pc, pc.getId(), 3944);
						SC_SkillSound.broadcast(pc, pc.getId(), 9009);
						SC_SkillSound.send(pc, pc.getId(), 9009);
					} else {
						SC_SystemMessage.send(pc, "아데나 (300,000)원이 부족 합니다.");
						htmlid = "dragonbufff";
					}
				} else if (s.equalsIgnoreCase("b")) {
					SC_SystemMessage.send(pc, "\\fY현재 비활성화 되어있습니다.");
				}
		return htmlid;
	}

	static String miso(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("a")) {
					if (pc.getInventory().HaveItemByClassId(40308, 1000)
                            && pc.getInventory().DeleteItemInInventory(40308, 1000)) {

						final int targetId = pc.getId();
						final int targetX = pc.getX();
						final int targetY = pc.getY();

						pc.setBuffnoch(1);

						try {
							CSkillUse.cast(
									pc,
									CSkillId.PHYSICAL_ENCHANT_STR,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

							CSkillUse.cast(
									pc,
									CSkillId.PHYSICAL_ENCHANT_DEX,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

							CSkillUse.cast(
									pc,
									CSkillId.BLESS_WEAPON,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

							CSkillUse.cast(
									pc,
									CSkillId.miso1,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

							CSkillUse.cast(
									pc,
									CSkillId.miso2,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

							CSkillUse.cast(
									pc,
									CSkillId.miso3,
									targetId,
									targetX,
									targetY,
									null,
									0,
									CSkillUse.TYPE_GMBUFF);

						} finally {
							pc.setBuffnoch(0);
						}

					} else {
						SC_SystemMessage.send(pc, "아데나 1,000원이 부족 합니다.");
					}
				}
		return htmlid;
	}

	static String merisha(User pc, String s, String htmlid) {
				long time = System.currentTimeMillis();
				int useTime = 10 * 60 * 1000;

				if (pc.getBuffTime() + (useTime) > time) {
					long sec = ((pc.getBuffTime() + (useTime)) - time) / 1000;
					SC_SystemMessage.send(pc, sec + "초 후에 사용할 수 있습니다.");
					return htmlid;
				}
				if (pc.getLevel() < 80) {
					SC_SystemMessage.send(pc, "최소레벨 80 이상 부터 가능 합니다.");
					return htmlid;
				}
				if (s.equals("0")) { // 마법을 받는다.
					pc.setBuffnoch(1);
					
					CSkillUse.cast(
							pc,
							4048,
							pc.getId(),
							pc.getX(),
							pc.getY(),
							null,
							0,
							CSkillUse.TYPE_GMBUFF);
					
					htmlid = "merisha2";
					pc.curePoison();
					pc.setBuffTime(time);
				}
		return htmlid;
	}

	static String clanBuff(User pc, String s, String htmlid) {
				if ((pc.getClanRank() != CPledge.수련) && (pc.getClanRank() != CPledge.수호)
						&& (pc.getClanRank() != CPledge.일반) && (pc.getClanRank() != CPledge.군주)
						&& (pc.getClanRank() != CPledge.정예)) {
					SC_SystemMessage.send(pc, "해당 성혈원만 받을수 있습니다. ");
					return htmlid;
				}
				/*
				 * if (s.equals("a")) { // 마법을 받는다. if (!pc.getClan().decWarPoint()) {
				 * SC_SystemMessage.send(pc, "혈맹 포인트가 모자랍니다."); return htmlid; }
				 */

				int[] allBuffSkill = CLAN_BUFF_SKILLS;
				// 덱,힘,블레스웨폰,네이쳐스
				pc.setBuffnoch(1);
				for (int i = 0; i < allBuffSkill.length; i++) {
					
					CSkillUse.cast(pc, allBuffSkill[i], pc.getId(), pc.getX(), pc.getY(), null, 0,
							CSkillUse.TYPE_GMBUFF);
					
					SC_SkillSound.send(pc, pc.getId(), 830);
					pc.curePoison();
					// pc.setBuffTime(time);// 버프딜레이
				}
		return htmlid;
	}

	static String basicBuff(User pc, String s, String htmlid) {
				long time = System.currentTimeMillis();
				int useTime = 20 * 60 * 1000;// 20분뒤
				if (pc.getBuffTime() + (useTime) > time) {
					long sec = ((pc.getBuffTime() + (useTime)) - time) / 1000;
					SC_SystemMessage.send(pc, sec + "초 후에 사용할 수 있습니다.");
					return htmlid;
				}
				if (s.equals("a")) { // 마법을 받는다.
					int[] allBuffSkill = BASIC_BUFF_SKILLS;
					// 덱,힘,블레스웨폰,네이쳐스
					pc.setBuffnoch(1);
					for (int i = 0; i < allBuffSkill.length; i++) {
						
						CSkillUse.cast(pc, allBuffSkill[i], pc.getId(), pc.getX(), pc.getY(), null, 0,
								CSkillUse.TYPE_GMBUFF);
						
			
					}
					SC_SkillSound.send(pc, pc.getId(), 830);
					pc.curePoison();
					pc.setBuffTime(time);
				}
		return htmlid;
	}

	static String gunter(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("a")) {
					CSkillUse.cast(pc, CSkillId.BUFF_GUNTER, pc.getId(), pc.getX(), pc.getY(), null,
							0, CSkillUse.TYPE_SPELLSC);
					
				}
				// 크레이
		return htmlid;
	}

	static String cray(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("a")) {
					CSkillUse.cast(pc, CSkillId.BUFF_CRAY, pc.getId(), pc.getX(), pc.getY(), null, 0,
							CSkillUse.TYPE_SPELLSC);
					htmlid = "grayknight2";
				}
		return htmlid;
	}

	static String vala(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("a")) {
					CSkillUse.cast(pc, CSkillId.BUFF_Vala, pc.getId(), pc.getX(), pc.getY(), null, 0,
							CSkillUse.TYPE_SPELLSC);
					htmlid = "vdeath2";
				}
				// 저주받은 무녀 사엘 (입구 npc)
		return htmlid;
	}

	static String sael(User pc, String s, String htmlid) {
				if (s.equals("a")) {
					
					CSkillUse.cast(pc, CSkillId.BUFF_SAEL, pc.getId(), pc.getX(), pc.getY(), null, 0,
							CSkillUse.TYPE_SPELLSC);
					
					if (!pc.hasSkillEffect(STATUS_UNDERWATER_BREATH)) {
						pc.setSkillEffect(STATUS_UNDERWATER_BREATH, 1800 * 1000);
						SC_SkillIconBlessOfEva.send(pc, pc.getId(), pc.getEquipment().evaIconDuration(1800));
					}
				}
				// 쿠루 몽섬 집시촌이동
		return htmlid;
	}

	static String hunterBless(User pc, String s, String htmlid) {
				if (s.equalsIgnoreCase("giveto")) {
					if (pc.getInventory().HaveItemByClassId(40308, 200000)
                            && pc.getInventory().DeleteItemInInventory(40308, 200000)) {
					
						
						CSkillUse.cast(pc, CSkillId.HUNTER_BLESS, pc.getId(), pc.getX(), pc.getY(), null, 0,
								CSkillUse.TYPE_GMBUFF);
						
						
						SC_SkillSound.broadcast(pc, pc.getId(), 9009);
						SC_SkillSound.send(pc, pc.getId(), 9009);
						htmlid = "";
					} else {
						SC_SystemMessage.send(pc, "기부하기전에..용사님 걱정부터 하셔야 할 것 같아요... 아데나가 부족 해요..");
						htmlid = "";
					}
				}
		return htmlid;
	}


    static void paidEquipmentBuff(User pc, boolean weapon) {
        final CItem equipped = weapon ? pc.getWeapon() : pc.getInventory().getItemEquipped(2, 2);
        if (weapon && equipped == null) {
            SC_ServerMessage.send(pc, 79);
            return;
        }
        if (!pc.getInventory().HaveItemByClassId(40308, 100)) {
            SC_SystemMessage.send(pc, "아데나가 부족합니다.");
            return;
        }
        if (equipped == null) {
            SC_ServerMessage.send(pc, 79);
            return;
        }
        // Legacy weapon branch required the equipped object to be in the inventory.
        if (weapon && !pc.getInventory().HasItemInstance(equipped)) return;
        if (!pc.getInventory().DeleteItemInInventory(40308, 100)) {
            SC_SystemMessage.send(pc, "아데나가 부족합니다.");
            return;
        }
        CSkillUse.cast(pc, weapon ? CSkillId.ENCHANT_WEAPON : CSkillId.BLESSED_ARMOR,
                equipped.getId(), 0, 0, null, 0, CSkillUse.TYPE_SPELLSC);
    }

    private static final int[] FEATHER_SKILLS = {CSkillId.FEATHER_BUFF_A,CSkillId.FEATHER_BUFF_B,
            CSkillId.FEATHER_BUFF_C,CSkillId.FEATHER_BUFF_D};

    private static final int[][] FEATHER_REMOVE_ORDER = {{1,2,3},{0,2,3},{1,0,3},{1,2,0}};

    static String featherBuff(User pc) {
        for (int i=0; i<FEATHER_SKILLS.length; i++) {
            final int token=410057+i;
            if (!pc.getInventory().HaveItemByClassId(token,1)) continue;
            if (!pc.getInventory().DeleteItemInInventory(token,1)) return "suschef4";
            for (int j : FEATHER_REMOVE_ORDER[i]) {
                if (pc.hasSkillEffect(FEATHER_SKILLS[j])) pc.removeSkillEffect(FEATHER_SKILLS[j]);
            }
            CSkillUse.cast(pc,FEATHER_SKILLS[i],pc.getId(),pc.getX(),pc.getY(),null,0,CSkillUse.TYPE_GMBUFF);
            SC_SkillSound.broadcast(pc,pc.getId(),7947+i);
            return "";
        }
        return "suschef4";
    }

}
