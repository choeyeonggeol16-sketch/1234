package l1j.server.server.model.inventory.warehouse;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

public class WarehouseManager {
    private static final java.util.concurrent.atomic.AtomicLong SESSION_LEASES =
            new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(WarehouseManager.class.getName());

    public static long nextSessionLease() {
        final long lease = SESSION_LEASES.incrementAndGet();
        if (lease <= 0L) throw new IllegalStateException("Warehouse session lease exhausted");
        return lease;
    }

    static boolean currentSession(L1PcInstance pc, CUserSocket session, int stamp, long lease) {
        return session != null && session.ownsReadyGameSession() && session.isCurrentCharacter(pc)
                && pc.getSessionStamp() == stamp && !pc.isLogoutStarted()
                && pc.getWarehouseCacheLease() == lease
                && CWorld.getInstance().findObject(pc.getId()) == pc;
    }

    /**
     * True: caller may continue immediately. False: either one cold request
     * was admitted, joined, or this request was refused. No new executor/queue.
     * SQL and publication share the existing character/warehouse DB lanes.
     */
    public static boolean RequestLoadItems(L1PcInstance pc, Warehouse warehouse, int generation, Runnable onReady) {
        if (pc == null || warehouse == null || onReady == null) return false;
        final CUserSocket session = pc.getNetConnection();
        final int stamp = pc.getSessionStamp();
        final long lease = pc.getWarehouseCacheLease();
        if (session == null || lease <= 0L) return false;
        final long ticket;
        synchronized (session) {
            if (!currentSession(pc, session, stamp, lease)
                    || generation == 0 || session.WarehouseViewGeneration() != generation
                    || warehouse.cacheSessionLease != lease) return false;
            if (warehouse.ItemsLoaded(lease)) return true;
            for (;;) {
                final long candidate = nextSessionLease();
                final long actual = warehouse.beginLazyLoad(lease, candidate);
                if (actual == -1L) return true;
                if (actual == 0L) return false;
                // A new dialogue can join the existing SQL ticket. An identical
                // pending request keeps its first payload, never a second transfer.
                session.DeferWarehouseLoad(actual, generation, onReady);
                // A cancelled CIO registration may finish the old ticket without
                // the session monitor. Do not leave a continuation on that ticket.
                if (!warehouse.isLazyLoadCurrent(lease, actual)) {
                    session.TakeWarehouseLoad(actual);
                    if (!currentSession(pc, session, stamp, lease)) return false;
                    continue;
                }
                if (actual != candidate) return false;
                ticket = actual;
                break;
            }
        }
        try {
            CacheD.getInstance().submitDbJobOrdered(pc.getId(), warehouse.transferOrderKey(), () -> {
                boolean installed = false;
                try {
                    if (currentSession(pc, session, stamp, lease) && warehouse.isLazyLoadCurrent(lease, ticket)) {
                        final var rows = warehouse.readLazySnapshot();
                        installed = warehouse.installLazySnapshot(lease, ticket, pc, session, stamp, rows);
                    }
                } catch (Exception failure) {
                    LOG.log(java.util.logging.Level.WARNING, "Warehouse load failed: " + warehouse.getName(), failure);
                } catch (Error fatal) {
                    cancelLazyLoad(session, warehouse, ticket);
                    throw fatal;
                }
                final boolean ready = installed;
                try {
                    CIOThreadCallback.getInstance().completeSession(session, () -> {
                        // completeSession already owns the session monitor.
                        final boolean finished = warehouse.finishLazyLoad(ticket);
                        final Runnable resume = session.TakeWarehouseLoad(ticket);
                        if (!finished || resume == null || !currentSession(pc, session, stamp, lease)) return;
                        if (ready && warehouse.ItemsLoaded(lease)) resume.run();
                        else SC_SystemMessage.send(pc, "창고를 불러오지 못했습니다. 다시 이용해 주세요.");
                    }, failure -> {
                        if (failure != null) {
                            cancelLazyLoad(session, warehouse, ticket);
                            LOG.log(java.util.logging.Level.FINE, "Warehouse request completion cancelled", failure);
                        }
                    });
                } catch (RuntimeException failure) {
                    cancelLazyLoad(session, warehouse, ticket);
                    LOG.log(java.util.logging.Level.WARNING, "Warehouse completion rejected", failure);
                } catch (Error fatal) {
                    cancelLazyLoad(session, warehouse, ticket);
                    throw fatal;
                }
            });
        } catch (RuntimeException failure) {
            cancelLazyLoad(session, warehouse, ticket);
            LOG.log(java.util.logging.Level.WARNING, "Warehouse DB request rejected", failure);
            SC_SystemMessage.send(pc, "창고 처리가 지연되고 있습니다. 다시 이용해 주세요.");
        } catch (Error fatal) {
            cancelLazyLoad(session, warehouse, ticket);
            throw fatal;
        }
        return false;
    }

    // Shared cold ticket: no per-member cache lease or waiter queue.
    public static boolean RequestClanLoadItems(L1PcInstance pc, ClanWarehouse vault,
            L1Clan clan, int objectId, int kind, int generation, Runnable onReady) {
        if (pc == null || vault == null || clan == null || onReady == null) return false;
        final CUserSocket session = pc.getNetConnection();
        final int stamp = pc.getSessionStamp();
        final long sessionLease = pc.getWarehouseCacheLease();
        if (session == null || sessionLease <= 0L) return false;
        final long ticket;
        synchronized (session) {
            if (!currentSession(pc, session, stamp, sessionLease) || pc.getClan() != clan
                    || !vault.HasPledgeMember(pc)
                    || !session.IsPendingClanWarehouseLoad(pc, objectId, kind, generation, clan.getClanId()))
                return false;
            if (vault.ItemsLoaded()) return true;
            final long candidate = nextSessionLease();
            final long admitted = vault.beginClanLazyLoad(clan, candidate);
            if (admitted == -1L) return true;
            if (admitted != candidate) {
                SC_SystemMessage.send(pc, "혈맹 창고를 불러오는 중이거나 이전 처리가 진행 중입니다. 다시 이용해 주세요.");
                return false;
            }
            ticket = admitted;
        }
        try {
            CacheD.getInstance().submitDbJobOrdered(vault.transferOrderKey(), () -> {
                boolean installed = false;
                try {
                    if (vault.isClanLazyLoadCurrent(clan, ticket)) {
                        final var rows = vault.readLazySnapshot();
                        installed = vault.installClanLazySnapshot(clan, ticket, rows);
                    }
                } catch (Exception failure) {
                    LOG.log(java.util.logging.Level.WARNING, "Pledge warehouse load failed: " + vault.getName(), failure);
                } finally { vault.finishLazyLoad(ticket); }
                final boolean ready = installed;
                try {
                    CIOThreadCallback.getInstance().completeSession(session, () -> {
                        if (!currentSession(pc, session, stamp, sessionLease) || pc.getClan() != clan
                                || !vault.HasPledgeMember(pc)
                                || !session.IsPendingClanWarehouseLoad(pc, objectId, kind, generation, clan.getClanId())) return;
                        if (ready && vault.ItemsLoaded()) onReady.run();
                        else SC_SystemMessage.send(pc, "혈맹 창고를 불러오지 못했습니다. 다시 이용해 주세요.");
                    }, failure -> {
                        if (failure != null) LOG.log(java.util.logging.Level.FINE, "Pledge warehouse completion cancelled", failure);
                    });
                } catch (RuntimeException failure) {
                    LOG.log(java.util.logging.Level.WARNING, "Pledge warehouse completion rejected", failure);
                }
            });
        } catch (RuntimeException failure) {
            vault.finishLazyLoad(ticket);
            LOG.log(java.util.logging.Level.WARNING, "Pledge warehouse DB request rejected", failure);
            SC_SystemMessage.send(pc, "혈맹 창고 처리가 지연되고 있습니다. 다시 이용해 주세요.");
        } catch (Error fatal) {
            vault.finishLazyLoad(ticket);
            throw fatal;
        }
        return false;
    }

    private static void cancelLazyLoad(CUserSocket session, Warehouse warehouse, long ticket) {
        warehouse.finishLazyLoad(ticket);
        // Called even under the CIO shard monitor on registration rejection.
        // TakeWarehouseLoad is CAS-only and cannot remove a different ticket.
        session.TakeWarehouseLoad(ticket);
    }

    public PrivateWarehouse bindPrivateWarehouse(String name, long lease) {
        return (PrivateWarehouse) plist.bindWarehouse(name, lease);
    }

    public ElfWarehouse bindElfWarehouse(String name, long lease) {
        return (ElfWarehouse) elist.bindWarehouse(name, lease);
    }

    public SupplementaryService bindSupplementaryService(String name, long lease) {
        return (SupplementaryService) supplist.bindWarehouse(name, lease);
    }

    public SpecialWarehouse bindSpecialWarehouse(String name, long lease) {
        return (SpecialWarehouse) speciallist.bindWarehouse(name, lease);
    }

    public void releaseSessionWarehouses(String account, String character, long lease) {
        if (lease <= 0L) return;
        release(plist, account, lease);
        release(elist, account, lease);
        release(supplist, account, lease);
        release(speciallist, character, lease);
    }

    private static void release(WarehouseList list, String name, long lease) {
        try {
            list.releaseWarehouse(name, lease);
        } catch (RuntimeException failure) {
            // Keep the cache fail-closed if world removal or a fence fails;
            // do not abort other logout cleanup.
            LOG.log(java.util.logging.Level.SEVERE, "Warehouse retirement failed: " + name, failure);
        }
    }
	
	private static final WarehouseManager INSTANCE = new WarehouseManager();
	private final PrivateWarehouseList plist = new PrivateWarehouseList();
	private final ElfWarehouseList elist = new ElfWarehouseList();
	private final ClanWarehouseList clist = new ClanWarehouseList();
	private final SupplementaryServiceList supplist = new SupplementaryServiceList();
	private final SpecialWarehouseList speciallist = new SpecialWarehouseList();
	
	public static WarehouseManager getInstance() {
		return INSTANCE;
	}

	public PrivateWarehouse getPrivateWarehouse(String name) {
		return (PrivateWarehouse) plist.findWarehouse(name);
	}
	
	public ElfWarehouse getElfWarehouse(String name) {
		return (ElfWarehouse) elist.findWarehouse(name);
	}
	
	public ClanWarehouse getClanWarehouse(String name) {
		return (ClanWarehouse) clist.findWarehouse(name);
	}

    public ClanWarehouse peekClanWarehouse(String name) {
        return (ClanWarehouse) clist.peekWarehouse(name);
    }
	
	public SupplementaryService getSupplementaryService(String name) {
		return (SupplementaryService) supplist.findWarehouse(name);
	}
	
	public SpecialWarehouse getSpecialWarehouse(String name) {
		return (SpecialWarehouse) speciallist.findWarehouse(name);
	}
	
	
	/**아이템삭제 명령어*/
	public PrivateWarehouse getPrivateItems(String name) {
		return (PrivateWarehouse) plist.findWarehouse(name);
	}
	
	public ElfWarehouse getElfItems(String name) {
		return (ElfWarehouse) elist.findWarehouse(name);
	}
	
	public ClanWarehouse getClanItems(String name) {
		return (ClanWarehouse) clist.findWarehouse(name);
	}
	
	public SupplementaryService getSupplementaryItems(String name) {
		return (SupplementaryService) supplist.findWarehouse(name);
	}
	
	public void delPrivateWarehouse(String name) {
		plist.delWarehouse(name);
	}
	
	public void delElfWarehouse(String name) {
		elist.delWarehouse(name);
	}
	
    public void retireDisbandedClanWarehouse(String name, ClanWarehouse expected) {
        clist.retireEmptyClanWarehouseWhenIdle(name, expected);
    }

	public void delClanWarehouse(String name) {
		clist.delWarehouse(name);
	}
	
	public void delSupplementaryService(String name) {
		supplist.delWarehouse(name);
	}
	
	public void delSpecialWarehouse(String name) {
		speciallist.delWarehouse(name);
	}
}
