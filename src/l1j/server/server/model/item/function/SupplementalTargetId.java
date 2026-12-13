// 제작 등 아이템 사용 방식에 맞춰 대상 번호를 선택한다.
package l1j.server.server.model.item.function;

final class SupplementalTargetId {
    private SupplementalTargetId() {}

    static int select(int itemId, int I) {
		int l = 0;

		switch (itemId) {
		case 300001:
		case 3000393:
		case 40964:
		case 41036:
		case 60035:
		case 3000148:
		case 410094:
		case 210082:
		case 40925:
		case 40926:
		case 40927:
		case 40928:
		case 40929:

		case 719:
		case 707:
		case 706:
		case 705:
		case 704:
		case 703:
		case 698:
		case 776:
		case 400001:
		case 500001:
		case 600001:
		case 700001:
			l = I;
			break;
		default:
			break;
		}

        return l;
    }
}
