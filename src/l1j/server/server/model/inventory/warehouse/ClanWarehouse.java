// 혈맹원이 함께 사용하는 혈맹 창고의 품목과 입출고 내역을 관리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.inventory.warehouse;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import l1j.server.Config;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.storage.CacheD;

public class ClanWarehouse extends Warehouse {
	private static final long serialVersionUID = 1L;
	private volatile int _warehouse;
    private long warehouseUserLease;
    private CUserSocket warehouseUserSession;
    private User warehouseUserPc;
	public ClanWarehouse(String clan) {
		super(clan);
	}

	@Override
	protected int getMax() {
		return Config.MAX_CLAN_WAREHOUSE_ITEM;
	}

    @Override
    public synchronized void loadItems() {
        assertWarehouseActive();
        if (ItemsLoaded()) return;
        if (hasPendingLazyLoad()) throw new IllegalStateException("Pledge warehouse load pending: " + getName());
        assertWarehouseReadsCurrent(CLAN_ROWS);
        try {
            installLoadedSnapshot(readLazySnapshot());
        } catch (SQLException e) {
            throw new IllegalStateException("Warehouse load failed: " + getName(), e);
        }
    }

    static List<CItem> readDetachedSnapshot(ResultSet rows) throws SQLException {
        return readWarehouseRows(rows, CLAN_ROWS);
    }

    public synchronized boolean HasKnownItemsOrPending() {
        return isRetired() || hasPendingLazyLoad() || _items.size() != 0;
    }

	@Override
	public synchronized void insertItem(CItem item) {
        assertWarehouseActive();
        submitWarehouseInsert(CLAN_ROWS, item);
	}

	@Override
	public synchronized void updateItem(CItem item) {
        assertWarehouseActive();
        submitWarehouseUpdate(CLAN_ROWS, item);
	}

	@Override
	public synchronized void deleteItem(CItem item) {
        assertWarehouseActive();
        if (item == null || GetByServerID(item.getId()) != item) {
            throw new IllegalArgumentException("Warehouse item is not owned: " + getName());
        }
        submitWarehouseDelete(CLAN_ROWS, item);
        _items.remove(item);
	}

	public synchronized void deleteAllItems() {
        submitWarehouseDeleteAll(CLAN_ROWS);
	}

	public int getWarehouseUsingChar() {
		return _warehouse;
	}

    public synchronized boolean AcquireWarehouseUser(User pc, CUserSocket session, long lease) {
        if (!ItemsLoaded() || pc == null || session == null || lease <= 0L
                || pc.getId() <= 0 || pc.isLogoutStarted() || pc.isDead()
                || pc.getNetConnection() != session || session.getActiveChar() != pc
                || !session.isConnected() || !CanWithdraw(pc)
                || CacheD.getInstance().hasPendingOwnerApply(transferOrderKey())) return false;

        if (_warehouse != 0) {
            if (warehouseUserLease == lease && warehouseUserSession == session
                    && warehouseUserPc == pc) return true;
            if (warehouseUserSession == null || warehouseUserPc == null) return false;
            if (warehouseUserSession.IsWarehouseLeaseTargetLive(warehouseUserPc)
                    && CanWithdraw(warehouseUserPc)) return false;
            ClearWarehouseUser();
        }
        warehouseUserPc = pc;
        warehouseUserSession = session;
        warehouseUserLease = lease;
        _warehouse = pc.getId();
        return true;
    }

    public synchronized boolean OwnsWarehouseUser(User pc, CUserSocket session, long lease) {
        return ItemsLoaded() && lease > 0L && warehouseUserLease == lease
                && warehouseUserSession == session && warehouseUserPc == pc
                && pc != null && _warehouse == pc.getId() && CanWithdraw(pc);
    }

    public synchronized boolean ReleaseWarehouseUser(CUserSocket session, long lease) {
        if (lease <= 0L || warehouseUserLease != lease || warehouseUserSession != session) return false;
        ClearWarehouseUser();
        return true;
    }

    public synchronized boolean ReleaseWarehouseUser(User pc) {
        if (pc == null || warehouseUserPc != pc) return false;
        ClearWarehouseUser();
        return true;
    }

    public synchronized boolean releaseWarehouseUser(int ownerId) {
        if (ownerId <= 0 || _warehouse != ownerId) return false;
        if (warehouseUserPc != null && !warehouseUserPc.isLogoutStarted()
                && !warehouseUserPc.isDead() && CanWithdraw(warehouseUserPc)) return false;
        ClearWarehouseUser();
        return true;
    }

    boolean HasPledgeMember(User pc) {
        return GetPledgeMember(pc) != null;
    }

    private boolean CanWithdraw(User pc) {
        final CPledge.ClanMember member = GetPledgeMember(pc);
        return member != null && pc.getLevel() >= 5 && member.rank != CPledge.수련
                && pc.getClanRank() != CPledge.수련 && !pc.hasSkillEffect(CSkillId.SetBuff);
    }

    private CPledge.ClanMember GetPledgeMember(User pc) {
        final CPledge clan = pc.getClan();
        return clan != null && !clan.IsDismissed() && getName().equals(clan.getClanName())
                ? clan.GetDbMember(pc.getId()) : null;
    }

    private void ClearWarehouseUser() {
        warehouseUserLease = 0L;
        warehouseUserSession = null;
        warehouseUserPc = null;
        _warehouse = 0;
    }

    @Deprecated
    public synchronized boolean setWarehouseUsingChar(int objid, int prevOwner) {
        if (warehouseUserLease != 0L || isRetired()) return false;
        if (objid == 0) {
            if (_warehouse != 0 && prevOwner != _warehouse) return false;
            ClearWarehouseUser();
            return true;
        }
        if (!ItemsLoaded() || objid < 0 || CacheD.getInstance().hasPendingOwnerApply(transferOrderKey())) return false;
        if (_warehouse != 0 && _warehouse != objid) return false;
        _warehouse = objid;
        return true;
    }
}
