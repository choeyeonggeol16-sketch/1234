/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model;

import l1j.server.server.datatables.CObjectDB;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.SortedSet;
import java.util.TimeZone;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.datatables.UBSpawnTable;
import l1j.server.server.datatables.UBTable;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.L1Item;
import l1j.server.server.utils.IntRange;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.L1GroundInventory;

// Referenced classes of package l1j.server.server.model:
// L1UltimateBattle

public class L1UltimateBattle {
	private int _locX;

	private int _locY;

	private L1Location _location;

	private short _mapId;

	private int _locX1;

	private int _locY1;

	private int _locX2;

	private int _locY2;

	private int _ubId;

	private int _pattern;

	private volatile boolean _isNowUb;

	private volatile boolean _active;

	private int _minLevel;

	private int _maxLevel;

	private int _maxPlayer;

	private boolean _enterRoyal;

	private boolean _enterKnight;

	private boolean _enterMage;

	private boolean _enterElf;

	private boolean _enterDarkelf;

	private boolean _enterDragonknight;

	private boolean _enterBlackwizard;

	private boolean _enter전사;

	private boolean _enterMale;

	private boolean _enterFemale;

	private boolean _usePot;

	private int _hpr;

	private int _mpr;

	private static final int BEFORE_MINUTE = 5;

	private CUltimateBattleTimer battleTimer;

	private Set<Integer> _managers = new HashSet<Integer>();

	private SortedSet<Integer> _ubTimes = new TreeSet<Integer>();

	private static final Logger _log = Logger.getLogger(L1UltimateBattle.class.getName());

	private static final L1PcInstance[] NO_MEMBERS = new L1PcInstance[0];
	private final CopyOnWriteArrayList<L1PcInstance> _members = new CopyOnWriteArrayList<>();

	private void sendRoundMessage(int curRound) {
		switch (_ubId) {
		case 1:
		case 2:
		case 3:
		case 5:
			if (curRound == 1) {
				sendMessage("콜롯세움 관리인: 제 1 군 투입!"); // 스타트
			} else if (curRound == 2) {
				sendMessage("콜롯세움 관리인: 제 2 군 투입!"); // 스타트
			} else if (curRound == 3) {
				sendMessage("콜롯세움 관리인: 제 3 군 투입!"); // 스타트
			} else if (curRound == 4) {
				sendMessage("콜롯세움 관리인: 최종전 개시! 제한 시간은 5분 입니다"); // 스타트
			}
			break;
		case 4:
			if (curRound == 1) {
				sendMessage("콜롯세움 관리인: 제 1 군 투입!"); // 스타트
			} else if (curRound == 2) {
				sendMessage("콜롯세움 관리인: 제 2 군 투입!"); // 스타트
			} else if (curRound == 3) {
				sendMessage("콜롯세움 관리인: 최종전 개시! 제한 시간은 5분 입니다"); // 스타트
			}
			break;
		}
	}

	private static final int[][] SUPPLY_ITEMS = {
        {L1ItemId.ADENA, 1000, 60, L1ItemId.POTION_OF_CURE_POISON, 3, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 5, 20, L1ItemId.POTION_OF_GREATER_HEALING, 3, 20, 40317, 1, 5, 40079, 1, 10},
        {L1ItemId.ADENA, 5000, 50, L1ItemId.POTION_OF_CURE_POISON, 7, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 10, 20, L1ItemId.POTION_OF_GREATER_HEALING, 5, 20, 40317, 1, 7, 40093, 1, 10, 40079, 1, 10},
        {L1ItemId.ADENA, 10000, 30, L1ItemId.POTION_OF_CURE_POISON, 7, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 20, 20, L1ItemId.POTION_OF_GREATER_HEALING, 10, 10, 40317, 1, 10, 40094, 1, 10, 40079, 1, 10},
        {L1ItemId.ADENA, 3000, 50, L1ItemId.POTION_OF_CURE_POISON, 5, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 10, 20, L1ItemId.POTION_OF_GREATER_HEALING, 5, 20, 40317, 1, 7, 40093, 1, 10},
        {L1ItemId.ADENA, 5000, 30, L1ItemId.POTION_OF_CURE_POISON, 10, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 15, 20, L1ItemId.POTION_OF_GREATER_HEALING, 7, 10, 40317, 1, 10, 40094, 1, 10},
        {L1ItemId.ADENA, 200, 60, L1ItemId.POTION_OF_CURE_POISON, 3, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 5, 20, 40317, 1, 5, 40079, 1, 10},
        {L1ItemId.ADENA, 500, 50, L1ItemId.POTION_OF_CURE_POISON, 7, 20, L1ItemId.POTION_OF_EXTRA_HEALING, 12, 20, L1ItemId.POTION_OF_GREATER_HEALING, 5, 20, 40317, 1, 7, 40093, 1, 10}
    };
    private static final String[][] SUPPLY_NOTICES = {
        {"콜롯세움 관리인: 제 1 군의 투입이 완료되었습니다.", "콜롯세움 관리인: 1분 후에 제 2 군의 투입이 시작됩니다."},
        {"콜롯세움 관리인: 제 2 군의 투입이 완료되었습니다.", "콜롯세움 관리인: 2분 후에 제 3 군의 투입이 시작됩니다."},
        {"콜롯세움 관리인: 제 3 군까지의 투입이 완료되었습니다.", "콜롯세움 관리인: 6분 후에 최종전이 시작됩니다."},
        {"콜롯세움 관리인: 제 2 군의 투입이 완료되었습니다.", "콜롯세움 관리인: 2분 후에 제 3 군의 투입이 시작됩니다."},
        {"콜롯세움 관리인: 제 3 군까지의 투입이 완료되었습니다.", "콜롯세움 관리인: 6분 후에 최종전이 시작됩니다."},
        {"콜롯세움 관리인: 제 1 군의 투입이 완료되었습니다.", "콜롯세움 관리인: 2분 후에 제 2 군의 투입이 시작됩니다."},
        {"콜롯세움 관리인: 제 2 군까지의 투입이 완료되었습니다.", "콜롯세움 관리인: 6분 후에 최종전이 시작됩니다."}
    };

    private void spawnSupplies(int curRound) {
        final int recipe = switch (_ubId) {
            case 1, 2, 5 -> switch (curRound) {
                case 1 -> 0;
                case 2 -> 1;
                case 3 -> 2;
                default -> -1;
            };
            case 3 -> switch (curRound) {
                case 1 -> 0;
                case 2 -> 3;
                case 3 -> 4;
                default -> -1;
            };
            case 4 -> switch (curRound) {
                case 1 -> 5;
                case 2 -> 6;
                default -> -1;
            };
            default -> -1;
        };
        if (recipe < 0) return;
        final int[] items = SUPPLY_ITEMS[recipe];
        for (int i = 0; i < items.length; i += 3)
            spawnGroundItem(items[i], items[i + 1], items[i + 2]);
        final String[] notices = SUPPLY_NOTICES[recipe];
        sendMessage(notices[0]);
        sendMessage(notices[1]);
    }

    private void removeRetiredMembers() {
        // An accepted transfer may still be on its source map when admission closes.
        _members.removeIf(pc -> pc.isLogoutStarted() || pc.getOnlineStatus() == 0
                || (pc.getMapId() != _mapId && !pc.IsTeleportingTo(_mapId) && pc.getMapId() != _mapId));
    }

	private void sendMessage(String msg) {
		try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
       SC_SystemMessage.nativeWriter(msg),Integer.MIN_VALUE,Integer.MAX_VALUE)) {
for (L1PcInstance pc : getMembersArray()) {
			l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
		}
}
	}

	private void spawnGroundItem(int itemId, int stackCount, int count) {
		L1Item temp = CObjectDB.GetItem(itemId);
		if (temp == null) {
			return;
		}
		L1Location loc = null;
		L1ItemInstance item = null;
		L1GroundInventory ground = null;
		for (int i = 0; i < count; i++) {
			loc = _location
					.randomLocation((getLocX2() - getLocX1()) / 2, false);
			if (temp.isStackable()) {
				item = CObjectDB.CreateItem(itemId);
				item.setEnchantLevel(0);
				item.setCount(stackCount);
				ground = CWorld.getInstance().getInventory(loc.getX(),
						loc.getY(), _mapId);
				try {
					if (ground.CheckAddable(item, stackCount) == CInventory.OK) {
						ground.CreateOrAddItem(item);
					}
				} finally {
					// A failed ground insert or stack merge cannot retain a
					// world-registered, unowned temporary item.
					if (ground.GetByServerID(item.getId()) != item) {
						CWorld.getInstance().removeObject(item);
					}
				}
			} else {
				item = null;
				for (int createCount = 0; createCount < stackCount; createCount++) {
					item = CObjectDB.CreateItem(itemId);
					item.setEnchantLevel(0);
					ground = CWorld.getInstance().getInventory(loc.getX(),
							loc.getY(), _mapId);
					try {
						if (ground.CheckAddable(item, stackCount) == CInventory.OK) {
							ground.CreateOrAddItem(item);
						}
					} finally {
						// A failed ground insert or stack merge cannot retain a
						// world-registered, unowned temporary item.
						if (ground.GetByServerID(item.getId()) != item) {
							CWorld.getInstance().removeObject(item);
						}
					}
				}
			}
		}
	}

	private void clearColosseum() {
		L1MonsterInstance mob = null;
		CInventory inventory = null;
		for (Object obj : CWorld.getInstance().getMapObjects(_mapId)) {
			if (obj instanceof L1MonsterInstance) {
				mob = (L1MonsterInstance) obj;
				if (!mob.isDead()) {
					mob.setDead(true);
					mob.setStatus(ActionCodes.ACTION_Die);
					mob.setCurrentHp(0);
					mob.deleteMe();

				}
			} else if (obj instanceof CInventory) {
				inventory = (CInventory) obj;
				inventory.clearItems();
			}
		}
	}

	public L1UltimateBattle() {
	}

    private enum Phase { OPEN, WARNING, COUNTDOWN, FIRST_ROUND, SPAWN, NEXT_ROUND }

    private static final int[] ROUND_WAIT_SECONDS = {70, 120, 360, 180};
    private static final int[] UB4_WAIT_SECONDS = {120, 360, 180};

    private final class CUltimateBattleTimer implements Runnable {
        private final int[] roundWaits = _ubId == 4 ? UB4_WAIT_SECONDS : ROUND_WAIT_SECONDS;
        private Phase phase = Phase.OPEN;
        private int countdown = 5;
        private int round = 1;
        private int spawnIndex;
        private ArrayList<L1UbSpawn> spawns;
        private CServerTimer deadline;

        private void AddTimer(long delayMs) {
            deadline = CInstanceWork.schedule(this, delayMs);
            if (deadline == null) {
                stop();
                _log.warning("Ultimate battle timer admission rejected for arena " + _ubId);
            }
        }

        @Override
        public void run() {
            synchronized (L1UltimateBattle.this) {
                if (battleTimer != this) return;
                try {
                    TimerExpired();
                } catch (RuntimeException failure) {
                    stop();
                    _log.log(Level.WARNING, "Ultimate battle failed for arena " + _ubId, failure);
                }
            }
        }

        private void TimerExpired() {
            switch (phase) {
                case OPEN -> {
                    removeRetiredMembers();
                    sendMessage("콜롯세움 관리인: 이제 곧 몬스터들이 등장할 것입니다. 건투를 빕니다.");
                    phase = Phase.WARNING;
                    AddTimer(5_000L);
                }
                case WARNING -> {
                    sendMessage("콜롯세움 관리인: 10초뒤에 경기를 시작 합니다.");
                    phase = Phase.COUNTDOWN;
                    AddTimer(5_000L);
                }
                case COUNTDOWN -> {
                    sendMessage("콜롯세움 관리인: " + countdown-- + " !!");
                    if (countdown == 0) phase = Phase.FIRST_ROUND;
                    AddTimer(1_000L);
                }
                case FIRST_ROUND -> {
                    removeRetiredMembers();
                    setNowUb(true);
                    startRound();
                }
                case SPAWN -> spawnNext();
                case NEXT_ROUND -> {
                    removeRetiredMembers();
                    if (++round <= roundWaits.length) startRound();
                    else stop();
                }
            }
        }

        private void startRound() {
            sendRoundMessage(round);
            spawns = UBSpawnTable.getInstance().getPattern(_ubId, _pattern).getSpawnList(round);
            spawnIndex = 0;
            phase = Phase.SPAWN;
            spawnNext();
        }

        private void spawnNext() {
            removeRetiredMembers();
            while (spawnIndex < spawns.size()) {
                final L1UbSpawn spawn = spawns.get(spawnIndex++);
                if (getMembersCount() > 0) spawn.spawnAll();
                final long delay = spawn.getSpawnDelay() * 1_000L;
                if (delay > 0L) {
                    AddTimer(delay);
                    return;
                }
            }
            spawns = null;
            if (getMembersCount() > 0) spawnSupplies(round);
            UBTable.getInstance().writeUbScores(getUbId(), getMembersArray());
            phase = Phase.NEXT_ROUND;
            AddTimer(roundWaits[round - 1] * 1_000L);
        }

    }

    public synchronized void start() {
        StartBattle(0L);
    }

    public synchronized void StartScheduledBattle(long now) {
        // A late callback within the admission minute must not shift the first round.
        StartBattle(Math.floorMod(now, 60_000L));
    }

    private void StartBattle(long elapsedMs) {
        if (battleTimer != null) return;
        _pattern = 1;
        battleTimer = new CUltimateBattleTimer();
        try {
            battleTimer.AddTimer((BEFORE_MINUTE * 60L - 15L) * 1_000L - elapsedMs);
        } catch (RuntimeException failure) {
            stop();
            throw failure;
        }
        if (battleTimer == null) return;
        setActive(true);
        if (getUbId() == 1) {
            CWorld.getInstance().broadcastServerMessage(
                    "5분 후 기란 마을의 무한대전이 시작됩니다. 지금부터 입장가능합니다.");
        }
    }

    public synchronized void stop() {
        StopBattle(true);
    }

    /** Server shutdown owns character evacuation separately. */
    public synchronized void StopBattle(boolean returnPlayers) {
        final CUltimateBattleTimer current = battleTimer;
        battleTimer = null;
        try {
            if (current != null && current.deadline != null) current.deadline.cancel();
            if (returnPlayers && current != null) {
                for (L1PcInstance pc : _members) {
                    try {
                        synchronized (pc) {
                            if (pc.isLogoutStarted() || pc.getOnlineStatus() == 0) continue;
                            if (pc.IsTeleportingTo(_mapId)) pc.CancelTeleport();
                            if (pc.getMapId() != _mapId || pc.get_teleport()) continue;
                            final CSetting settings = CSetting.getInstance();
                            final long point = settings.GetEscapePoint(pc);
                            pc.TeleportToLocation(settings.GetRestartX(point), settings.GetRestartY(point),
                                    settings.GetRestartMap(point), 5, 169, true, false);
                        }
                    } catch (RuntimeException problem) {
                        _log.log(Level.WARNING, "Ultimate battle return failed for " + pc.getId(), problem);
                    }
                }
                if (isNowUb()) clearColosseum();
            }
        } finally {
            clearMembers();
            setNowUb(false);
            setActive(false);
        }
    }

    /** Capacity, the first-round fence, and stop all use this same arena monitor. */
    public synchronized String EnterEventMatch(L1PcInstance pc) {
        if (!isActive() || pc.isLogoutStarted() || pc.getOnlineStatus() == 0 || !canPcEnter(pc)) return "colos2";
        if (isNowUb()) return "colos1";
        removeRetiredMembers();
        if (isMember(pc)) return "";
        if (getMembersCount() >= getMaxPlayer()) return "colos4";
        L1Location loc = _location.randomLocation(10, false);
        synchronized (pc) {
            if (pc.get_teleport() || pc.isLogoutStarted()) return "colos2";
            pc.TeleportToLocation(loc.getX(), loc.getY(), _mapId, pc.getHeading(), 169, true, false);
            if (!pc.IsTeleportingTo(_mapId)) return "colos2";
            addMember(pc);
        }
        return "";
    }

	public void addMember(L1PcInstance pc) {
		_members.addIfAbsent(pc);
	}

	public void removeMember(L1PcInstance pc) {
		_members.remove(pc);
	}

	public void clearMembers() {
		_members.clear();
	}

	public boolean isMember(L1PcInstance pc) {
		return _members.contains(pc);
	}

	public L1PcInstance[] getMembersArray() {
		return _members.toArray(NO_MEMBERS);
	}

	public int getMembersCount() {
		return _members.size();
	}

	private void setNowUb(boolean i) {
		_isNowUb = i;
	}

	public boolean isNowUb() {
		return _isNowUb;
	}

	public int getUbId() {
		return _ubId;
	}

	public void setUbId(int id) {
		_ubId = id;
	}

	public short getMapId() {
		return _mapId;
	}

	public void setMapId(short mapId) {
		this._mapId = mapId;
	}

	public int getMinLevel() {
		return _minLevel;
	}

	public void setMinLevel(int level) {
		_minLevel = level;
	}

	public int getMaxLevel() {
		return _maxLevel;
	}

	public void setMaxLevel(int level) {
		_maxLevel = level;
	}

	public int getMaxPlayer() {
		return _maxPlayer;
	}

	public void setMaxPlayer(int count) {
		_maxPlayer = count;
	}

	public void setEnterRoyal(boolean enterRoyal) {
		this._enterRoyal = enterRoyal;
	}

	public void setEnterKnight(boolean enterKnight) {
		this._enterKnight = enterKnight;
	}

	public void setEnterMage(boolean enterMage) {
		this._enterMage = enterMage;
	}

	public void setEnterElf(boolean enterElf) {
		this._enterElf = enterElf;
	}

	public void setEnterDarkelf(boolean enterDarkelf) {
		this._enterDarkelf = enterDarkelf;
	}

	public void setEnterDragonknight(boolean enterDragonknight) {
		this._enterDragonknight = enterDragonknight;
	}

	public void setEnterBlackwizard(boolean enterBlackwizard) {
		this._enterBlackwizard = enterBlackwizard;
	}

	public void setEnter전사(boolean enter전사) {
		this._enter전사 = enter전사;
	}

	public void setEnterMale(boolean enterMale) {
		this._enterMale = enterMale;
	}

	public void setEnterFemale(boolean enterFemale) {
		this._enterFemale = enterFemale;
	}

	public boolean canUsePot() {
		return _usePot;
	}

	public void setUsePot(boolean usePot) {
		this._usePot = usePot;
	}

	public int getHpr() {
		return _hpr;
	}

	public void setHpr(int hpr) {
		this._hpr = hpr;
	}

	public int getMpr() {
		return _mpr;
	}

	public void setMpr(int mpr) {
		this._mpr = mpr;
	}

	public int getLocX1() {
		return _locX1;
	}

	public void setLocX1(int locX1) {
		this._locX1 = locX1;
	}

	public int getLocY1() {
		return _locY1;
	}

	public void setLocY1(int locY1) {
		this._locY1 = locY1;
	}

	public int getLocX2() {
		return _locX2;
	}

	public void setLocX2(int locX2) {
		this._locX2 = locX2;
	}

	public int getLocY2() {
		return _locY2;
	}

	public void setLocY2(int locY2) {
		this._locY2 = locY2;
	}

	public void resetLoc() {
		_locX = (_locX2 + _locX1) / 2;
		_locY = (_locY2 + _locY1) / 2;
		_location = new L1Location(_locX, _locY, _mapId);
	}

	public L1Location getLocation() {
		return _location;
	}

	public void addManager(int npcId) {
		_managers.add(npcId);
	}

	public boolean containsManager(int npcId) {
		return _managers.contains(npcId);
	}

    public void addUbTime(int time) {
        if (time < 0 || time > 2359 || time % 100 > 59)
            throw new IllegalArgumentException("Invalid ub_time " + time + " for arena " + _ubId);
        _ubTimes.add(time);
    }

    public String getNextUbTime() {
        if (_ubTimes.isEmpty()) return "-";
        SortedSet<Integer> upcoming = _ubTimes.tailSet(localTime(System.currentTimeMillis()));
        int time = (upcoming.isEmpty() ? _ubTimes : upcoming).first();
        return time / 100 + ":" + time % 100 / 10 + time % 10;
    }

    private static int localTime(long now) {
        String zone = Config.TIME_ZONE;
        ZoneId id = zone == null ? ZoneId.of("Asia/Seoul") : TimeZone.getTimeZone(zone).toZoneId();
        var time = Instant.ofEpochMilli(now).atZone(id);
        return time.getHour() * 100 + time.getMinute();
    }

    public boolean checkUbTime() {
        return checkUbTime(System.currentTimeMillis());
    }

    public boolean checkUbTime(long now) {
        return !_ubTimes.isEmpty() && _ubTimes.contains(localTime(now + BEFORE_MINUTE * 60_000L));
    }

	private void setActive(boolean f) {
		_active = f;
	}

	public boolean isActive() {
		return _active;
	}

	public boolean canPcEnter(L1PcInstance pc) {
		_log.log(Level.FINE, "pcname=" + pc.getName() + " ubid=" + _ubId
				+ " minlvl=" + _minLevel + " maxlvl=" + _maxLevel);
		if (!IntRange.includes(pc.getLevel(), _minLevel, _maxLevel)) {
			return false;
		}

		if (!((pc.isCrown() && _enterRoyal) 
	|| (pc.isKnight() && _enterKnight)
	|| (pc.isWizard() && _enterMage)
	|| (pc.isElf() && _enterElf)
	|| (pc.isDarkelf() && _enterDarkelf)
	|| (pc.isDragonknight() && _enterDragonknight) 
	|| (pc.isBlackwizard() && _enterBlackwizard)
	|| (pc.isWarrior() && _enter전사))) {
			return false;
		}

		return true;
	}

	private volatile String[] _ubInfo;

	public String[] makeUbInfoStrings() {
		String nextUbTime = getNextUbTime();
		String[] cached = _ubInfo;
		if (cached != null && nextUbTime.equals(cached[0])) return cached;
		StringBuilder classesBuff = new StringBuilder();
		if (_enterBlackwizard) {
			classesBuff.append("환술사 ");
		}
		if (_enterDragonknight) {
			classesBuff.append("용기사 ");
		}
		if (_enterDarkelf) {
			classesBuff.append("다크엘프 ");
		}
		if (_enterMage) {
			classesBuff.append("마법사 ");
		}
		if (_enterElf) {
			classesBuff.append("요정 ");
		}
		if (_enterKnight) {
			classesBuff.append("기사 ");
		}
		if (_enterRoyal) {
			classesBuff.append("군주 ");
		}
		if (_enter전사) {
			classesBuff.append("전사 ");
		}
		String classes = classesBuff.toString().trim();

		StringBuilder sexBuff = new StringBuilder();
		if (_enterMale) {
			sexBuff.append("남자 ");
		}
		if (_enterFemale) {
			sexBuff.append("여자 ");
		}
		String sex = sexBuff.toString().trim();
		String loLevel = String.valueOf(_minLevel);
		String hiLevel = String.valueOf(_maxLevel);
		String teleport = _location.getMap().isEscapable() ? "가능" : "불가능";
		String res = _location.getMap().isUseResurrection() ? "가능" : "불가능";
		String pot = "가능";
		String hpr = String.valueOf(_hpr);
		String mpr = String.valueOf(_mpr);
		String summon = _location.getMap().isTakePets() ? "가능" : "불가능";
		String summon2 = _location.getMap().isRecallPets() ? "가능" : "불가능";
		_ubInfo = new String[] { nextUbTime, classes, sex, loLevel, hiLevel,
				teleport, res, pot, hpr, mpr, summon, summon2 };
		return _ubInfo;
	}
}
