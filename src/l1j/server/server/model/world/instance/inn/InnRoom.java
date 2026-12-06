package l1j.server.server.model.world.instance.inn;

import java.util.concurrent.ConcurrentHashMap;
import l1j.server.server.model.network.thread.CServerTimer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.observer.AbstractCopyMapObserver;
import l1j.server.server.shared.observer.CopyMapObservable;

public class InnRoom extends AbstractCopyMapObserver implements Runnable{
    private static final Logger LOG = Logger.getLogger(InnRoom.class.getName());
    private static final ConcurrentHashMap<Integer, InnRoom> _keys = new ConcurrentHashMap<>(256);

    // Each admitted room owns exactly one usage slot until its terminal close.
    static InnRoom reserve(InnMapInfo mapInfo) {
        int used;
        do {
            used = mapInfo.usageCount.get();
            if (used >= InnHelper.USAGECOUNT) return null;
        } while (!mapInfo.usageCount.compareAndSet(used, used + 1));
        InnRoom room = new InnRoom();
        room._mapInfo = mapInfo;
        try {
            synchronized (room) {
                if (CopyMapObservable.getInstance().register(mapInfo.mapId, room) == null) {
                    room.notifyObservable();
                    return null;
                }
                room.registered = true;
                room._future = CInstanceWork.scheduleRequired(room, InnHelper.RENTAL_MINUTE * 60L * 1000L);
            }
            return room;
        } catch (RuntimeException e) {
            room.notifyObservable();
            LOG.log(Level.WARNING, "Inn room reservation failed", e);
            return null;
        }
    }

    // Called once by the durable receipt callback. Its private array is immutable
    // after submission.
    synchronized void finishRental(int[] keys) {
        if (closed || _keyIds != null || keys.length == 0) return;
        _keyIds = keys;
        _usageCount = keys.length;
        for (int id : keys) _keys.put(id, this);
    }

    public static boolean isUsableKey(L1ItemInstance item) {
        if (item == null || item.getItemId() != InnHelper.INN_KEYID || item.getCount() <= 0) return false;
        final var expiry = item.GetEndTimeValue();
        return expiry != null && expiry.epochMillis() > System.currentTimeMillis();
    }

    public static boolean hasUsableKey(L1PcInstance pc) {
        final L1ItemInstance[] items = pc.getInventory().GetItemListByClassID(InnHelper.INN_KEYID);
        if (items == null) return false;
        for (L1ItemInstance item : items) {
            if (isUsableKey(item)) return true;
        }
        return false;
    }

    public static boolean input(L1ItemInstance item, L1PcInstance pc) {
        final InnRoom room = item == null ? null : _keys.get(item.getId());
        if (room != null && room.in(item, pc, true)) return true;
        rejectKeyUse(pc);
        return false;
    }

    public static void rejectKeyUse(L1PcInstance pc) {
        if (!pc.get_teleport()) SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
        SC_SystemMessage.send(pc, "이 아이템은 사용 할 수 없습니다.");
    }
	
	public static boolean input(L1ItemInstance[] items, L1PcInstance pc){
		return input(items, pc, false);
	}

	static boolean input(L1ItemInstance[] items, L1PcInstance pc, boolean showEffect){
		for(L1ItemInstance item : items){
			InnRoom room = _keys.get(item.getId());
			
			if(room == null)
				continue;
			
			if (room.in(item, pc, showEffect)) return true;
		}
		return false;
	}
	
	public static boolean input(L1PcInstance pc, int innId){
		L1ItemInstance[] items = pc.getInventory().GetItemListByClassID(InnHelper.INN_KEYID);
		
		if(items == null || items.length <= 0)
			return false;
		
		for(L1ItemInstance item : items){
			InnRoom room = _keys.get(item.getId());
			if(room == null)
				continue;
			
			if(room._mapInfo.innId == innId){
				if (room.in(item, pc, false)) return true;
			}
		}
		return false;
		
	}
	
	public static boolean input(L1PcInstance pc){
		L1ItemInstance[] items = pc.getInventory().GetItemListByClassID(InnHelper.INN_KEYID);
		if(items == null || items.length <= 0)
			return false;
		return input(items, pc);
	}
	
    public static void remove(L1ItemInstance item) {
        if (item == null) return;
        InnRoom room = _keys.get(item.getId());
        if (room != null) room.removeKey(item.getId());
    }

    private void removeKey(int id) {
        synchronized (this) {
            if (closed || !_keys.remove(id, this) || --_usageCount != 0) return;
        }
        notifyObservable();
    }

    public static void remove(L1ItemInstance[] items) {
        for (L1ItemInstance item : items) remove(item);
    }

    private InnMapInfo _mapInfo;
    private int _usageCount;
    private int[] _keyIds;
    private CServerTimer _future;
    private boolean registered;
    private boolean closed;

    @Override
    public void run() { notifyObservable(); }

    @Override
    public void notifyObservable() {
        final boolean releaseMap;
        synchronized (this) {
            if (closed) return;
            closed = true;
            if (_future != null) {
                _future.cancel();
                _future = null;
            }
            if (_keyIds != null) {
                for (int id : _keyIds) _keys.remove(id, this);
                _keyIds = null;
            }
            _usageCount = 0;
            _mapInfo.usageCount.decrementAndGet();
            releaseMap = registered;
        }
        // Synchronous cleanup visits inventories and players outside the rental lock.
        if (releaseMap) super.notifyObservable();
    }

	private synchronized boolean in(L1ItemInstance key, L1PcInstance pc, boolean showEffect){
        if (closed || !isUsableKey(key) || _keys.get(key.getId()) != this) return false;
		if (pc.hasSkillEffect(L1SkillId.쉐도우제약)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			return true;
		}
		
		if (pc.hasSkillEffect(L1SkillId.이터디스)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			return true;
		}
		if (pc.getMapId() >= 1708 && pc.getMapId() <= 1710) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			SC_SystemMessage.send(pc, "여기서는 사용할 수 없습니다.");
			return true;
		}
		if (_mapInfo.x == 32742){ //해적섬 여관 텔 방지
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			return true;
		}
		return enterZone(() -> pc.TeleportToLocation(_mapInfo.x, _mapInfo.y, _copyMapId,
                pc.getHeading(), 169, showEffect, false, false));
	}
}
