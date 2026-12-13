package l1j.server.server.shared.listener;

import l1j.server.server.shared.observer.CInstantZoneObservable;

public interface IInstantZoneObserver {
	public void setObservable(CInstantZoneObservable<?> observable);
	public void notifyObservable();
	public void notifyObservable(int reason);
	public void dispose();
}
