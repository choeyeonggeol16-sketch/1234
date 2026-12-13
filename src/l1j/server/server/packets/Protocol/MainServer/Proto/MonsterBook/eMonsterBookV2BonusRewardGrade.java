// 몬스터 도감의 추가 보상 등급을 구분한다.
package l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook;

public enum eMonsterBookV2BonusRewardGrade{
	BRG_REBEL(1),
	BRG_HERO(2);
	private int value;
	eMonsterBookV2BonusRewardGrade(int val){
		value = val;
	}
	public int toInt(){
		return value;
	}
	public boolean equals(eMonsterBookV2BonusRewardGrade v){
		return value == v.value;
	}
	public static eMonsterBookV2BonusRewardGrade fromInt(int i){
		switch(i){
		case 1:
			return BRG_REBEL;
		case 2:
			return BRG_HERO;
		default:
			return null;
		}
	}
}
