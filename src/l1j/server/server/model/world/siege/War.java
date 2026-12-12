package l1j.server.server.model.world.siege;

import java.util.HashMap;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_War;
import l1j.server.server.model.world.siege.WarFactory.WAR_TYPE;

public class War {
	public static War newInstance(CPledge defense, WAR_TYPE warType, int warId){
		War war = new War(defense, warType, warId);
		return war;
	}
	
	public static boolean isSameWar(CPledge c1, CPledge c2){
		if(c1 == null || c2 == null)
			return false;
		
		War w1 = c1.getCurrentWar();
		War w2 = c2.getCurrentWar();
		if(w1 == null || w2 == null)
			return false;
		
		return w1.equals(w2);
	}
	
	public static boolean isNowWar(CPledge clan){
		return clan != null && clan.getCurrentWar() != null;
	}
	
	public static boolean isOffenseClan(CPledge clan){
		if(clan == null)
			return false;
		
		War war = clan.getCurrentWar();
		if(war == null)
			return false;
		return war.getOffenseClan(clan.getClanId()) != null;
	}
	
	public static boolean isCastleOffenseClan(CPledge clan){
		if(clan == null)
			return false;
		
		War war = clan.getCurrentWar();
		if(war == null || !war.getWarType().equals(WAR_TYPE.CASTLE))
			return false;
		
		return war.getOffenseClan(clan.getClanId()) != null;
	}
	
	protected final int					_warId;
	protected final HashMap<Integer, CPledge> _offenses;
	protected volatile CPledge _defense;
	protected volatile int				_defenseId;
	protected final WAR_TYPE			_warType;
	protected final Lock				_warLock;
	protected volatile boolean disposed;
	protected War(CPledge defense, WAR_TYPE warType, int id){
		this(warType, id);
		publish(defense);
	}

	protected War(WAR_TYPE warType, int id) {
		_warType = warType;
		_offenses = new HashMap<Integer, CPledge>(8);
		_warLock = new ReentrantLock();
		_warId = id;
	}

	protected final void publish(CPledge defense) {
		setDefenseClan(defense);
		CWorld.getInstance().addWar(this);
	}
	
	public int getId(){
		return _warId;
	}
	
	public WAR_TYPE getWarType(){
		return _warType;
	}
	
	public void updateDefense(CPledge nextDefense){
		try{
			_warLock.lock();
			if (disposed || nextDefense == null) return;
			CPledge previous = _defense;
			List<CPledge> offenses = clearOffenses();
			if (previous != null) previous.clearCurrentWar(this);
			setDefenseClan(nextDefense);
			if (previous == null) return;
			if (_warType == WAR_TYPE.CASTLE) {
				broadcastWinner(nextDefense, previous);
				for (CPledge clan : offenses) broadcastEndWar(previous, clan);
			} else {
				notifyWinner(nextDefense, previous);
				for (CPledge clan : offenses) notifyEndWar(previous, clan);
			}
		}finally{
			_warLock.unlock();
		}
	}
	
	public boolean register(CPledge offense) {
		return register(offense, offense == null ? null : offense.getCurrentWar());
	}

	protected final boolean register(CPledge offense, War previous) {
		final CPledge defense;
		_warLock.lock();
		try {
			if (disposed || offense == null || _offenses.containsKey(offense.getClanId())) return false;
			if (_warType == WAR_TYPE.CASTLE) {
				if (!offense.compareAndSetCurrentWar(previous, this)) return false;
			} else {
				offense.setCurrentWar(this);
			}
			_offenses.put(offense.getClanId(), offense);
			defense = _defense;
		} finally {
			_warLock.unlock();
		}
		if (defense != null) {
			if (_warType == WAR_TYPE.CASTLE) broadcastDeclaration(defense, offense);
			else notifyDeclaration(defense, offense);
		}
		return true;
	}
	
	public void dispose(){
		try{
			_warLock.lock();
			if (disposed) return;
			disposed = true;
			CWorld.getInstance().removeWar(this);
			if (_defense != null) _defense.clearCurrentWar(this);
			setDefenseClan(null);
			clearOffenses();
		}finally{
			_warLock.unlock();
		}
	}
	
	public void broadcastDeclaration(CPledge defense, CPledge offense){
		broadcast(1, offense, defense);
	}
	
	public void broadcastSurrender(CPledge winner, CPledge loser){
		broadcast(2, loser, winner);
	}
	
	public void broadcastEndWar(CPledge defense, CPledge offense){
		broadcast(3, defense, offense);
	}
	
	public void broadcastWinner(CPledge winner, CPledge loser){
		broadcast(4, winner, loser);
	}
	
	public void broadcast(int type, CPledge c1, CPledge c2){
		SC_War.broadcastAll(type, c1.getClanName(), c2.getClanName());
	}
	
	public void notifyDeclaration(CPledge defense, CPledge offense){
		notify(1, offense, defense);
	}
	
	public void notifySurrender(CPledge winner, CPledge loser){
		notify(2, loser, winner);
	}
	
	public void notifyEndWar(CPledge defense, CPledge offense){
		notify(3, defense, offense);
	}
	
	public void notifyWinner(CPledge winner, CPledge loser){
		notify(4, winner, loser);
	}
	
	public void notify(int type, CPledge c1, CPledge c2){
		SC_War.broadcastClan(c1, 1, c1.getClanName(), c2.getClanName());
		SC_War.broadcastClan(c2, 1, c1.getClanName(), c2.getClanName());
	}
	
	public void notifyEnemies(User pc){
		int clanId = pc.getClanid();
		if (clanId <= 0) return;
		final CPledge defense;
		final List<CPledge> offenses;
		_warLock.lock();
		try {
			defense = _defense;
			if (defense == null || _offenses.isEmpty()) return;
			offenses = List.copyOf(_offenses.values());
		} finally {
			_warLock.unlock();
		}
		String clanName = pc.getClanname();
		if (defense.getClanId() != clanId) SC_War.send(pc, 8, clanName, defense.getClanName());
		for (CPledge enemy : offenses) {
			if (enemy.getClanId() != clanId) SC_War.send(pc, 8, clanName, enemy.getClanName());
		}
	}

	/** Caller holds the war lock. */
	protected List<CPledge> clearOffenses() {
		List<CPledge> offenses = List.copyOf(_offenses.values());
		for (CPledge clan : offenses) clan.clearCurrentWar(this);
		_offenses.clear();
		return offenses;
	}
	
	public CPledge getOffenseClan(int id){
		CPledge c = null;
		try{
			_warLock.lock();
			c = _offenses.get(id);
		}finally{
			_warLock.unlock();
		}
		return c;
	}
	
	public void removeOffenseClan(int id){
		try{
			_warLock.lock();
			CPledge clan = _offenses.remove(id);
			if(clan != null)
				clan.clearCurrentWar(this);
		}finally{
			_warLock.unlock();
		}
	}
	
	public void removeOffenseClan(CPledge c){
		removeOffenseClan(c.getClanId());
	}
	
	public CPledge getDefenseClan(){
		return _defense;
	}
	
	protected final void setDefenseClan(CPledge clan) {
		_defense = clan;
		if (clan != null) {
			_defenseId = clan.getClanId();
			clan.setCurrentWar(this);
		} else {
			_defenseId = 0; 
		}
	}
	
	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder(256);
		sb.append("[War] Id : ").append(getId()).append("\n");
		_warLock.lock();
		try {
			sb.append("\nDefense : ").append(_defense == null ? "" : _defense.getClanName());
			for (CPledge clan : _offenses.values()) sb.append("\nOffense : ").append(clan.getClanName());
		} finally {
			_warLock.unlock();
		}
		return sb.toString();
	}
	
	public boolean equals(War war){
		return getId() == war.getId();
	}
}
