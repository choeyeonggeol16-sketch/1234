// 레이드 독구름을 생성한 몬스터를 기록하고 독구름 삭제 시 참조를 해제한다.
package l1j.server.server.model.world.instance.raid.util;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.templates.CNPCClassConst;

@SuppressWarnings("serial")
public class CRaidPoison extends CNPC {
    private volatile CMonster _owner;

    public CRaidPoison(CNPCClassConst template) {
        super(template);
    }

    public void setOwner(CMonster owner) {
        synchronized (this) {
            if (!_destroyed) _owner = owner;
        }
    }

    public CMonster getOwner() {
        return _owner;
    }

    @Override
    public void deleteMe() {
        if (!BeginDirectDelete()) return;
        _owner = null;
        _master = null;
        try {
            final var inventory = getInventoryIfPresent();
            if (inventory != null) inventory.clearItems();
            allTargetClear();
            CWorld.getInstance().removeVisibleObject(this);
            CWorld.getInstance().removeObject(this);
            try (var shared = new CAsyncSendConstBuffer(
                    SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                for (User pc : CWorld.getInstance().getRecognizePlayer(this)) {
                    if (pc == null) continue;
                    pc.removeKnownObject(this);
                    CSharedBroadcast.sendRecipient(shared, pc);
                }
            }
        } finally {
            removeAllKnownObjects();
        }
    }
}
