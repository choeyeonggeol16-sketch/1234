// NPC 능력치 없이 스킬 그래픽을 월드에 표시하고 지정 시간이 지나면 제거한다.
package l1j.server.server.model.world.effect;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CServerTimer;

public final class CSkillVisual extends CWorldObject implements Runnable {
    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(CSkillVisual.class.getName());

    private final int spriteId;
    private transient volatile CServerTimer expiry;

    private CSkillVisual(int spriteId, int x, int y, CMap map) {
        this.spriteId = spriteId;
        setId(IdFactory.getInstance().nextId());
        SetPos(x, y, map);
    }

    static void spawn(int spriteId, int durationMs, int x, int y, CMap map) {
        try {
            new CSkillVisual(spriteId, x, y, map).enterWorld(durationMs);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Skill visual spawn failed for sprite " + spriteId, failure);
        }
    }

    private void enterWorld(int durationMs) {
        final CWorld world = CWorld.getInstance();
        boolean scheduled = false;
        try {
            if (!world.storeAndEnterWorldIfAbsent(this) || !isPublishedIn(getMap())) return;
            final int shard = Math.floorMod(getId(), CIOThreadCallback.getInstance().shardCount());
            expiry = CServerTimer.onceSignalOnShard(shard, this, durationMs, this);
            scheduled = expiry != null && world.findObject(getId()) == this;
        } finally {
            if (!scheduled) deleteMe();
        }
    }

    @Override
    public void onPerceive(User viewer) {
        if (viewer != null && SC_WorldPutObject.sendSkillVisual(
                viewer.getNetConnection(), getId(), getX(), getY(), spriteId)) {
            viewer.addKnownObject(this);
            if (!isPublishedIn(viewer.getMap()) || !viewer.isPublishedIn(getMap()) || !viewer.canSeeObject(this)) {
                viewer.outOfSight(this);
            }
        }
    }

    @Override
    public void run() {
        final CWorld world = CWorld.getInstance();
        if (world.findObject(getId()) == this && !world.AsyncRemoveObject(this)) {
            world.leaveAndRemoveObject(this);
        }
    }

    public void deleteMe() {
        final CServerTimer timer = expiry;
        if (timer != null) timer.cancel();
        final CWorld world = CWorld.getInstance();
        if (world.findObject(getId()) == this) world.leaveAndRemoveObject(this);
    }
}
