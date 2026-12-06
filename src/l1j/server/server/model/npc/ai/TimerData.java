package l1j.server.server.model.npc.ai;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.npc.chat.L1NpcChat;
import l1j.server.server.model.npc.chat.NpcChatTable;

public final class TimerData {
    private final L1NpcChat _npcChat;
    private final int _lifeEpoch;
    private final long smartId;
    private int _currentChat;
    public long deadlineMs;
    public TimerData next;

    public TimerData(L1NpcChat npcChat, int lifeEpoch, long nowMs, long smartId) {
        _npcChat = npcChat;
        _lifeEpoch = lifeEpoch;
        this.smartId = smartId;
        deadlineMs = nowMs + Math.max(1L, npcChat.startDelayMs());
    }

    public boolean isValid(L1NpcInstance npc) {
        if (npc.isDestroyed() || npc.npcEventEpoch() != _lifeEpoch) return false;
        switch (_npcChat.timing()) {
        case L1NpcInstance.CHAT_TIMING_APPEARANCE:
        case L1NpcInstance.CHAT_TIMING_HIDE:
            return !npc.isDead();
        case L1NpcInstance.CHAT_TIMING_DEAD:
            return npc.isDead();
        case L1NpcInstance.CHAT_TIMING_GAME_TIME:
            final NpcChatTable table = NpcChatTable.current();
            return !npc.isDead() && npc.getHiddenStatus() == L1NpcInstance.HIDDEN_STATUS_NONE
                    && CWorld.getInstance().smartIdOf(npc) == smartId && table != null
                    && npc.getNpcTemplate().get_npcId() == _npcChat.npcId()
                    && table.getTemplateGameTime(_npcChat.npcId()) == _npcChat;
        default:
            return true;
        }
    }

    public boolean hasDefinition(L1NpcChat definition) { return _npcChat == definition; }

    /** One due line on the NPC owner. Zero means retire this sequence. */
    public long TimerExpired(L1NpcInstance npc) {
        if (!isValid(npc)) return 0L;
        while (_currentChat < 5) {
            final String id = _npcChat.line(_currentChat++);
            if (id == null || id.isEmpty()) continue;
            chat(npc, id, _npcChat.shout(), _npcChat.worldChat());
            if (_npcChat.hasTextFrom(_currentChat)) {
                return Math.max(100L, _npcChat.intervalMs());
            }
            break;
        }
        if (_npcChat.repeat() && _npcChat.repeatIntervalMs() > 0) {
            _currentChat = 0;
            return _npcChat.repeatIntervalMs();
        }
        return 0L;
    }

    private static void chat(L1NpcInstance npc, String chatId,
            boolean isShout, boolean isWorldChat) {
        if (!isShout) {
            SC_NpcChatPacket.broadcastNpc(npc, npc, chatId, 4);
        } else {
            SC_NpcChatPacket.broadcastNpcWide(npc, npc, chatId, 2);
        }
        if (isWorldChat) {
            try (var shared = new CAsyncSendConstBuffer(
                    SC_NpcChatPacket.nativeNpcWriter(npc, chatId, 3), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                for (L1PcInstance pc : CWorld.getInstance().getAllPlayers()) {
                    if (pc != null) CSharedBroadcast.sendRecipient(shared, pc);
                }
            }
        }
    }
}
