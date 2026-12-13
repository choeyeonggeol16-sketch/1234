package l1j.server.server.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.drop.CContributeData;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_Party;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_PARTY_MEMBER_LIST;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_PARTY_MEMBER_LIST_CHANGE;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_PARTY_MEMBER_MARK_CHANGE_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_PARTY_MEMBER_STATUS;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_PARTY_SYNC_PERIODIC_INFO;
import l1j.server.server.shared.GameRandom;

public class CParty {

    private static final Logger _log = Logger.getLogger(CParty.class.getName());

    private static final Object MEMBERSHIP = new Object();
    private static final Roster EMPTY = new Roster(new Slot[0], null);

    private static final class Slot {
        final User player;
        final int session;
        volatile int mark;

        Slot(User player) {
            this.player = player;
            session = player.getSessionStamp();
        }
    }

    /** Stable membership and session slots for one award, even if a member leaves and rejoins. */
    public static final class Roster implements IntUnaryOperator {
        public int GetMemberCount() { return players.length; }
        public boolean IsMember(User player) { return indexOf(player) >= 0; }
        public User GetLeader() { return leader; }

        final Slot[] slots;
        final User[] players;
        final User leader;
        final List<User> view;

        Roster(Slot[] slots, User leader) {
            this.slots = slots;
            this.leader = leader;
            players = new User[slots.length];
            for (int i = 0; i < slots.length; i++) players[i] = slots[i].player;
            // List.of stores at most two elements inline. For larger groups
            // use a read-only view over the private, never-mutated array.
            view = players.length <= 2 ? List.of(players)
                    : Collections.unmodifiableList(Arrays.asList(players));
        }

        // A leader change publishes a new identity for outstanding operations,
        // but the member order, sessions and mark slots stay the same.
        private Roster(Roster current, User leader) {
            this.leader = leader;
            slots = current.slots;
            players = current.players;
            view = current.view;
        }

        int indexOf(User player) {
            for (int i = 0; i < players.length; i++) if (players[i] == player) return i;
            return -1;
        }

        boolean hasId(int id) {
            for (User player : players) if (player.getId() == id) return true;
            return false;
        }

        int mark(User player) {
            int index = indexOf(player);
            return index < 0 ? 0 : slots[index].mark;
        }

        public int applyAsInt(int index) { return slots[index].mark; }
    }

    private volatile Roster roster = EMPTY;
    // The mode belongs to the group. A handover must not read the successor's
    // default mode or a previous party's invitation preference.
    private volatile int m_ItemRoutingType;

    public int GetRoutingType() { return m_ItemRoutingType; }

    private void SetRoutingType(int type) { m_ItemRoutingType = type; }

    /** Only the current leader's explicit clan-party command may switch a live party. */
    public void SetRoutingType(User requester, int type) {
        synchronized (MEMBERSHIP) {
            if (requester != null && requester == roster.leader && stillMember(roster, requester))
                SetRoutingType(type);
        }
    }

    private long lootCursor;
    private static final AtomicLong LOOT_IDENTITIES = new AtomicLong();
    private final long lootIdentity = LOOT_IDENTITIES.incrementAndGet();
    public final long GetLootIdentity() { return lootIdentity; }

    public synchronized int NextLootIndex(int size) {
        if (size <= 1) return 0;
        return (int) Math.floorMod(lootCursor++, (long) size);
    }

    private synchronized void ResetLootIndex() { lootCursor = 0L; }

    // ─────────────────────────────────────────────
    // helpers
    // ─────────────────────────────────────────────
    private static boolean ok(User pc) {
        return pc != null && pc.getNetConnection() != null;
    }

    public void broadcastRaw(byte[] data) {
        final Roster snapshot = roster;
        if (snapshot.players.length == 0) return;
        try (var shared = CSharedBroadcast.openRaw(data)) {
            if (shared == null) return;
            for (int i = 0; i < snapshot.players.length; i++)
                if (stillMember(snapshot, i)) CSharedBroadcast.sendRecipientBestEffort(shared, snapshot.players[i]);
        }
    }

    private void broadcastSnapshot(Roster snapshot, byte[] data) {
        if (snapshot.players.length == 0) return;
        try (var shared = CSharedBroadcast.openOwnedRaw(data)) {
            if (shared == null) return;
            for (int i = 0; i < snapshot.players.length; i++)
                if (stillMember(snapshot, i)) CSharedBroadcast.sendRecipientBestEffort(shared, snapshot.players[i]);
        }
    }

    private void sendPartyListTo(User target, Roster snapshot) {
        if (!ok(target) || !stillMember(snapshot, target)) return;
        try (var shared = CSharedBroadcast.openOwnedRaw(SC_PARTY_MEMBER_LIST.encodeConnectedMembers(
                snapshot.leader != null ? snapshot.leader.getName() : "", snapshot.players, snapshot))) {
            if (stillMember(snapshot, target)) CSharedBroadcast.sendRecipient(shared, target);
        }
    }

    private boolean stillMember(Roster snapshot, User player) {
        return stillMember(snapshot, snapshot.indexOf(player));
    }

    private boolean stillMember(Roster snapshot, int index) {
        if (index < 0) return false;
        final Slot slot = snapshot.slots[index];
        final User player = slot.player;
        if (player.getParty() != this || player.isLogoutStarted()) return false;
        // Read the live roster for every recipient. Handovers share the slots,
        // while a departure may shift a survivor or replace a rejoining member.
        final Roster current = roster;
        if (current.slots != snapshot.slots) {
            final int now = current.indexOf(player);
            if (now < 0 || current.slots[now] != slot) return false;
        }
        return player.getSessionStamp() == slot.session;
    }

    /** 탈퇴자/해산자 UI 완전 정리 — out_user + 빈 LIST (피바/HP바 잔존 방지) */
    private void clearPartyUIForLeaver(User leaver, CAsyncSendConstBuffer outUser) {
        if (!ok(leaver)) return;
        CSharedBroadcast.sendRecipient(outUser, leaver);
        try (var empty = CSharedBroadcast.openOwnedRaw(SC_PARTY_MEMBER_LIST.encodeEmpty())) {
            CSharedBroadcast.sendRecipient(empty, leaver);
        }
    }

    // ─────────────────────────────────────────────
    // party ops
    // ─────────────────────────────────────────────
    public void addMember(User pc) { tryAddMember(pc); }

    public boolean tryAddMember(User pc) {
        Objects.requireNonNull(pc);
        if (pc.getAutoHunt()) {
            pc.sendPackets("자동사냥 중에는 파티에 참가할 수 없습니다.");
            return false;
        }
        Roster added = null;
        synchronized (MEMBERSHIP) {
            final Roster current = roster;
            if (pc.getParty() == null && !pc.isLogoutStarted() && !current.hasId(pc.getId())
                    && (current.players.length < Config.MAX_PT || current.leader != null && current.leader.isGm()))
                added = append(current, pc);
        }
        if (added == null) SC_ServerMessage.send(pc, 417);
        else joined(pc, added);
        return added != null;
    }

    /** Publish a new inviter/replier pair together. An existing party keeps its leader and quota. */
    public static CParty acceptInvite(User inviter, User replier, int partyType) {
        if (inviter.getId() == replier.getId() || inviter.getAutoHunt() || replier.getAutoHunt()) return null;
        final CParty party;
        final Roster added;
        final boolean created;
        synchronized (MEMBERSHIP) {
            if (inviter.isLogoutStarted() || replier.isLogoutStarted() || replier.getParty() != null) return null;
            CParty existing = inviter.getParty();
            created = existing == null;
            if (created) {
                if (Config.MAX_PT < 2 && !inviter.isGm()) return null;
                party = new CParty();
                added = new Roster(new Slot[] {new Slot(inviter), new Slot(replier)}, inviter);
                party.SetRoutingType(partyType);
                final int previousType = inviter.getPartyType();
                inviter.setPartyType(partyType);
                inviter.setParty(party);
                replier.setParty(party);
                // Logout can miss a not-yet-published party on either player.
                // Once both references are visible, any later leave serializes
                // on MEMBERSHIP and will observe the completed roster.
                if (inviter.isLogoutStarted() || replier.isLogoutStarted()) {
                    inviter.setParty(null);
                    replier.setParty(null);
                    inviter.setPartyType(previousType);
                    return null;
                }
                party.roster = added;
            } else {
                party = existing;
                Roster current = party.roster;
                if (current.leader != inviter || current.hasId(replier.getId())
                        || (current.players.length >= Config.MAX_PT && !inviter.isGm())) return null;
                added = party.append(current, replier);
            }
        }
        party.joined(replier, added);
        return party;
    }

    private Roster append(Roster current, User pc) {
        Slot[] slots = Arrays.copyOf(current.slots, current.slots.length + 1);
        slots[current.slots.length] = new Slot(pc);
        Roster added = new Roster(slots, current.leader == null ? pc : current.leader);
        pc.setParty(this);
        roster = added;
        return added;
    }

    /** The immutable slot distinguishes leaving and rejoining the same party. */
    public Object GetAuraMembership(User pc) {
        final Roster current = roster;
        if (current.slots.length < 2 || pc.getParty() != this || pc.isLogoutStarted()) return null;
        final int index = current.indexOf(pc);
        if (index < 0) return null;
        final Slot slot = current.slots[index];
        return slot.session == pc.getSessionStamp() ? slot : null;
    }

    private void joined(User pc, Roster added) {
        if (pc.isLogoutStarted()) {
            leaveMember(pc);
            return;
        }
        if (added.players.length <= 1) return;
        final int joinedIndex = added.indexOf(pc);
        if (!stillMember(added, joinedIndex)) return;
        SC_PARTY_MEMBER_LIST.sendMembers(pc, added.leader.getName(), added.players, added);
        if (added.players.length == 2) {
            sendPartyListTo(added.players[0], added);
            return;
        }
        try (var shared = CSharedBroadcast.openOwnedRaw(SC_PARTY_MEMBER_LIST_CHANGE.encodeNewMember(pc, 0))) {
            for (int i = 0; i < added.players.length; i++)
                if (i != joinedIndex && stillMember(added, i) && stillMember(added, joinedIndex))
                    CSharedBroadcast.sendRecipient(shared, added.players[i]);
        }
    }

    private static boolean detached(Slot member) {
        return member.player.getParty() == null && member.player.getSessionStamp() == member.session;
    }

    private static void cleanupEffects(Slot member) {
        if (!detached(member)) return;
        var pc = member.player;
        CSkillEffect_p_aura.OnPartyLeft(pc);
        if (pc._CubeEffect && detached(member)) {
            if (pc.hasSkillEffect(CSkillId.CUBE_AVATAR)) pc.removeSkillEffect(CSkillId.CUBE_AVATAR);
            if (pc.hasSkillEffect(CSkillId.CUBE_RICH)) pc.removeSkillEffect(CSkillId.CUBE_RICH);
            if (pc.hasSkillEffect(CSkillId.CUBE_GOLEM)) pc.removeSkillEffect(CSkillId.CUBE_GOLEM);
            if (pc.hasSkillEffect(CSkillId.CUBE_OGRE)) pc.removeSkillEffect(CSkillId.CUBE_OGRE);
            pc._CubeEffect = false;
        }
    }

    public boolean isVacancy() { return roster.players.length < Config.MAX_PT; }

    public int getVacancy() { return Config.MAX_PT - roster.players.length; }

    public boolean isMember(User pc) { return roster.indexOf(pc) >= 0; }

    public User getLeader() { return roster.leader; }

    public boolean isLeader(User pc) { return pc != null && roster.leader == pc; }

    public boolean isAutoDivision(User pc) {
        int type = GetRoutingType();
        return type == 1 || type == 4;
    }

    public String getMembersNameList() {
        StringBuilder names = new StringBuilder();
        for (User pc : roster.players) names.append(pc.getName()).append(' ');
        return names.toString();
    }

    public void refresh(User pc) {
        final int partyColor = isLeader(pc) ? 2 : 1;
        try (var shared = new CAsyncSendConstBuffer(
                SC_Party.nativeNameColorWriter(pc.getId(), partyColor), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (User member : roster.players) {
                if (member == null || pc.getId() == member.getId()) continue;
                CSharedBroadcast.sendRecipient(shared, member);
            }
        }
    }

    public void memberDie(User pc) {// 파티원 죽었을 때 — 상태갱신 (0x0339)
        refreshPartyMemberStatus(pc);
    }

    public void broadcastPartyList() {
        // LIST는 "소속되었습니다" 멘트 트리거 → 주기동기화로 대체
        refreshPartyList();
    }

    public void refreshPartyList() {
        final Roster snapshot = roster;
        if (snapshot.players.length == 0) return;
        broadcastSnapshot(snapshot, SC_PARTY_SYNC_PERIODIC_INFO.encodeConnectedMembers(snapshot.players, snapshot));
    }

    public void handshakePartyMemberStatus(User pc1, User pc2) {
        if (!ok(pc1) || !ok(pc2)) return;
        SC_PARTY_MEMBER_STATUS.sendFrom(pc2, pc1, roster.mark(pc1), true);
        SC_PARTY_MEMBER_STATUS.sendFrom(pc1, pc2, roster.mark(pc2), true);
    }

    public void refreshPartyMemberStatus(User pc) {
        final Roster snapshot = roster;
        if (!ok(pc)) return;
        final int index = snapshot.indexOf(pc);
        if (!stillMember(snapshot, index)) return;
        broadcastSnapshot(snapshot, SC_PARTY_MEMBER_STATUS.encodeFrom(pc, snapshot.applyAsInt(index), true));
    }

    public void passLeader(User requester, User pc) {
        HandOverMaster(requester, pc);
    }

    public void HandOverMaster(User requester, User pc) {
        final Roster changed;
        synchronized (MEMBERSHIP) {
            Roster current = roster;
            if (requester != current.leader || pc == null || current.indexOf(pc) < 0) return;
            roster = changed = new Roster(current, pc);
        }
        if (roster == changed) {
            broadcastSnapshot(changed, SC_PARTY_MEMBER_LIST_CHANGE.encodeLeaderChange(pc.getName()));
            refreshPartyList();
        }
    }

    public void leaveMember(User pc) { leave(pc, true, false); }

    public void kickMember(User pc) { leave(pc, false, true); }

    protected final void leave(User pc, boolean dissolveIfLeader, boolean kick) {
        final Roster previous;
        final Roster remaining;
        final Slot leaver;
        synchronized (MEMBERSHIP) {
            previous = roster;
            int index = previous.indexOf(pc);
            if (pc == null || index < 0) return;
            leaver = previous.slots[index];
            if ((dissolveIfLeader && previous.leader == pc) || previous.players.length == 2) {
                for (User player : previous.players)
                    if (player.getParty() == this) player.setParty(null);
                roster = remaining = EMPTY;
                ResetLootIndex();
            } else {
                Slot[] slots = new Slot[previous.slots.length - 1];
                System.arraycopy(previous.slots, 0, slots, 0, index);
                System.arraycopy(previous.slots, index + 1, slots, index, slots.length - index);
                remaining = slots.length == 0 ? EMPTY
                        : new Roster(slots, previous.leader == pc ? slots[0].player : previous.leader);
                if (pc.getParty() == this) pc.setParty(null);
                roster = remaining;
            }
        }
        if (remaining == EMPTY && previous.players.length > 1) {
            try (var shared = new CAsyncSendConstBuffer(
                    SC_ServerMessage.nativeWriter(418), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                for (Slot member : previous.slots) {
                    try {
                        cleanupEffects(member);
                        if (!detached(member) || !ok(member.player)) continue;
                        try (var out = CSharedBroadcast.openOwnedRaw(
                                SC_PARTY_MEMBER_LIST_CHANGE.encodeOutUser(member.player.getName()))) {
                            clearPartyUIForLeaver(member.player, out);
                        }
                        if (detached(member)) CSharedBroadcast.sendRecipientBestEffort(shared, member.player);
                    } catch (RuntimeException failure) {
                        _log.log(Level.WARNING, "Could not clear party UI for " + member.player.getId(), failure);
                    }
                }
            }
        } else {
            cleanupEffects(leaver);
            try (var out = CSharedBroadcast.openOwnedRaw(SC_PARTY_MEMBER_LIST_CHANGE.encodeOutUser(pc.getName()))) {
                for (int i = 0; i < remaining.players.length; i++)
                    if (stillMember(remaining, i)) CSharedBroadcast.sendRecipient(out, remaining.players[i]);
                if (detached(leaver)) clearPartyUIForLeaver(pc, out);
            }
            if (remaining.leader != null && previous.leader != remaining.leader && roster == remaining)
                broadcastSnapshot(remaining, SC_PARTY_MEMBER_LIST_CHANGE.encodeLeaderChange(remaining.leader.getName()));
            try (var shared = new CAsyncSendConstBuffer(
                    SC_ServerMessage.nativeWriter(420, pc.getName()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                for (int i = 0; i < remaining.players.length; i++)
                    if (stillMember(remaining, i)) CSharedBroadcast.sendRecipientBestEffort(shared, remaining.players[i]);
                if (!kick && detached(leaver)) CSharedBroadcast.sendRecipientBestEffort(shared, pc);
            }
            if (kick && detached(leaver)) SC_ServerMessage.send(pc, 419);
        }
        if (kick && detached(leaver)) SC_ServerMessage.send(pc, 419);
    }

    public User[] getMembers() { return roster.players.clone(); }

    public int getNumOfMembers() { return roster.players.length; }

    public List<User> getList() { return roster.view; }

    public Roster GetAllMember() { return roster; }

    /** Keep the existing screen rule. An off-screen contributor still belongs to the party pool. */
    public int GetAllMemberWhoCanGetExpSp(Roster snapshot, User viewer, User[] output) {
        if (!stillMember(snapshot, viewer)) return 0;
        int count = 0;
        // Subclasses may supply a different per-member eligibility rule.
        final boolean standard = getClass() == CParty.class;
        for (int i = 0; i < snapshot.players.length; i++) {
            final User member = snapshot.players[i];
            if (standard ? CanGetExpSp(member) && stillMember(snapshot, i) && inExpRange(viewer, member)
                    : CanGetExpSp(snapshot, viewer, member)) output[count++] = member;
        }
        return count;
    }

    public boolean CanGetExpSp(Roster snapshot, User viewer, User member) {
        return CanGetExpSp(member) && stillMember(snapshot, member) && inExpRange(viewer, member);
    }

    private static boolean inExpRange(User viewer, User member) {
        return viewer == member || (viewer.getMap() == member.getMap() && viewer.knownsObject(member));
    }

    public static boolean CanGetExpSp(User pc) {
        return pc != null && !pc.isDead() && pc.getCurrentHp() > 0 && !pc.isGhost() && !pc.isLogoutStarted();
    }

    public Stream<User> createMembersStream() { return Arrays.stream(roster.players); }

    public void broadcastRootMent(String message) {
        if(message==null)return;
        try(var shared=new CAsyncSendConstBuffer(
                SC_SystemMessage.nativeWriter(message),
                Integer.MIN_VALUE,Integer.MAX_VALUE)){
            for(User pc:roster.players){
                if(pc!=null && pc.RootMent1)
                    CSharedBroadcast.sendRecipient(shared,pc);
            }
        }
    }

    

    /** Same map/range/hate policy for both currency and item routing. */
    private boolean CheckRouteCond(CLocation origin, CContributeData snap, User member) {
        if (member == null || member.getParty() != this || member.isDead()
                || member.getMap() != origin.getMap()
                || member.getTileLineDistance(origin) > Config.PARTY_LOOT_RANGE) return false;
        if (Config.PARTY_LOOT_ELIGIBILITY != 0) return true;
        if (snap == null) return false;
        return snap.IsRouteContributor(member.getId());
    }

    private boolean CheckRouteAdenaCond(CLocation origin, CContributeData snap, User member) {
        return CheckRouteCond(origin, snap, member);
    }

    public boolean Route(CNPC npc, CInventory source, CItem item,
            CContributeData snap, User primaryOwner) {
        return npc != null && Route(npc.CopyPosition(), source, item, snap, primaryOwner, null);
    }

    /** Queued drops retain the original party, roster and death position. */
    public boolean Route(CLocation origin, CInventory source, CItem item,
            CContributeData snap, User primaryOwner, User[] admittedMembers) {
        if (!Config.PARTY_LOOT_ENABLE || primaryOwner == null || primaryOwner.getParty() != this
                || origin == null || source == null || item == null) return false;
        final CWorld world = CWorld.getInstance();
        if (!world.PickItemCond(source, item, item.getCount())) return false;

        final boolean adena = item.getItemId() == CItemId.ADENA;
        final User[] members = admittedMembers == null ? getMembers() : admittedMembers.clone();
        int size = 0;
        for (User member : members) {
            if (adena ? CheckRouteAdenaCond(origin, snap, member) : CheckRouteCond(origin, snap, member)) {
                members[size++] = member;
            }
        }
        if (size == 0) return false;

        final String tag = GetRoutingType() == 1 ? "자동 분배" : "일반 분배";
        if (adena) RouteAdena(world, origin, source, item, snap, members, size, tag);
        else RouteItem(world, origin, source, item, snap, members, size, tag);
        return true;
    }

    private void RouteAdena(CWorld world, CLocation origin, CInventory source, CItem item,
            CContributeData snap, User[] members, int size, String tag) {
        final int winnerIndex = GameRandom.nextInt(size);
        final long total = item.getCount();
        final long each = total / size;
        final long remainder = total % size;

        for (int i = 0; i < size; i++) {
            final int amount = (int) (each + (i == winnerIndex ? remainder : 0L));
            if (amount <= 0) continue;
            final User member = members[i];
            final User recipient = CheckRouteAdenaCond(origin, snap, member) ? member : null;
            final int result = world.PickItem(origin, source, item, amount, recipient);
            if (result == CWorld.PICK_INVENTORY && member.RootMent1) {
                try {
                    SC_SystemMessage.send(member, item.getNumberedName(amount)
                            + " 획득 : " + member.getName() + "(" + tag + ")");
                } catch (RuntimeException e) {
                    _log.log(Level.WARNING, "Party adena notification failed", e);
                }
            }
        }
        RecoverRemainder(world, origin, source, item);
    }

    private void RouteItem(CWorld world, CLocation origin, CInventory source, CItem item,
            CContributeData snap, User[] members, int size, String tag) {
        final int mode = Config.PARTY_LOOT_MODE;
        // The previous general mode already chose a random eligible winner.
        // Random mode also had a uniform final selection; keep that distribution.
        final int index = mode == 2 ? NextLootIndex(size)
                : GameRandom.nextInt(size);
        final User target = members[index];
        final int amount = item.getCount();
        final User recipient = CheckRouteCond(origin, snap, target) ? target : null;
        final int result = world.PickItem(origin, source, item, amount, recipient);
        if (result == CWorld.PICK_INVENTORY) {
            try {
                final String msg = item.getNumberedName(amount) + " 획득 : "
                        + target.getName() + "(" + tag + ")";
                try (var shared = new CAsyncSendConstBuffer(
                        SC_SystemMessage.nativeWriter(msg), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                    for (int i = 0; i < size; i++) {
                        final User member = members[i];
                        if (member.getParty() == this && member.RootMent1)
                            CSharedBroadcast.sendRecipient(shared, member);
                    }
                }
            } catch (RuntimeException e) {
                _log.log(Level.WARNING, "Party item notification failed", e);
            }
        }
        RecoverRemainder(world, origin, source, item);
    }

    private void RecoverRemainder(CWorld world, CLocation origin, CInventory source, CItem item) {
        if (source.GetByServerID(item.getId()) != item || item.getCount() <= 0) return;
        if (!world.RecoverDropRemainder(origin, source, item)) {
            _log.warning("Party drop ground recovery rejected: item=" + item.getId()
                    + ", count=" + item.getCount());
        }
    }

    // ─────────────────────────────────────────────
    // 표식 — 0x0153 전용 NOTI + 상태 갱신
    // ─────────────────────────────────────────────
    public void setPartyMark(User requester, User target, int markId) {
        if (target == null) return;
        final Roster snapshot;
        synchronized (MEMBERSHIP) {
            snapshot = roster;
            int index = snapshot.indexOf(target);
            if (requester != snapshot.leader || index < 0) return;
            snapshot.slots[index].mark = markId;
        }
        if (!stillMember(snapshot, target)) return;
        broadcastSnapshot(snapshot, SC_PARTY_MEMBER_MARK_CHANGE_NOTI.encodeFields(target.getId(), markId));
        refreshPartyMemberStatus(target);
    }
}
