// 지원 NPC가 주인을 따라다니며 돕고 활동이 끝나면 퇴장하도록 한다.
package l1j.server.server.model.Instance;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_SupportPack;
import l1j.server.server.templates.CNPCClassConst;

public class CSupport extends CNPC {
	private static final long serialVersionUID = 1L;

	public static final int SUPPORTTYPE_DWARF = 0;
	public static final int SUPPORTYPE_SUCCUBUS = 1;
	public static final int SUPPORT_TIME = 1800000;

	private int _supportType;
	private int _itemObjId;
	private boolean _isPinkName = false;
	public User _supportMaster;

	@Override
	public boolean noTarget() {
		if (_master.isDead()) {
			deleteSupport();
			return true;
		} else if (_master != null && _master.getMapId() == getMapId()) {
			if (getTileLineDistance(_master) > 2) {
				int dir = moveDirection(_master.getX(), _master.getY());
				if (dir == -1) {
					if (!isAiRunning()) {
						startAI();
					}
					return true;
				} else {
					setSleepTime(setDirectionMove(dir));
				}
			}
		} else {
			deleteSupport();
			return true;
		}
		return false;
	}

	@Override
	public boolean noTargetMaster() {
		return noTarget();
	}
	class SupportTimer implements Runnable {
		@Override
		public void run() {
			if (_destroyed) {
				return;
			}
			deleteSupport();
		}
	}

	public CSupport(CNPCClassConst template, User master, int supportType, int itemObjId) {
		super(template);
	}

	public void deleteSupport() {
	}

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;

		if (SC_SupportPack.send(perceivedFrom, this)) {
			perceivedFrom.addKnownObject(this);
		}
	}

	public boolean isExsistMaster() {
		boolean isExsistMaster = true;
		if (this.getMaster() != null) {
			String masterName = this.getMaster().getName();
			if (CWorld.getInstance().getPlayer(masterName) == null) {
				isExsistMaster = false;
			}
		}
		return isExsistMaster;
	}

	public void setMasterTarget(CCreature target) {
		if (target != null) {
			setHate(target, 0);
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	@Override
	public void setCurrentHp(int i) {
		super.setCurrentHp(i);
		if (_supportMaster != null) {
			User Master = _supportMaster;
			SC_HPMeter.send(Master, this);
		}
	}

    @Override
    protected void onNpcAtomicHpChanged(int hp) {
        if (_supportMaster != null) SC_HPMeter.send(_supportMaster, this);
    }

	@Override
	public void setCurrentMp(int i) {
		super.setCurrentMp(i);
	}

	@Override
	public void onItemUse() {
		useSummonItems();
	}

	@Override
	public void onGetItem(CItem item) {
		receiveSummonItem(item);
	}

	public boolean isFastMovable() {
		return (hasSkillEffect(CSkillId.HOLY_WALK) || hasSkillEffect(CSkillId.MOVING_ACCELERATION)
			);
	}

	public int getSupportType() {
		return _supportType;
	}

	public void setSupportType(int i) {
		_supportType = i;
	}

	public int getItemObjId() {
		return _itemObjId;
	}

	public void setItemObjId(int i) {
		_itemObjId = i;
	}

	public boolean isSupport() {
		boolean isSupport = false;
		if (getSupportType() == SUPPORTTYPE_DWARF) {
			isSupport = true;
		}
		return isSupport;
	}

	public boolean isPinkName() {
		return _isPinkName;
	}

	public void setPinkName(boolean flag) {
		_isPinkName = flag;
	}

}
