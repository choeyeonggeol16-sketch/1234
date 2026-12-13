// 변신 형태의 기본 식별 정보와 공통 조건을 보관한다.
package l1j.server.server.model.character.transform;

public record CTransformCommonData(int id, String name, int sprite, int minimumLevel, int causeMask, int option) {}
