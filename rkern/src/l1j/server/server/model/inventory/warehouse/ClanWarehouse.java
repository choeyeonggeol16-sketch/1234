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
package l1j.server.server.model.inventory.warehouse;

import java.sql.ResultSet;
import java.sql.SQLException;

import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.L1Item;

public class ClanWarehouse extends Warehouse {
	private static final long serialVersionUID = 1L;
	private volatile int _warehouse;
    private long warehouseUserLease;
    private CUserSocket warehouseUserSession;
    private L1PcInstance warehouseUserPc;
	public ClanWarehouse(String clan) {
		super(clan);
	}
	
	@Override
	protected int getMax() {
		return Config.MAX_CLAN_WAREHOUSE_ITEM;
	}
	
    /** Explicit administrator/legacy load only; player requests use CacheD. */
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

    static java.util.List<L1ItemInstance> readDetachedSnapshot(ResultSet rows) throws SQLException {
        final WarehouseOptionColumns optionColumns = WarehouseOptionColumns.read(rows);
        java.util.ArrayList<L1ItemInstance> loaded = new java.util.ArrayList<>();
        L1ItemInstance item = null;
        L1Item itemTemplate  = null;
        while (rows.next()) {
            item = new L1ItemInstance();
            int objectId = rows.getInt("id");
            item.setId(objectId);
            int itemId = rows.getInt("item_id");
            itemTemplate = CObjectDB.GetItem(itemId);
            if (itemTemplate == null) throw new SQLException("Warehouse item template missing: " + objectId);
            item.setItem(itemTemplate);
            item.setCount(rows.getInt("count"));
            if (item.getCount() <= 0) throw new SQLException("Invalid warehouse count: " + objectId);
            item.setEquipped(false);
            item.setEnchantLevel(rows.getInt("enchantlvl"));
            item.setIdentified(rows.getInt("is_id") != 0 ? true : false);
            item.set_durability(rows.getInt("durability"));
            item.setChargeCount(rows.getInt("charge_count"));
            item.setRemainingTime(rows.getInt("remaining_time"));
            item.setLastUsed(rows.getTimestamp("last_used"));
            item.setBless(item.getItem().getBless());
            item.setAttrEnchantLevel(rows.getInt("attr_enchantlvl"));
            item.setSpecialEnchant(rows.getInt("special_enchant"));
            item.setPackage(rows.getInt("package") != 0);
            item.set_bless_level(rows.getInt("bless_level"));
            item.set_bless_level2(optionColumns.readBlessingQuality(rows));
            /**특수 인챈트 시스템**/
            item.set_item_level(rows.getInt("item_level"));
            /**여관 리뉴얼**/
            item.setHotel_Town(rows.getString("Hotel_Town"));
            item.setEndTime(rows.getTimestamp("end_time"));
            loaded.add(item);
        }
        return loaded;
    }

    /** This is only a memory-side rejection, never proof that the DB is empty.
     * Dismissal and merge still lock/check clan_warehouse in their SQL receipt. */
    public synchronized boolean HasKnownItemsOrPending() {
        return isRetired() || hasPendingLazyLoad() || _items.size() != 0;
    }

	@Override
	public synchronized void insertItem(L1ItemInstance item) {
        assertWarehouseActive();
        submitWarehouseInsert(CLAN_ROWS, item);
	}

	@Override
	public synchronized void updateItem(L1ItemInstance item) {
        assertWarehouseActive();
        submitWarehouseUpdate(CLAN_ROWS, item);
	}

	@Override
	public synchronized void deleteItem(L1ItemInstance item) {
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

    // All lease transitions share the existing warehouse mutation monitor.
    // No socket or inventory monitor is acquired here.
    public synchronized boolean AcquireWarehouseUser(L1PcInstance pc, CUserSocket session, long lease) {
        if (!ItemsLoaded() || pc == null || session == null || lease <= 0L
                || pc.getId() <= 0 || pc.isLogoutStarted() || pc.isDead()
                || pc.getNetConnection() != session || session.getActiveChar() != pc
                || !session.isConnected() || !CanWithdraw(pc)
                || CacheD.getInstance().hasPendingOwnerApply(transferOrderKey())) return false;

        if (_warehouse != 0) {
            if (warehouseUserLease == lease && warehouseUserSession == session
                    && warehouseUserPc == pc) return true;
            // Reclaim only when the existing holder is no longer eligible.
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

    public synchronized boolean OwnsWarehouseUser(L1PcInstance pc, CUserSocket session, long lease) {
        return ItemsLoaded() && lease > 0L && warehouseUserLease == lease
                && warehouseUserSession == session && warehouseUserPc == pc
                && pc != null && _warehouse == pc.getId() && CanWithdraw(pc);
    }

    public synchronized boolean ReleaseWarehouseUser(CUserSocket session, long lease) {
        if (lease <= 0L || warehouseUserLease != lease || warehouseUserSession != session) return false;
        ClearWarehouseUser();
        return true;
    }

    /** Death/teleport cleanup must not release another incarnation of the same character ID. */
    public synchronized boolean ReleaseWarehouseUser(L1PcInstance pc) {
        if (pc == null || warehouseUserPc != pc) return false;
        ClearWarehouseUser();
        return true;
    }

    /** Legacy membership-removal hook. Release only an ineligible holder.
     * An old packet or stale session must never clear a new lease by character ID alone. */
    public synchronized boolean releaseWarehouseUser(int ownerId) {
        if (ownerId <= 0 || _warehouse != ownerId) return false;
        if (warehouseUserPc != null && !warehouseUserPc.isLogoutStarted()
                && !warehouseUserPc.isDead() && CanWithdraw(warehouseUserPc)) return false;
        ClearWarehouseUser();
        return true;
    }

    boolean HasPledgeMember(L1PcInstance pc) {
        return GetPledgeMember(pc) != null;
    }

    private boolean CanWithdraw(L1PcInstance pc) {
        final L1Clan.ClanMember member = GetPledgeMember(pc);
        return member != null && pc.getLevel() >= 5 && member.rank != L1Clan.수련
                && pc.getClanRank() != L1Clan.수련 && !pc.hasSkillEffect(L1SkillId.SetBuff);
    }

    private L1Clan.ClanMember GetPledgeMember(L1PcInstance pc) {
        final L1Clan clan = pc.getClan();
        return clan != null && !clan.IsDismissed() && getName().equals(clan.getClanName())
                ? clan.GetDbMember(pc.getId()) : null;
    }

    private void ClearWarehouseUser() {
        warehouseUserLease = 0L;
        warehouseUserSession = null;
        warehouseUserPc = null;
        _warehouse = 0;
    }

    /** Compatibility for old callers: cannot steal or clear a leased view. */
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
