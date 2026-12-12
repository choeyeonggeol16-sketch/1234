package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

/** Isolate each delivery failure so other notifications and committed effects still run. */
final class PotionNotifications {
    private final Logger log;
    private final String group;

    PotionNotifications(Class<?> source, String group) {
        this.log = Logger.getLogger(source.getName());
        this.group = group;
    }

    void noticeFailure(String packet, RuntimeException failure) {
        log.log(Level.WARNING, group + " potion " + packet + " delivery failed", failure);
    }

    void sendMessage(User pc, int message) {
        try { SC_ServerMessage.send(pc, message); }
        catch (RuntimeException failure) { noticeFailure("message", failure); }
    }

    void sendSound(User pc, int id, int sound) {
        try { SC_SkillSound.send(pc, id, sound); }
        catch (RuntimeException failure) { noticeFailure("sound", failure); }
    }

    void broadcastSound(User pc, int id, int sound) {
        try { SC_SkillSound.broadcast(pc, id, sound); }
        catch (RuntimeException failure) { noticeFailure("sound broadcast", failure); }
    }
}
