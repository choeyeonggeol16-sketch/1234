package l1j.server.server.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import l1j.server.Config;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.arena.stadium.StadiumManager;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;

/** Opt-in party notices. Only the requester receives output. Invitations stay with the existing party commands. */
public final class CPartyRoomRegistry {
    private static final CPartyRoomRegistry INSTANCE = new CPartyRoomRegistry(System::nanoTime);
    private static final long TTL = TimeUnit.MINUTES.toNanos(10);
    private static final int MAX_TITLE = 40;
    private static final String HELP = ".파티모집 최소레벨 최대레벨 제목 (예: .파티모집 40 60 용의 계곡)";
    private static final String FIND = ".파티찾기 [전체] [페이지] [검색어] (기본은 내 레벨)";
    private final LinkedHashMap<Integer, CPartyRoomInfo> rooms = new LinkedHashMap<>();
    private final LongSupplier clock;

    public static CPartyRoomRegistry inst() { return INSTANCE; }

    CPartyRoomRegistry(LongSupplier clock) { this.clock = clock; }

    static boolean validText(String text) {
        if (text.isBlank() || text.length() > MAX_TITLE) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\\' || Character.isISOControl(ch) || Character.isSurrogate(ch)) return false;
            switch (Character.getType(ch)) {
                case Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> { return false; }
            }
        }
        return true;
    }

    private static boolean online(CWorld world, L1PcInstance pc) {
        final var socket = pc.getNetConnection();
        return socket != null && socket.isCurrentCharacter(pc) && !pc.isLogoutStarted()
                && pc.getOnlineStatus() == 1 && world.isOnlinePlayer(pc);
    }

    private static boolean canPost(CWorld world, L1PcInstance pc) {
        if (!CCreatureSkillMod.CanChat(pc)) return false;
        if (pc.isGm()) return true;
        final int mapId = pc.getMapId();
        return BuilderCmdHandler.일반채팅 && BuilderCmdHandler.전체채팅 && world.isWorldChatElabled()
                && pc.getLevel() >= Config.GLOBAL_CHAT_LEVEL && pc.get_food() > 12
                && !pc.isGhost() && !pc.is_combat_field() && mapId != 631 && mapId != 5153
                && !StadiumManager.getInstance().is_on_stadium(mapId);
    }

    public void Recruit(L1PcInstance pc, String param) {
        final CWorld world = CWorld.getInstance();
        if (!online(world, pc)) return;
        if (param.equals("취소")) {
            pc.sendPackets(Unregister(pc) ? "파티 모집을 취소했습니다." : "등록한 파티 모집 글이 없습니다.");
            return;
        }
        if (param.isEmpty()) {
            pc.sendPackets(HELP);
            pc.sendPackets("10분간 게시됩니다. .파티모집 갱신 / .파티모집 취소");
            return;
        }
        if (!canPost(world, pc)) {
            pc.sendPackets("현재 전체 채팅을 사용할 수 없어 모집 글을 등록할 수 없습니다.");
            return;
        }
        final int session = pc.getSessionStamp();
        final long smartId = world.smartIdOf(pc);
        final CPartyRoomInfo previous;
        final boolean refresh = param.equals("갱신");
        final int min, max;
        final String title;
        if (refresh) {
            synchronized (rooms) {
                expire(clock.getAsLong());
                previous = rooms.get(pc.getId());
            }
            if (previous == null || !previous.IsMaster(world, pc)) {
                pc.sendPackets("갱신할 파티 모집 글이 없습니다.");
                return;
            }
            min = previous.minLevel();
            max = previous.maxLevel();
            title = previous.title();
        } else {
            previous = null;
            final String[] parts = param.split(" ", 3);
            if (parts.length != 3) {
                pc.sendPackets(HELP);
                return;
            }
            try {
                min = Integer.parseInt(parts[0]);
                max = Integer.parseInt(parts[1]);
            } catch (NumberFormatException invalid) {
                pc.sendPackets(HELP);
                return;
            }
            if (min < 1 || min > max || max > ExpTable.MAX_LEVEL) {
                pc.sendPackets("모집 레벨은 1~" + ExpTable.MAX_LEVEL + " 범위에서 낮은 순서로 입력하세요.");
                return;
            }
            title = parts[2].strip();
            if (!validText(title)) {
                pc.sendPackets("제목은 제어 문자 없이 1~" + MAX_TITLE + "자로 입력하세요.");
                return;
            }
        }
        if (!pc.isGm()) pc.checkChatInterval();
        if (!CCreatureSkillMod.CanChat(pc)) return;
        final String result;
        synchronized (rooms) {
            final long now = clock.getAsLong();
            expire(now);
            if (world.findObjectBySmartId(smartId) != pc || pc.getSessionStamp() != session || !online(world, pc))
                return;
            final CPartyRoomInfo current = rooms.get(pc.getId());
            final CParty party = pc.getParty();
            final int members = CPartyRoomInfo.MemberCount(pc, party, refresh ? previous.partyId() : 0);
            if (refresh && current != previous) {
                result = "모집 글이 변경되었거나 만료되었습니다.";
            } else if (members == 0 || members >= Config.MAX_PT) {
                rooms.remove(pc.getId());
                result = "혼자이거나 빈자리가 있는 파티의 파티장만 모집할 수 있습니다.";
            } else {
                final boolean update = current != null && current.IsMaster(world, pc);
                rooms.putLast(pc.getId(), new CPartyRoomInfo(pc.getId(), smartId, session, min, max,
                        title, party == null ? 0 : party.GetLootIdentity(), now + TTL));
                result = update ? "파티 모집 글을 갱신했습니다. (10분)" : "파티 모집 글을 등록했습니다. (10분)";
            }
        }
        pc.sendPackets(result);
    }

    /** A delayed logout must not erase a replacement character's new post. */
    public boolean Unregister(L1PcInstance pc) {
        synchronized (rooms) {
            expire(clock.getAsLong());
            final CPartyRoomInfo room = rooms.get(pc.getId());
            if (room == null) return false;
            final CWorldObject owner = CWorld.getInstance().findObjectBySmartId(room.smartId());
            if (owner != null && owner != pc) return false;
            rooms.remove(pc.getId());
            return true;
        }
    }

    // All notices have the same lifetime and updates move to the end. Expiry requires no per-user timers.
    private void expire(long now) {
        while (!rooms.isEmpty() && now - rooms.firstEntry().getValue().expiresAt() >= 0) {
            rooms.pollFirstEntry();
        }
    }

    private void retire(CPartyRoomInfo room) {
        synchronized (rooms) {
            if (rooms.get(room.masterId()) == room) rooms.remove(room.masterId());
        }
    }

    public void List(L1PcInstance pc, String param) {
        final CWorld world = CWorld.getInstance();
        if (!online(world, pc)) return;
        final var filter = CPartyRoomListFilter.parse(param, pc.getLevel());
        if (filter == null) {
            pc.sendPackets(FIND);
            return;
        }
        final CPartyRoomInfo[] snapshot;
        synchronized (rooms) {
            expire(clock.getAsLong());
            snapshot = rooms.reversed().values().toArray(CPartyRoomInfo[]::new);
        }
        final int limit = CPartyRoomListFilter.MAX_LIST_COUNT;
        final var lines = new ArrayList<String>(limit);
        int matches = 0;
        for (CPartyRoomInfo room : snapshot) {
            if (!(world.findObjectBySmartId(room.smartId()) instanceof L1PcInstance owner)
                    || owner.getSessionStamp() != room.session() || !online(world, owner)) {
                retire(room);
                continue;
            }
            final int size = CPartyRoomInfo.MemberCount(owner, owner.getParty(), room.partyId());
            if (size == 0 || size >= Config.MAX_PT) {
                retire(room);
                continue;
            }
            final String name = owner.getName();
            if (!filter.IsFilteredCondition(room, name) || !canPost(world, owner)
                    || pc.IsInBlockList(L1ExcludingList.CHAT, room.masterId(), name)) continue;
            if (filter.IsInPage(matches++)) {
                lines.add("[Lv." + room.minLevel() + "~" + room.maxLevel() + "] " + name + " ("
                        + size + "/" + Config.MAX_PT + ") " + room.title());
            }
        }
        final int pages = (matches + limit - 1) / limit;
        if (lines.isEmpty()) {
            pc.sendPackets(matches == 0 ? "조건에 맞는 파티 모집 글이 없습니다." : "마지막 페이지는 " + pages + "입니다.");
            pc.sendPackets(FIND);
            return;
        }
        pc.sendPackets("[파티찾기 " + filter.page() + "/" + pages + "] 모집자에게 귓속말로 문의하세요.");
        for (String line : lines) pc.sendPackets(line);
    }
}
