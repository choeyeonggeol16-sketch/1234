// 장비 관련 대화창의 선택을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.shared.GameRandom;

final class NpcEquipmentHtmlCommands {
    private NpcEquipmentHtmlCommands() {}

    static void handle(CUserSocket client, User pc, CWorldObject obj, int objid,
            String s, String s2, String htmlid, int templateId) throws Exception {
        int[] materials = null;
        int[] counts = null;
        int[] createitem = null;
        int[] createcount = null;

        if (templateId == 71126) {
            if (s.equalsIgnoreCase("B")) {
                if (pc.getInventory().HaveItemByClassId(41007, 1)) {
                    htmlid = "eris10";
                } else {
                    NpcQuestTransactions.grantLegacyNpcItem(pc, (CNPC) obj, 41007, 1, true, "eris6");
                    return;
                }
            } else if (s.equalsIgnoreCase("C")) {
                if (pc.getInventory().HaveItemByClassId(41009, 1)) {
                    htmlid = "eris10";
                } else {
                    NpcQuestTransactions.grantLegacyNpcItem(pc, (CNPC) obj, 41009, 1, true, "eris8");
                    return;
                }
            } else if (s.equalsIgnoreCase("A")) {
                if (pc.getInventory().HaveItemByClassId(41007, 1)) {
                    if (pc.getInventory().HaveItemByClassId(40969, 20)) {
                        htmlid = "eris18";
                        materials = Recipes.RECIPE_VALUES_48;
                        counts = Recipes.RECIPE_VALUES_49;
                        createitem = Recipes.RECIPE_VALUES_50;
                        createcount = NpcCraftCommands.UnitCounts.ONE;
                    } else {
                        htmlid = "eris5";
                    }
                } else {
                    htmlid = "eris2";
                }
            } else if (s.equalsIgnoreCase("E")) {
                if (pc.getInventory().HaveItemByClassId(41010, 1)) {
                    htmlid = "eris19";
                } else {
                    htmlid = "eris7";
                }
            } else if (s.equalsIgnoreCase("D")) {
                if (pc.getInventory().HaveItemByClassId(41010, 1)) {
                    htmlid = "eris19";
                } else {
                    if (pc.getInventory().HaveItemByClassId(41009, 1)) {
                        if (pc.getInventory().HaveItemByClassId(40959, 1)) {
                            htmlid = "eris17";
                            materials = Recipes.RECIPE_VALUES_51;
                            counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40960, 1)) {
                            htmlid = "eris16";
                            materials = Recipes.RECIPE_VALUES_54;
                            counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40961, 1)) {
                            htmlid = "eris15";
                            materials = Recipes.RECIPE_VALUES_55;
                            counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40962, 1)) {
                            htmlid = "eris14";
                            materials = Recipes.RECIPE_VALUES_56;
                            counts = NpcCraftCommands.UnitCounts.TWO_ITEMS;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40635, 10)) {
                            htmlid = "eris12";
                            materials = Recipes.RECIPE_VALUES_57;
                            counts = Recipes.RECIPE_VALUES_58;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40638, 10)) {
                            htmlid = "eris11";
                            materials = Recipes.RECIPE_VALUES_59;
                            counts = Recipes.RECIPE_VALUES_58;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40642, 10)) {
                            htmlid = "eris13";
                            materials = Recipes.RECIPE_VALUES_60;
                            counts = Recipes.RECIPE_VALUES_58;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else if (pc.getInventory().HaveItemByClassId(40667, 10)) {
                            htmlid = "eris13";
                            materials = Recipes.RECIPE_VALUES_61;
                            counts = Recipes.RECIPE_VALUES_58;
                            createitem = Recipes.RECIPE_VALUES_53;
                            createcount = NpcCraftCommands.UnitCounts.ONE;
                        } else {
                            htmlid = "eris8";
                        }
                    } else {
                        htmlid = "eris7";
                    }
                }
            }

        } else if (templateId == 80076) {
            if (s.equalsIgnoreCase("A")) {
                final int variant = GameRandom.nextInt(2);
                NpcQuestTransactions.grantLegacyNpcItem(pc, (CNPC) obj,
                        49082 + variant, 1, false, variant == 0 ? "voyager6a" : "voyager6b");
                return;
            }
        } else if (templateId == 71128) {
            if (s.equals("A")) {
                if (pc.getInventory().HaveItemByClassId(41010, 1)) {
                    htmlid = "perita2";
                } else {
                    htmlid = "perita3";
                }
            } else if (s.equals("p")) {
                if (pc.getInventory().HaveItemByClassId(40987, 1)
                        && pc.getInventory().HaveItemByClassId(40988, 1)
                        && pc.getInventory().HaveItemByClassId(40989, 1)) {
                    htmlid = "perita43";
                } else if (pc.getInventory().HaveItemByClassId(40987, 1)
                        && pc.getInventory().HaveItemByClassId(40989, 1)) {
                    htmlid = "perita44";
                } else if (pc.getInventory().HaveItemByClassId(40987, 1)
                        && pc.getInventory().HaveItemByClassId(40988, 1)) {
                    htmlid = "perita45";
                } else if (pc.getInventory().HaveItemByClassId(40988, 1)
                        && pc.getInventory().HaveItemByClassId(40989, 1)) {
                    htmlid = "perita47";
                } else if (pc.getInventory().HaveItemByClassId(40987, 1)) {
                    htmlid = "perita46";
                } else if (pc.getInventory().HaveItemByClassId(40988, 1)) {
                    htmlid = "perita49";
                } else if (pc.getInventory().HaveItemByClassId(40987, 1)) {
                    htmlid = "perita48";
                } else {
                    htmlid = "perita50";
                }
            } else if (s.equals("q")) {
                if (pc.getInventory().HaveItemByClassId(41173, 1)
                        && pc.getInventory().HaveItemByClassId(41174, 1)
                        && pc.getInventory().HaveItemByClassId(41175, 1)) {
                    htmlid = "perita54";
                } else if (pc.getInventory().HaveItemByClassId(41173, 1)
                        && pc.getInventory().HaveItemByClassId(41175, 1)) {
                    htmlid = "perita55";
                } else if (pc.getInventory().HaveItemByClassId(41173, 1)
                        && pc.getInventory().HaveItemByClassId(41174, 1)) {
                    htmlid = "perita56";
                } else if (pc.getInventory().HaveItemByClassId(41174, 1)
                        && pc.getInventory().HaveItemByClassId(41175, 1)) {
                    htmlid = "perita58";
                } else if (pc.getInventory().HaveItemByClassId(41174, 1)) {
                    htmlid = "perita57";
                } else if (pc.getInventory().HaveItemByClassId(41175, 1)) {
                    htmlid = "perita60";
                } else if (pc.getInventory().HaveItemByClassId(41176, 1)) {
                    htmlid = "perita59";
                } else {
                    htmlid = "perita61";
                }
            } else if (s.equals("s")) {
                if (pc.getInventory().HaveItemByClassId(41161, 1)
                        && pc.getInventory().HaveItemByClassId(41162, 1)
                        && pc.getInventory().HaveItemByClassId(41163, 1)) {
                    htmlid = "perita62";
                } else if (pc.getInventory().HaveItemByClassId(41161, 1)
                        && pc.getInventory().HaveItemByClassId(41163, 1)) {
                    htmlid = "perita63";
                } else if (pc.getInventory().HaveItemByClassId(41161, 1)
                        && pc.getInventory().HaveItemByClassId(41162, 1)) {
                    htmlid = "perita64";
                } else if (pc.getInventory().HaveItemByClassId(41162, 1)
                        && pc.getInventory().HaveItemByClassId(41163, 1)) {
                    htmlid = "perita66";
                } else if (pc.getInventory().HaveItemByClassId(41161, 1)) {
                    htmlid = "perita65";
                } else if (pc.getInventory().HaveItemByClassId(41162, 1)) {
                    htmlid = "perita68";
                } else if (pc.getInventory().HaveItemByClassId(41163, 1)) {
                    htmlid = "perita67";
                } else {
                    htmlid = "perita69";
                }
            } else if (s.equals("B")) {
                if (pc.getInventory().HaveItemByClassId(40651, 10)
                        && pc.getInventory().HaveItemByClassId(40643, 10)
                        && pc.getInventory().HaveItemByClassId(40618, 10)
                        && pc.getInventory().HaveItemByClassId(40645, 10)
                        && pc.getInventory().HaveItemByClassId(40676, 10)
                        && pc.getInventory().HaveItemByClassId(40442, 5)
                        && pc.getInventory().HaveItemByClassId(40051, 1)) {
                    htmlid = "perita7";
                    materials = Recipes.RECIPE_VALUES_62;
                    counts = Recipes.RECIPE_VALUES_63;
                    createitem = Recipes.RECIPE_VALUES_64;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita8";
                }
            } else if (s.equals("G") || s.equals("h") || s.equals("i")) {
                if (pc.getInventory().HaveItemByClassId(40651, 5)
                        && pc.getInventory().HaveItemByClassId(40643, 5)
                        && pc.getInventory().HaveItemByClassId(40618, 5)
                        && pc.getInventory().HaveItemByClassId(40645, 5)
                        && pc.getInventory().HaveItemByClassId(40676, 5)
                        && pc.getInventory().HaveItemByClassId(40675, 5)
                        && pc.getInventory().HaveItemByClassId(40049, 3)
                        && pc.getInventory().HaveItemByClassId(40051, 1)) {
                    htmlid = "perita27";
                    materials = Recipes.RECIPE_VALUES_65;
                    counts = Recipes.RECIPE_VALUES_66;
                    createitem = Recipes.RECIPE_VALUES_67;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita28";
                }
            } else if (s.equals("H") || s.equals("j") || s.equals("k")) {
                if (pc.getInventory().HaveItemByClassId(40651, 10)
                        && pc.getInventory().HaveItemByClassId(40643, 10)
                        && pc.getInventory().HaveItemByClassId(40618, 10)
                        && pc.getInventory().HaveItemByClassId(40645, 10)
                        && pc.getInventory().HaveItemByClassId(40676, 20)
                        && pc.getInventory().HaveItemByClassId(40675, 10)
                        && pc.getInventory().HaveItemByClassId(40048, 3)
                        && pc.getInventory().HaveItemByClassId(40051, 1)) {
                    htmlid = "perita29";
                    materials = Recipes.RECIPE_VALUES_68;
                    counts = Recipes.RECIPE_VALUES_69;
                    createitem = Recipes.RECIPE_VALUES_70;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita30";
                }
            } else if (s.equals("I") || s.equals("l") || s.equals("m")) {
                if (pc.getInventory().HaveItemByClassId(40651, 20)
                        && pc.getInventory().HaveItemByClassId(40643, 20)
                        && pc.getInventory().HaveItemByClassId(40618, 20)
                        && pc.getInventory().HaveItemByClassId(40645, 20)
                        && pc.getInventory().HaveItemByClassId(40676, 30)
                        && pc.getInventory().HaveItemByClassId(40675, 10)
                        && pc.getInventory().HaveItemByClassId(40050, 3)
                        && pc.getInventory().HaveItemByClassId(40051, 1)) {
                    htmlid = "perita31";
                    materials = Recipes.RECIPE_VALUES_71;
                    counts = Recipes.RECIPE_VALUES_72;
                    createitem = Recipes.RECIPE_VALUES_73;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita32";
                }
            } else if (s.equals("J") || s.equals("n") || s.equals("o")) {
                if (pc.getInventory().HaveItemByClassId(40651, 30)
                        && pc.getInventory().HaveItemByClassId(40643, 30)
                        && pc.getInventory().HaveItemByClassId(40618, 30)
                        && pc.getInventory().HaveItemByClassId(40645, 30)
                        && pc.getInventory().HaveItemByClassId(40676, 30)
                        && pc.getInventory().HaveItemByClassId(40675, 20)
                        && pc.getInventory().HaveItemByClassId(40052, 1)
                        && pc.getInventory().HaveItemByClassId(40051, 1)) {
                    htmlid = "perita33";
                    materials = Recipes.RECIPE_VALUES_74;
                    counts = Recipes.RECIPE_VALUES_75;
                    createitem = Recipes.RECIPE_VALUES_73;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita34";
                }
            } else if (s.equals("K")) {
                if (pc.getInventory().IsEquippedByClassID(21014) || pc.getInventory().IsEquippedByClassID(21006)
                        || pc.getInventory().IsEquippedByClassID(21007)) {
                    htmlid = "perita36";
                } else if (pc.getInventory().HaveItemByClassId(21014, 1)) {
                    materials = EarringRecipes.WIZARD_INPUT;
                    createitem = EarringRecipes.WIZARD_REWARD;
                } else if (pc.getInventory().HaveItemByClassId(21006, 1)) {
                    materials = EarringRecipes.KNIGHT_INPUT;
                    createitem = EarringRecipes.KNIGHT_REWARD;
                } else if (pc.getInventory().HaveItemByClassId(21007, 1)) {
                    materials = EarringRecipes.WARRIOR_INPUT;
                    createitem = EarringRecipes.WARRIOR_REWARD;
                } else {
                    htmlid = "perita36";
                }
                if (materials != null) {
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                }
            } else if (s.equals("L")) {
                if (pc.getInventory().IsEquippedByClassID(21015)) {
                    htmlid = "perita22";
                } else if (pc.getInventory().HaveItemByClassId(21015, 1)) {
                    materials = Recipes.RECIPE_VALUES_76;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_77;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita22";
                }
            } else if (s.equals("M")) {
                if (pc.getInventory().IsEquippedByClassID(21016)) {
                    htmlid = "perita26";
                } else if (pc.getInventory().HaveItemByClassId(21016, 1)) {
                    materials = Recipes.RECIPE_VALUES_78;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_79;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita26";
                }
            } else if (s.equals("b")) {
                if (pc.getInventory().IsEquippedByClassID(21009)) {
                    htmlid = "perita39";
                } else if (pc.getInventory().HaveItemByClassId(21009, 1)) {
                    materials = Recipes.RECIPE_VALUES_80;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_81;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita39";
                }
            } else if (s.equals("d")) {
                if (pc.getInventory().IsEquippedByClassID(21012)) {
                    htmlid = "perita41";
                } else if (pc.getInventory().HaveItemByClassId(21012, 1)) {
                    materials = Recipes.RECIPE_VALUES_82;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_83;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita41";
                }
            } else if (s.equals("a")) {
                if (pc.getInventory().IsEquippedByClassID(21008)) {
                    htmlid = "perita38";
                } else if (pc.getInventory().HaveItemByClassId(21008, 1)) {
                    materials = Recipes.RECIPE_VALUES_84;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_85;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita38";
                }
            } else if (s.equals("c")) {
                if (pc.getInventory().IsEquippedByClassID(21010)) {
                    htmlid = "perita40";
                } else if (pc.getInventory().HaveItemByClassId(21010, 1)) {
                    materials = Recipes.RECIPE_VALUES_86;
                    counts = NpcCraftCommands.UnitCounts.ONE;
                    createitem = Recipes.RECIPE_VALUES_87;
                    createcount = NpcCraftCommands.UnitCounts.ONE;
                } else {
                    htmlid = "perita40";
                }
            }

        } else if (templateId == 71129) {
            if (s.equals("Z")) {
                htmlid = "rumtis2";
            } else if (s.equals("Y")) {
                if (pc.getInventory().HaveItemByClassId(41010, 1)) {
                    htmlid = "rumtis3";
                } else {
                    htmlid = "rumtis4";
                }
            } else if (s.equals("q")) {
                htmlid = "rumtis92";
            } else if (s.equals("A")) {
                if (pc.getInventory().HaveItemByClassId(41161, 1)) {
                    htmlid = "rumtis6";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("B")) {
                if (pc.getInventory().HaveItemByClassId(41164, 1)) {
                    htmlid = "rumtis7";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("C")) {
                if (pc.getInventory().HaveItemByClassId(41167, 1)) {
                    htmlid = "rumtis8";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("T")) {
                if (pc.getInventory().HaveItemByClassId(41167, 1)) {
                    htmlid = "rumtis9";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("w")) {
                if (pc.getInventory().HaveItemByClassId(41162, 1)) {
                    htmlid = "rumtis14";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("x")) {
                if (pc.getInventory().HaveItemByClassId(41165, 1)) {
                    htmlid = "rumtis15";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("y")) {
                if (pc.getInventory().HaveItemByClassId(41168, 1)) {
                    htmlid = "rumtis16";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("z")) {
                if (pc.getInventory().HaveItemByClassId(41171, 1)) {
                    htmlid = "rumtis17";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("U")) {
                if (pc.getInventory().HaveItemByClassId(41163, 1)) {
                    htmlid = "rumtis10";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("V")) {
                if (pc.getInventory().HaveItemByClassId(41166, 1)) {
                    htmlid = "rumtis11";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("W")) {
                if (pc.getInventory().HaveItemByClassId(41169, 1)) {
                    htmlid = "rumtis12";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("X")) {
                if (pc.getInventory().HaveItemByClassId(41172, 1)) {
                    htmlid = "rumtis13";
                } else {
                    htmlid = "rumtis101";
                }
            } else if (s.equals("D") || s.equals("E") || s.equals("F") || s.equals("G")) {
                final boolean seals = pc.getInventory().HaveItemByClassId(40959, 1)
                        && pc.getInventory().HaveItemByClassId(40960, 1)
                        && pc.getInventory().HaveItemByClassId(40961, 1)
                        && pc.getInventory().HaveItemByClassId(40962, 1);
                final boolean badges = !seals && pc.getInventory().HaveItemByClassId(40642, 10)
                        && pc.getInventory().HaveItemByClassId(40635, 10)
                        && pc.getInventory().HaveItemByClassId(40638, 10)
                        && pc.getInventory().HaveItemByClassId(40667, 10);
                if (pc.getInventory().HaveItemByClassId(40046, 1)
                        && pc.getInventory().HaveItemByClassId(40618, 5)
                        && pc.getInventory().HaveItemByClassId(40643, 5)
                        && pc.getInventory().HaveItemByClassId(40645, 5)
                        && pc.getInventory().HaveItemByClassId(40651, 5)
                        && pc.getInventory().HaveItemByClassId(40676, 5)) {
                    if (seals || badges) {
                        htmlid = "rumtis60";
                        materials = seals ? Recipes.RUMTIS_SEAL_MATERIALS : Recipes.RUMTIS_BADGE_MATERIALS;
                        counts = seals ? Recipes.RUMTIS_SEAL_COUNTS : Recipes.RUMTIS_BADGE_COUNTS;
                        createitem = Recipes.RECIPE_VALUES_67;
                        createcount = NpcCraftCommands.UnitCounts.ONE;
                    } else {
                        htmlid = "rumtis18";
                    }
                }
            }
        } else {
            NpcEventHtmlCommands.handle(client, pc, obj, objid, s, s2, htmlid, templateId);
            return;
        }
        HtmlCmdHandler.finish(pc, obj, objid, htmlid, materials, counts, createitem, createcount,
                null, null, null);
    }

    private static final class EarringRecipes {
        private static final int[] WIZARD_INPUT = {21014};
        private static final int[] WIZARD_REWARD = {41176};
        private static final int[] KNIGHT_INPUT = {21006};
        private static final int[] KNIGHT_REWARD = {41177};
        private static final int[] WARRIOR_INPUT = {21007};
        private static final int[] WARRIOR_REWARD = {41178};
    }

    private static final class Recipes {
        private static final int[] RUMTIS_SEAL_MATERIALS = {40959,40960,40961,40962,40046,40618,40643,40645,40651,40676};
        private static final int[] RUMTIS_BADGE_MATERIALS = {40642,40635,40638,40667,40046,40618,40643,40645,40651,40676};
        private static final int[] RUMTIS_SEAL_COUNTS = {1,1,1,1,1,5,5,5,5,5};
        private static final int[] RUMTIS_BADGE_COUNTS = {10,10,10,10,1,5,5,5,5,5};
        private static final int[] RECIPE_VALUES_48 = {40969, 41007};
        private static final int[] RECIPE_VALUES_49 = {20, 1};
        private static final int[] RECIPE_VALUES_50 = {41008};
        private static final int[] RECIPE_VALUES_51 = {40959, 41009};
        private static final int[] RECIPE_VALUES_53 = {41010};
        private static final int[] RECIPE_VALUES_54 = {40960, 41009};
        private static final int[] RECIPE_VALUES_55 = {40961, 41009};
        private static final int[] RECIPE_VALUES_56 = {40962, 41009};
        private static final int[] RECIPE_VALUES_57 = {40635, 41009};
        private static final int[] RECIPE_VALUES_58 = {10, 1};
        private static final int[] RECIPE_VALUES_59 = {40638, 41009};
        private static final int[] RECIPE_VALUES_60 = {40642, 41009};
        private static final int[] RECIPE_VALUES_61 = {40667, 41009};
        private static final int[] RECIPE_VALUES_62 = {40651, 40643, 40618, 40645, 40676, 40442, 40051};
        private static final int[] RECIPE_VALUES_63 = {10, 10, 10, 10, 20, 5, 1};
        private static final int[] RECIPE_VALUES_64 = {40925};
        private static final int[] RECIPE_VALUES_65 = {40651, 40643, 40618, 40645, 40676, 40675, 40049, 40051};
        private static final int[] RECIPE_VALUES_66 = {5, 5, 5, 5, 10, 10, 3, 1};
        private static final int[] RECIPE_VALUES_67 = {40926};
        private static final int[] RECIPE_VALUES_68 = {40651, 40643, 40618, 40645, 40676, 40675, 40048, 40051};
        private static final int[] RECIPE_VALUES_69 = {10, 10, 10, 10, 20, 10, 3, 1};
        private static final int[] RECIPE_VALUES_70 = {40927};
        private static final int[] RECIPE_VALUES_71 = {40651, 40643, 40618, 40645, 40676, 40675, 40050, 40051};
        private static final int[] RECIPE_VALUES_72 = {20, 20, 20, 20, 30, 10, 3, 1};
        private static final int[] RECIPE_VALUES_73 = {40928};
        private static final int[] RECIPE_VALUES_74 = {40651, 40643, 40618, 40645, 40676, 40675, 40052, 40051};
        private static final int[] RECIPE_VALUES_75 = {30, 30, 30, 30, 30, 20, 1, 1};
        private static final int[] RECIPE_VALUES_76 = {21015};
        private static final int[] RECIPE_VALUES_77 = {41179};
        private static final int[] RECIPE_VALUES_78 = {21016};
        private static final int[] RECIPE_VALUES_79 = {41182};
        private static final int[] RECIPE_VALUES_80 = {21009};
        private static final int[] RECIPE_VALUES_81 = {41180};
        private static final int[] RECIPE_VALUES_82 = {21012};
        private static final int[] RECIPE_VALUES_83 = {41183};
        private static final int[] RECIPE_VALUES_84 = {21008};
        private static final int[] RECIPE_VALUES_85 = {41181};
        private static final int[] RECIPE_VALUES_86 = {21010};
        private static final int[] RECIPE_VALUES_87 = {41184};
    }
}
