package l1j.server.server.model.Instance;

import l1j.server.server.datatables.CObjectDB;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.world.CWorldWork;

import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_PetMenuPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ReturnedStat;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.action.dPetDefault;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.templates.CNPCClassConst;
public class CSummon extends CNPC {
	private static final long serialVersionUID = 1L;

	private static final long SUMMON_TIME = 3600000L;
	private static final int TIMER_LIFETIME = 1;
	private static final int TIMER_LIFETIME_GENERATION = 1;
    private static final int TIMER_DEATH_RETURN = 0x53554D52;
    private static final long DEATH_RETURN_RETRY_MS = 1000L;
    private int deathReturnGeneration;
    private final int summonerId;
    private static final Logger LOG = Logger.getLogger(CSummon.class.getName());
	private int _currentPetStatus;
	private boolean _tamed;
	private boolean _isReturnToNature = false;

	// 타겟이 없는 경우의 처리
	@Override
	public boolean noTarget() {
		final CCreature master = _master;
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


	public CSummon(CNPCClassConst template, User master) {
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
        try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                if (pc != null)
                    onPerceive(pc);
            }
        }
		
		master.addPet(this);
		SC_ReturnedStat.sendPetParty(master, (master.getPetList().size() + 1) * 3, getId(), true);
		
		CNPC Npc = (CNPC) this;
		Npc.startAI();

		armLifetimeTimer();
		
	}

	public CSummon(CNPC target, User master,boolean isCreateZombie) {
		super(null);
        summonerId = master.getId();
		setId(IdFactory.getInstance().nextId());

		if (isCreateZombie) { 
			int npcId = 45065;
			User pc = (User) master;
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
			CNPCClassConst template = CObjectDB.GetNPC(npcId);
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

        if (target instanceof CMonster monster) monster.PrepareDropForTransfer();

		setInventory(target.getInventory());
		target.setInventory(null);

		_currentPetStatus = 3;
		_tamed = true;

		for (CNPC each : master.getPetList().values()) {
			if(each != null)
				each.targetRemove(target);
		}

		target.deleteMe();
		CWorld.getInstance().storeAndEnterWorld(this);
        try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                if(pc != null)
                    onPerceive(pc);
            }
        }
		master.addPet(this);
		SC_ReturnedStat.sendPetParty(master, (master.getPetList().size() + 1) * 3, getId(), true);

		armLifetimeTimer();
	}

    /** The actor pointer can be cleared before the world unregisters a summon. */
    public int GetSummonerId() { return summonerId; }

    // World removal holds an ID stripe. Never enter a PC or NPC monitor here.
    public void UnlinkSummonedNpc() {
        final User previous = _master;
        if (previous != null) previous.getPetList().remove(getId(), this);
    }

    private boolean CanSummon(User owner) {
        final User previous = _master;
        if (previous == null || previous.getId() != summonerId || owner.getId() != summonerId
                || isDead() || isDeathProcessing() || isDestroyed() || getCurrentHp() <= 0) return false;
        // Never steal a still-connected actor or redirect an in-flight logout settlement.
        return previous == owner || previous.isLogoutComplete()
                || (!previous.isLogoutStarted() && previous.getNetConnection() == null);
    }

    /** Reattach an existing live actor only. Keep its original AI, lifetime,
     * inventory and map. Death settlement is synchronized on this same actor. */
    public boolean SummonPendingSummonOrPet(User owner, CUserSocket session, int stamp, long sid) {
        if (!CanSummon(owner) || !owner.isItemTransferSession(session, stamp)) return false;
        final CWorld world = CWorld.getInstance();
        final var pets = owner.GetSummonList(); // lazy allocation can take the PC lock
        synchronized (this) {
            final User previous = _master;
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
        scheduleSummonTimer(TIMER_LIFETIME, TIMER_LIFETIME_GENERATION, SUMMON_TIME);
    }

    private void scheduleSummonTimer(int timer, int generation, long delay) {
        if (CIOThreadCallback.getInstance().tryScheduleNpcTimer(this, timer, generation, delay)) return;
        // A full NPC queue must not strand a death settlement. Only the world
        // generation crosses the timer boundary, never the owner or summon.
        final long identity = CWorld.getInstance().smartIdOf(this);
        if (identity == 0L) return;
        CWorldWork.scheduleActorTimer(identity, delay, sid -> {
            if (CWorld.getInstance().findObjectBySmartId(sid) instanceof CSummon summon)
                summon.TimerExpired(timer, generation);
        }, null);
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
	public void receiveDamage(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    @Override
    public void receiveSpellHpDrain(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, true);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, false);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion, boolean spellHpDrain) {
		if (getCurrentHp() > 0) {
			if (damage > 0) {
				setHate(attacker, 0); 
				if(hasSkillEffect(CSkillId.FOG_OF_SLEEPING)){
					removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
				}else if (hasSkillEffect(CSkillId.PHANTASM)){
					removeSkillEffect(CSkillId.PHANTASM);
				}
				if (!isExsistMaster()) {
					_currentPetStatus = 1;
					setTarget(attacker);
				}
			}

			if (attacker instanceof User && damage > 0) {
				User player = (User) attacker;
				player.set_pet_target(this);
			}

			int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);
            if (newHp == 0) onDeath(attacker);
        }
	}

    @Override
    protected synchronized void onDeath(CCreature lastAttacker) {
        if (!Die()) return;
        setStatus(ActionCodes.ACTION_Die);
        releaseNpcTileNow();
        finishSummonDeath();
    }

    // A roster snapshot can outlive a handoff to another session.
    final synchronized void onOwnerLogout(User owner) {
        if (_master != owner) {
            owner.getPetList().remove(getId(), this);
            return;
        }
        try {
            onDeath(null);
        } finally {
            // Retries for an offline owner use this actor's tile. Retain the
            // actor and any outstanding stacks, not the disconnected session.
            if (_master == owner && isDead()) {
                owner.getPetList().remove(getId(), this);
                _master = null;
            }
        }
    }

    // Keep death processing open until every confirmed transfer settles.
    private synchronized void finishSummonDeath() {
        if (_destroyed || !isDead() || !isDeathProcessing()) return;
        boolean settled = false;
        final CInventory source = getInventoryIfPresent();
        try {
            final User master = _master;
            // The initial logout transfer can still precede the final save.
            final var masterInventory = master != null && !master.isLogoutComplete()
                    && CWorld.getInstance().getPlayer(master.getName()) == master
                    ? master.getInventory() : null;
            while (source != null && !source.getItems().isEmpty()) {
                final CItem item = source.getItems().get(0);
                if (item == null) return;
                final int count = item.getCount();
                if (count <= 0) return;
                final boolean sentToOwner = masterInventory != null
                        && masterInventory.CheckAddableTransfer(item, count) == CInventory.OK
                        && source.tradeItem(item, count, masterInventory) != null;
                if (!sentToOwner) {
                    final CInventory ground = CWorld.getInstance().getInventory(getX(), getY(), getMapId());
                    if (source.tradeItem(item, count, ground) == null) return;
                }
                // An unretired stack is still pending. Do not announce it twice.
                if (source.GetByServerID(item.getId()) == item) return;
                if (sentToOwner) notifyReturn(master, item);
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
        scheduleSummonTimer(TIMER_DEATH_RETURN, deathReturnGeneration, DEATH_RETURN_RETRY_MS);
    }

	public synchronized void returnToNature() {
        if (_destroyed || isDead() || isDeathProcessing()) return;
        if (_tamed) {
            liberate();
            return;
        }
        if (!returnSummonItems()) return;
        _isReturnToNature = true;
        deleteMe();
    }

    // A refused transfer must leave this live summon and its remaining stacks
    // available for a later return. Never redirect an admitted owner's stack
    // to the ground just because an earlier stack did not fit.
    private boolean returnSummonItems() {
        final CInventory source = getInventoryIfPresent();
        if (source == null || source.getItems().isEmpty()) return true;
        final User owner = _master;
        if (owner == null || owner.isLogoutComplete()) return false;
        final var bag = owner.getInventory();
        for (CItem item : source.getItems()) {
            if (item == null) return false;
            final int count = item.getCount();
            if (count <= 0) return false;
            final boolean fits = bag.CheckAddableTransfer(item, count) == CInventory.OK;
            final CInventory target = fits ? bag : CWorld.getInstance().getInventory(getX(), getY(), getMapId());
            if (source.tradeItem(item, count, target) == null || source.GetByServerID(item.getId()) == item)
                return false;
            if (fits) notifyReturn(owner, item);
        }
        return source.getItems().isEmpty();
    }

    private void notifyReturn(User owner, CItem item) {
        try {
            SC_ServerMessage.send(owner, 143, getName(), item.getLogName());
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Summon return notification failed", failure);
        }
    }

    @Override
    public synchronized void deleteMe() {
        if (_destroyed) return;
        final CInventory source = getInventoryIfPresent();
        if (source != null && !source.getItems().isEmpty()) {
            // Death owns its own retry. Live replacement and war-zone removal
            // must not let CNPC.clearItems discard a pending transfer either.
            if (isDead() || isDeathProcessing() || !returnSummonItems()) return;
        }
        final CCreature master = _master;
        if (master instanceof User pc) {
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
		CMonster monster = new CMonster(getNpcTemplate());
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

	public void setTarget(CCreature target) {
		if (target != null
				&& (_currentPetStatus == 1 || _currentPetStatus == 2 || _currentPetStatus == 5)) {
			setHate(target, 0);
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	public void setMasterTarget(CCreature target) {
		if (target != null
				&& (_currentPetStatus == 1 || _currentPetStatus == 5)) {
			setHate(target, 0);
			if (!isAiRunning()) {
				startAI();
			}
		}
	}

	@Override
	public void onAction(User attacker) {
		if (attacker == null) {
			return;
		}
		CCreature cha = this.getMaster();
		if (cha == null) {
			return;
		}
		User master = (User) cha;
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
    public void onTalkAction(User player) {
        if (player != null && _master == player && !_destroyed && !isDead()) {
            SC_PetMenuPacket.sendTwice(player, this, 0);
        }
    }

    @Override
    public void onFinalAction(User player, String action) {
        if (player == null || action == null) return;
        final int status = ActionType(action);
        if (status == 0) return;
        synchronized (this) {
            if (_master != player || _destroyed || isDead() || isDeathProcessing()) return;
            if (status == 6) {
                if (_tamed) liberate();
                else onDeath(null);
                return;
            }
        }
        // Visit a stable roster without nesting different summon monitors.
        for (var pet : player.getPetList().values()) {
            if (pet instanceof CSummon summon) summon.applyOwnerCommand(player, status);
        }
    }

    private synchronized void applyOwnerCommand(User owner, int status) {
        if (_master == owner && !_destroyed && !isDead() && !isDeathProcessing())
            set_currentPetStatus(status);
    }

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;
		
		if (SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(perceivedFrom, this, perceivedFrom)) {
			perceivedFrom.addKnownObject(this);
		}
	}

	@Override
	public void onItemUse() {
		useSummonItems();
	}

	@Override
	public void onGetItem(CItem item) {
		receiveSummonItem(item);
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
        final User owner = _master;
        if (owner != null) SC_HPMeter.send(owner, this);
    }

    @Override
    protected void onNpcAtomicHpChanged(int hp) {
        final User owner = _master;
        if (owner != null) SC_HPMeter.send(owner, this);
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
        final User owner = _master;
        return owner != null && CWorld.getInstance().getPlayer(owner.getName()) == owner;
    }

    @Override
    public boolean checkCondition() {
        final User owner = _master;
        if (owner == null) return true;
        if (!owner.isInWarArea()) return false;
        try (var neighbors = CWorld.getInstance().GetNeighborUsers(this, -1)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User viewer = neighbors.get(index);
                SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(viewer, this, viewer);
            }
        }
        synchronized (this) {
            if (_master == owner) deleteMe();
        }
        return true;
    }

	private static int _instanceType = -1;
	@Override
	public int getObjectTypeMask(){
		return _instanceType == -1 ? _instanceType = super.getObjectTypeMask() | CObjectType.SUMMON : _instanceType;
	}
}
