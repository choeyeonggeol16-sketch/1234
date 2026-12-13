// 인스턴스 지역의 상태 변화를 관찰자에게 알린다.
package l1j.server.server.shared.observer;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.server.shared.listener.IInstantZoneObserver;

public abstract class CInstantZoneObservable<T>{
	protected ConcurrentHashMap<T, IInstantZoneObserver> _observers;
	public void initializeObservable(int capacity){
		_observers = new ConcurrentHashMap<T, IInstantZoneObserver>(capacity);
	}

	public T register(T key, IInstantZoneObserver osv){
		IInstantZoneObserver old = _observers.get(key);
		_observers.put(key, osv);
		osv.setObservable(this);

		if(old != null){
			old.dispose();
			old = null;
		}
		return key;
	}

	public IInstantZoneObserver get(T key){
		return _observers.get(key);
	}

	public IInstantZoneObserver remove(T key){
		IInstantZoneObserver observer = _observers.remove(key);
		if(observer != null)
			observer.dispose();
		return observer;
	}

	public Collection<IInstantZoneObserver> values(){
		return _observers.values();
	}

	public Collection<T> keys(){
		return _observers.keySet();
	}

	public void disposes(){
		for(IInstantZoneObserver ovs : _observers.values())
			ovs.dispose();
		_observers.clear();
		_observers = null;
	}

	public void onNotify(IInstantZoneObserver observer){}
	public void onNotify(IInstantZoneObserver observer, int reason){}
}
