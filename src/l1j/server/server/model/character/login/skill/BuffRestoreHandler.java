// 로그인할 때 저장된 버프를 복원하는 처리 방식을 정의한다.
package l1j.server.server.model.character.login.skill;

import l1j.server.server.model.Instance.User;

@FunctionalInterface
public interface BuffRestoreHandler {
    void restore(User pc, int skillId, int polyId, int remainingTime, int[] icon);
}
