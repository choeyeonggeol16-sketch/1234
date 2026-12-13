// 캐릭터의 처치 수와 사망 수, 순위 표시 여부를 보관한다.
package l1j.server.server.model.character.combat.statistics;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.TimeZone;

import l1j.server.Config;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.item.pride.PrideLoadManager;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ShowCmd;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.BytesOutputStream;

public final class CUserKillDeathInfo {
	private static final int KDAM_INIT 			= 0;
	private static final int KDAM_WP_INC 		= 1;
	private static final String[] _kdaMessages = new String[]{
		"당신의 킬데스가 초기화 되었습니다.",
		"현재 보호모드로 인해, 페널티가 적용 되지 않습니다. 안심하시고 사냥하셔도 됩니다.",
	};

	private final int objectId;
	private final boolean bot;
	private volatile String name;
	private volatile int killCount;
	private volatile int deathCount;
	private volatile boolean chartView;
	private long lastDeathMs;
	private long lastKillMs;
	private int lastKillId;
	byte saveState;
	boolean saveAfterHold;

	CUserKillDeathInfo(int objectId, String name, int killCount, int deathCount, boolean bot, boolean chartView) {
		this.objectId = objectId;
		this.name = name;
		this.killCount = killCount;
		this.deathCount = deathCount;
		this.bot = bot;
		this.chartView = chartView;
	}

	public int getObjectId() { return objectId; }
	public String getName() { return name; }
	public int getKillCount() { return killCount; }
	public int getDeathCount() { return deathCount; }
	public boolean isBot() { return bot; }
	public boolean isChartView() { return chartView; }

	void setName(String name) { this.name = name; }
	void setChartView(boolean chartView) { this.chartView = chartView; }
	void incKillCount() { killCount++; }
	void incDeathCount() { deathCount++; }
	void resetKillDeathCount() { killCount = deathCount = 0; }
	void restoreDeathCount() { deathCount--; }

	void applyPaidReset(int beforeKill, int beforeDeath, boolean resetKill, boolean resetDeath) {
		if (killCount < beforeKill || deathCount < beforeDeath)
			throw new IllegalStateException("K/D reset memory preimage changed");
		if (resetKill) killCount -= beforeKill;
		if (resetDeath) deathCount -= beforeDeath;
	}

	boolean acceptKillAgainst(CUserKillDeathInfo victim, long now) {
		long diff = now - victim.lastDeathMs;
		boolean accepted = diff >= KdaLoadManager.KDA_DEATH_DELAY_MS
				&& (victim.objectId != lastKillId || diff >= KdaLoadManager.KDA_KILL_DUPL_DELAY_MS);
		victim.lastDeathMs = now;
		lastKillMs = now;
		lastKillId = victim.objectId;
		return accepted;
	}

	private Calendar getRealTime() {
		return Calendar.getInstance(TimeZone.getTimeZone(Config.TIME_ZONE));
	}

	public void onInit(User owner) {
		CUserKillDeathDB.getInstance().resetByGm(this);
		SC_SystemMessage.send(owner, _kdaMessages[KDAM_INIT]);
	}

	public void onProtection(User pc){
		SC_SystemMessage.send(pc, _kdaMessages[KDAM_INIT]);
	}

	public void onKill(User killer, User victim){
		if(killer.getZoneType() != 0)
			return;

		if(BuilderCmdHandler.IS_PROTECTION){
			onProtection(victim);
			return;
		}

		if (Config.STANDBY_SERVER) {

			return;
		}

		if(killer.getClanid() != 0){
			CPledge clan = killer.getClan();
			if(clan != null){
				final var session = killer.getNetConnection();
				ClanTable.changeWarPoint(clan, 1, committed -> {
					if (committed) CIOThreadCallback.getInstance().completeSession(session,
						() -> SC_SystemMessage.send(killer, _kdaMessages[KDAM_WP_INC]));
				});
			}
		}

		SC_PacketBox.send(killer, SC_PacketBox.배틀샷, victim.getId());
		CUserKillDeathInfo target = victim.getKillDeathInfo();
		CUserKillDeathInfo attacker = killer.getKillDeathInfo();
		if (attacker == null || target == null)
			return;

		CUserKillDeathDB records = CUserKillDeathDB.getInstance();
		try {
			if (!records.acceptKill(attacker, target, System.currentTimeMillis()))
				return;
			PrideLoadManager.getInstance().on_kill(victim);
			if (!records.recordKill(attacker, target))
				return;
			if(killer.getMapId() == 170811 || killer.getMapId() == 170911){
				notifyKillForGotten(killer, victim);
				setLawful(killer, victim);
			}else{

				notifyKill(killer, victim);
				onProvideHuntPrice(killer, victim);
				킬데스기록(killer, victim);
				if(!victim.isInWarAreaAndWarTime(victim, killer))
					setLawful(killer, victim);
			}
		}catch(Exception e){
			e.printStackTrace();
		}
	}

	private void 킬데스기록(User killer, User victim){
		SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm:ss");

		Calendar Rtime = getRealTime();
		String nowToday = sdf.format(Rtime.getTime());

		String str = "";

		String locName = MapsTable.getInstance().getMapName(victim.getMapId());
		str = new String("[" + nowToday+"] [장소 : "+locName+"]  WIN : "+killer.getName()+" / DEATH : "+victim.getName());

		StringBuffer FileName = new StringBuffer("킬데스기록/킬데스기록.txt");
		PrintWriter out = null;

		try {
			out = new PrintWriter(new FileWriter(FileName.toString(), true));
			out.println(str);
			out.close();
		} catch (IOException e) {
			e.printStackTrace();
		}
	}
	private void onProvideHuntPrice(User killer, User victim){

		int aa = GameRandom.nextInt(100) + 1;
		final boolean siegeBounty = Config.공성수배;
		if (siegeBounty && AreaBasedRule.isInActiveSiege(killer)) return;

		if (victim.hasSkillEffect(CSkillId.USER_WANTED)) {

			 if (killer.hasSkillEffect(CSkillId.USER_WANTED)) {
				 if (aa <= Config.수배2단확률) {
					 killer.removeSkillEffect(CSkillId.USER_WANTED);
					 killer.setSkillEffect(CSkillId.USER_WANTED1, -1);
					 killer.doWanted(false);
					 killer.doWanted1(true);

				 }
			 }
			killer.getInventory().CreateOrAddItem(CItemId.ADENA, Config.수배금액);
			victim.removeSkillEffect(CSkillId.USER_WANTED);
			victim.doWanted(false);
			SC_InventoryIcon.icoEnd(victim, CSkillId.수배);
			SC_SystemMessage.broadcast("\\f>[" + killer.getName() + "]님이  ["
					+ victim.getName() + "]님의 \\aA수배금(" + Config.수배금액 / 10000 + "만) \\f>획득!");
		}
		if (victim.hasSkillEffect(CSkillId.USER_WANTED1)) {
			killer.getInventory().CreateOrAddItem(CItemId.ADENA, Config.수배금액);
			victim.removeSkillEffect(CSkillId.USER_WANTED1);
			victim.doWanted1(false);
			SC_InventoryIcon.icoEnd(victim, CSkillId.수배1);
			SC_SystemMessage.broadcast((siegeBounty ? "\\f>[" : "\\f3[") + killer.getName() + "]님이  ["
					+ victim.getName() + "]님의 \\aA수배금(" + Config.수배금액 / 10000 + (siegeBounty ? "만) \\f>획득!" : "만) \\f3획득!"));
		}
	}
	public void notifyKill(User killer, User victim){
		String locName = MapsTable.getInstance().getMapName(victim.getMapId());
	}
	public void notifyKillForGotten(User killer, User victim){
        final int cid = victim.getClanid();
        final byte[] plain = SC_ShowCmd.encode(killer.getName());
        final byte[] victimBytes = SC_ShowCmd.encode(victim.getName());
        try(var plainShared=new CAsyncSendConstBuffer(
                     SC_ShowCmd.nativePkWriter(plain,victimBytes),Integer.MIN_VALUE,Integer.MAX_VALUE)){
        if (cid == 0) {
            for (User pc : CWorld.getInstance().getAllPlayers()) {
                if (pc != null) CSharedBroadcast.sendRecipient(plainShared,pc);
            }
            return;
        }
        final byte[] colored = SC_ShowCmd.encode(String.format("\\aG%s", killer.getName()));
        try(var coloredShared=new CAsyncSendConstBuffer(
                   SC_ShowCmd.nativePkWriter(colored,victimBytes),Integer.MIN_VALUE,Integer.MAX_VALUE)){
        for (User pc : CWorld.getInstance().getAllPlayers()) {
            if (pc == null) continue;
            CSharedBroadcast.sendRecipient(pc.getClanid()==cid?coloredShared:plainShared,pc);
        }
}

}}

	private void setLawful(User killer, User victim){
		int kLaw = killer.getLawful();
		int vLaw = victim.getLawful();
		if(vLaw >= 0 && !victim.IsGuilty()){
			if(kLaw < 30000){
				killer.set_PKcount(killer.get_PKcount() + 1);
				killer.setLastPk();
			}

			int nLaw = calculate_lawful(killer);

			killer.setLawful(nLaw);
			killer.send_lawful();
		}else
			victim.SetGuilty(false);
	}

	public static int calculate_lawful(User killer){
		int nLaw = 0;
		if(killer.getLevel() < 50)
			nLaw = -1 * (int) ((Math.pow(killer.getLevel(), 2) * 4));
		else
			nLaw = -1 * (int) ((Math.pow(killer.getLevel(), 3) * 0.08));

		return Math.max(nLaw, -32768);
	}

	public byte[] serialize() throws Exception{
		BytesOutputStream bos = new BytesOutputStream(32);
		bos.write(0x0A);
		bos.writeS2(name);
		bos.write(0x10);
		bos.writeBit(killCount);
		byte[] data = bos.toArray();
		bos.close();
		bos.dispose();
		bos = null;
		return data;
	}
}
