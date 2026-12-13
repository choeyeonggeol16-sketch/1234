// 인스턴스 지역의 상태 변화를 전달받는다.
package l1j.server.server.shared.listener;

import l1j.server.server.shared.observer.CInstantZoneObservable;

public interface IInstantZoneObserver {
	public void setObservable(CInstantZoneObservable<?> observable);
	public void notifyObservable();
	public void notifyObservable(int reason);
	public void dispose();
}
