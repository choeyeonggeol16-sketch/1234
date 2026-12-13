// 아이템별 최소 및 최대 드롭 수량과 드롭 확률을 보관한다.
package l1j.server.server.model.item.drop;

public record ItemDropStruct(int itemClassId, int dropMin, int dropMax, int dropProb) {}
