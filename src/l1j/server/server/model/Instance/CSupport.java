package l1j.server.server.model.Instance;

import java.util.Random;

import l1j.server.server.IdFactory;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.npc.ai.CNpcItemUse;
import l1j.server.server.templates.CNPCClassConst;

import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
public class CSupport extends CNPC {
	private static final long serialVersionUID = 1L;

	public static final int SUPPORTTYPE_DWARF = 0;
	public static final int SUPPORTYPE_SUCCUBUS = 1;
	public static final int SUPPORT_TIME = 1800000;

	private int _supportType;
	private int _itemObjId;
	private boolean _isPinkName = false;
	public User _supportMaster;

	// 타겟이 없는 경우의 처리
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
	// 시간 계측용
	class SupportTimer implements Runnable {
		@Override
		public void run() {
			if (_destroyed) { // 이미 파기되어 있지 않은가 체크
				return;
			}
			deleteSupport();
		}
	}

	public CSupport(CNPCClassConst template, User master, int supportType, int itemObjId) {
		super(template);
//		setId(IdFactory.getInstance().nextId());
//
//		_supportMaster = master;
//		setSupportType(supportType);
//		setItemObjId(itemObjId);
//		setMaster(master);
//		setCurrentHp(template.get_hp());
//		setCurrentMp(template.get_mp());
//		setX(master.getX() + _random.nextInt(5) - 2);
//		setY(master.getY() + _random.nextInt(5) - 2);
//		setMap(master.getMapId());
//		setHeading(5);
//		setLightSize(template.getLightSize());
//
//		CWorld.getInstance().storeObject(this);
//		CWorld.getInstance().addVisibleObject(this);
//		for (User pc : CWorld.getInstance().getRecognizePlayer(this)) {
//			onPerceive(pc);
//		}
//		master.addSupport(this);
//
//		if (!isAiRunning()) {
//			startAI();
//		}
//		if (isSupport()) {
//			master.startHelpBySupport();
//		}
	}

	public void deleteSupport() {
//		if (isSupport()) {
//			((User) _master).stopHelpBySupport();
//		}
//		deleteMe();
	}

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;
		
		if (l1j.server.server.model.network.core.sc.packet.SC_SupportPack.send(perceivedFrom, this)) {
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

	//	@Override
	//	public void onAction(User attacker) {
	//		if (attacker == null) {
	//			return;
	//		}
	//
	//		if (getZoneType() == 1 || attacker.getZoneType() == 1) {
	//			CAttackAction.swingOnly(attacker, this);
	//			attack_mortion.action();
	//			return;
	//		}
	//
	//		if (getCurrentHp() > 0 && !isDead()) {
	//			attacker.delInvis();
	//
	//			boolean isCounterBarrier = false;
	//			boolean isMortalBody = false;
	//			CAttackAction.attackPcNpc(attacker, this, false);
	//			if (attack.calcHit()) {
	//				CSkillFunc magic = null;
	//				if (hasSkillEffect(CSkillId.COUNTER_BARRIER)) {
	//					magic = new CSkillFunc(this, attacker);
	//					boolean isProbability = magic.calcProbabilityMagic(CSkillId.COUNTER_BARRIER);
	//					boolean isShortDistance = attack.isShortDistance();
	//					if (isProbability && isShortDistance) {
	//						isCounterBarrier = true;
	//					}
	//				} else if (hasSkillEffect(CSkillId.MORTAL_BODY)) {
	//					magic = new CSkillFunc(this, attacker);
	//					boolean isProbability = magic.calcProbabilityMagic(CSkillId.MORTAL_BODY);
	//					boolean isShortDistance = attack.isShortDistance();
	//					if (isProbability && isShortDistance) {
	//						isMortalBody = true;
	//					}
	//				}
	//				if (!isCounterBarrier || !isMortalBody) {
	//					attacker.setPetTarget(this);
	//					attack.calcDamage();
	//					attack.calcStaffOfMana();
	//					/** 조우의 돌골렘 **/
	//					attack.calcDrainOfMana();
	//					/** 조우의 돌골렘 **/
	//					attack.addPcPoisonAttack(attacker, this);
	//				}
	//			}
	//			if (isCounterBarrier) {
	//				attack.actionCounterBarrier();
	//				attack.commitCounterBarrier();
	//			} else if (isMortalBody) {
	//				attack.calcDamage();
	//				attack.actionMortalBody();
	//				attack.commitMortalBody();
	//				attack.commit();
	//			} else {
	//				attack.action();
	//				attack.commit();
	//			}
	//		}
	//	}

	//	public void receiveCounterBarrierDamage(CCreature attacker, int damage) {
	//		if (getCurrentHp() > 0 && !isDead()) {
	//			if (attacker != this && !knownsObject(attacker) && attacker.getMapId() == this.getMapId()) {
	//				attacker.onPerceive(this);
	//			}
	//
	//			if (damage > 0) {
	//				if (hasSkillEffect(CSkillId.FOG_OF_SLEEPING)) {
	//					removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
	//				} else if (hasSkillEffect(CSkillId.PHANTASM)) {
	//					removeSkillEffect(CSkillId.PHANTASM);
	//				}
	//			}
	//
	//			int newHp = getCurrentHp() - damage;
	//			if (newHp > getMaxHp()) {
	//				newHp = getMaxHp();
	//			}
	//			if (newHp <= 0) {
	//				death(attacker);
	//			}
	//			if (newHp > 0) {
	//				setCurrentHp(newHp);
	//			}
	//		} else if (!isDead()) {
	//			System.out.println("쫄법사의 HP감소 처리가 올바르게 행해지지 않은 개소가 있습니다.※혹은 최초부터 HP0");
	//			death(attacker);
	//		}
	//	}

	//	public void receiveDamage(CCreature attacker, int damage) {
	//		if (getCurrentHp() > 0 && !isDead()) {
	//			if (attacker != this && !knownsObject(attacker) && attacker.getMapId() == this.getMapId()) {
	//				attacker.onPerceive(this);
	//			}
	//
	//			if (damage > 0) {
	//				if (attacker instanceof User) {
	//					L1PinkName.onAction(this, attacker);
	//				}
	//				if (attacker instanceof User && ((User) attacker).isPinkName()) {
	//					CGuard guard = null;
	//					for (CWorldObject object : CWorld.getInstance().getVisibleObjects(attacker)) {
	//						if (object instanceof CGuard) {
	//							guard = (CGuard) object;
	//							guard.setTarget(((User) attacker));
	//						}
	//					}
	//				}
	//				if (hasSkillEffect(CSkillId.FOG_OF_SLEEPING)) {
	//					removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
	//				} else if (hasSkillEffect(CSkillId.PHANTASM)) {
	//					removeSkillEffect(CSkillId.PHANTASM);
	//				}
	//			}
	//
	//			int newHp = getCurrentHp() - damage;
	//			if (newHp > getMaxHp()) {
	//				newHp = getMaxHp();
	//			}
	//			if (newHp <= 0) {
	//				death(attacker);
	//			}
	//			if (newHp > 0) {
	//				setCurrentHp(newHp);
	//			}
	//		} else if (!isDead()) {
	//			System.out.println("경고：쫄법사의 HP감소 처리가 올바르게 행해지지 않은 개소가 있습니다.※혹은 최초부터 HP0");
	//			death(attacker);
	//		}
	//	}

	//	public synchronized void death(CCreature lastAttacker) {
	//		if (!isDead()) {
	//			setDead(true);
	//			setStatus(ActionCodes.ACTION_Die);
	//			setCurrentHp(0);
	//
	//			broadcastPacket(new S_DoActionGFX(getId(), ActionCodes.ACTION_Die));
	//			User player = null;
	//			if (lastAttacker instanceof User) {
	//				player = (User) lastAttacker;
	//			}
	//			if (player != null) {
	//				if (getLawful() >= 0 && isPinkName() == false) {
	//					boolean isChangePkCount = false;
	//					if (player.getLawful() < 30000) {
	//						player.set_PKcount(player.get_PKcount() + 1);
	//						isChangePkCount = true;
	//						player.setLastPk();
	//					}
	//
	//					int lawful;
	//
	//					if (player.getLevel() < 50) {
	//						lawful = -1 * (int) ((Math.pow(player.getLevel(), 2) * 4));
	//					} else {
	//						lawful = -1 * (int) ((Math.pow(player.getLevel(), 3) * 0.08));
	//					}
	//					if ((player.getLawful() - 1000) < lawful) {
	//						lawful = player.getLawful() - 1000;
	//					}
	//
	//					if (lawful <= -32768) {
	//						lawful = -32768;
	//					}
	//					player.setLawful(lawful);
	//
	//					S_Lawful s_lawful = new S_Lawful(player.getId(), player.getLawful());
	//					player.sendPackets(s_lawful);
	//					player.broadcastPacket(s_lawful);
	//
	//					if (isChangePkCount && player.get_PKcount() >= 5 && player.get_PKcount() < 100) {
	//						player.sendPackets(new S_BlueMessage(551, String.valueOf(player.get_PKcount()), "100"));
	//					} else if (isChangePkCount && player.get_PKcount() >= 100) {
	//						player.beginHell(true);
	//					}
	//				} else {
	//					setPinkName(false);
	//				}
	//			}
	//			deleteSupport();
	//		}
	//	}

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
		if (!isActived()) {
			// 100%의 확률로 헤이 파업 일부 사용
			useItem(CNpcItemUse.USEITEM_HASTE, 100);
		}
		if (getCurrentHp() * 100 / getMaxHp() < 40) {
			useItem(CNpcItemUse.USEITEM_HEAL, 100);
		}
	}

	@Override
	public void onGetItem(CItem item) {
		if (getNpcTemplate().get_digestitem() > 0) {
			setDigestItem(item);
		}
		CNpcItemUse.OnGetItem(this, item.getItem().getItemId());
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
