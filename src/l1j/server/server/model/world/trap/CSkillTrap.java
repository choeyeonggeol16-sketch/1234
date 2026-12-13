// 함정을 밟은 캐릭터에게 지정된 스킬 효과를 적용한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillUse;

public class CSkillTrap extends CTrap {
	private final int _skillId;
	private final int _skillTimeSeconds;

	public CSkillTrap(CWorldTrapInfo info) {
		super(info);

		_skillId = info.skillId();
		_skillTimeSeconds = info.skillTimeSeconds();
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		sendEffect(trapObj);

		CSkillUse.cast(
				trodFrom,
				_skillId,
				trodFrom.getId(),
				trodFrom.getX(), trodFrom.getY(),
				null,
				_skillTimeSeconds,
				CSkillUse.TYPE_GMBUFF);
	}

}
