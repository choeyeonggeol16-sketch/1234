// 장착 판정 결과를 담고 실패했을 때 해당 사유를 안내한다.
package l1j.server.server.model.inventory;

import l1j.server.server.model.Instance.User;

public final class EquipResult {
    public static final EquipResult OK = new EquipResult(true, null);
    private static final EquipResult NO_MATCH = new EquipResult(false, null);

    public final boolean ok;
    public final EquipFail fail;

    private EquipResult(boolean ok, EquipFail fail) {
        this.ok = ok;
        this.fail = fail;
    }

    public static EquipResult fail(EquipFail fail) {
        return fail == null ? NO_MATCH : new EquipResult(false, fail);
    }

    public void applyFail(User pc) {
        if (fail != null) fail.apply(pc);
    }
}
