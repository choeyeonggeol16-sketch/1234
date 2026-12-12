package l1j.server.server.model.Instance;

import l1j.server.server.datatables.CObjectDB;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.world.CWorldWork;

import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_PetMenuPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ReturnedStat;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNpcItemUse;
import l1j.server.server.model.npc.ai.action.dPetDefault;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.L1Type;
import l1j.server.server.templates.L1Npc;
public class L1SummonInstance extends L1NpcInstance {
	private static final long serialVersionUID = 1L;

	private static final long SUMMON_TIME = 3600000L;
	private static final int TIMER_LIFETIME = 1;
	private static final int TIMER_LIFETIME_GENERATION = 1;
    private static final int TIMER_DEATH_RETURN = 0x53554D52;
    private static final long DEATH_RETURN_RETRY_MS = 1000L;
    private int deathReturnGeneration;
    private final int summonerId;
    private static final Logger LOG = Logger.getLogger(L1SummonInstance.class.getName());
	private int _currentPetStatus;
	private boolean _tamed;
	private boolean _isReturnToNature = false;

	// 타겟이 없는 경우의 처리
	@Override
	public boolean noTarget() {
		final L1Character master = _master;
		if (_currentPetStatus == 3) {
			return dPetDefault.onTick(this, master, 3);
		}
		if (master == null || master.getMapId() != getMapId()) {
			_currentPetStatus = 3;
			return dPetDefault.onTick(this, master, 3);
		}
		return dPetDefault.onTick(this, master, _currentPetStatus);
	}

	@Override
	public boolean noTargetMaster() {
		return noTarget();
	}


	public L1SummonInstance(L1Npc template, L1PcInstance master) {
		super(template);
        summonerId = master.getId();
		setId(IdFactory.getInstance().nextId());


		setMaster(master);
		setMap(master.getMapId());

		int nx = master.getX() + GameRandom.nextInt(5) - 2;
		int ny = master.getY() + GameRandom.nextInt(5) - 2;

		if (!getMap().isInMap(nx, ny) || !getMap().isPassable(nx, ny)) {
			nx = master.getX();
			ny = master.getY();
		}

		setX(nx);
		setY(ny);
		
		setHeading(GameRandom.nextInt(8));
		setLightSize(template.getLightSize());
		_currentPetStatus = 1;
		
		_tamed = false;

		CWorld.getInstance().storeAndEnterWorld(this);
		for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(this)) {
			if (pc != null)
				onPerceive(pc);
		}
		
		master.addPet(this);
		Object aobj[] = master.getPetList().values().toArray();
		SC_ReturnedStat.sendPetParty((L1PcInstance) master, (aobj.length + 1) * 3, getId(), true);
		
		L1NpcInstance Npc = (L1NpcInstance) this;
		Npc.startAI();

		armLifetimeTimer();
		
	}

	public L1SummonInstance(L1NpcInstance target, L1PcInstance master,boolean isCreateZombie) {
		super(null);
        summonerId = master.getId();
		setId(IdFactory.getInstance().nextId());

		if (isCreateZombie) { 
			int npcId = 45065;
			L1PcInstance pc = (L1PcInstance) master;
			int level = pc.getLevel();
			if (pc.isWizard()) {
				if (level >= 24 && level <= 31) {
					npcId = 81183;
				} else if (level >= 32 && level <= 39) {
					npcId = 81184;
				} else if (level >= 40 && level <= 43) {
					npcId = 81185;
				} else if (level >= 44 && level <= 47) {
					npcId = 81186;
				} else if (level >= 48 && level <= 51) {
					npcId = 81187;
				} else if (level >= 52) {
					npcId = 81188;
				}
			} else if (pc.isElf()) {
				if (level >= 48) {
					npcId = 81183;
				}
			}
			L1Npc template = CObjectDB.GetNPC(npcId);
			CopyFrom(template);
		} else { 

			CopyFrom(target.getNpcTemplate());
			setCurrentHp(target.getCurrentHp());
			setCurrentMp(target.getCurrentMp());
		}


		setMaster(master);
		setX(target.getX());
		setY(target.getY());
		setMap(target.getMapId());
		setHeading(target.getHeading());
		setLightSize(target.getLightSize());
		setPetcost(6);

        if (target instanceof L1MonsterInstance monster) monster.PrepareDropForTransfer();

		setInventory(target.getInventory());
		target.setInventory(null);

		_currentPetStatus = 3;
		_tamed = true;

		for (L1NpcInstance each : master.getPetList().values()) {
			if(each != null)
				each.targetRemove(target);
		}

		target.deleteMe();
		CWorld.getInstance().storeAndEnterWorld(this);
		for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(this)) {
			if(pc != null)
				onPerceive(pc);
		}
		master.addPet(this);
		Object aobj[] = master.getPetList().values().toArray();
		SC_ReturnedStat.sendPetParty((L1PcInstance) master, (aobj.length + 1) * 3, getId(), true);

		armLifetimeTimer();
	}

    /** The actor pointer can be cleared before the world unregisters a summon. */
    public int GetSummonerId() { return summonerId; }

    // World removal holds an ID stripe. Never enter a PC or NPC monitor here.
    public void UnlinkSummonedNpc() {
        final L1PcInstance previous = _master;
        if (previous != null) previous.getPetList().remove(getId(), this);
    }

    private boolean CanSummon(L1PcInstance owner) {
        final L1PcInstance previous = _master;
        if (previous == null || previous.getId() != summonerId || owner.getId() != summonerId
                || isDead() || isDeathProcessing() || isDestroyed() || getCurrentHp() <= 0) return false;
        // Never steal a still-connected actor or redirect an in-flight logout settlement.
        return previous == owner || previous.isLogoutComplete()
                || (!previous.isLogoutStarted() && previous.getNetConnection() == null);
    }

    /** Reattach an existing live actor only. Keep its original AI, lifetime,
     * inventory and map. Death settlement is synchronized on this same actor. */
    public boolean SummonPendingSummonOrPet(L1PcInstance owner, CUserSocket session, int stamp, long sid) {
        if (!CanSummon(owner) || !owner.isItemTransferSession(session, stamp)) return false;
        final CWorld world = CWorld.getInstance();
        final var pets = owner.GetSummonList(); // lazy allocation can take the PC lock
        synchronized (this) {
            final L1PcInstance previous = _master;
            if (!world.LinkSummonedNpc(this, sid, () -> {
                synchronized (pets) {
                    if (!CanSummon(owner) || !owner.isItemTransferSession(session, stamp)
                            || world.findObject(summonerId) != owner || owner.getPetList() != pets
                            || pets.get(getId()) != null) return false;
                    pets.put(getId(), this);
                    _master = owner;
                    return true;
                }
            })) return false;
            if (previous != owner) previous.getPetList().remove(getId(), this);
            if (isAiRunning()) CNPCServer.getInstance().wake(this);
            return true;
        }
    }

	private void armLifetimeTimer() {
		CIOThreadCallback.getInstance().scheduleNpcTimer(
				this,
				TIMER_LIFETIME,
				TIMER_LIFETIME_GENERATION,
				SUMMON_TIME);
	}

	@Override
	public void TimerExpired(int timerId, int generation) {
        if (timerId == TIMER_DEATH_RETURN) {
            synchronized (this) {
                if (generation != deathReturnGeneration || !isDeathProcessing()
                        || !isDead() || _destroyed) return;
                if (++deathReturnGeneration == 0) ++deathReturnGeneration;
            }
            try {
                CWorldWork.execute(this::finishSummonDeath);
            } catch (RejectedExecutionException rejected) {
                synchronized (this) {
                    if (isDeathProcessing() && isDead() && !_destroyed) retryDeathReturn();
                }
            }
            return;
        }
		if (timerId != TIMER_LIFETIME) {
			super.TimerExpired(timerId, generation);
			return;
		}
		if (generation != TIMER_LIFETIME_GENERATION || _destroyed || isDead() || isDeathProcessing()) {
			return;
		}

		if (_tamed) {
			liberate();
		} else {
			onDeath(null);
		}
	}

	@Override
	public void receiveDamage(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    @Override
    public void receiveSpellHpDrain(L1Character attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, true);
    }

    private void receiveDamage(L1Character attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, false);
    }

    private void receiveDamage(L1Character attacker, int damage, boolean showDamageMotion, boolean spellHpDrain) { 
		if (getCurrentHp() > 0) {
			if (damage > 0) {
				setHate(attacker, 0); 
				if(hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)){
					removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
				}else if (hasSkillEffect(L1SkillId.PHANTASM)){
					removeSkillEffect(L1SkillId.PHANTASM);
				}
				if (!isExsistMaster()) {
					_currentPetStatus = 1;
					setTarget(attacker);
				}
			}

			if (attacker instanceof L1PcInstance && damage > 0) {
				L1PcInstance player = (L1PcInstance) attacker;
				player.set_pet_target(this);
			}

			int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);
            if (newHp == 0) onDeath(attacker);
        }
	}

    @Override
    protected synchronized void onDeath(L1Character lastAttacker) {
        if (!Die()) return;
        setStatus(ActionCodes.ACTION_Die);
        releaseNpcTileNow();
        finishSummonDeath();
    }

    // Keep death processing open until every confirmed transfer settles.
    private synchronized void finishSummonDeath() {
        if (_destroyed || !isDead() || !isDeathProcessing()) return;
        boolean settled = false;
        final CInventory source = getInventoryIfPresent();
        try {
            final L1Character master = _master;
            // A later retry may run after the owner's old session was removed.
            // Never write into a retired PC inventory: use ground settlement.
            final CInventory masterInventory = master instanceof L1PcInstance pc
                    && CWorld.getInstance().getPlayer(pc.getName()) == pc
                    ? pc.getInventory() : null;
            while (source != null && !source.getItems().isEmpty()) {
                final L1ItemInstance item = source.getItems().get(0);
                if (item == null) return;
                final int count = item.getCount();
                if (count <= 0) return;
                if (masterInventory != null
                        && masterInventory.CheckAddable(item, count) == CInventory.OK
                        && source.tradeItem(item, count, masterInventory) != null) {
                    if (master instanceof L1PcInstance pc) {
                        try {
                            SC_ServerMessage.send(pc, 143, getName(), item.getLogName());
                        } catch (RuntimeException failure) {
                            LOG.log(Level.WARNING, "Summon return notification failed", failure);
                        }
                    }
                } else {
                    final CInventory ground = CWorld.getInstance().getInventory(getX(), getY(), getMapId());
                    if (source.tradeItem(item, count, ground) == null) return;
                }
                // This is a full-stack transfer. A reported success that did
                // not retire the exact source must not spin on the same item.
                if (source.GetByServerID(item.getId()) == item) return;
            }
            settled = source == null || source.getItems().isEmpty();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Summon death settlement failed id=" + getId(), failure);
        } finally {
            if (!settled && !_destroyed) retryDeathReturn();
        }
        if (!settled) return;
        if (++deathReturnGeneration == 0) ++deathReturnGeneration;
        if (_tamed) {
            try {
                SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_Die);
            } finally {
                DeathFinished(true);
            }
        } else {
            try {
                deleteMe();
            } finally {
                DeathFinished(false);
            }
        }
    }

    private void retryDeathReturn() {
        if (++deathReturnGeneration == 0) ++deathReturnGeneration;
        CIOThreadCallback.getInstance().scheduleNpcTimer(
                this, TIMER_DEATH_RETURN, deathReturnGeneration, DEATH_RETURN_RETRY_MS);
    }

	public synchronized void returnToNature() {
        if (_destroyed || isDead() || isDeathProcessing()) return;
		_isReturnToNature = true;
		if (!_tamed) {
			CInventory targetInventory = _master.getInventory();
			final CInventory source = getInventoryIfPresent();
			List<L1ItemInstance> items = source == null ? List.of() : source.getItems();
			for (L1ItemInstance item : items) {
				if(item == null) continue;
				if (_master.getInventory().CheckAddable( item, item.getCount()) == CInventory.OK) {
					source.tradeItem(item, item.getCount(), targetInventory);
					SC_ServerMessage.send(((L1PcInstance) _master), 143, getName(), item.getLogName());
				} else {
					targetInventory = CWorld.getInstance().getInventory(getX(), getY(), getMapId());
					source.tradeItem(item, item.getCount(), targetInventory);
				}
			}
			deleteMe();
		} else {
			liberate();
		}
	}

    @Override
    public synchronized void deleteMe() {
        if (_destroyed) return;
        final CInventory source = getInventoryIfPresent();
        if (isDead() && source != null && !source.getItems().isEmpty()) {
            // External deletion must not discard an unsettled dead servant.
            return;
        }
        final L1Character master = _master;
        if (master instanceof L1PcInstance pc) {
            if (pc.isSM() && getNpcId() >= 7320137 && getNpcId() <= 7320147) {
                pc.setSM(false);
            }
            if (!_tamed && !_isReturnToNature) {
                try {
                    SC_SkillSound.broadcast(this, getId(), 169);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Summon removal notification failed", failure);
                }
            }
            final Object[] pets = pc.getPetList().values().toArray();
            try {
                for (int i = 0; i < pets.length; i++) {
                    if (pets[i] == this) {
                        SC_ReturnedStat.sendPetParty(pc, i * 3, getId(), false);
                        break;
                    }
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Summon party notification failed", failure);
            }
            pc.getPetList().remove(Integer.valueOf(getId()), this);
        }
        try {
            super.deleteMe();
        } finally {
            _master = null;
        }
    }

	public synchronized void liberate() {
        if (_destroyed || isDead() || isDeathProcessing()) return;
		L1MonsterInstance monster = new L1MonsterInstance(getNpcTemplate());
		monster.setId(IdFactory.getInstance().nextId());

		monster.setX(getX());
		monster.setY(getY());
		monster.setMap(getMapId());
		monster.setHeading(getHeading());
		monster.set_storeDroped(true);
		monster.setInventory(getInventory());
		setInventory(null);
		monster.setCurrentHp(getCurrentHp());
		monster.setCurrentMp(getCurrentMp());
		monster.setExp(0);
		monster.setLawful(0);

		deleteMe();
		CWorld.getInstance().storeAndEnterWorld(monster);
	}

	public void setTarget(L1Character target) {
		if (target != null
				&& (_currentPetStatus == 1 || _currentPetStatus == 2 || _currentPetStatus == 5)) {
			setHate(target, 0);
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	public void setMasterTarget(L1Character target) {
		if (target != null
				&& (_currentPetStatus == 1 || _currentPetStatus == 5)) {
			setHate(target, 0);
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	@Override
	public void onAction(L1PcInstance attacker) {
		if (attacker == null) {
			return;
		}
		L1Character cha = this.getMaster();
		if (cha == null) {
			return;
		}
		L1PcInstance master = (L1PcInstance) cha;
		if (master.get_teleport()) {
			return;
		}
		if (AreaBasedRule.eitherInSafetyZone(this, attacker)
				&& isExsistMaster()) {
			CAttackAction.swingOnly(attacker, this);
			return;
		}

		if (attacker.checkNonPvP(attacker, this)) {
			return;
		}

		CAttackAction.attackPcNpc(attacker, this, false);
	}

	@Override
	public void onTalkAction(L1PcInstance player) {
		if (isDead()) {
			return;
		}
		if (_master.equals(player)) {
			SC_PetMenuPacket.sendTwice(player, this, 0);
		}
	}

	@Override
	public void onFinalAction(L1PcInstance player, String action) {
		int status = ActionType(action);
		if (status == 0) {
			return;
		}
		if (status == 6) {
			if (_tamed) {
				liberate();
			} else {
				onDeath(null);
			}
		} else {
			Object[] petList = _master.getPetList().values().toArray();
			L1SummonInstance summon = null;
			for (Object petObject : petList) {
				if(petObject == null) continue;
				if (petObject instanceof L1SummonInstance) {
					summon = (L1SummonInstance) petObject;
					summon.set_currentPetStatus(status);
				} else {
				}
			}
		}
	}

	@Override
	public void onPerceive(L1PcInstance perceivedFrom) {
		if (perceivedFrom == null) return;
		
		if (SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(perceivedFrom, this, perceivedFrom)) {
			perceivedFrom.addKnownObject(this);
		}
	}

	@Override
	public void onItemUse() {
		if (!isActived()) {
			useItem(CNpcItemUse.USEITEM_HASTE, 100);
		}
		if (getCurrentHp() * 100 / getMaxHp() < 40) {
			useItem(CNpcItemUse.USEITEM_HEAL, 100);
		}
	}

	@Override
	public void onGetItem(L1ItemInstance item) {
		if (getNpcTemplate().get_digestitem() > 0) {
			setDigestItem(item);
		}
		CNpcItemUse.OnGetItem(this, item.getItem().getItemId());
	}

	private int ActionType(String action) {
		int status = 0;
		if (action.equalsIgnoreCase("aggressive")) { 
			status = 1;
		} else if (action.equalsIgnoreCase("defensive")) { 
			status = 2;
		} else if (action.equalsIgnoreCase("stay")) { 
			status = 3;
		} else if (action.equalsIgnoreCase("extend")) { 
			status = 4;
		} else if (action.equalsIgnoreCase("alert")) { 
			status = 5;
		} else if (action.equalsIgnoreCase("dismiss")) { 
			status = 6;
		}
		return status;
	}

	@Override
	public void setCurrentHp(int i) {
		super.setCurrentHp(i);
		if (_master instanceof L1PcInstance) {
			L1PcInstance Master = (L1PcInstance) _master;
			SC_HPMeter.send(Master, this);
		}
	}

    @Override
    protected void onNpcAtomicHpChanged(int hp) {
        if (_master instanceof L1PcInstance) SC_HPMeter.send((L1PcInstance) _master, this);
    }

	@Override
	public void setCurrentMp(int i) {
		super.setCurrentMp(i);
	}

	public void set_currentPetStatus(int i) {
		_currentPetStatus = i;
		if (_currentPetStatus == 5) {
			setHomeX(getX());
			setHomeY(getY());
		}

		if (_currentPetStatus == 3) {
			allTargetClear();
		} else {
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	public int get_currentPetStatus() {
		return _currentPetStatus;
	}

	public boolean isExsistMaster() {
		boolean isExistMaster = false;
		if (this.getMaster() != null) {
			String masterName = this.getMaster().getName();
			if (CWorld.getInstance().getPlayer(masterName) != null) {
				isExistMaster = true;
			}
		}
		return isExistMaster;
	}

	@Override
	public boolean checkCondition(){
		if(_master == null)	{
			return true;
		}

		if( _master instanceof L1PcInstance && ((L1PcInstance)_master).isInWarArea()){

			for (L1PcInstance visiblePc : CWorld.getInstance().getVisiblePlayer(this)) {
			    SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(visiblePc, this, visiblePc);
			}		
			deleteMe();
			_master = null;
			return true;
		}
		return false;
	}
	
	private static int _instanceType = -1;
	@Override
	public int getL1Type(){
		return _instanceType == -1 ? _instanceType = super.getL1Type() | L1Type.L1TYPE_SUMMON : _instanceType;		
	}
}
