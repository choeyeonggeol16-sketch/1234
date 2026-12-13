// 경주 참가자의 번호와 승패 기록을 관리한다.
package l1j.server.server.templates;

public class CRacer {
    private int _num;
    private int _winCount;
    private int _loseCount;

	public int getNum(){
		return _num;
	}

	public void setNum(int num) {
		_num = num;
	}

	public int getWinCount() {
		return _winCount;
	}

	public void setWinCount(int winCount) {
		_winCount = winCount;
	}

	public int getLoseCount()
	{
		return _loseCount;
	}

	public void setLoseCount(int loseCount) {
		_loseCount = loseCount;
	}
}
