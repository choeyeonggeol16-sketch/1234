// 가속과 보호막 등 공통 버프를 부여하고 해제한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillId.ABSOLUTE_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_PROTECTER;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_SHOT;
import static l1j.server.server.model.character.skill.CSkillId.BLESS_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.BRAVE_AURA;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한공격축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한방어축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한성장축복;
import static l1j.server.server.model.character.skill.CSkillId.BURNING_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.COMA_B;
import static l1j.server.server.model.character.skill.CSkillId.CONCENTRATION;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_EVASION;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_A;
import static l1j.server.server.model.character.skill.CSkillId.God_buff;
import static l1j.server.server.model.character.skill.CSkillId.HASTE;
import static l1j.server.server.model.character.skill.CSkillId.IMMUNE_TO_HARM;
import static l1j.server.server.model.character.skill.CSkillId.IMPACT;
import static l1j.server.server.model.character.skill.CSkillId.INSIGHT;
import static l1j.server.server.model.character.skill.CSkillId.IRON_SKIN;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_DIAMONDGOLEM;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_LICH;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_OGRE;
import static l1j.server.server.model.character.skill.CSkillId.NATURES_TOUCH;
import static l1j.server.server.model.character.skill.CSkillId.PATIENCE;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_DEX;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_STR;
import static l1j.server.server.model.character.skill.CSkillId.REDUCTION_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.SKILLS_END;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_DRAGON_PEARL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.STORM_SHOT;

import java.util.Collection;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_Liquor;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.templates.CSkillData;

public class CBuffUtil {

	private static final long ALL_BUFF_INTERVAL_MS = 2000L;

	private static final int[] BUFF_LIST_1 = {
			PHYSICAL_ENCHANT_STR, PHYSICAL_ENCHANT_DEX, BLESS_WEAPON, HASTE,
			IRON_SKIN, BUFF_특별한공격축복, BUFF_특별한방어축복, BUFF_특별한성장축복, BRAVE_AURA,
			REDUCTION_ARMOR, DRESS_EVASION, AQUA_PROTECTER, NATURES_TOUCH, IMPACT,
			PATIENCE, INSIGHT, IllUSION_OGRE, IllUSION_DIAMONDGOLEM, IllUSION_LICH,
			CONCENTRATION, COMA_B, COUNTER_MAGIC, IMMUNE_TO_HARM
	};

	private static final int[] BUFF_LIST_2 = { FEATHER_BUFF_A };
	private static final int[] BUFF_LIST_3 = { God_buff };
	private static final int[] BUFF_LIST_4 = { COMA_B };
	private static final int[] EMPTY_BUFF_LIST = new int[0];

	private static final int ABORT_ALL_BUFF = Integer.MIN_VALUE;

	private CBuffUtil() {}

	public static void haste(User pc, int timeMillis) {
		pc.setSkillEffect(STATUS_HASTE, timeMillis);
		pc.setMoveSpeed(1);
		final int objId = pc.getId();

		SC_SkillHaste.send(pc, objId, 1, timeMillis / 1000);
		SC_SkillHaste.broadcast(pc, objId, 1, 0);

		SC_SkillSound.send(pc, objId, 191);
		SC_SkillSound.broadcast(pc, objId, 191);
	}

	public static void barrier(User pc, int timeMillis) {
		pc.setSkillEffect(ABSOLUTE_BARRIER, timeMillis);
	}

	public static void cancelBarrier(User pc) {
		if (pc.hasSkillEffect(ABSOLUTE_BARRIER)) {
			pc.removeSkillEffect(ABSOLUTE_BARRIER);
		}
	}

	public static void brave(User pc, int timeMillis) {
		pc.setSkillEffect(STATUS_BRAVE, timeMillis);
		final int objId = pc.getId();

		SC_SkillBrave.send(pc, objId, 1, timeMillis / 1000);
		SC_SkillBrave.broadcast(pc, objId, 1, 0);

		SC_SkillSound.send(pc, objId, 751);
		SC_SkillSound.broadcast(pc, objId, 751);

		pc.setStatusBraveMode(1);
	}

	public static void thirdSpeed(User pc, int timeMillis) {
		if (pc.hasSkillEffect(STATUS_DRAGON_PEARL)) {
			pc.killSkillEffectTimer(STATUS_DRAGON_PEARL);
		}

		pc.setSkillEffect(STATUS_DRAGON_PEARL, timeMillis);
		final int objId = pc.getId();

		SC_SkillSound.send(pc, objId, 8031);
		SC_SkillSound.broadcast(pc, objId, 8031);

		SC_Liquor.send(pc, objId, 8);
		SC_Liquor.broadcast(pc, objId, 8);
	}

	public static void useBuff(User pc, int skillId) {
		if (pc == null) return;
		CSkillUse.cast(pc, skillId, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_GMBUFF);
	}

	public static void takeAllBuff(Collection<User> pcList, int buffType, int time) {
		if (pcList == null || pcList.isEmpty()) {
			return;
		}

		final int[] buffList = getBuffList(buffType);
		if (buffList.length == 0) {
			return;
		}

		final int durationSec = time * 60;

		for (User target : pcList) {
			if (target == null || target.isFishing()) continue;

			clearExclusiveBuff(target, buffType);

			if (target.isDead()) continue;

			for (int i = 0; i < buffList.length; i++) {
				final int originalSkillId = buffList[i];
				final int skillId = resolveSkillId(target, originalSkillId);

				if (skillId == ABORT_ALL_BUFF) {
					return;
				}

				if (skillId <= SKILLS_END) {
					final int targetId = target.getId();
					final int x = target.getX();
					final int y = target.getY();

					CSkillUse.cast(target, skillId, targetId, x, y, null, durationSec, CSkillUse.TYPE_LOGIN);

					final CSkillData skill = CSkillDB.getInstance().getTemplate(skillId);
					if (skill != null) {
						SC_PacketBox.send(target, SC_PacketBox.BUFFICON, skill.getCastGfx(), durationSec);
					}
				} else {
					useBuff(target, skillId);
				}
			}
		}
	}

	public static void startAllBuffThread(User user, String range, int buffType) {
		new AllBuffThread(user, range, buffType).begin();
	}

	public static final class AllBuffThread implements Runnable {

		private final User _user;
		private final String _range;
		private final int _buffType;
		private final int[] _buffList;
		private int _index;

		AllBuffThread(User user, String range, int buffType) {
			_user = user;
			_range = range;
			_buffType = buffType;
			_buffList = getBuffList(buffType);
		}

		@Override
		public void run() {
			try {
				if (_index >= _buffList.length) return;

				final int skillId = _buffList[_index];

				if (!applySkillToRange(skillId)) {
					return;
				}

				_index++;

				if (_index < _buffList.length) {
					CWorldWork.scheduleRequired(this, ALL_BUFF_INTERVAL_MS);
				}

			} catch (Throwable t) {

			}
		}

		private boolean applySkillToRange(int skillId) {
			final CWorld world = CWorld.getInstance();

			if (_range == null) {
				return applySkillToCollection(world.getAllPlayers(), skillId);
			}
			if ("!".equals(_range)) {
				return applySkillToCollection(world.getRecognizePlayer(_user), skillId);
			}

			final User pc = world.getPlayer(_range);
			if (pc == null) {
				return false;
			}

			return applySkillToTarget(pc, skillId);
		}

		private boolean applySkillToCollection(Collection<User> pcList, int skillId) {
			if (pcList == null || pcList.isEmpty()) {
				return true;
			}

			for (User target : pcList) {
				if (!applySkillToTarget(target, skillId)) {
					return false;
				}
			}
			return true;
		}

		private boolean applySkillToTarget(User target, int skillId) {
			if (target == null || target.isFishing()) return true;

			clearExclusiveBuff(target, _buffType);

			if (target.isDead()) return true;

			final int eachSkillId = resolveSkillId(target, skillId);
			if (eachSkillId == ABORT_ALL_BUFF) {
				return false;
			}

			target.setBuffnoch(1);
			try {
				if (eachSkillId <= SKILLS_END) {
					CSkillUse.cast(target, eachSkillId, target.getId(), target.getX(), target.getY(), null, 0, CSkillUse.TYPE_GMBUFF);
				} else {
					CBuffUtil.useBuff(target, eachSkillId);
				}
				return true;

			} finally {
				target.setBuffnoch(0);
			}
		}

		private void begin() {
			if (_buffList.length == 0) return;
			CWorldWork.execute(this);
		}
	}

	private static int[] getBuffList(int buffType) {
		switch (buffType) {
		case 1: return BUFF_LIST_1;
		case 2: return BUFF_LIST_2;
		case 3: return BUFF_LIST_3;
		case 4: return BUFF_LIST_4;
		default: return EMPTY_BUFF_LIST;
		}
	}

	private static void clearExclusiveBuff(User target, int buffType) {
		switch (buffType) {
		case 2:
			removeSkillEffectIfPresent(target, CSkillId.FEATHER_BUFF_A);
			removeSkillEffectIfPresent(target, CSkillId.FEATHER_BUFF_B);
			removeSkillEffectIfPresent(target, CSkillId.FEATHER_BUFF_C);
			removeSkillEffectIfPresent(target, CSkillId.FEATHER_BUFF_D);
			break;
		case 3:
			removeSkillEffectIfPresent(target, CSkillId.God_buff);
			break;
		case 4:
			removeSkillEffectIfPresent(target, CSkillId.COMA_B);
			break;
		default:
			break;
		}
	}

	private static void removeSkillEffectIfPresent(User target, int skillId) {
		if (target.hasSkillEffect(skillId)) {
			target.removeSkillEffect(skillId);
		}
	}

	private static int resolveSkillId(User target, int skillId) {
		if (skillId == BURNING_WEAPON && target.getCurrentWeapon() == 20) {
			return STORM_SHOT;
		}
		if (skillId == EARTH_WEAPON && target.getCurrentWeapon() == 20) {
			return AQUA_SHOT;
		}
		return skillId;
	}

}
