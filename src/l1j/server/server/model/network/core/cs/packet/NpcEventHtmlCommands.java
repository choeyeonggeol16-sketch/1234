// 이벤트 대화창에서 선택한 보상과 참여 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import java.util.Locale;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.listener.ActionListener;
import l1j.server.server.model.character.action.listener.ActionListenerLoader;
import l1j.server.server.model.character.classinfo.EClassesType;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_RaceBoard;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.dungeon.ice.demon.DemonSystem;
import l1j.server.server.model.world.instance.dungeon.ice.queen.QueenSystem;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CommonUtil;

final class NpcEventHtmlCommands {
    private NpcEventHtmlCommands() {}

    private static final String[] CLASS_LISTENER_COMMANDS = {"a0", "a1", "a2", "a3", "a4", "a5", "a6", "a7"};

    private static String classListenerCommand(int classId) {
        var locale = Locale.getDefault(Locale.Category.FORMAT);
        String language = locale.getLanguage();
        if (locale.getUnicodeLocaleType("nu") == null
                && (language.isEmpty() || "ko".equals(language) || "en".equals(language)))
            return CLASS_LISTENER_COMMANDS[classId];
        return String.format(locale, "a%d", classId);
    }

    static void handle(CUserSocket client, User pc, CWorldObject obj, int objid,
            String s, String s2, String htmlid, int templateId) throws Exception {
        int[] materials = null;
        int[] counts = null;
        int[] createitem = null;
        int[] createcount = null;

        if (templateId == 70644 || templateId == 70538
                || templateId == 70560 || templateId == 70667
                || templateId == 70725 || templateId == 70790
                || templateId == 70884) {
                if (s.equalsIgnoreCase("request blood of evil")) {
                    SC_SystemMessage.send(pc, "아직 시기가 아닌 것 같습니다.");
                    htmlid = "";
                }
        } else if (templateId == 71119) {
            if (s.equalsIgnoreCase("request las history book")) {
                materials = Recipes.RECIPE_VALUES_88;
                counts = Recipes.RECIPE_VALUES_89;
                createitem = Recipes.RECIPE_VALUES_90;
                createcount = NpcCraftCommands.UnitCounts.ONE;
                htmlid = "";
            }
        } else if (templateId == 71170) {
            if (s.equalsIgnoreCase("request las weapon manual")) {
                materials = Recipes.RECIPE_VALUES_90;
                counts = NpcCraftCommands.UnitCounts.ONE;
                createitem = Recipes.RECIPE_VALUES_91;
                createcount = NpcCraftCommands.UnitCounts.ONE;
                htmlid = "";
            }
        } else if (templateId == 6000015) {
            if (NpcTravelCommands.towerGate(pc, objid, s)) return;
        } else if (templateId == 80067) {
            if (s.equalsIgnoreCase("n")) {
                NpcQuestTransactions.spyStart(pc, client, (CNPC) obj, false);
                return;
            } else if (s.equalsIgnoreCase("d")) {
                NpcQuestTransactions.spyDiscard(pc, (CNPC) obj, false);
                return;
            } else if (s.equalsIgnoreCase("k")) {
                NpcQuestTransactions.spyReset(pc, (CNPC) obj, false);
                return;
            } else if (s.equalsIgnoreCase("e")) {
                NpcQuestTransactions.spyComplete(pc, (CNPC) obj, false);
                return;
            } else if (s.equalsIgnoreCase("g")) {
                NpcQuestTransactions.spyGift(pc, (CNPC) obj, false);
                return;
            }
        } else if (templateId == 900005) {
            if (s.equalsIgnoreCase("a") || s.equalsIgnoreCase("b")
                    || s.equalsIgnoreCase("c") || s.equalsIgnoreCase("d")) {
                if (pc.getInventory().HaveItemByClassId(CItemId.DRUGA_POKET)) {
                    SC_NPCTalkReturn.send(pc, objid, "veil3");
                    return;
                }
                final int rewardId = s.equalsIgnoreCase("a") ? 14000000
                        : s.equalsIgnoreCase("b") ? 1400001
                        : s.equalsIgnoreCase("c") ? 1400002 : 1400003;
                NpcQuestTransactions.npcSingleMaterialExchange(pc, (CNPC) obj,
                        CItemId.ADENA, 10000000, rewardId, "veil8", "veil4", null);
                return;
            }

        } else if (templateId == 900017) {
            if (s.equalsIgnoreCase("buy 7")) {
                NpcPetCommands.petbuy(client, 900043, 410045, 1);
            } else if (s.equalsIgnoreCase("buy 8")) {
                NpcPetCommands.petbuy(client, 900044, 410046, 1);
            }
            htmlid = "";
        } else if (templateId == 900048) {
            if (s.equalsIgnoreCase("0")) {
                NpcQuestTransactions.npcSingleMaterialExchange(pc, (CNPC) obj,
                        41921, 45, 410055, null, "suschef5", "$8538");
                return;
            } else if (s.equalsIgnoreCase("1")) {
                htmlid = NpcBuffCommands.featherBuff(pc);
            }

        } else if (templateId == 900000) {
            CItem item = null;
            if (s.equalsIgnoreCase("H")) {
                NpcQuestTransactions.dragonEyeExchange(pc, (CNPC) obj, 410162, 32, 100000, 410034, "sherme10", false);
                return;
            } else if (s.equalsIgnoreCase("I")) {
                NpcQuestTransactions.dragonEyeExchange(pc, (CNPC) obj, 410163, 32, 100000, 410032, "sherme10", false);
                return;
            } else if (s.equalsIgnoreCase("J")) {
                NpcQuestTransactions.dragonEyeExchange(pc, (CNPC) obj, 410164, 32, 100000, 410035, "sherme10", false);
                return;
            } else if (s.equalsIgnoreCase("K")) {
                NpcQuestTransactions.dragonEyeExchange(pc, (CNPC) obj, 410165, 32, 100000, 410033, "sherme10", false);
                return;
            } else if (s.equalsIgnoreCase("A") || s.equalsIgnoreCase("B")
                    || s.equalsIgnoreCase("C") || s.equalsIgnoreCase("D")) {
                final int materialId = s.equalsIgnoreCase("A") ? 410030
                        : s.equalsIgnoreCase("B") ? 410028
                        : s.equalsIgnoreCase("C") ? 410031 : 410029;
                final int rewardId = s.equalsIgnoreCase("A") ? 410034
                        : s.equalsIgnoreCase("B") ? 410032
                        : s.equalsIgnoreCase("C") ? 410035 : 410033;
                if (pc.getInventory().HaveItemByClassId(rewardId)) {
                    SC_NPCTalkReturn.send(pc, objid, "sherme0");
                    return;
                }
                NpcQuestTransactions.dragonEyeExchange(pc, (CNPC) obj, materialId, 1, 100000, rewardId, "sherme1", true);
                return;
                } else if (s.equalsIgnoreCase("E")) {
                NpcQuestTransactions.dragonEyeUpgrade(pc, (CNPC) obj, 410034, 410032, 410036, 40);
                return;
            } else if (s.equalsIgnoreCase("F")) {
                NpcQuestTransactions.dragonEyeUpgrade(pc, (CNPC) obj, 410036, 410033, 410037, 30);
                return;
            } else if (s.equalsIgnoreCase("G")) {
                NpcQuestTransactions.dragonEyeUpgrade(pc, (CNPC) obj, 410037, 410035, 410038, 20);
                return;
            }
        } else if (templateId == 900105) {
            final int floor = s.length() == 1 ? Character.toUpperCase(s.charAt(0)) - 'A' : -1;
            if (floor >= 0 && floor <= 8) {
                final int x = floor == 0 || floor == 2 || floor == 3 ? 32744
                        : floor == 1 ? 32745 : floor == 5 ? 32737 : 32738;
                final int y = floor <= 1 ? 32862 : floor <= 3 ? 32863
                        : floor == 5 ? 32797 : 32798;
                NpcQuestTransactions.npcPaidFloorTeleport(pc, (CNPC) obj, 40104 + floor,
                        x, y, 116 + floor * 10);
                return;
            }
        } else if (templateId >= 900090
                && templateId <= 900098) {
            if (s.equalsIgnoreCase("A")) {
                NpcTravelCommands.towerUpperFloor(pc, objid, ((CNPC) obj).getNpcId());
                return;
            }

        } else if (templateId == 900143) {
            if (s.equalsIgnoreCase("a")) {
                pc.TeleportToLocation(32583, 32924, 0, 5, 169, true, false);
                htmlid = "";
            }
        } else if (templateId == 70009) {
            htmlid = NpcExperienceCommands.게렝(pc, s);
        } else if (templateId == 900146) {
            if (s.equalsIgnoreCase("0")) htmlid = NpcExchangeCommands.hugrint(pc, objid);
        } else if (templateId == 70842) {
            htmlid = NpcQuestTransactions.마르바(pc, obj, s);
        } else if (templateId == 70840) {
            NpcQuestTransactions.moonbow(pc, (CNPC) obj, s, false);
            return;
        } else if (templateId == 600005) {
            NpcQuestTransactions.moonbow(pc, (CNPC) obj, s, true);
            return;
        } else if (templateId == 71179) {
            if (s.equalsIgnoreCase("A")) {
                if (pc.getInventory().HaveItemByClassId(49028, 1) && pc.getInventory().HaveItemByClassId(49029, 1)
                        && pc.getInventory().HaveItemByClassId(49030, 1) && pc.getInventory().HaveItemByClassId(41139, 1)) {
                    if (GameRandom.nextInt(10) > 6) {
                        materials = Recipes.RECIPE_VALUES_92;
                        counts = Recipes.RECIPE_VALUES_93;
                        createitem = Recipes.RECIPE_VALUES_94;
                        createcount = NpcCraftCommands.UnitCounts.ONE;
                        htmlid = "dh8";
                    } else {
                        materials = Recipes.RECIPE_VALUES_92;
                        counts = Recipes.RECIPE_VALUES_93;
                        createitem = Recipes.RECIPE_VALUES_95;
                        createcount = Recipes.RECIPE_VALUES_96;
                        htmlid = "dh7";
                    }
                } else {
                    htmlid = "dh6";
                }
            } else if (s.equalsIgnoreCase("B")) {
                if (pc.getInventory().HaveItemByClassId(49027, 1) && pc.getInventory().HaveItemByClassId(41140, 1)) {
                    if (GameRandom.nextInt(10) > 7) {
                        materials = Recipes.RECIPE_VALUES_97;
                        counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                        createitem = Recipes.RECIPE_VALUES_98;
                        createcount = NpcCraftCommands.UnitCounts.ONE;
                        htmlid = "dh9";
                    } else {
                        materials = Recipes.RECIPE_VALUES_97;
                        counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                        createitem = Recipes.RECIPE_VALUES_95;
                        createcount = Recipes.RECIPE_VALUES_96;
                        htmlid = "dh7";
                    }
                } else {
                    htmlid = "dh6";
                }
            }
        } else if (templateId == 81202) {
            if (s.equalsIgnoreCase("n")) {
                NpcQuestTransactions.spyStart(pc, client, (CNPC) obj, true);
                return;
            } else if (s.equalsIgnoreCase("d")) {
                NpcQuestTransactions.spyDiscard(pc, (CNPC) obj, true);
                return;
            } else if (s.equalsIgnoreCase("k")) {
                NpcQuestTransactions.spyReset(pc, (CNPC) obj, true);
                return;
            } else if (s.equalsIgnoreCase("e")) {
                NpcQuestTransactions.spyComplete(pc, (CNPC) obj, true);
                return;
            } else if (s.equalsIgnoreCase("g")) {
                NpcQuestTransactions.spyGift(pc, (CNPC) obj, true);
                return;
            }
        } else if (templateId == 9274) {
            if (s.equals("A")) {
                NpcQuestTransactions.tutorialArmor(pc, (CNPC) obj);
                return;
            }
        } else if(((CNPC) obj).getNpcTemplate().get_npcId() == DogFightSettings.CASTER_NPC_ID){
            if (s.equals("status")) {
                DogFightHistory.getInstance().on_show_ticket_ration_view(pc, (CNPC) obj);
            }
        } else if (templateId == 70035
                || templateId == 70041
                || templateId == 70042) {
            if (s.equals("status")) {
                SC_RaceBoard.send(pc, 1, pc.isGm());
            }
        } else if (templateId == 777849) {
            if (s.equalsIgnoreCase("0")) htmlid = NpcExchangeCommands.contract(pc, objid, true);
        } else if (templateId == 777848) {
            if (s.equalsIgnoreCase("0")) htmlid = NpcExchangeCommands.contract(pc, objid, false);
        } else if (templateId == 70000) {
            htmlid = NpcExperienceCommands.marbin(pc, objid, s, htmlid);
        } else if (templateId == 70908) {
            htmlid = NpcExchangeCommands.piers(pc, (CNPC) obj, objid, s, htmlid);
        } else if (templateId == 50025
                || templateId == 50032
                || templateId == 50048
                || templateId == 50058
                || templateId == 5067
                || templateId == 5070) {
            if (s.equals("market-giran") || s.equals("teleport Mobjtele2")) {
                int[] loc = CTownLocation.getGetBackLoc(CTownLocation.TOWNID_GIRAN);
                pc.TeleportToLocation(loc[0], loc[1], loc[2], pc.getHeading(), 169, true, false);
            } else if (s.equals("EnterSeller")) {
                User targetShop = CWorld.getInstance().getPlayer(s2);
                if (targetShop != null && targetShop.isPrivateShop() && pc.getMapId() == targetShop.getMapId()) {
                   pc.setFindMerchantId(targetShop.getId());
                   pc.TeleportToLocation(targetShop.getX() - 1, targetShop.getY() + 1, targetShop.getMapId(), 1, 169, true, false);
                }else{
                   CMerchant nn = CWorld.getInstance().getShopNpc(s2);
                   if (nn != null && AreaBasedRule.isMarketMap(nn.getMapId()) && nn.getState() == 1) {
                      pc.setFindMerchantId(nn.getId());
                      pc.TeleportToLocation(nn.getX() + CommonUtil.random(3)-1, nn.getY() + CommonUtil.random(3)-1, nn.getMapId(), 0, 169, false, false);
                   }
                }
            } else if (s.equals("teleport Mobjtele1")) {
                pc.TeleportToLocation(32800, 32927, 800, pc.getHeading(), 169, true, false);
            }
        } else if (templateId == 5079) {
            if (s.equalsIgnoreCase("enter")) {
                QueenSystem.getInstance().startQueen(pc);
            }
        } else if (templateId == 5078) {
            if (s.equalsIgnoreCase("enter")) {
                DemonSystem.getInstance().startDemon(pc);
            }
        } else if (templateId == 5086) {
            if (s.equalsIgnoreCase("a") || s.equalsIgnoreCase("b")) {
                NpcQuestTransactions.iceCaveSupplies(pc, (CNPC) obj, s.equalsIgnoreCase("a"));
                return;
            }
        } else if (templateId == 5087) {
            if (s.equalsIgnoreCase("a")) {
                int[] loc = CTownLocation.getGetBackLoc(CTownLocation.TOWNID_OREN);
                pc.TeleportToLocation(loc[0], loc[1], loc[2], pc.getHeading(), 169, true, false);
                htmlid = "";
            }
        } else if (templateId == 5111) {
            htmlid = NpcExchangeCommands.veteran(pc, (CNPC) obj, s, htmlid);
        } else if (templateId == 5112) {
            CNPC npc = (CNPC) obj;
            String npcName = npc.getNpcTemplate().get_name();
            if (s.equals("a")) {
                if (pc.getLevel() < 51) {
                    pc.setExp(ExpTable.getExpByLevel(51));
                } else if (pc.getLevel() >= 51 && pc.getLevel() < 75) {
                    pc.setExp(ExpTable.getExpByLevel(pc.getLevel() + 1));
                } else if (pc.getLevel() >= 75) {
                    htmlid = "lind_sm1";
                }
            } else if (s.equals("b") || s.equals("c")) {
                NpcQuestTransactions.veteranSupport(pc, (CNPC) obj, s.equals("b"));
                return;
            } else if (s.equals("d")) {
                SC_SkillSound.send(pc, pc.getId(), 7783);
                pc.setSkillEffect(CSkillId.ANTA_BUFF, 7200 * 1000);
                SC_OwnCharAttrDef.send(pc);
                SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, 82, 7200 / 60);
                htmlid = "lind_sm8";
                SC_NPCTalkReturn.send(pc, objid, "lind_sm8");
            } else if (s.equals("e")) {
                SC_SkillSound.send(pc, pc.getId(), 7783);
                pc.setSkillEffect(CSkillId.FAFU_BUFF, 7200 * 1000);
                SC_OwnCharAttrDef.send(pc);
                SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, 85, 7200 / 60);
                htmlid = "lind_sm8";
            }
        } else if (templateId == 5162) {
            if (NpcQuestTransactions.unlockEquipmentSlot(pc, s)) return;
        } else if (templateId == 70614) {
            htmlid = NpcExchangeCommands.anton(pc, (CNPC) obj, s, htmlid);

        } else if (templateId == 5125) {
            htmlid = NpcTravelCommands.카너스(pc, s);
        } else if (templateId == 5131) {
            if (s.equals("exitghost")) {
                pc.ObserverEnd();
            }
        } else if (templateId == 5128) {
            if (s.equals("a")) {
                pc.TeleportToLocation(32614, 33195, 4, pc.getHeading(), 169, true, false);
                htmlid = "";
            }

        } else if (templateId == 5130) {
            if (s.equals("a")) {
                pc.TeleportToLocation(32617, 33215, 4, pc.getHeading(), 169, true, false);
                htmlid = "";
            }
        } else if (templateId == 5133) {
            if (s.equals("exitghost")) {
                pc.ObserverEnd();
            }
        } else if (templateId == 470000350) {
            if (!NpcGameEventActions.enterClanRaid(pc, s)) return;
        } else if (templateId == 460000350) {
            if (!NpcGameEventActions.enterBossRaid(pc)) return;
        } else if (templateId == 5161) {
            htmlid = NpcExchangeCommands.비자야(pc, obj, s);
        } else if (templateId == 900088
                || templateId == 7310100
                || templateId == 7132
                || templateId >= 5000
                && templateId <= 5012) {
            NpcSpellScrollCommands.handle(pc, objid, s);
            return;
        } else {
            int npcid = ((CNPC) obj).getNpcTemplate().get_npcId();

            ActionListener listener = null;
            if((npcid == 7320204 || npcid == 7320054 || npcid == 7310085) && pc.getLevel() >= Config.New_Cha1){
                pc.sendPackets(String.format("%d레벨 이상은 입장할 수 없습니다.", Config.New_Cha1));
                return;
            }

            if(npcid == 70751 && s.equalsIgnoreCase("a")){
                int classId = EClassesType.fromGfx(pc.getClassId()).toInt();
                listener = ActionListenerLoader.getInstance().findListener(npcid, classListenerCommand(classId));
            }else{
                listener = ActionListenerLoader.getInstance().findListener(npcid, s);
            }

            if(listener == null){
                htmlid = NpcTemplateCommands.dispatch(pc, obj, s, htmlid);
            }else{
                htmlid = listener.to_action(pc, obj);
            }
        }
        HtmlCmdHandler.finish(pc, obj, objid, htmlid, materials, counts, createitem, createcount,
                null, null, null);
    }

    private static final class Recipes {
        private static final int[] RECIPE_VALUES_88 = {41019, 41020, 41021, 41022, 41023, 41024, 41025, 41026};
        private static final int[] RECIPE_VALUES_89 = {1, 1, 1, 1, 1, 1, 1, 1};
        private static final int[] RECIPE_VALUES_90 = {41027};
        private static final int[] RECIPE_VALUES_91 = {40965};
        private static final int[] RECIPE_VALUES_92 = {49028, 49029, 49030, 41139};
        private static final int[] RECIPE_VALUES_93 = {1, 1, 1, 1};
        private static final int[] RECIPE_VALUES_94 = {41140};
        private static final int[] RECIPE_VALUES_95 = {410027};
        private static final int[] RECIPE_VALUES_96 = {5};
        private static final int[] RECIPE_VALUES_97 = {49027, 41140};
        private static final int[] RECIPE_VALUES_98 = {20422};
    }
}
