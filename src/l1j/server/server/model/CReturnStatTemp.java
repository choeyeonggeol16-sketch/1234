// 능력치 재분배 중 선택한 레벨과 배분 수치, 성장 기록을 임시로 보관한다.
package l1j.server.server.model;

public class CReturnStatTemp {
    public int targetLevel;
    public int characterType;
    public boolean levelSelectionComplete;
    public boolean awaitingElixirs;
    public boolean commitPending;

    public int allocatedLevelPoints() {
        return str + Int + wis + dex + con + cha;
    }
    public HpMpGrowthHistory hpMpGrowth = new HpMpGrowthHistory(1);
	public int basestr;
	public int baseint;
	public int basewis;
	public int basedex;
	public int basecon;
	public int basecha;

	public int str;
	public int Int;
	public int wis;
	public int dex;
	public int con;
	public int cha;

	public int level;

	public int baseHp;
	public int baseMp;

	public int upHp;
	public int upMp;

	public int ac;

	public int bonusStats;
	public int  exp;

}
