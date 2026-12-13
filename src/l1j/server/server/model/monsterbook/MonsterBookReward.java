// 몬스터 도감 보상의 공통 등급 정보를 관리한다.
package l1j.server.server.model.monsterbook;

public abstract class MonsterBookReward {
	private int _grade;
	public int getGrade(){
		return _grade;
	}

	public void setGrade(int grade){
		_grade = grade;
	}

}
