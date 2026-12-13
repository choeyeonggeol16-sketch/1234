// 상점 주인과의 대화와 초보 캐릭터 지원 효과를 처리한다.
package l1j.server.server.model.Instance;

import static l1j.server.server.model.character.skill.CSkillId.FULL_HEAL;
import static l1j.server.server.model.character.skill.CSkillId.HASTE;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.datatables.TownTable;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.network.core.cs.packet.NpcQuestTransactions;
import l1j.server.server.model.network.core.sc.packet.SC_Ability;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
import l1j.server.server.model.network.core.sc.packet.SC_Invis;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.world.event.bugrace.CBugRace;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.GameUtils;

public class CShopKeeper extends CNPC {

	private static final long serialVersionUID = 1L;

	private static final int[] BEGINNER_BUFF_SKILLS = {
			HASTE,
			FULL_HEAL
	};

	private int clanid = 0;

	private String clanname;

	public int getClanid() {
		return clanid;
	}

	public void setClanid(int i) {
		clanid = i;
	}

	public String getClanname() {
		return clanname;
	}

	public void setClanname(String s) {
		clanname = s;
	}

	public CShopKeeper(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
		if (pc == null) {
			return;
		}

		CAttackAction.hitAndSwing(pc, this);
	}

	@Override
	public void onNpcAI() {
		if (isAiRunning()) {
			return;
		}
		if (!isMovable() && !HasSpecialAction() && !isPickupItem()
				&& getMaster() == null && getTarget() == null
				&& !hasPendingHate()) {
			return;
		}
		setActived(false);
		startAI();
	}

	@Override
	public void onTalkAction(User player) {
		if (player == null) {
			return;
		}

		final int objid = getId();
		final int npcid = getNpcTemplate().get_npcId();
		final CNpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(npcid);
		final CQuestSystem quest = player.getQuest();

		String htmlid = null;
		String[] htmldata = null;

		final int pcX = player.getX();
		final int pcY = player.getY();
		final int npcX = getX();
		final int npcY = getY();

		final long curtime = System.currentTimeMillis() / 1000L;
		if (player.getNpcActionTime() + 2 > curtime) {
			return;
		}
		player.setNpcActionTime(curtime);

		if (getNpcTemplate().getChangeHead()) {
			final int dialogHeading = GameUtils.headingFromDelta(
			        Integer.compare(pcX, npcX), Integer.compare(pcY, npcY));
			if (dialogHeading >= 0) setHeading(dialogHeading);
			SC_ChangeHeading.broadcast(this);

			pauseForDialog();
		}

		if (talking != null) {
			switch (npcid) {
			case 7310085:
				if (player.getLevel() > 30 && player.getLevel() < 70) {
					htmlid = "talkinggate1";
				} else {
					htmlid = "talkinggate2";
				}
				break;
			case 5162:
				if (player.getInventory().HaveItemByClassId(3000400)) {
					htmlid = "slots";
				} else if (player.getInventory().HaveItemByClassId(3000401))
					htmlid = "slotr";
				else if (player.getInventory().HaveItemByClassId(3000402))
					htmlid = "slotb";
				break;
			case 70005:
				htmlid = "pago";
				break;
			case 7320101:
				SC_SystemMessage.send(player, "\\fY항상 좋은 서버를 위해 최선을 다하겠습니다.");
				player.TeleportToLocation(33439, 32812, 4, player.getHeading(), 169, true, false);
				break;
			case 75854:
				SC_SystemMessage.send(player, "\\fY기란성은 그리 쉽사리 함락하기 힘들다네.");
				player.TeleportToLocation(33614, 32763, 4, player.getHeading(), 169, true, false);
				break;
			case 82700:
				if(player.getInventory().HaveItemByClassId(131300)) {
					int count = player.getInventory().GetUnequippedItemAmount(131300);
					SC_PacketBox.send(player, SC_PacketBox.GREEN_MESSAGE, "\\fY현재 보유중인 마일리지는 \\aG"+count+"개"+" \\fY입니다.");
				} else {
					SC_PacketBox.send(player, SC_PacketBox.GREEN_MESSAGE, "\\fY현재 보유중인 마일리지는 \\aG0개 \\fY입니다.");
				}
				break;
			case 9320101:
				player.TeleportToLocation(32738, 32872, 2236, player.getHeading(), 169, true, false);
				SC_SystemMessage.send(player, "\\fY후원샵으로 이동 합니다.");
				player.setGmInvis(true);
				SC_Invis.send(player, player.getId(), 1);
				SC_Invis.broadcast(player, player.getId(), 1);
				SC_RemoveObject.broadcast(player);
				player.setSkillEffect(
						CSkillId.INVISIBILITY, 0);
				SC_Ability.send(player, 3, true);
				SC_SystemMessage.send(player, "후원샵에서는 투명상태가 유지됩니다.");
				break;

			case 505011:
				SC_SystemMessage.send(player, "\\fY기란마을로 이동하였습니다.");
				player.TeleportToLocation(33437, 32806, 4, player.getHeading(), 169, true, false);
				break;
			case 778877:

				SC_SystemMessage.send(player, "\\fY기란감옥 비밀던전으로 입장합니다.");
				player.TeleportToLocation(32735, 32842, 481, player.getHeading(), 169, true, false);

				break;
			case 778888:

				SC_SystemMessage.send(player, "\\fY지배결계 비밀던전으로 입장합니다.");
				player.TeleportToLocation(32544, 32873, 12257, player.getHeading(), 169, true, false);

				break;
			case 778899:

				SC_SystemMessage.send(player, "\\fY지배정상 비밀던전으로 입장합니다.");
				player.TeleportToLocation(32736, 32799, 41, player.getHeading(), 169, true, false);

				break;

			case 7320215:
				if (player.getLevel() >= 1 && player.getLevel() <= 55) {
					if (player.getLevel() < Config.경험치지급단) {
						player.addExp((ExpTable.getExpByLevel(Config.경험치지급단) - 1) - player.getExp()+ ((ExpTable.getExpByLevel(Config.경험치지급단) - 1) / 1000));
						player.setCurrentHp(player.getMaxHp());
						player.setCurrentMp(player.getMaxMp());
					}
				}
				break;
			case 202057:
				if (player.getLevel() >= 56) {
					htmlid = "tel_lala2";
				} else if (player.getLevel() >= 54 && player.getLevel() <= 55) {
					SC_SystemMessage.send(player, "게렝에게 군터의 추천서를 주고 버프를 받으세요.");
					player.TeleportToLocation(32586, 32954, 0, player.getHeading(), 169, true, false);
					htmlid = "tel_lala2";
				}
				break;
			case 70841:
				if (player.isElf()) {
					htmlid = "luudielE1";
				} else if (player.isDarkelf()) {
					htmlid = "luudielCE1";
				} else {
					htmlid = "luudiel1";
				}
				break;
			case 70522:
				if (player.isCrown()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == 2 || lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "gunterp11";
						} else {
							htmlid = "gunterp9";
						}
					} else {
						htmlid = "gunterp12";
					}
				} else if (player.isKnight()) {
					int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
					if (lv30_step == 0) {
						htmlid = "gunterk9";
					} else if (lv30_step == 1) {
						htmlid = "gunterkE1";
					} else if (lv30_step == 2) {
						htmlid = "gunterkE2";
					} else if (lv30_step >= 3) {
						htmlid = "gunterkE3";
					}
				} else if (player.isElf()) {
					htmlid = "guntere1";
				} else if (player.isWizard()) {
					htmlid = "gunterw1";
				} else if (player.isDarkelf()) {
					htmlid = "gunterde1";
				}
				break;
			case 70653:
				if (player.isCrown()) {
					if (player.getLevel() >= 45) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL30)) {
							int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
							if (lv45_step == CQuestSystem.QUEST_END) {
								htmlid = "masha4";
							} else if (lv45_step >= 1) {
								htmlid = "masha3";
							} else {
								htmlid = "masha1";
							}
						}
					}
				} else if (player.isKnight()) {
					if (player.getLevel() >= 45) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL30)) {
							int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
							if (lv45_step == CQuestSystem.QUEST_END) {
								htmlid = "mashak3";
							} else if (lv45_step == 0) {
								htmlid = "mashak1";
							} else if (lv45_step >= 1) {
								htmlid = "mashak2";
							}
						}
					}
				} else if (player.isElf()) {
					if (player.getLevel() >= 45) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL30)) {
							int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
							if (lv45_step == CQuestSystem.QUEST_END) {
								htmlid = "mashae3";
							} else if (lv45_step >= 1) {
								htmlid = "mashae2";
							} else {
								htmlid = "mashae1";
							}
						}
					}
				}
				break;
			case 66110:
			case 66111:
			case 66112:
			case 66113:
			case 66114:
			case 66115:
			case 66116:
			case 66117:
			case 66118:
			case 66119:
			case 66120:
				if (Config.혈맹포인트조회) {
					if (player.getClanid() != 0 ) {
				혈맹포인트(player);
					} else {
						혈맹포인트3(player);
					}
				} else {
					if (player.getClanid() != 0 ) {
				혈맹포인트1(player);
					} else {
						혈맹포인트3(player);
					}
				}
				break;
			case 70554:
				if (player.isCrown()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == 1) {
							htmlid = "zero5";
						} else if (lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "zero1";
						} else {
							htmlid = "zero1";
						}
					} else {
						htmlid = "zero6";
					}
				}
				break;
			case 522:
				if (player.getInventory().HaveItemByClassId(40308, 200000)) {
					player.getInventory().DeleteItemInInventory(40308, 200000);
					if (Config.POLY_EVENT1) {
						player.Transform(7925, 600, TransformType.ITEM_MAGIC, false);
					}
					CSkillUse.cast(
							player,
							CSkillId.HUNTER_BLESS,
							player.getId(),
							player.getX(),
							player.getY(),
							null,
							0,
							CSkillUse.TYPE_GMBUFF);
					SC_SkillSound.broadcast(player, player.getId(), 9009);
					SC_SkillSound.send(player, player.getId(), 9009);
					htmlid = "stonescroll";
				} else {
					player.sendPackets("아데나가 부족 합니다.");
				}
				break;
			case 70783:
				if (player.isCrown()) {
					if (player.getLevel() >= 30) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
							if (lv30_step == CQuestSystem.QUEST_END) {
								htmlid = "aria3";
							} else if (lv30_step == 1) {
								htmlid = "aria2";
							} else {
								htmlid = "aria1";
							}
						}
					}
				}
				break;
			case 70000:
				if (player.getLevel() < 52) {
					htmlid = "marbinquestA";
				} else {
					if (player.getInventory().HaveItemByClassId(700012, 1)) {
						htmlid = "marbinquest3";
					} else {
						htmlid = "marbinquest1";
					}
				}
				break;
			case 70782:
				if (player.getCurrentSpriteId() == 1037) {
					if (player.isCrown()) {
						if (quest.get_step(CQuestSystem.QUEST_LEVEL30) == 1) {
							htmlid = "ant1";
						} else {
							htmlid = "ant3";
						}
					} else {
						htmlid = "ant3";
					}
				}
				break;
			case 70545:
				if (player.isCrown()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step >= 1 && lv45_step != CQuestSystem.QUEST_END) {
						if (player.getInventory().HaveItemByClassId(40586)) {
							htmlid = "richard4";
						} else {
							htmlid = "richard1";
						}
					}
				}
				break;
			case 70776:
				if (player.isCrown()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step == 1) {
						htmlid = "meg1";
					} else if (lv45_step == 2 && lv45_step <= 3) {
						htmlid = "meg2";
					} else if (lv45_step >= 4) {
						htmlid = "meg3";
					}
				}
				break;
			case 71200:
				if (player.isCrown()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step == 2 && player.getInventory().HaveItemByClassId(41422)) {
						player.getInventory().DeleteItemInInventory(41422, 1);
						player.getInventory().CreateOrAddItem(40568, 1);
					}
				}
				break;
			case 70802:
				if (player.isKnight()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "aanon7";
						} else if (lv15_step == 1) {
							htmlid = "aanon4";
						}
					}
				}
				break;
			case 70775:
				if (player.isKnight()) {
					if (player.getLevel() >= 30) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
							if (lv30_step == 0) {
								htmlid = "mark1";
							} else {
								htmlid = "mark2";
							}
						}
					}
				}
				break;
			case 70794:
				if (player.isCrown()) {
					htmlid = "gerardp1";
				} else if (player.isKnight()) {
					int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
					if (lv30_step == CQuestSystem.QUEST_END) {
						htmlid = "gerardkEcg";
					} else if (lv30_step < 3) {
						htmlid = "gerardk7";
					} else if (lv30_step == 3) {
						htmlid = "gerardkE1";
					} else if (lv30_step == 4) {
						htmlid = "gerardkE2";
					} else if (lv30_step == 5) {
						htmlid = "gerardkE3";
					} else if (lv30_step >= 6) {
						htmlid = "gerardkE4";
					}
				} else if (player.isElf()) {
					htmlid = "gerarde1";
				} else if (player.isWizard()) {
					htmlid = "gerardw1";
				} else if (player.isDarkelf()) {
					htmlid = "gerardde1";
				}
				break;
			case 2020561:
				if (player.getLevel() >= 70) {
					htmlid = "clgunter4no";
				}
				break;
			case 202056:
				if (player.getLevel() >= 70) {
					htmlid = "clgunter4no";
				}
				break;

			case 50000040:
				if (player.getLevel() >= 70) {
					htmlid = "clgunter4no";
				}
				break;
			case 70555:
				if (player.getCurrentSpriteId() == 2374) {
					if (player.isKnight()) {
						if (quest.get_step(CQuestSystem.QUEST_LEVEL30) == 6) {
							htmlid = "jim2";
						} else {
							htmlid = "jim4";
						}
					} else {
						htmlid = "jim4";
					}
				}
				break;
			case 70715:
				if (player.isKnight()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step == 1) {
						htmlid = "jimuk1";
					} else if (lv45_step >= 2) {
						htmlid = "jimuk2";
					}
				}
				break;
			case 70760:
			case 9291:
				if(player.isElf()){
					if(player.getElfAttr() != 0){
						htmlid = "ellyonne11";
					} else {
						htmlid = "siabeth";
					}
				} else {
					htmlid = "siabeth6";
				}
				break;
			case 70711:
				if (player.isKnight()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step == 2) {
						if (player.getInventory().HaveItemByClassId(20026)) {
							htmlid = "giantk1";
						}
					} else if (lv45_step == 3) {
						htmlid = "giantk2";
					} else if (lv45_step >= 4) {
						htmlid = "giantk3";
					}
				}
				break;
			case 70826:
				if (player.isElf()) {
					if (player.getLevel() >= 15) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							htmlid = "oth5";
						} else {
							htmlid = "oth1";
						}
					} else {
						htmlid = "oth6";
					}
				}
				break;
			case 70844:
				if (player.isElf()) {
					if (player.getLevel() >= 30) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
							if (lv30_step == CQuestSystem.QUEST_END) {
								htmlid = "motherEE3";
							} else if (lv30_step >= 1) {
								htmlid = "motherEE2";
							} else if (lv30_step <= 0) {
								htmlid = "motherEE1";
							}
						} else {
							htmlid = "mothere1";
						}
					} else {
						htmlid = "mothere1";
					}
				}
				break;
			case 70724:
				if (player.isElf()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step >= 4) {
						htmlid = "heit5";
					} else if (lv45_step >= 3) {
						htmlid = "heit3";
					} else if (lv45_step >= 2) {
						htmlid = "heit2";
					} else if (lv45_step >= 1) {
						htmlid = "heit1";
					}
				}
				break;
			case 70531:
				if (player.isWizard()) {
					if (player.getLevel() >= 15) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							htmlid = "jem6";
						} else {
							htmlid = "jem1";
						}
					}
				}
				break;
			case 70009:
				htmlid = "gereng01";
				break;
			case 81105:
				if (player.isWizard()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step >= 3) {
						htmlid = "stoenm3";
					} else if (lv45_step >= 2) {
						htmlid = "stoenm2";
					} else if (lv45_step >= 1) {
						htmlid = "stoenm1";
					}
				}
				break;
			case 70739:
				if (player.getLevel() >= 50) {
					int lv50_step = quest.get_step(CQuestSystem.QUEST_LEVEL50);
					if (lv50_step == CQuestSystem.QUEST_END) {
						if (player.isCrown()) {
							htmlid = "dicardingp3";
						} else if (player.isKnight()) {
							htmlid = "dicardingk3";
						} else if (player.isElf()) {
							htmlid = "dicardinge3";
						} else if (player.isWizard()) {
							htmlid = "dicardingw3";
						} else if (player.isDarkelf()) {
							htmlid = "dicarding";
						}
					} else if (lv50_step >= 1) {
						if (player.isCrown()) {
							htmlid = "dicardingp2";
						} else if (player.isKnight()) {
							htmlid = "dicardingk2";
						} else if (player.isElf()) {
							htmlid = "dicardinge2";
						} else if (player.isWizard()) {
							htmlid = "dicardingw2";
						} else if (player.isDarkelf()) {
							htmlid = "dicarding";
						}
					} else if (lv50_step >= 0) {
						if (player.isCrown()) {
							htmlid = "dicardingp1";
						} else if (player.isKnight()) {
							htmlid = "dicardingk1";
						} else if (player.isElf()) {
							htmlid = "dicardinge1";
						} else if (player.isWizard()) {
							htmlid = "dicardingw1";
						} else if (player.isDarkelf()) {
							htmlid = "dicarding";
						}
					} else {
						htmlid = "dicarding";
					}
				} else {
					htmlid = "dicarding";
				}
				break;
			case 70885:
				if (player.isDarkelf()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "kanguard3";
						} else if (lv15_step >= 1) {
							htmlid = "kanguard2";
						} else {
							htmlid = "kanguard1";
						}
					} else {
						htmlid = "kanguard5";
					}
				}
				break;
			case 70892:
				if (player.isDarkelf()) {
					if (player.getLevel() >= 30) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL15)) {
							int lv30_step = quest.get_step(CQuestSystem.QUEST_LEVEL30);
							if (lv30_step == CQuestSystem.QUEST_END) {
								htmlid = "ronde5";
							} else if (lv30_step >= 2) {
								htmlid = "ronde3";
							} else if (lv30_step >= 1) {
								htmlid = "ronde2";
							} else {
								htmlid = "ronde1";
							}
						} else {
							htmlid = "ronde7";
						}
					} else {
						htmlid = "ronde7";
					}
				}
				break;
			case 70895:
				final CNPC npc = this;
				SC_NpcChatPacket.sendNpc(player, npc, "완성된 라스타바드의 역사서를 더블클릭 하면 되는데 굳이 저에게 온 이유는 무엇인가...?", 0);
				if (player.isDarkelf()) {
					if (player.getLevel() >= 45) {
						if (quest.isEnd(CQuestSystem.QUEST_LEVEL30)) {
							int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
							if (lv45_step == CQuestSystem.QUEST_END) {
								if (player.getLevel() < 50) {
									htmlid = "bluedikaq3";
								} else {
									int lv50_step = quest.get_step(CQuestSystem.QUEST_LEVEL50);
									if (lv50_step == CQuestSystem.QUEST_END) {
										htmlid = "bluedikaq8";
									} else {
										htmlid = "bluedikaq6";
									}
								}
							} else if (lv45_step >= 1) {
								htmlid = "bluedikaq2";
							} else {
								htmlid = "bluedikaq1";
							}
						} else {
							htmlid = "bluedikaq5";
						}
					} else {
						htmlid = "bluedikaq5";
					}
				}
				break;
			case 70904:
				if (player.isDarkelf()) {
					if (quest.get_step(CQuestSystem.QUEST_LEVEL45) == 1) {
						htmlid = "koup12";
					}
				}
				break;
			case 70824:
				if (player.isDarkelf()) {
					if (player.getCurrentSpriteId() == 3634) {
						int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
						if (lv45_step == 1) {
							htmlid = "assassin1";
						} else if (lv45_step == 2) {
							htmlid = "assassin2";
						} else {
							htmlid = "assassin3";
						}
					} else {
						htmlid = "assassin3";
					}
				}
				break;
			case 70744:
				if (player.isDarkelf()) {
					int lv45_step = quest.get_step(CQuestSystem.QUEST_LEVEL45);
					if (lv45_step >= 5) {
						htmlid = "roje14";
					} else if (lv45_step >= 4) {
						htmlid = "roje13";
					} else if (lv45_step >= 3) {
						htmlid = "roje12";
					} else if (lv45_step >= 2) {
						htmlid = "roje11";
					} else {
						htmlid = "roje15";
					}
				}
				break;
			case 3000003:
				if (player.isDragonknight()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == 1) {
							htmlid = "prokel4";
						} else if (lv15_step == 2 || lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "prokel7";
						} else {
							htmlid = "prokel2";
						}
					} else {
						htmlid = "prokel1";
					}
				}
				break;
			case 3100004:
				if (player.isBlackwizard()) {
					if (player.getLevel() >= 15) {
						int lv15_step = quest.get_step(CQuestSystem.QUEST_LEVEL15);
						if (lv15_step == 1) {
							htmlid = "silrein4";
						} else if (lv15_step == 2 || lv15_step == CQuestSystem.QUEST_END) {
							htmlid = "silrein5";
						} else {
							htmlid = "silrein2";
						}
					} else {
						htmlid = "prokel1";
					}
				}
				break;
			case 70087:
				if (player.isDarkelf()) {
					htmlid = "sedia";
				}
				break;
			case 70099:
				if (!quest.isEnd(CQuestSystem.QUEST_OILSKINMANT)) {
					if (player.getLevel() > 13) {
						htmlid = "kuper1";
					}
				}
				break;
			case 70796:
				if (!quest.isEnd(CQuestSystem.QUEST_OILSKINMANT)) {
					if (player.getLevel() > 13) {
						htmlid = "dunham1";
					}
				}
				break;
			case 70011:
				int time = CGameTime.getSecondOfDay();
				if (time < 60 * 60 * 6 || time > 60 * 60 * 20) {
					htmlid = "shipEvI6";
				}
				break;
			case 70553:
				boolean hascastle = checkHasCastle(player, CCastleLocation.KENT_CASTLE_ID);
				if (hascastle) {
					if (checkClanLeader(player)) {
						htmlid = "ishmael1";
					} else if (player.getClanRank() == CPledge.수호) {
						htmlid = "ishmael1";
						htmldata = new String[] { player.getName() };
					} else {
						htmlid = "ishmael6";
					}
				} else {
					htmlid = "ishmael7";
				}
				break;
			case 70822:
				boolean hascastle1 = checkHasCastle(player, CCastleLocation.OT_CASTLE_ID);
				if (hascastle1) {
					if (checkClanLeader(player)) {
						htmlid = "seghem1";
					} else {
						htmlid = "seghem6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "seghem7";
				}
				break;
			case 70784:
				boolean hascastle2 = checkHasCastle(player, CCastleLocation.WW_CASTLE_ID);
				if (hascastle2) {
					if (checkClanLeader(player)) {
						htmlid = "othmond1";
					} else {
						htmlid = "othmond6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "othmond7";
				}
				break;
			case 70623:
				boolean hascastle3 = checkHasCastle(player, CCastleLocation.GIRAN_CASTLE_ID);
				if (hascastle3) {
					if (checkClanLeader(player)) {
						htmlid = "orville1";
					} else if (player.getClanRank() == CPledge.수호) {
						htmlid = "orville1";
						htmldata = new String[] { player.getName() };
					} else {
						htmlid = "orville6";
					}
				} else {
					htmlid = "orville7";
				}
				break;
			case 70880:
				boolean hascastle4 = checkHasCastle(player, CCastleLocation.HEINE_CASTLE_ID);
				if (hascastle4) {
					if (checkClanLeader(player)) {
						htmlid = "fisher1";
					} else {
						htmlid = "fisher6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "fisher7";
				}
				break;
			case 70665:
				boolean hascastle5 = checkHasCastle(player, CCastleLocation.DOWA_CASTLE_ID);
				if (hascastle5) {
					if (checkClanLeader(player)) {
						htmlid = "potempin1";
					} else {
						htmlid = "potempin6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "potempin7";
				}
				break;
			case 70721:
				boolean hascastle6 = checkHasCastle(player, CCastleLocation.ADEN_CASTLE_ID);
				if (hascastle6) {
					if (checkClanLeader(player)) {
						htmlid = "timon1";
					} else {
						htmlid = "timon6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "timon7";
				}
				break;
			case 81155:
				boolean hascastle7 = checkHasCastle(player, CCastleLocation.DIAD_CASTLE_ID);
				if (hascastle7) {
					if (checkClanLeader(player)) {
						htmlid = "olle1";
					} else {
						htmlid = "olle6";
						htmldata = new String[] { player.getName() };
					}
				} else {
					htmlid = "olle7";
				}
				break;
			case 80057:
				switch (player.GetKarmaLevel()) {
				case 0:
					htmlid = "alfons1";
					break;
				case -1:
					htmlid = "cyk1";
					break;
				case -2:
					htmlid = "cyk2";
					break;
				case -3:
					htmlid = "cyk3";
					break;
				case -4:
					htmlid = "cyk4";
					break;
				case -5:
					htmlid = "cyk5";
					break;
				case -6:
					htmlid = "cyk6";
					break;
				case -7:
					htmlid = "cyk7";
					break;
				case -8:
					htmlid = "cyk8";
					break;
				case 1:
					htmlid = "cbk1";
					break;
				case 2:
					htmlid = "cbk2";
					break;
				case 3:
					htmlid = "cbk3";
					break;
				case 4:
					htmlid = "cbk4";
					break;
				case 5:
					htmlid = "cbk5";
					break;
				case 6:
					htmlid = "cbk6";
					break;
				case 7:
					htmlid = "cbk7";
					break;
				case 8:
					htmlid = "cbk8";
					break;
				default:
					htmlid = "alfons1";
					break;
				}
				break;
			case 80058:
				int level5 = player.getLevel();
				if (level5 <= 44) {
					htmlid = "cpass03";
				} else if (level5 <= 51 && 45 <= level5) {
					htmlid = "cpass02";
				} else {
					htmlid = "cpass01";
				}
				break;
			case 80059:
				if (player.GetKarmaLevel() >= 3) {
					htmlid = "cpass03";
				} else if (player.getInventory().HaveItemByClassId(40921)) {
					htmlid = "wpass02";
				} else if (player.getInventory().HaveItemByClassId(40917)) {
					htmlid = "wpass14";
				} else if (player.getInventory().HaveItemByClassId(40912) || player.getInventory().HaveItemByClassId(40910)
						|| player.getInventory().HaveItemByClassId(40911)) {
					htmlid = "wpass04";
				} else if (player.getInventory().HaveItemByClassId(40909)) {
					int count = getNecessarySealCount(player);
					if (player.getInventory().HaveItemByClassId(40913, count)) {
						createRuler(player, 1, count);
						htmlid = "wpass06";
					} else {
						htmlid = "wpass03";
					}
				} else if (player.getInventory().HaveItemByClassId(40913)) {
					htmlid = "wpass08";
				} else {
					htmlid = "wpass05";
				}
				break;
			case 80060:
				if (player.GetKarmaLevel() >= 3) {
					htmlid = "cpass03";
				} else if (player.getInventory().HaveItemByClassId(40921)) {
					htmlid = "wpass02";
				} else if (player.getInventory().HaveItemByClassId(40920)) {
					htmlid = "wpass13";
				} else if (player.getInventory().HaveItemByClassId(40909) || player.getInventory().HaveItemByClassId(40910)
						|| player.getInventory().HaveItemByClassId(40911)) {
					htmlid = "wpass04";
				} else if (player.getInventory().HaveItemByClassId(40912)) {
					int count = getNecessarySealCount(player);
					if (player.getInventory().HaveItemByClassId(40916, count)) {
						createRuler(player, 8, count);
						htmlid = "wpass06";
					} else {
						htmlid = "wpass03";
					}
				} else if (player.getInventory().HaveItemByClassId(40916)) {
					htmlid = "wpass08";
				} else {
					htmlid = "wpass05";
				}
				break;
			case 80061:
				if (player.GetKarmaLevel() >= 3) {
					htmlid = "cpass03";
				} else if (player.getInventory().HaveItemByClassId(40921)) {
					htmlid = "wpass02";
				} else if (player.getInventory().HaveItemByClassId(40918)) {
					htmlid = "wpass11";
				} else if (player.getInventory().HaveItemByClassId(40909) || player.getInventory().HaveItemByClassId(40912)
						|| player.getInventory().HaveItemByClassId(40911)) {
					htmlid = "wpass04";
				} else if (player.getInventory().HaveItemByClassId(40910)) {
					int count = getNecessarySealCount(player);
					if (player.getInventory().HaveItemByClassId(40914, count)) {
						createRuler(player, 4, count);
						htmlid = "wpass06";
					} else {
						htmlid = "wpass03";
					}
				} else if (player.getInventory().HaveItemByClassId(40914)) {
					htmlid = "wpass08";
				} else {
					htmlid = "wpass05";
				}
				break;
			case 80062:
				if (player.GetKarmaLevel() >= 3) {
					htmlid = "cpass03";
				} else if (player.getInventory().HaveItemByClassId(40921)) {
					htmlid = "wpass02";
				} else if (player.getInventory().HaveItemByClassId(40919)) {
					htmlid = "wpass12";
				} else if (player.getInventory().HaveItemByClassId(40909) || player.getInventory().HaveItemByClassId(40912)
						|| player.getInventory().HaveItemByClassId(40910)) {
					htmlid = "wpass04";
				} else if (player.getInventory().HaveItemByClassId(40911)) {
					int count = getNecessarySealCount(player);
					if (player.getInventory().HaveItemByClassId(40915, count)) {
						createRuler(player, 2, count);
						htmlid = "wpass06";
					} else {
						htmlid = "wpass03";
					}
				} else if (player.getInventory().HaveItemByClassId(40915)) {
					htmlid = "wpass08";
				} else {
					htmlid = "wpass05";
				}
				break;
			case 80065:
				if (player.GetKarmaLevel() < 3) {
					htmlid = "uturn0";
				} else {
					htmlid = "uturn1";
				}
				break;
			case 80047:
				if (player.GetKarmaLevel() > -3) {
					htmlid = "uhelp1";
				} else {
					htmlid = "uhelp2";
				}
				break;
			case 80049:
				if (player.GetKarma() <= -10000000) {
					htmlid = "betray11";
				} else {
					htmlid = "betray12";
				}
				break;
			case 80050:
				if (player.GetKarmaLevel() > -1) {
					htmlid = "meet103";
				} else {
					htmlid = "meet101";
				}
				break;
			case 80053:
				int karmaLevel = player.GetKarmaLevel();
				if (karmaLevel == 0) {
					htmlid = "aliceyet";
				} else if (karmaLevel >= 1) {
					if (player.getInventory().HaveItemByClassId(196) || player.getInventory().HaveItemByClassId(197)
							|| player.getInventory().HaveItemByClassId(198) || player.getInventory().HaveItemByClassId(199)
							|| player.getInventory().HaveItemByClassId(200) || player.getInventory().HaveItemByClassId(201)
							|| player.getInventory().HaveItemByClassId(202) || player.getInventory().HaveItemByClassId(203)) {
						htmlid = "alice_gd";
					} else {
						htmlid = "gd";
					}
				} else if (karmaLevel <= -1) {
					if (player.getInventory().HaveItemByClassId(40991)) {
						if (karmaLevel <= -1) {
							htmlid = "Mate_1";
						}
					} else if (player.getInventory().HaveItemByClassId(196)) {
						if (karmaLevel <= -2) {
							htmlid = "Mate_2";
						} else {
							htmlid = "alice_1";
						}
					} else if (player.getInventory().HaveItemByClassId(197)) {
						if (karmaLevel <= -3) {
							htmlid = "Mate_3";
						} else {
							htmlid = "alice_2";
						}
					} else if (player.getInventory().HaveItemByClassId(198)) {
						if (karmaLevel <= -4) {
							htmlid = "Mate_4";
						} else {
							htmlid = "alice_3";
						}
					} else if (player.getInventory().HaveItemByClassId(199)) {
						if (karmaLevel <= -5) {
							htmlid = "Mate_5";
						} else {
							htmlid = "alice_4";
						}
					} else if (player.getInventory().HaveItemByClassId(200)) {
						if (karmaLevel <= -6) {
							htmlid = "Mate_6";
						} else {
							htmlid = "alice_5";
						}
					} else if (player.getInventory().HaveItemByClassId(201)) {
						if (karmaLevel <= -7) {
							htmlid = "Mate_7";
						} else {
							htmlid = "alice_6";
						}
					} else if (player.getInventory().HaveItemByClassId(202)) {
						if (karmaLevel <= -8) {
							htmlid = "Mate_8";
						} else {
							htmlid = "alice_7";
						}
					} else if (player.getInventory().HaveItemByClassId(203)) {
						htmlid = "alice_8";
					} else {
						htmlid = "alice_no";
					}
				}
				break;
			case 80056:
				if (player.GetKarma() <= -10000000) {
					htmlid = "infamous11";
				} else {
					htmlid = "infamous12";
				}
				break;
			case 80064:
				if (player.GetKarmaLevel() < 1) {
					htmlid = "meet003";
				} else {
					htmlid = "meet001";
				}
				break;
			case 80066:
				if (player.GetKarma() >= 10000000) {
					htmlid = "betray01";
				} else {
					htmlid = "betray02";
				}
				break;
			case 80072:
				int karmaLevel1 = player.GetKarmaLevel();
				if (karmaLevel1 == 1) {
					htmlid = "lsmith0";
				} else if (karmaLevel1 == 2) {
					htmlid = "lsmith1";
				} else if (karmaLevel1 == 3) {
					htmlid = "lsmith2";
				} else if (karmaLevel1 == 4) {
					htmlid = "lsmith3";
				} else if (karmaLevel1 == 5) {
					htmlid = "lsmith4";
				} else if (karmaLevel1 == 6) {
					htmlid = "lsmith5";
				} else if (karmaLevel1 == 7) {
					htmlid = "lsmith7";
				} else if (karmaLevel1 == 8) {
					htmlid = "lsmith8";
				} else {
					htmlid = "";
				}
				break;
			case 80074:
				if (player.GetKarma() >= 10000000) {
					htmlid = "infamous01";
				} else {
					htmlid = "infamous02";
				}
				break;
			case 80104:
				if (!player.isCrown()) {
					htmlid = "horseseller4";
				}
				break;
			case 70528:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_TALKING_ISLAND);
				break;
			case 70546:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_KENT);
				break;
			case 70567:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_GLUDIO);
				break;
			case 70815:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_ORCISH_FOREST);
				break;
			case 70774:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_WINDAWOOD);
				break;
			case 70799:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_SILVER_KNIGHT_TOWN);
				break;
			case 70594:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_GIRAN);
				break;
			case 70860:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_HEINE);
				break;
			case 70654:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_WERLDAN);
				break;
			case 70748:
				htmlid = talkToTownmaster(player, CTownLocation.TOWNID_OREN);
				break;
			case 70534:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_TALKING_ISLAND);
				break;
			case 70556:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_KENT);
				break;
			case 70572:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_GLUDIO);
				break;
			case 70830:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_ORCISH_FOREST);
				break;
			case 70788:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_WINDAWOOD);
				break;
			case 70806:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_SILVER_KNIGHT_TOWN);
				break;
			case 70631:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_GIRAN);
				break;
			case 70876:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_HEINE);
				break;
			case 70663:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_WERLDAN);
				break;
			case 70761:
				htmlid = talkToTownadviser(player, CTownLocation.TOWNID_OREN);
				break;
			case 70998:
				htmlid = talkToSIGuide(player);
				break;
			case 71005:
				htmlid = talkToPopirea(player);
				break;
			case 71013:
				if (player.isDarkelf()) {
					if (player.getLevel() <= 3) {
						htmlid = "karen1";
					} else if (player.getLevel() > 3 && player.getLevel() < 50) {
						htmlid = "karen3";
					} else if (player.getLevel() >= 50) {
						htmlid = "karen4";
					}
				}
				break;
			case 71031:
				if (player.getLevel() < 25) {
					htmlid = "en0081";
				}
				break;
			case 71021:
				if (player.getLevel() < 12) {
					htmlid = "en0197";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					htmlid = "en0191";
				}
				break;
			case 71022:
				if (player.getLevel() < 12) {
					htmlid = "jpe0155";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41230) || player.getInventory().HaveItemByClassId(41231)
							|| player.getInventory().HaveItemByClassId(41232) || player.getInventory().HaveItemByClassId(41233)
							|| player.getInventory().HaveItemByClassId(41235) || player.getInventory().HaveItemByClassId(41238)
							|| player.getInventory().HaveItemByClassId(41239) || player.getInventory().HaveItemByClassId(41240)) {
						htmlid = "jpe0158";
					}
				}
				break;
			case 71023:
				if (player.getLevel() < 12) {
					htmlid = "jpe0145";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41233) || player.getInventory().HaveItemByClassId(41234)) {
						htmlid = "jpe0143";
					} else if (player.getInventory().HaveItemByClassId(41238) || player.getInventory().HaveItemByClassId(41239)
							|| player.getInventory().HaveItemByClassId(41240)) {
						htmlid = "jpe0147";
					} else if (player.getInventory().HaveItemByClassId(41235) || player.getInventory().HaveItemByClassId(41236)
							|| player.getInventory().HaveItemByClassId(41237)) {
						htmlid = "jpe0144";
					}
				}
				break;
			case 71020:
				if (player.getLevel() < 12) {
					htmlid = "jpe0125";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41231)) {
						htmlid = "jpe0123";
					} else if (player.getInventory().HaveItemByClassId(41232) || player.getInventory().HaveItemByClassId(41233)
							|| player.getInventory().HaveItemByClassId(41234) || player.getInventory().HaveItemByClassId(41235)
							|| player.getInventory().HaveItemByClassId(41238) || player.getInventory().HaveItemByClassId(41239)
							|| player.getInventory().HaveItemByClassId(41240)) {
						htmlid = "jpe0126";
					}
				}
				break;
			case 71019:
				if (player.getLevel() < 12) {
					htmlid = "jpe0114";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41239)) {
						htmlid = "jpe0113";
					} else {
						htmlid = "jpe0111";
					}
				}
				break;
			case 71018:
				if (player.getLevel() < 12) {
					htmlid = "jpe0133";
				} else if (player.getLevel() >= 12 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41240)) {
						htmlid = "jpe0132";
					} else {
						htmlid = "jpe0131";
					}
				}
				break;
			case 71025:
				if (player.getLevel() < 10) {
					htmlid = "jpe0086";
				} else if (player.getLevel() >= 10 && player.getLevel() < 25) {
					if (player.getInventory().HaveItemByClassId(41226)) {
						htmlid = "jpe0084";
					} else if (player.getInventory().HaveItemByClassId(41225)) {
						htmlid = "jpe0083";
					} else if (player.getInventory().HaveItemByClassId(40653) || player.getInventory().HaveItemByClassId(40613)) {
						htmlid = "jpe0081";
					}
				}
				break;
			case 70035:
			case 70041:
			case 70042:
				if (CBugRace.getInstance().getBugState() == 1) {
					htmlid = "maeno3";
				} else if (CBugRace.getInstance().getBugState() == 2) {
					htmlid = "maeno5";
				}
				break;
			case 71038:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41090) || player.getInventory().HaveItemByClassId(41091)
							|| player.getInventory().HaveItemByClassId(41092)) {
						htmlid = "orcfnoname7";
					} else {
						htmlid = "orcfnoname8";
					}
				} else {
					htmlid = "orcfnoname1";
				}
				break;
			case 71040:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41065)) {
						if (player.getInventory().HaveItemByClassId(41086) || player.getInventory().HaveItemByClassId(41087)
								|| player.getInventory().HaveItemByClassId(41088) || player.getInventory().HaveItemByClassId(41089)) {
							htmlid = "orcfnoa6";
						} else {
							htmlid = "orcfnoa5";
						}
					} else {
						htmlid = "orcfnoa2";
					}
				} else {
					htmlid = "orcfnoa1";
				}
				break;
			case 71041:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41064)) {
						if (player.getInventory().HaveItemByClassId(41081) || player.getInventory().HaveItemByClassId(41082)
								|| player.getInventory().HaveItemByClassId(41083) || player.getInventory().HaveItemByClassId(41084)
								|| player.getInventory().HaveItemByClassId(41085)) {
							htmlid = "orcfhuwoomo2";
						} else {
							htmlid = "orcfhuwoomo8";
						}
					} else {
						htmlid = "orcfhuwoomo1";
					}
				} else {
					htmlid = "orcfhuwoomo5";
				}
				break;
			case 71042:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41062)) {
						if (player.getInventory().HaveItemByClassId(41071) || player.getInventory().HaveItemByClassId(41072)
								|| player.getInventory().HaveItemByClassId(41073) || player.getInventory().HaveItemByClassId(41074)
								|| player.getInventory().HaveItemByClassId(41075)) {
							htmlid = "orcfbakumo2";
						} else {
							htmlid = "orcfbakumo8";
						}
					} else {
						htmlid = "orcfbakumo1";
					}
				} else {
					htmlid = "orcfbakumo5";
				}
				break;
			case 71043:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41063)) {
						if (player.getInventory().HaveItemByClassId(41076) || player.getInventory().HaveItemByClassId(41077)
								|| player.getInventory().HaveItemByClassId(41078) || player.getInventory().HaveItemByClassId(41079)
								|| player.getInventory().HaveItemByClassId(41080)) {
							htmlid = "orcfbuka2";
						} else {
							htmlid = "orcfbuka8";
						}
					} else {
						htmlid = "orcfbuka1";
					}
				} else {
					htmlid = "orcfbuka5";
				}
				break;
			case 71044:
				if (player.getInventory().HaveItemByClassId(41060)) {
					if (player.getInventory().HaveItemByClassId(41061)) {
						if (player.getInventory().HaveItemByClassId(41066) || player.getInventory().HaveItemByClassId(41067)
								|| player.getInventory().HaveItemByClassId(41068) || player.getInventory().HaveItemByClassId(41069)
								|| player.getInventory().HaveItemByClassId(41070)) {
							htmlid = "orcfkame2";
						} else {
							htmlid = "orcfkame8";
						}
					} else {
						htmlid = "orcfkame1";
					}
				} else {
					htmlid = "orcfkame5";
				}
				break;
			case 71055:
				if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 3) {
					htmlid = "lukein13";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == CQuestSystem.QUEST_END
						&& player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 2
						&& player.getInventory().HaveItemByClassId(40631)) {
					htmlid = "lukein10";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == CQuestSystem.QUEST_END) {
					htmlid = "lukein0";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 11) {
					if (player.getInventory().HaveItemByClassId(40716)) {
						htmlid = "lukein9";
					}
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) >= 1
						&& player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) <= 10) {
					htmlid = "lukein8";
				}
				break;
			case 71063:
				if (player.getQuest().get_step(CQuestSystem.QUEST_TBOX1) == CQuestSystem.QUEST_END) {
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 1) {
					htmlid = "maptbox";
				}
				break;
			case 71064:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 2) {
					htmlid = talkToSecondtbox(player);
				}
				break;
			case 71065:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 3) {
					htmlid = talkToSecondtbox(player);
				}
				break;
			case 71066:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 4) {
					htmlid = talkToSecondtbox(player);
				}
				break;
			case 71067:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 5) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71068:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 6) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71069:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 7) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71070:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 8) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71071:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 9) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71072:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LUKEIN1) == 10) {
					htmlid = talkToThirdtbox(player);
				}
				break;
			case 71056:
				if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 4) {
					if (player.getInventory().HaveItemByClassId(40631)) {
						htmlid = "SIMIZZ11";
					} else {
						htmlid = "SIMIZZ0";
					}
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == 2) {
					htmlid = "SIMIZZ0";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == CQuestSystem.QUEST_END) {
					htmlid = "SIMIZZ15";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == 1) {
					htmlid = "SIMIZZ6";
				}
				break;
			case 71057:
				if (player.getQuest().get_step(CQuestSystem.QUEST_DOIL) == CQuestSystem.QUEST_END) {
					htmlid = "doil4b";
				}
				break;
			case 71059:
				if (player.getQuest().get_step(CQuestSystem.QUEST_RUDIAN) == CQuestSystem.QUEST_END) {
					htmlid = "rudian1c";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_RUDIAN) == 1) {
					htmlid = "rudian7";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_DOIL) == CQuestSystem.QUEST_END) {
					htmlid = "rudian1b";
				} else {
					htmlid = "rudian1a";
				}
				break;
			case 71060:
				if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == CQuestSystem.QUEST_END) {
					htmlid = "resta1e";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == CQuestSystem.QUEST_END) {
					htmlid = "resta14";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 4) {
					htmlid = "resta13";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 3) {
					NpcQuestTransactions.requestQuestPage(player, this, objid,
							CQuestSystem.QUEST_RESTA, 3, 4, "resta11");
					return;
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_RESTA) == 2) {
					htmlid = "resta16";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == 2
						&& player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 1
						|| player.getInventory().HaveItemByClassId(40647)) {
					htmlid = "resta1a";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 1
						|| player.getInventory().HaveItemByClassId(40647)) {
					htmlid = "resta1c";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SIMIZZ) == 2) {
					htmlid = "resta1b";
				}
				break;
			case 71061:
				if (player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == CQuestSystem.QUEST_END) {
					htmlid = "cadmus1c";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 3) {
					htmlid = "cadmus8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 2) {
					htmlid = "cadmus1a";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_DOIL) == CQuestSystem.QUEST_END) {
					htmlid = "cadmus1b";
				}
				break;
			case 71036:
				if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == CQuestSystem.QUEST_END) {
					htmlid = "kamyla26";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 4
						&& player.getInventory().HaveItemByClassId(40717)) {
					htmlid = "kamyla15";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 4) {
					htmlid = "kamyla14";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 3
						&& player.getInventory().HaveItemByClassId(40630)) {
					htmlid = "kamyla12";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 3) {
					htmlid = "kamyla11";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 2
						&& player.getInventory().HaveItemByClassId(40644)) {
					htmlid = "kamyla9";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 1) {
					htmlid = "kamyla8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == CQuestSystem.QUEST_END
						&& player.getInventory().HaveItemByClassId(40621)) {
					htmlid = "kamyla1";
				}
				break;
			case 71089:
				if (player.getQuest().get_step(CQuestSystem.QUEST_KAMYLA) == 2) {
					htmlid = "francu12";
				}
				break;
			case 71090:
				if (player.getQuest().get_step(CQuestSystem.QUEST_CRYSTAL) == 1 && player.getInventory().HaveItemByClassId(40620)) {
					htmlid = "jcrystal2";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_CRYSTAL) == 1) {
					htmlid = "jcrystal3";
				}
				break;
			case 71091:
				if (player.getQuest().get_step(CQuestSystem.QUEST_CRYSTAL) == 2 && player.getInventory().HaveItemByClassId(40654)) {
					htmlid = "jcrystall2";
				}
				break;
			case 71074:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == CQuestSystem.QUEST_END) {
					htmlid = "lelder1";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 3
						&& player.getInventory().HaveItemByClassId(40634)) {
					htmlid = "lelder12";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 3) {
					htmlid = "lelder11";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 2
						&& player.getInventory().HaveItemByClassId(40633)) {
					htmlid = "lelder7";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 2) {
					htmlid = "lelder7b";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 1) {
					htmlid = "lelder7b";
				} else if (player.getLevel() >= 40) {
					htmlid = "lelder1";
				}
				break;
			case 71076:
				if (player.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == CQuestSystem.QUEST_END) {
					htmlid = "ylizardb";
				} else {
				}
				break;
			case 70840:
				if (player.isCrown() && player.isWizard() && player.isKnight()) {
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 0) {
					htmlid = "robinhood1";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 1) {
					htmlid = "robinhood8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 2) {
					htmlid = "robinhood13";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 6) {
					htmlid = "robinhood9";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 7) {
					htmlid = "robinhood11";
				} else {
					htmlid = "robinhood3";
				}
				break;
			case 600005:
				if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 2) {
					htmlid = "zybril1";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 3) {
					htmlid = "zybril7";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 4) {
					htmlid = "zybril8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 5) {
					htmlid = "zybril18";
				} else {
					htmlid = "zybril16";
				}
				break;
			case 71168:
				if (player.getInventory().HaveItemByClassId(41028)) {
					htmlid = "dantes1";
				}
				break;
			case 71180:
				if (player.get_sex() == 0) {
					htmlid = "jp1";
				} else {
					htmlid = "jp3";
				}
				break;
			case 80079:
					if (player.getInventory().HaveItemByClassId(41314)) {
						htmlid = "keplisha3";
					} else if (player.getInventory().HaveItemByClassId(41313)) {
						htmlid = "keplisha2";
					} else if (player.getInventory().HaveItemByClassId(41312)) {
						htmlid = "keplisha4";
					}
				break;
			case 71167:
				if (player.getCurrentSpriteId() == 3887) {
					htmlid = "frim1";
				}
				break;
			case 71141:
				if (player.getCurrentSpriteId() == 3887) {
					htmlid = "moumthree1";
				}
				break;
			case 71142:
				if (player.getCurrentSpriteId() == 3887) {
					htmlid = "moumtwo1";
				}
				break;
			case 71145:
				if (player.getCurrentSpriteId() == 3887) {
					htmlid = "moumone1";
				}
				break;
			case 71198:
				if (player.getQuest().get_step(71198) == 1) {
					htmlid = "tion4";
				} else if (player.getQuest().get_step(71198) == 2) {
					htmlid = "tion5";
				} else if (player.getQuest().get_step(71198) == 3) {
					htmlid = "tion6";
				} else if (player.getQuest().get_step(71198) == 4) {
					htmlid = "tion7";
				} else if (player.getQuest().get_step(71198) == 5) {
					htmlid = "tion5";
				} else if (player.getInventory().HaveItemByClassId(21059, 1)) {
					htmlid = "tion19";
				}
				break;
			case 71199:
				if (player.getQuest().get_step(71199) == 1) {
					htmlid = "jeron3";
				} else if (player.getInventory().HaveItemByClassId(21059, 1) || player.getQuest().get_step(71199) == 255) {
					htmlid = "jeron7";
				}
				break;
			case 6000015:
				if (player.getInventory().HaveItemByClassId(41158)) {
					htmlid = "adenshadow1";
				} else {
					htmlid = "adenshadow2";
				}
				break;
			case 7200000:
				if (player.getLevel() >= 56) {
					if (player.getInventory().HaveItemByClassId(3000215, 1) || player.getInventory().HaveItemByClassId(1000004, 1)) {
						htmlid = "ekins2";
					} else {
						htmlid = "ekins1";
					}
				} else {
					htmlid = "ekins3";
				}
				break;
			case 81200:
				if (player.getInventory().HaveItemByClassId(21069) || player.getInventory().HaveItemByClassId(21074)) {
					htmlid = "c_belt";
				}
				break;
			case 900135:
				if (player.getInventory().HaveItemByClassId(410096, 1) || player.getInventory().HaveItemByClassId(410096, 1)) {
					htmlid = "j_html00";
				} else {
					htmlid = "j_html01";
				}
				break;
			case 80076:
				if (player.getInventory().HaveItemByClassId(41058)) {
					htmlid = "voyager8";
				} else if (player.getInventory().HaveItemByClassId(49082)
						|| player.getInventory().HaveItemByClassId(49083)) {
					if (player.getInventory().HaveItemByClassId(41038)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)
							|| player.getInventory().HaveItemByClassId(41039)) {
						htmlid = "voyager9";
					} else {
						htmlid = "voyager7";
					}
				} else if (player.getInventory().HaveItemByClassId(49082)
						|| player.getInventory().HaveItemByClassId(49083) || player.getInventory().HaveItemByClassId(49084)
						|| player.getInventory().HaveItemByClassId(49085) || player.getInventory().HaveItemByClassId(49086)
						|| player.getInventory().HaveItemByClassId(49087) || player.getInventory().HaveItemByClassId(49088)
						|| player.getInventory().HaveItemByClassId(49089) || player.getInventory().HaveItemByClassId(49090)
						|| player.getInventory().HaveItemByClassId(49091)) {
					htmlid = "voyager7";
				}
				break;
			case 205:
				break;
			case 500063:
				break;
			case 50112:
				if (player.isCrown() || player.isWizard() || player.isDragonknight()) {
					int talk_step = quest.get_step(CQuestSystem.QUEST_FIRSTQUEST);
					if (talk_step == 1) {
						if (player.getLevel() >= 5) {
							htmlid = "orenb4";
						} else {
							htmlid = "orenb14";
						}
					} else if (talk_step == 255) {
						htmlid = "orenb11";
					}
				} else {
					htmlid = "orenb12";
				}
				break;
			case 50113:
				if (player.isKnight() || player.isElf() || player.isDarkelf() || player.isBlackwizard()) {
					int talk_step = quest.get_step(CQuestSystem.QUEST_FIRSTQUEST);
					if (talk_step == 1) {
						if (player.getLevel() >= 5) {
							htmlid = "orena4";
						} else {
							htmlid = "orena14";
						}
					} else if (talk_step == 255) {
						htmlid = "orena11";
					}
				} else {
					htmlid = "orena12";
				}
				break;
			case 80067:
				if (player.getQuest().get_step(CQuestSystem.QUEST_DESIRE) == CQuestSystem.QUEST_END) {
					htmlid = "minicod10";
				} else if (player.GetKarmaLevel() >= 1) {
					htmlid = "minicod07";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_DESIRE) == 1 && player.getCurrentSpriteId() == 6034) {
					htmlid = "minicod03";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_DESIRE) == 1 && player.getCurrentSpriteId() != 6034) {
					htmlid = "minicod05";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SHADOWS) == CQuestSystem.QUEST_END
						|| player.getInventory().HaveItemByClassId(41121)
						|| player.getInventory().HaveItemByClassId(41122)) {
					htmlid = "minicod01";
				} else if (player.getInventory().HaveItemByClassId(41130)
						&& player.getInventory().HaveItemByClassId(41131)) {
					htmlid = "minicod06";
				} else if (player.getInventory().HaveItemByClassId(41130)) {
					htmlid = "minicod02";
				}
				break;
			case 4201000:
				if (player.isBlackwizard())
					htmlid = "asha1";
				else
					htmlid = "asha2";
				break;
			case 4202000:
				if (player.isDragonknight())
					htmlid = "feaena1";
				else
					htmlid = "feaena2";
				break;
			case 3200021:
				if (!player.isElf()) {
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 0) {
					htmlid = "robinhood1";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 1) {
					htmlid = "robinhood8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 2) {
					htmlid = "robinhood13";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 6) {
					htmlid = "robinhood9";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 7) {
					htmlid = "robinhood11";
				} else {
					htmlid = "robinhood3";
				}
				break;
			case 3200022:
				if (!player.isElf()) {
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 2) {
					htmlid = "zybril1";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 3) {
					htmlid = "zybril7";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 4) {
					htmlid = "zybril8";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_MOONBOW) == 5) {
					htmlid = "zybril18";
				} else {
					htmlid = "zybril16";
				}
				break;
			case 81202:
				if (player.getQuest().get_step(CQuestSystem.QUEST_SHADOWS) == CQuestSystem.QUEST_END) {
					htmlid = "minitos10";
				} else if (player.GetKarmaLevel() <= -1) {
					htmlid = "minitos07";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SHADOWS) == 1 && player.getCurrentSpriteId() == 6035) {
					htmlid = "minitos03";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_SHADOWS) == 1 && player.getCurrentSpriteId() != 6035) {
					htmlid = "minitos05";
				} else if (player.getQuest().get_step(CQuestSystem.QUEST_DESIRE) == CQuestSystem.QUEST_END
						|| player.getInventory().HaveItemByClassId(41130)
						|| player.getInventory().HaveItemByClassId(41131)) {
					htmlid = "minitos01";
				} else if (player.getInventory().HaveItemByClassId(41121)
						&& player.getInventory().HaveItemByClassId(41122)) {
					htmlid = "minitos06";
				} else if (player.getInventory().HaveItemByClassId(41121)) {
					htmlid = "minitos02";
				}
				break;
			case 81208:
				if (player.getInventory().HaveItemByClassId(41129)
						|| player.getInventory().HaveItemByClassId(41138)) {
					htmlid = "minibrob04";
				} else if (player.getInventory().HaveItemByClassId(41126)
						&& player.getInventory().HaveItemByClassId(41127)
						&& player.getInventory().HaveItemByClassId(41128)
						|| player.getInventory().HaveItemByClassId(41135)
								&& player.getInventory().HaveItemByClassId(41136)
								&& player.getInventory().HaveItemByClassId(41137)) {
					htmlid = "minibrob02";
				}
				break;

			case 5000006:
				멘트(player);
				break;
			case 4200018:
				경험치멘트(player);
				break;
			case 777849:
				if (player.getInventory().HaveItemByClassId(87050)) {
					htmlid = "killton2";
				}
				break;
			case 777848:
				if (player.getInventory().HaveItemByClassId(87051)) {
					htmlid = "merin2";
				}
				break;
			case 900015:
				if (player.getLevel() >= 30 && player.getLevel() <= 51) {
					htmlid = "dsecret2";
				} else if (player.getLevel() > 51) {
					htmlid = "dsecret1";
				} else {
					htmlid = "dsecret3";
				}
				break;
			case 9274:
				if (player.getLevel() < 2) {
					player.setExp(ExpTable.getExpByLevel(2));
				} else if (player.getLevel() >= 5 && player.getLevel() <= 9) {
					htmlid = "tutorrw3";
				} else if (player.getLevel() >= 10 && player.getLevel() <= 14) {
					htmlid = "tutorrw2";
				} else if (player.getLevel() > 14) {
					htmlid = "tutorrw1";
				}
				applyBeginnerSupport(player);
				break;
			case 9275:
				if (player.getLevel() < 2) {
					htmlid = "adminrw3";
				} else if (player.getLevel() == 2) {
					player.setExp(ExpTable.getExpByLevel(3));
				} else if (player.getLevel() >= 3 && player.getLevel() <= 4) {
					htmlid = "adminrw1";
				} else if (player.getLevel() >= 5) {
					if (player.getLevel() == 5) {
						player.setExp(player.getExp() + 1000);
						htmlid = "adminrw2";
					} else {
						htmlid = "adminrw4";
					}
				}
				break;
			case 9273:
				if (player.isElf()) {
					if (player.getLevel() > 7) {
						htmlid = "siriss";
					} else {
						htmlid = "sirissnt";
					}
				} else if (player.isWizard()) {
					if (player.getLevel() > 3) {
						htmlid = "siriss";
					} else {
						htmlid = "sirissnt";
					}
				} else if (player.isDarkelf()) {
					if (player.getLevel() > 11) {
						htmlid = "siriss";
					} else {
						htmlid = "sirissnt";
					}
				} else if (player.isCrown()) {
					if (player.getLevel() > 9) {
						htmlid = "siriss";
					} else {
						htmlid = "sirissnt";
					}
				} else if (player.isDragonknight() || player.isBlackwizard()) {
					htmlid = "sirissnw";
				} else if (player.isKnight() || player.isWarrior()) {
					htmlid = "sirissnw";
				}
				break;
			case 9134:
				if (player.getLevel() < 52) {
					htmlid = "marbinquestA";
				} else {
					if (player.getInventory().HaveItemByClassId(46115, 1)) {
						htmlid = "marbinquest3";
					} else {
						htmlid = "marbinquest1";
					}
				}
				break;
			case 5088:
				if (player.getInventory().HaveItemByClassId(49031)) {
					if (player.getInventory().HaveItemByClassId(21081)) {
						htmlid = "gemout1";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 1) {
						htmlid = "gemout2";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 2) {
						htmlid = "gemout3";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 3) {
						htmlid = "gemout4";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 4) {
						htmlid = "gemout5";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 5) {
						htmlid = "gemout6";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 6) {
						htmlid = "gemout7";
					} else if (player.getQuest().get_step(CQuestSystem.QUEST_ICEQUEENRING) == 7) {
						htmlid = "gemout8";
					} else {
						htmlid = "gemout17";
					}
				}
				break;
			case 5092:
				if (player.isElf()) {
					htmlid = "elfin";
				} else {
					htmlid = "elfin2";
				}
				break;
			case 5093:
				if (player.isElf()) {
					htmlid = "elli";
				} else {
					htmlid = "elli2";
				}
				break;
			case 70842:
				if (player.getLawful() <= -501) {
					htmlid = "marba1";
				} else if (!player.isElf()) {
					htmlid = "marba2";
				} else if (player.getInventory().HaveItemByClassId(40665)
						&& (player.getInventory().HaveItemByClassId(40693) || player.getInventory().HaveItemByClassId(40694)
								|| player.getInventory().HaveItemByClassId(40695) || player.getInventory().HaveItemByClassId(40697)
								|| player.getInventory().HaveItemByClassId(40698) || player.getInventory().HaveItemByClassId(40699))) {
					htmlid = "marba8";
				} else if (player.getInventory().HaveItemByClassId(40665)) {
					htmlid = "marba17";
				} else if (player.getInventory().HaveItemByClassId(40664)) {
					htmlid = "marba19";
				} else if (player.getInventory().HaveItemByClassId(40637)) {
					htmlid = "marba18";
				} else {
					htmlid = "marba3";
				}
				break;
			case 70854:
				if (player.isCrown() || player.isKnight() || player.isWizard() || player.isWarrior()) {
					htmlid = "hurinM1";
				} else if (player.isDarkelf()) {
					htmlid = "hurinE3";
				} else if (player.isDragonknight()) {
					htmlid = "hurinE4";
				} else if (player.isBlackwizard()) {
					htmlid = "hurinE5";
				}
				break;
			case 70839:
				if (player.isCrown() || player.isKnight() || player.isWizard() || player.isWarrior()) {
					htmlid = "doettM1";
				} else if (player.isDarkelf()) {
					htmlid = "doettM2";
				} else if (player.isDragonknight()) {
					htmlid = "doettM3";
				} else if (player.isBlackwizard()) {
					htmlid = "doettM4";
				}
				break;
			case 70843:
				if (player.isCrown() || player.isKnight() || player.isWizard() || player.isWarrior()) {
					htmlid = "morienM1";
				} else if (player.isDarkelf()) {
					htmlid = "morienM2";
				} else if (player.isDragonknight()) {
					htmlid = "morienM3";
				} else if (player.isBlackwizard()) {
					htmlid = "morienM4";
				}
				break;
			case 70849:
				if (player.isCrown() || player.isKnight() || player.isWizard() || player.isWarrior()) {
					htmlid = "theodorM1";
				} else if (player.isDarkelf()) {
					htmlid = "theodorM2";
				} else if (player.isDragonknight()) {
					htmlid = "theodorM3";
				} else if (player.isBlackwizard()) {
					htmlid = "theodorM4";
				}
				break;
			case 5131:
				if (!player.isGhost()) {
					htmlid = "exitkir1";
				} else {
					htmlid = "exitkir";
				}
				break;
			case 5133:
				if (!player.isGhost()) {
					htmlid = "exitghostel1";
				} else {
					htmlid = "exitghostel";
				}
				break;
			case 71126:
				if (player.getLevel() < Config.라던입장레벨) {
					htmlid = "eris21";
				} else {
					htmlid = "eris1";
				}
				break;
			default:
				break;
			}
			if (htmlid != null) {
				if (htmldata != null) {
					SC_NPCTalkReturn.send(player, objid, htmlid, htmldata);
				} else {
					SC_NPCTalkReturn.send(player, objid, htmlid);
				}
			} else {
				if (player.getLawful() < -1000) {
					SC_NPCTalkReturn.send(player, talking, objid, 2);
				} else {
					SC_NPCTalkReturn.send(player, talking, objid, 1);
				}
			}
		}
	}

	private static void applyBeginnerSupport(User player) {
		final int targetId = player.getId();
		final int targetX = player.getX();
		final int targetY = player.getY();

		player.setBuffnoch(1);

		try {
			for (int i = 0; i < BEGINNER_BUFF_SKILLS.length; i++) {
				CSkillUse.cast(
						player,
						BEGINNER_BUFF_SKILLS[i],
						targetId,
						targetX,
						targetY,
						null,
						0,
						CSkillUse.TYPE_GMBUFF);
			}
		} finally {
			player.setBuffnoch(0);
		}

		player.setCurrentHp(player.getMaxHp());
		player.setCurrentMp(player.getMaxMp());
	}

	private static String talkToTownadviser(User pc, int town_id) {
		String htmlid;
		if (pc.getHomeTownId() == town_id && TownTable.getInstance().isLeader(pc, town_id)) {
			htmlid = "secretary1";
		} else {
			htmlid = "secretary2";
		}

		return htmlid;
	}

	private static String talkToTownmaster(User pc, int town_id) {
		String htmlid;
		if (pc.getHomeTownId() == town_id) {
			htmlid = "hometown";
		} else {
			htmlid = "othertown";
		}
		return htmlid;
	}

	@Override
	public void onFinalAction(User player, String action) {
	}

	public void doFinalAction(User player) {
	}

	private static boolean checkHasCastle(
			User player,
			int castleId) {

		if (player == null || player.getClanid() == 0) {
			return false;
		}

		final CPledge clan =
				CWorld.getInstance().getClan(player.getClanid());

		return clan != null && clan.getCastleId() == castleId;
	}

	private static boolean checkClanLeader(User player) {
		if (player == null || !player.isCrown() || player.getClanid() == 0) {
			return false;
		}

		final CPledge clan =
				CWorld.getInstance().getClan(player.getClanid());

		return clan != null && player.getId() == clan.getLeaderId();
	}

	private static int getNecessarySealCount(User pc) {
		int rulerCount = 0;

		if (pc.getInventory().HaveItemByClassId(40917)) {
			rulerCount++;
		}
		if (pc.getInventory().HaveItemByClassId(40920)) {
			rulerCount++;
		}
		if (pc.getInventory().HaveItemByClassId(40918)) {
			rulerCount++;
		}
		if (pc.getInventory().HaveItemByClassId(40919)) {
			rulerCount++;
		}

		switch (rulerCount) {
		case 1:
			return 100;
		case 2:
			return 200;
		case 3:
			return 500;
		default:
			return 10;
		}
	}

	private void 멘트(User pc) {
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "상인에게서 판매하는 무기는 확률적으로 획득 할 수 있습니다.");
	}

	private void 경험치멘트(User pc) {

		  SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f<[ Lv: "+ Config.경험치지급단 +" ]\\f:까지 경험치를 지급해드립니다.");

	}

	private void 혈맹포인트(User pc) {
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f=현재 혈맹의 군주만 [혈맹포인트]로 구매가능한 상점입니다");

		SC_SystemMessage.send(pc, "\\f=현재 혈맹의 군주만 [혈맹포인트]로 구매가능한 상점입니다");

		final CPledge clan = pc.getClan();

		if (clan != null && pc.getId() == clan.getLeaderId()) {
			final String pointMessage =
					"\\f=현재 혈맹포인트 : [" + clan.getWarPoint() + "]";

			SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, pointMessage);

			SC_SystemMessage.send(pc, pointMessage);
		}
	}

	private void 혈맹포인트1(User pc) {
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f=혈맹의 군주만 [혈맹포인트]로 구매가능한 상점입니다");

		final CPledge clan = pc.getClan();

		if (clan != null) {
			SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f=현재 혈맹포인트 : [" + clan.getWarPoint() + "]");
		}
	}

	private void 혈맹포인트3(User pc) {
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f=혈맹의 군주만 [혈맹포인트]로 구매가능한 상점입니다");
	}

	private void createRuler(User pc, int attr, int sealCount) {
		final int rulerId;
		final int protectionId;
		final int sealId;

		switch (attr) {
		case 1:
			rulerId = 40917;
			protectionId = 40909;
			sealId = 40913;
			break;
		case 2:
			rulerId = 40919;
			protectionId = 40911;
			sealId = 40915;
			break;
		case 4:
			rulerId = 40918;
			protectionId = 40910;
			sealId = 40914;
			break;
		case 8:
			rulerId = 40920;
			protectionId = 40912;
			sealId = 40916;
			break;
		default:
			return;
		}

		pc.getInventory().DeleteItemInInventory(protectionId, 1);
		pc.getInventory().DeleteItemInInventory(sealId, sealCount);

		final CItem item =
				pc.getInventory().CreateOrAddItem(rulerId, 1);

		if (item != null) {
			SC_ServerMessage.send(pc, 143, getNpcTemplate().get_name(), item.getLogName());
		}
	}

	private String talkToSIGuide(User pc) {
		String htmlid = "";
		if (pc.getLevel() < 3) {
			htmlid = "en0301";
		} else if (pc.getLevel() >= 3 && pc.getLevel() < 7) {
			htmlid = "en0302";
		} else if (pc.getLevel() >= 7 && pc.getLevel() < 9) {
			htmlid = "en0303";
		} else if (pc.getLevel() >= 9 && pc.getLevel() < 12) {
			htmlid = "en0304";
		} else if (pc.getLevel() >= 12 && pc.getLevel() < 13) {
			htmlid = "en0305";
		} else if (pc.getLevel() >= 13 && pc.getLevel() < 25) {
			htmlid = "en0306";
		} else {
			htmlid = "en0307";
		}
		return htmlid;
	}

	private String talkToPopirea(User pc) {
		String htmlid = "";
		if (pc.getLevel() < 25) {
			htmlid = "jpe0041";
			if (pc.getInventory().HaveItemByClassId(41209) || pc.getInventory().HaveItemByClassId(41210)
					|| pc.getInventory().HaveItemByClassId(41211) || pc.getInventory().HaveItemByClassId(41212)) {
				htmlid = "jpe0043";
			}
			if (pc.getInventory().HaveItemByClassId(41213)) {
				htmlid = "jpe0044";
			}
		} else {
			htmlid = "jpe0045";
		}
		return htmlid;
	}

	private String talkToSecondtbox(User pc) {
		String htmlid = "";
		if (pc.getQuest().get_step(CQuestSystem.QUEST_TBOX1) == CQuestSystem.QUEST_END) {
			if (pc.getInventory().HaveItemByClassId(40701)) {
				htmlid = "maptboxa";
			} else {
				htmlid = "maptbox0";
			}
		} else {
			htmlid = "maptbox0";
		}
		return htmlid;
	}

	private String talkToThirdtbox(User pc) {
		String htmlid = "";
		if (pc.getQuest().get_step(CQuestSystem.QUEST_TBOX2) == CQuestSystem.QUEST_END) {
			if (pc.getInventory().HaveItemByClassId(40701)) {
				htmlid = "maptboxd";
			} else {
				htmlid = "maptbox0";
			}
		} else {
			htmlid = "maptbox0";
		}
		return htmlid;
	}

}
