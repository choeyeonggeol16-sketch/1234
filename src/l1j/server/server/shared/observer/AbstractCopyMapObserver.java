// 복제 지도를 관찰하는 공통 동작을 제공한다.
package l1j.server.server.shared.observer;

import java.util.Collection;
import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.cleanup.MapCleaner;
import l1j.server.server.model.world.cleanup.MapCleanerFilterFactory;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.shared.listener.IInstantZoneObserver;

public abstract class AbstractCopyMapObserver implements IInstantZoneObserver {
    private CInstantZoneObservable<?> observable;
    private volatile CInstantZone<AbstractCopyMapObserver> zone;
    protected short _sourceMapId;
    protected short _copyMapId;

    final void attach(CopyMapObservable owner, short source, CInstantZone<AbstractCopyMapObserver> lease) {
        if (zone != null) throw new IllegalStateException("Observer already owns a zone");
        _sourceMapId = source;
        _copyMapId = (short) lease.mapId();
        setObservable(owner);
        zone = lease;
    }

    @Override public void setObservable(CInstantZoneObservable<?> owner) { observable = owner; }
    public CInstantZoneObservable<?> getObservable() { return observable; }

    @Override public void notifyObservable() { notifyObservable(_copyMapId); }
    @Override public void notifyObservable(int reason) {
        if (observable != null) observable.onNotify(this, reason);
    }

    protected final CMap copyMap() {
        final var current = zone;
        return current == null ? null : current.map();
    }

    protected final Collection<User> visibleZonePlayers() {
        final CMap map = copyMap();
        return map == null ? List.of() : CWorld.getInstance().getVisiblePlayers(map);
    }

    protected final boolean enterZone(Runnable action) {
        final var current = zone;
        return current != null && current.enter(action);
    }

    protected final void closeCopyMap() {
        final var current = zone;
        if (current != null) {
            current.close(() -> MapCleaner.cleanupNow(current.map(), MapCleanerFilterFactory.createDefaultFilter()));
        }
    }

    protected void closeImmediately() { closeCopyMap(); }

    @Override public void dispose() { closeCopyMap(); }
}
