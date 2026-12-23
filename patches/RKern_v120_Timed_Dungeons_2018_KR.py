"""RKern v120 한국 시간제 던전 패치.

사용법
    python RKern_v120_Timed_Dungeons_2018_KR.py 원본.zip 새파일.zip

원본은 보존한다. v120 Haste40과 다른 파일은 덮어쓰지 않는다.
각 변경은 0부터 시작하는 원본 줄 구간 [시작, 끝)과 대체 텍스트다.
Python 3.9 이상 표준 라이브러리만 사용한다.
"""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import argparse

ORIGINAL = "4551c583aa136c9ace520350b4aec0b376f67fc634b12a548ec7cf0b43571f99"

CHANGES = {
    "src/l1j/server/server/Controller/CForgottenIslandManager.java": (
        "dcb1cc95ba4c95c519b2c74060ec753761475bf24f652fa8dc053d5c9b82aa99",
        "fb17730fb78c50424bf94565db8b70c3e08de1a6babf10e198aad47972c2a8da",
        [
            (0, 1, '// 하이네 선착장과 메뉴에서 같은 개방 시간과 입장 조건을 사용한다.\n'),
            (3, 15, ''),
            (16, 19, 'import l1j.server.server.model.character.action.listener.CActionListenerDB;\nimport l1j.server.server.model.character.action.listener.npc.CNPCTravelAction;\nimport l1j.server.server.model.network.core.sc.packet.CSystemMessagePacket;\n'),
            (21, 27, '    private CForgottenIslandManager() {}\n'),
            (28, 52, '    public static void Enter(User pc) {\n        final var action = CActionListenerDB.getInstance().findListener(70086, "a");\n        if (!(action instanceof CNPCTravelAction route) || !route.hasFieldCycle() || !route.is_opened()) {\n            CSystemMessagePacket.send(pc, "잊혀진 섬은 일요일 08시부터 20시까지 입장할 수 있습니다.");\n            return;\n        }\n        route.to_action(pc, null);\n'),
            (53, 264, ''),
        ],
    ),
    "src/l1j/server/server/model/CDungeonEntrance.java": (
        "6aca4f5900412cf53ca06cbe8e0a1f29cc42423b77d9300fe5637fb47456c5e6",
        "2354f45f5b712a6f3be8bb4014fef7c0e4e8b9068c00debc6918f5e568a0d496",
        [
            (22, 23, '\t\tNONE, SHIP_FOR_PI, SHIP_FOR_HIDDENDOCK, SHIP_FOR_GLUDIN, SHIP_FOR_TI\n'),
            (57, 64, '\t\t\t\tif ((srcX == 32750 || srcX == 32751 || srcX == 32752) && srcY == 32874 && srcMapId == 445\n'),
            (114, 115, ''),
            (122, 123, ''),
        ],
    ),
    "src/l1j/server/server/model/CSetting.java": (
        "a86d571c412dd0ad38a296de1e6c351b4f7efc315bdb8cff5e6f87f86ec9e8e2",
        "737b77c644de1afbb62c998f8e0a78b2bb8ab82da753811d3edb3e0a69be5b4d",
        [
            (2, 2, '\nimport l1j.server.server.model.world.event.CFieldCycleManager;\n'),
            (124, 124, '        if (!CFieldCycleManager.AllowsMap(mapId)) return DEFAULT_RESTART;\n'),
        ],
    ),
    "src/l1j/server/server/model/Instance/User.java": (
        "06f59e00a68d0709a80b614907a6b460e817acf405ea3624a9c783e4367a05fa",
        "16e8858323a17f9687dbd66521141d5c7b48b3f9fd0aaf97de56d37b239280bb",
        [
            (2, 2, '\nimport l1j.server.server.model.world.event.CFieldCycleManager;\n'),
            (32, 33, ''),
            (1732, 1734, ''),
            (6190, 6190, '                && CFieldCycleManager.AllowsMap(map.getId())\n'),
            (6299, 6301, ''),
            (6857, 6859, ''),
        ],
    ),
    "src/l1j/server/server/model/character/action/listener/CActionListenerDB.java": (
        "4a11c7bf16589e43f16efd1a7bb151dd8f355779fb2175b77184965929c9f22a",
        "e0904cfd0bed42d954da716f8409ba143f841326d8abf206e25e630b9c4b74dc",
        [
            (49, 50, '            loadTeleporterActionListener(actions, definitions);\n'),
            (108, 109, '\tprivate HashMap<Integer, HashMap<String, ArrayList<IActionListener>>> loadTeleporterActionListener(HashMap<Integer, HashMap<String, ArrayList<IActionListener>>> listeners_2d, CFieldCycleManager.Definitions definitions) throws Exception {\n'),
            (123, 123, '\t\t\t\tdefinitions.addTowerRoute(teleporter);\n'),
        ],
    ),
    "src/l1j/server/server/model/character/action/listener/npc/CNPCTravelAction.java": (
        "bfd38e13b8a73d76c9ce3ba1fa786e29e949a38ffb4428c74d79d4330c2b089c",
        "6bdff1494b57a342e5bd40d3044d99f9244a254fa5f3eb7d17dc677c64433daa",
        [
            (67, 68, '        if (fieldCycle == null && !useCheckedEntry()) return super.consumeAndAct(pc, itemId, amount);\n'),
            (72, 72, '    // 오브와 잊섬 대기실 유료 이동도 착지 검증과 거래 실패 시 환불을 거친다.\n    private boolean useCheckedEntry() {\n        if (_teleport_map_id == null || _teleport_map_id.length == 0) return false;\n        return switch (_teleport_map_id[0]) {\n            case 15410, 15420, 15430, 15440, 1708, 1709, 1710, 1711, 1712 -> true;\n            default -> false;\n        };\n    }\n\n'),
            (73, 75, '        final Object token = fieldCycle == null ? null : fieldCycle.OpenToken();\n        if (fieldCycle != null && !fieldCycle.Accepts(token)) return result_un_opened(pc);\n'),
            (86, 87, '            if (fieldCycle != null) fieldCycle.OnArrival(pc, map, token);\n'),
            (102, 103, '        return listener instanceof CNPCTravelAction route && route.is_opened()\n'),
            (107, 108, '                && (route.fieldCycle != null ? route.fieldCycle.Accepts(token, mapId)\n                    : fieldCycle == null && route.useCheckedEntry());\n'),
        ],
    ),
    "src/l1j/server/server/model/character/teleport/CTeleportManager.java": (
        "51a6093bf73b0b0557059da85727c6976a721b39de1ab24ccc822ef90a376cf1",
        "06dcb4970a3c91bc27f0c40f0234637a5e9d4d50da4e79cc80b9a742393387bd",
        [
            (2, 2, '\nimport l1j.server.server.model.world.event.CFieldCycleManager;\n'),
            (59, 60, '        return map != null && (map.isInMap(x, y) || actor instanceof User pc && pc.isGm())\n                && (!(actor instanceof User) || CFieldCycleManager.AllowsMap(map.getId()));\n'),
            (110, 110, '            CFieldCycleManager.CheckArrival(pc);\n'),
        ],
    ),
    "src/l1j/server/server/model/item/function/CItemUse_TeleportBook.java": (
        "14b789720852aef27dcbe68c0533f91cbce5a7a489ce6db72f6b1fe1723ad8c1",
        "6d1188b277a02812e0052971f8eeece0b7e406caf0696bfd652296469ec8f931",
        [
            (2, 2, '\nimport l1j.server.server.model.world.event.CFieldCycleManager;\n'),
            (156, 156, '        if (CFieldCycleManager.IsTower(dest[2]) && !CFieldCycleManager.AllowsMap(dest[2])) {\n            CSystemMessagePacket.send(pc, "지배의 탑은 토요일 13시부터 일요일 01시까지 입장할 수 있습니다.");\n            return;\n        }\n'),
        ],
    ),
    "src/l1j/server/server/model/network/core/cs/packet/CNPCTemplateCmd.java": (
        "1fd14ad7426a448383d07fce704e0c9e1e1dfdaef699701b05aca8de92db133a",
        "a6d97180d75a79d379f4c7da768cd37e6e17a57f6cf555e96871331ef63c7caf",
        [
            (69, 70, '                case 1231231, 7320086 -> CTeleportHtmlCmd.forgottenIsland(pc, s, htmlid);\n'),
        ],
    ),
    "src/l1j/server/server/model/network/core/cs/packet/CTeleportHtmlCmd.java": (
        "2b90d08f0a7639ecbdd48946d5a7b2619c717baff1acc139e485d6c4533aeb30",
        "cb2f01148f2fc255f96fdd86645a9aa06b4108b98545328c80f46b20293daf85",
        [
            (359, 360, '\tstatic String forgottenIsland(User pc, String s, String htmlid) {\n'),
            (361, 369, '        CForgottenIslandManager.Enter(pc);\n'),
        ],
    ),
    "src/l1j/server/server/model/npc/action/CHtmlCommandHandler.java": (
        "bec605f53ce64f0cfba34a956a0b1d5a9cd502751b367f5a0a72b99cd749596a",
        "87f2b8c7002574915b8854b12f44577e34fdca6ee6ba2b988698aeec621a1df6",
        [
            (4, 5, 'import java.time.LocalDate;\nimport java.time.ZoneOffset;\n'),
            (8, 8, 'import l1j.server.server.Controller.CForgottenIslandManager;\n'),
            (84, 85, '        _actionMap.put("neiger01", pc -> { CForgottenIslandManager.Enter(pc); return false; });\n'),
            (140, 141, '        int day = LocalDate.now(ZoneOffset.ofHours(9)).getDayOfWeek().getValue() % 7 + 1;\n'),
            (153, 153, '        timeTable[day][0] = "일 08~20시";\n        for (int i = 2; i <= 5; i++) timeTable[day][i] = "상시";\n'),
        ],
    ),
    "src/l1j/server/server/model/npc/spawn/boss/CRespawnTimer.java": (
        "77bbb03159e1350fc8e23c46ffe2caf0fae769d1c82682e64f22d68836701d97",
        "974be6ebff72927ee8f03a2ce02add493e058c4594a6513ac2ea2523cf033939",
        [
            (2, 2, '\nimport l1j.server.server.model.world.event.CFieldCycleManager;\n'),
            (228, 228, '                    // 닫힌 동안의 지배 보스는 실패 재시도 없이 다음 회차로 넘긴다.\n                    if (CFieldCycleManager.IsTower(definition.getMap())\n                            && (!CFieldCycleManager.TowerOpenAt(entry.slot())\n                                || !CFieldCycleManager.TowerOpenAt(now))) return true;\n'),
        ],
    ),
    "src/l1j/server/server/model/world/event/CFieldCycleManager.java": (
        "ddf92ca533012ffad0e3e76127b173c13ce95f53ad38ea763e51f0df9847e272",
        "0cc2ff8161b8260007cd8109f7075f9d36c0d60a77ff790794d867239aac92ee",
        [
            (3, 3, 'import java.time.LocalTime;\nimport java.time.ZoneOffset;\n'),
            (21, 21, '    private static final short[] TOWER_MAPS = {\n            12852, 12853, 12854, 12855, 12856, 12857, 12858, 12859, 12860, 12861, 12862};\n    // TimePeriodInfo에서 일요일은 bit 0, 토요일은 bit 6이다.\n    private static final TimePeriodInfo TOWER = new TimePeriodInfo(1 << 6, LocalTime.of(13, 0),\n            12L * 3_600_000, "지배의 탑이 열렸습니다. 일요일 01시에 종료됩니다.", "지배의 탑이 닫혔습니다.");\n\n    public static boolean IsTower(int mapId) {\n        return mapId >= 12852 && mapId <= 12862;\n    }\n\n    public static boolean TowerOpenAt(long now) {\n        return TOWER.windowAt(now, ZoneOffset.ofHours(9)).contains(now);\n    }\n\n    public static boolean AllowsMap(int mapId) {\n        final String id;\n        if (IsTower(mapId)) id = "field:12852";\n        else if (mapId >= 1708 && mapId <= 1712) id = "field:1710";\n        else return true;\n        return CEventManager.getInstance().GetEvent(id) instanceof CFieldCycle cycle && cycle.IsOpenOn(mapId);\n    }\n\n    public static void CheckArrival(User pc) {\n        final var map = pc.getMap();\n        if (map != null && !AllowsMap(map.getId())) CFieldReturnAction.Request(map);\n    }\n\n'),
            (30, 30, '        switch (npcId) {\n            case 7320177, 7320179, 7320181, 7320183, 7320190, 8400, 8500, 8600, 91500125 -> { return true; }\n            case 70086 -> { return false; }\n        }\n'),
            (62, 62, '        public void addTowerRoute(CNPCTravelAction route) {\n            final short[] ids = route.get_teleport_map_id();\n            if (ids != null && ids.length != 0 && IsTower(ids[0]))\n                fields.computeIfAbsent(TOWER_MAPS[0], ignored -> new ArrayList<>()).add(new Route(route, TOWER));\n        }\n\n'),
            (64, 65, '                final short[] maps = primaryMap == TOWER_MAPS[0] ? TOWER_MAPS : mapsFor(routes);\n'),
            (67, 68, '                        primaryMap == TOWER_MAPS[0] ? "지배의 탑" : routes.getFirst().listener().get_destination_name(), periods);\n'),
        ],
    ),
    "src/l1j/server/server/model/world/event/CFieldReturnAction.java": (
        "5ef79a6b863cd377d929e45279931a29dc2d5e7ef0c78586fd4c3135031b19d4",
        "98909de647f031b39a53fa237d67b2d93424379495512cef65f37a18b6caa18b",
        [
            (9, 10, ''),
            (84, 86, '                if (pc.getMap() != source || session == null || !session.isCurrentCharacter(pc)) continue;\n'),
            (98, 103, ''),
            (138, 139, '                    || pc.get_teleport() || pc.isItemTransferBusy()) return;\n'),
        ],
    ),
    "src/l1j/server/server/model/world/event/CWorldEventManager.java": (
        "d6f5da9187a8aa082f8309dac0624cf7804f2ec20625cc4dbccc6b0ba9bfa97b",
        "e5d5df171a959aac7d31fe4c7ced05a986e346999d8d074f3e4965eb8fdde9aa",
        [
            (4, 5, ''),
            (31, 32, ''),
        ],
    ),
    "src/script/definitions/act_listener_npc_dungeon_telepeorter.tsv": (
        "b15ad95b13f55b862f499f2409b0757587b0176fdda9152e9b08e2620c21ef4a",
        "550f331de61124b03a38bbbe0b24111772519e3580783ce39a1fbf17aa662e1b",
        [
            (4, 5, ''),
            (7, 8, '594401\tteleport giranD\t기감테스트\t1\n'),
            (9, 10, '7000076\tA\t기란 감옥\t1\n'),
            (13, 17, ''),
        ],
    ),
    "src/script/definitions/act_listener_npc_teleporter.tsv": (
        "d1de8473444947a7a0034c5df7066fd4dc5e552c2312315bd640712a179b7fcb",
        "8233e9bb22669f42c9a89c5a7efeb2739150b04cafab37193455e41662622be7",
        [
            (9, 10, '70086\ta\t잊혀진 섬\t32785\t32762\t1710,1709,1708,1711,1712\t3\n'),
        ],
    ),
    "src/script/definitions/act_listener_npc_time_teleporter.tsv": (
        "4ed8d4601ebc81409645a61934a7ee35f406a17bb150c8367663913626231777",
        "410627dcdb645e5ab82ba0b6de54cf767597c381737093405d4ad3ea60d5c6e2",
        [
            (3, 24, '70086\ta\t1\t8\t0\t0\t분\t720\t\\\\aH "잊혀진 섬"(으)로 가는 길이 열렸습니다.\t\\\\aH "잊혀진 섬"(으)로 가는 길이 닫혔습니다.\n'),
            (38, 122, ''),
            (136, 220, ''),
        ],
    ),
    "src/script/definitions/dungeon.tsv": (
        "e8ec9dfc1ce01eefd077dff937a20c44ea133de0ce0a4c3ea0afbfdd29bad3db",
        "062213b6625dddeb25bfa9a38d259eace742d4f40612b018e055118514c974cd",
        [
            (1215, 1216, '32732\t32796\t84\t33425\t33501\t4\t0\tHeine행의 배->FI선착장\n'),
            (1227, 1228, '32733\t32796\t84\t33425\t33501\t4\t0\tHeine행의 배->FI선착장\n'),
            (1238, 1239, '32734\t32796\t84\t33425\t33501\t4\t0\tHeine행의 배->FI선착장\n'),
            (1254, 1255, '32735\t32796\t84\t33425\t33501\t4\t0\tHeine행의 배->FI선착장\n'),
            (1783, 1784, ''),
            (1788, 1789, ''),
            (1793, 1794, ''),
            (2832, 2836, ''),
        ],
    ),
    "src/script/definitions/dungeon_time_information.tsv": (
        "4abea321ac84baad824f79facc55cf088c0d1ab6ed88a54edb228372e7aaab48",
        "a889e0fc56eeed69996aa2e66fc24cae4aa924132d0d70b05ae0502e2c86e804",
        [
            (3, 4, '1\t기감\t53,54,15403,15404\ttrue\ttrue\t1\t기란 감옥/지배의 결계\t7200\n'),
        ],
    ),
    "src/script/definitions/npc.tsv": (
        "641e443d841651e35cd9490137d5bb10eeabacc5143e972d6e983a6f0b7145b6",
        "46b03b89667e86de592ab1964aa96e836c9ed961642632ff703e8add803f9620",
        [
            (1704, 1705, '70086\t\\\\fY잊혀진 섬\t\\\\fY잊혀진 섬\t\tCShopKeeper\t11439\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (3316, 3317, '1231231\t선착장 관리인 이스발\t선착장 관리인^이스발 (일 08~20시)\t잊혀진 섬\tCShopKeeper\t1511\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (3853, 3854, '7320086\t잊혀진 섬 관리인\t잊혀진 섬^일 08~20시\t잊혀진 섬\tCShopKeeper\t1148\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (3990, 3991, '7320177\t\\\\fY풍룡의 둥지\t\\\\fY풍룡의 둥지\t\tCShopKeeper\t11439\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (3993, 3994, '7320179\t\\\\fY오렌의 설벽\t\\\\fY오렌의 설벽\t\tCShopKeeper\t11439\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (3997, 3998, '7320183\t\\\\fY화룡의 둥지\t\\\\fY화룡의 둥지\t\tCShopKeeper\t11439\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
            (4529, 4530, '7320190\t\\\\fY용의 계곡\t\\\\fY용의 계곡\t\tCShopKeeper\t11439\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t\t0\t0\t0\tnone\t0\t0\t0\t0\t0\t0\t\t0\t-1\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t0\t0\t0\t0\t0\t0\t0\t0\t-1\t-1\t0\t100\t100\t100\t100\n'),
        ],
    ),
    "src/script/definitions/spawnlist_npc.tsv": (
        "e27317c80e9ddb5c41449c510786b78e981120ea1b8ab164120bbe3fd504b888",
        "29deb3f1a87cb09028f0c77a7c015ef8e1661d3fad2d0195c534d961267c9da1",
        [
            (2631, 2631, '2100107821\t하이네 선착장 관리인 이스발\t1\t1231231\t33424\t33500\t0\t0\t4\t0\t4\t0\n'),
        ],
    ),
    "src/script/definitions/spawnlist_npc.tsv.next-id": (
        "5c5dc5567574acaa1ebd9dfdd4cad97c347e31c1acf4edd834e5fc43c6466b53",
        "b6b6b58b8017f587440f1c3f3c514b35b9322d3a4bd93d06fd5855b0804c158b",
        [
            (0, 1, '2100107822\n'),
        ],
    ),
}


def patch(name, data):
    before, after, edits = CHANGES[name]
    if sha256(data).hexdigest() != before:
        raise ValueError("패치 대상 파일 불일치 " + name)
    lines = data.decode("utf-8").splitlines(keepends=True)
    for first, end, replacement in reversed(edits):
        lines[first:end] = [replacement]
    result = "".join(lines).encode("utf-8")
    if sha256(result).hexdigest() != after:
        raise ValueError("수정 결과 불일치 " + name)
    return result


def build(source, target):
    if sha256(source.read_bytes()).hexdigest() != ORIGINAL:
        raise ValueError("RKern_P2_Haste40_v120_FULL_SRC 원본 ZIP과 일치하지 않습니다.")
    with ZipFile(source) as old:
        names = old.namelist()
        if len(set(names)) != len(names) or not CHANGES.keys() <= set(names):
            raise ValueError("원본 파일 구성이 다릅니다.")
        replacements = {name: patch(name, old.read(name)) for name in CHANGES}
        with target.open("xb") as stream:
            try:
                with ZipFile(stream, "w", compression=ZIP_DEFLATED) as new:
                    for entry in old.infolist():
                        name = entry.filename
                        content = replacements[name] if name in replacements else old.read(name)
                        new.writestr(name, content)
            except BaseException:
                stream.close()
                target.unlink()
                raise
    print(f"{len(replacements)}개 파일 수정 완료. 새 ZIP은 {target}입니다.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    build(args.source, args.target)
