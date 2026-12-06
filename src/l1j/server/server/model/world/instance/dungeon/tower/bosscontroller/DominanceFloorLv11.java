package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import l1j.server.server.model.world.instance.CInstanceEvents;
import java.util.HashMap;
import java.util.List;
import java.util.Collection;
import java.util.concurrent.Future;
import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;

public class DominanceFloorLv11 implements Runnable {

	private boolean _event = false;
	private boolean _event2 = false;
	private boolean _event3 = false;

	private int _npcid;
	private int _mapx;
	private int _mapy;
	private int _mapid;

	private boolean _END = false;
    private boolean _EVENT1;

	private int stage = 1;

	private static final int EVENT = 1;
	private static final int EVENT2 = 2;
	private static final int END = 3;

	private volatile boolean Running = false;
    private java.util.concurrent.Future<?> eventTask;
    private boolean eventRunning;
    private long eventGeneration;
    private CReservationNPCSpawnTimer.Attempt attempt;
    private final HashMap<Integer, L1NpcInstance> encounterNpcs = new HashMap<>();

	private int Time = 3600;

    DominanceFloorLv11(int bossId, int x, int y, int mapId) {
        _npcid = bossId;
        _mapx = x;
        _mapy = y;
        _mapid = mapId;
    }

	public synchronized void setReady(boolean flag) {
        Running = flag;
        if (!flag) {
            eventGeneration++;
            if (eventTask != null) eventTask.cancel(true);
        }
    }

	public boolean isReady() {
		return Running;
	}

	@Override
	public void run() {
        final long generation;
        synchronized (this) { generation = eventGeneration; }
        runEvent(generation);
    }

    private void runEvent(long generation) {
        synchronized (this) {
            if (generation != eventGeneration || !Running || eventRunning) return;
            eventRunning = true;
        }
        try {
		while (Running && !Thread.currentThread().isInterrupted()) {
			try {
				TimeCheck();
				switch (stage) {
				case EVENT:
					for (L1PcInstance pc : PcCK()) {
						if ((pc.getX() >= 32721 && pc.getX() <= 32753) && (pc.getY() >= 32874 && pc.getY() <= 32904)) {
							pc.TeleportToLocation(32713, 32913, _mapid, pc.getHeading(), 169, true, false);
						}
					}
					spawn(32723, 32904, (short) _mapid, 0, 8500132, ActionCodes.ACTION_Hide);
					spawn(32723, 32903, (short) _mapid, 0, 8500133, ActionCodes.ACTION_Hide);
					spawn(32722, 32902, (short) _mapid, 0, 8500134, ActionCodes.ACTION_Hide);
					spawn(32721, 32902, (short) _mapid, 0, 8500135, ActionCodes.ACTION_Hide);
					spawn(32722, 32903, (short) _mapid, 0, 8500301, ActionCodes.ACTION_Hide);
					l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fV$27679"));
					spawn(32713, 32902, (short) _mapid, 0, 8500130, ActionCodes.ACTION_SwordWalk);
					spawn(32722, 32913, (short) _mapid, 0, 8500131, ActionCodes.ACTION_SwordWalk);
					Thread.sleep(7000);
					l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fY$27689"));
					stage = 2;
				case EVENT2:
					if (_EVENT1 == true) {
						Thread.sleep(15000);
						l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fY$27699"));
						Thread.sleep(3000);
						spawn(_mapx, _mapy, (short) _mapid, 0, 8500137, ActionCodes.ACTION_Appear);
						CWorldObject effect = encounterNpcs.get(8500137);
						if (effect != null && effect instanceof L1NpcInstance) {
							L1NpcInstance npc = (L1NpcInstance) effect;
							deleteNpc(npc);
						}
						Thread.sleep(10000);
                        final var boss = attempt.Publish(ActionCodes.ACTION_Walk);
                        if (boss == null) return;
                        encounterNpcs.put(_npcid, boss);
						stage = 3;
						break;
					}
					Object_Check();
					break;
				case END:
					if (_END == true) {
						l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fY$27707"));
						Thread.sleep(7000);
						l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fY$27708"));
						Running = false;
						break;
					}
					Object_Check();
					break;
				default:
					break;
				}
			} catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                Running = false;
            } catch (RuntimeException failure) {
                if (!encounterNpcs.containsKey(_npcid)) throw failure;
                java.util.logging.Logger.getLogger(getClass().getName()).log(
                        java.util.logging.Level.WARNING, "Dominance floor event failed", failure);
			} finally {
				try {
					Thread.sleep(1000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    Running = false;
                }
			}
		}
        } finally {
            try { reset(); }
            finally {
                synchronized (this) { Running = false; eventRunning = false; }
            }
        }
	}

    synchronized Future<?> Start(CReservationNPCSpawnTimer.Attempt attempt) {
        if (Running || eventRunning) return eventTask;
        this.attempt = attempt;
        Running = true;
        final long generation = ++eventGeneration;
        try {
            return eventTask = CInstanceEvents.schedule(() -> runEvent(generation), 5_000L);
        } catch (RuntimeException failure) {
            Running = false;
            throw failure;
        }
    }

	private void TimeCheck() {
		if (Time > 0) {
			Time--;
		}
		if (Time == 0) {
			Running = false;
		}
	}

	private void Object_Check() {
		L1NpcInstance mob = null;
		for (CWorldObject object : encounterNpcs.values()) {
			if (object instanceof L1MonsterInstance) {
				mob = (L1NpcInstance) object;
				int npc = mob.getNpcTemplate().get_npcId();
				switch (npc) {
				case 8500130:
					if (mob != null && mob.isDead() && _event == false) {
						l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fV$27688"));
						_event = true;
					}
					break;
				case 8500131:
					if (mob != null && mob.isDead() && _event2 == false) {
						l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(PcCK(),SC_PacketBox.nativeGreenWriter("\\fY$27698"));
						_event2 = true;
					}
					break;
				default:
					break;
				}
				if (npc == _npcid) {
					if (mob != null && mob.isDead() && _event3 == false) {
						_event3 = true;
					}
				}
			}
		}
		if (_event == true && _event2 == true) {
			CWorldObject target = encounterNpcs.get(8500301);
			if (target != null && target instanceof L1NpcInstance) {
				L1NpcInstance npc = (L1NpcInstance) target;
				deleteNpc(npc);
			}
			CWorldObject passlock = encounterNpcs.get(8500132);
			if (passlock != null && passlock instanceof L1NpcInstance) {
				L1NpcInstance npc = (L1NpcInstance) passlock;
				deleteNpc(npc);
			}
			CWorldObject passlock2 = encounterNpcs.get(8500133);
			if (passlock2 != null && passlock2 instanceof L1NpcInstance) {
				L1NpcInstance npc = (L1NpcInstance) passlock2;
				deleteNpc(npc);
			}
			CWorldObject passlock3 = encounterNpcs.get(8500134);
			if (passlock3 != null && passlock3 instanceof L1NpcInstance) {
				L1NpcInstance npc = (L1NpcInstance) passlock3;
				deleteNpc(npc);
			}
			CWorldObject passlock4 = encounterNpcs.get(8500135);
			if (passlock4 != null && passlock4 instanceof L1NpcInstance) {
				L1NpcInstance npc = (L1NpcInstance) passlock4;
				deleteNpc(npc);
			}
			_EVENT1 = true;
		}
		if (_event3 == true) {
			_event3 = false;
			_END = true;
		}
	}

    private void reset() {
        for (L1NpcInstance npc : List.copyOf(encounterNpcs.values())) deleteNpc(npc);
    }

    private Collection<L1PcInstance> PcCK() {
        return CWorld.getInstance().getVisiblePlayers(
                l1j.server.server.model.map.L1WorldMap.getInstance().findMap(_mapid));
    }

    private void spawn(int x, int y, short mapId, int heading, int npcId, int action) {
        if (!encounterNpcs.containsKey(npcId))
            encounterNpcs.put(npcId, CDominanceSpawn.Publish(npcId, x, y, attempt.Terrain(), heading, action, false));
    }

	private void deleteNpc(L1NpcInstance npc) {
        encounterNpcs.remove(npc.getNpcId(), npc);
        if (CWorld.getInstance().findObject(npc.getId()) != npc) return;
		if (npc.getNpcId() == 8500301) {
			
			try (var sharedAction = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
			        SC_DoActionGFX.nativeWriter(npc.getId(), ActionCodes.ACTION_On), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
			    for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayer(npc)) {
			        npc.onPerceive(pc);
			        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedAction, pc);
			    }
			} catch (RuntimeException visualFailure) {
                java.util.logging.Logger.getLogger(DominanceFloorLv11.class.getName()).log(
                        java.util.logging.Level.WARNING, "NPC spawn/action visual send failed", visualFailure);
            }
		}
		npc.deleteMe();
	}
}
