// 버프별 로그인 복원 절차를 등록하고 조회한다.
package l1j.server.server.model.character.login.skill;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.server.model.character.skill.CSkillUse;

public final class BuffRestoreRegistry {

    private static final Map<Integer, BuffRestoreHandler> _handlers = new ConcurrentHashMap<>(512);

    private static final BuffRestoreHandler DEFAULT_HANDLER =
            (pc, skillId, polyId, remainingTime, icon) ->

    CSkillUse.cast(
            pc,
            skillId,
            pc.getId(),
            pc.getX(),
            pc.getY(),
            null,
            remainingTime,
            CSkillUse.TYPE_LOGIN);

    private BuffRestoreRegistry() {}

    public static void register(int skillId, BuffRestoreHandler handler) {
        if (_handlers.putIfAbsent(skillId, handler) != null) {
            throw new IllegalStateException("[BuffRegistry] 중복 등록 skillId=" + skillId);
        }
    }

    public static BuffRestoreHandler find(int skillId) {
        return _handlers.getOrDefault(skillId, DEFAULT_HANDLER);
    }

    public static int size() {
        return _handlers.size();
    }
}
