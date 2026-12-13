// 캐릭터의 설문 응답 처리 방식을 정의한다.
package l1j.server.server.model.character.survey;

import l1j.server.server.model.Instance.User;

public interface InterfaceSurvey {
	public void survey(User pc, int num, boolean isYes);
}
