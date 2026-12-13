// 보물 상자를 열었을 때 보상을 지급하는 방식을 정의한다.
package l1j.server.server.model.item.treasure;

public interface TreasureChestCompensator {
	public void compensate(CTreasureChest chest);
}
