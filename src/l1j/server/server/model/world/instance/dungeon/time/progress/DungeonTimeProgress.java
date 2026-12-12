package l1j.server.server.model.world.instance.dungeon.time.progress;

import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeProgressLoader;

public abstract class DungeonTimeProgress<T>{
	private T _owner_info;
	private int _timer_id;
	private static final long SECOND = 1_000_000_000L;
	private long remainingNanos;
	private long startedAt;
	private boolean active;
	private final long generation = DungeonTimeProgressLoader.generation();

	public final long generation() { return generation; }

	public DungeonTimeProgress<T> set_owner_info(T val){
		_owner_info = val;
		return this;
	}
	public T get_owner_info(){
		return _owner_info;
	}
	public DungeonTimeProgress<T> set_timer_id(int val){
		_timer_id = val;
		return this;
	}
	public int get_timer_id(){
		return _timer_id;
	}

	// The database and client use whole seconds. Keep the fractional part in
	// memory across map changes so short visits cannot reset the countdown.
	public synchronized DungeonTimeProgress<T> set_remain_seconds(int val) {
		remainingNanos = Math.max(0, val) * SECOND;
		if (active) startedAt = System.nanoTime();
		return this;
	}

	public synchronized int get_remain_seconds() {
		return (int) ((remainingNanos(System.nanoTime()) + SECOND - 1) / SECOND);
	}

	public synchronized long remainingNanos(long now) {
		return active ? Math.max(0L, remainingNanos - Math.max(0L, now - startedAt)) : remainingNanos;
	}

	public synchronized void start(long now) {
		if (active) return;
		startedAt = now;
		active = true;
	}

	public synchronized void pause(long now) {
		remainingNanos = remainingNanos(now);
		active = false;
	}
}
