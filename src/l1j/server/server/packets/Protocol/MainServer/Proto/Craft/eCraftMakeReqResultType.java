// 제작 요청의 성공 여부와 실패 사유를 구분한다.
package l1j.server.server.packets.Protocol.MainServer.Proto.Craft;

import l1j.server.server.model.Instance.User;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CRAFT_MAKE_ACK;

public enum eCraftMakeReqResultType {
    RP_SUCCESS(0),
    RP_FAILURE(1),
    RP_ERROR_NO_REQUIRED_ITEM(2),
    RP_ERROR_SUCCESS_COUNT_EXCEED(3),
    RP_ERROR_BLOCKED_CRAFT_ID(4),
    RP_ERROR_WEIGHT_OVER(5),
    RP_ERROR_INVEN_OVER(6),
    RP_ERROR_INVALID_NPC(7),
    RP_ERROR_NPC_OUT_OF_RANGE(8),
    RP_ERROR_CRAFT_DOES_NOT_EXIST(9),
    RP_ERROR_INVALID_INPUT(10),
    RP_ERROR_TOO_MANY_MAKE_REQ(11);

    private final int _value;

    eCraftMakeReqResultType(int val) {
        _value = val;
    }

    public int toInt() {
        return _value;
    }

    public void sendCachedMessage(User pc) {
        SC_CRAFT_MAKE_ACK.send(pc, this, null);
    }
}
