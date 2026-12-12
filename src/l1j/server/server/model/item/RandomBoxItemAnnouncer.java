package l1j.server.server.model.item;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.L1TreasureBox.TYPE;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.MessageUtil;

/** Sends acquisition notices in grant order after inventory replay. */
final class RandomBoxItemAnnouncer {
    private static final Logger LOG = Logger.getLogger(L1TreasureBox.class.getName());

    private RandomBoxItemAnnouncer() {}

    record Announcement(int objectId, int rewardId, String acquiredName, String itemName, boolean randomReward) {}

    static void announceCommitted(L1PcInstance pc, int boxId, TYPE type, boolean specialBoss,
                                  List<Announcement> rewards) {
        for (Announcement reward : rewards) {
            try {
                L1ItemInstance live = pc.getInventory().GetByServerID(reward.objectId());
                if (live != null) live.setOpenEffect(live.getItem().isEndedTimeMessage() ? 0x01 : 0x20);
                SC_ServerMessage.send(pc, 403, reward.acquiredName());
                if (specialBoss) {
                    String box = boxId == 30102 ? "에르자베의 알" : "샌드 웜의 모래 주머니";
                    SC_PacketBox.broadcastGreen("누군가가 " + box + "에서 " + reward.itemName() + " 를(을) 획득하였습니다.");
                } else {
                    broadcast(pc, boxId, type, reward);
                }
            } catch (RuntimeException failure) {
                // A failed notice must not suppress later grants or undo the committed item.
                LOG.log(Level.WARNING, "Treasure notice failed after COMMIT: " + boxId, failure);
            }
        }
    }

    private static void broadcast(L1PcInstance pc, int boxId, TYPE type, Announcement reward) {
        String name = reward.itemName();
        switch (ItemAnnounceDB.select(boxId, reward.rewardId(), type, reward.randomReward())) {
            case NONE -> {}
            case ARMOR -> named(pc, "상급 방어구 랜덤 상자", name);
            case SANTA -> named(pc, "산타의 행운 양말", name);
            case GOLD -> named(pc, "오만한 황금 상자", name);
            case POLYMORPH -> named(pc, "변신 랜덤 상자", name);
            case RUNESTONE -> anonymous("빛나는 룬스톤", name);
            case ERZABE -> anonymous("에르자베의 알", name);
            case SANDWORM -> anonymous("샌드 웜의 모래 주머니", name);
            case DEATH_KNIGHT -> {
                SC_PacketBox.broadcastGreen("어느 아덴 용사 님께서 진 데스나이트의 유물 상자에서 \\f3(" + name + ")\\f2 를(을) 획득하였습니다.");
                SC_SystemMessage.broadcast("어느 아덴 용사 님께서 진 데스나이트의 유물 상자에서 (" + name + ") 를(을) 획득하였습니다.");
            }
            case BOSS -> {
                if (reward.randomReward()) {
                    SC_SkillSound.send(pc, pc.getId(), 3198);
                    SC_SkillSound.send(pc, pc.getId(), 2046);
                }
                String actor = Config.SysMsg ? pc.getName() + (type == TYPE.SPECIFIC ? " 용사가 " : "님께서 ") : "어느 용사가 ";
                MessageUtil.toAllPlayers("아덴 월드의 " + actor + name + "\\fH를(을) 획득하였습니다.");
                MessageUtil.greenMessageToAllPlayers("아덴 월드의 " + actor + name + "\\f2를(을) 획득하였습니다.");
            }
        }
    }

    private static void named(L1PcInstance pc, String box, String name) {
        SC_PacketBox.broadcastGreen(pc.getName() + "님께서 " + box + "에서 \\f3(" + name + ")\\f2 를(을) 획득하였습니다.");
        SC_SystemMessage.broadcast(pc.getName() + "님께서 " + box + "에서 (" + name + ") 를(을) 획득하였습니다.");
    }

    private static void anonymous(String box, String name) {
        String message = "누군가가 " + box + "에서 (" + name + ") 를(을) 획득하였습니다.";
        SC_PacketBox.broadcastGreen(message);
        SC_SystemMessage.broadcast(message);
    }
}
