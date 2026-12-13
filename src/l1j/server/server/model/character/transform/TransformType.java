// 변신 종류를 구분하는 값을 정의한다.
package l1j.server.server.model.character.transform;

public enum TransformType {
    LOGIN(0), ITEM_MAGIC(1), GM(2), NPC(4), KEPLISHA(8);

    final int mask;

    TransformType(int mask) {
        this.mask = mask;
    }
}
