package l1j.server.server.model.npc;

import java.util.concurrent.TimeUnit;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.ai.action.CSkillAction2;
import l1j.server.server.templates.CNPCClassConst;

public final class CIceMan extends CMonster {
    private volatile IceLanceFollowUp followUp;

    public CIceMan(CNPCClassConst template) {
        super(template);
    }

    public static boolean supports(int npcId) {
        return npcId == 45207 || npcId == 45208;
    }

    public static boolean canTriggerIceLanceFollowUp(int skillId) {
        return skillId == CSkillId.CONE_OF_COLD_mob || skillId == CSkillId.ICE_LANCE;
    }

    public void beginIceLanceFollowUp(User primary, long aimTile, int range, int leverage,
            long animationMs) {
        final CMap terrain = getMap();
        final long originTile = publishedTileOn(terrain);
        if (primary == null || primary != getTarget() || primary.getMap() != terrain || range <= 0 || animationMs <= 0
                || originTile == NO_PUBLISHED_TILE || aimTile == NO_PUBLISHED_TILE || originTile == aimTile) {
            return;
        }
        followUp = new IceLanceFollowUp(terrain, originTile, aimTile, primary, range, leverage,
                System.nanoTime(), TimeUnit.MILLISECONDS.toNanos(animationMs));
    }

    public boolean isCastAnimationActive() {
        final IceLanceFollowUp cast = followUp;
        return cast != null && cast.isDuringAnimation(System.nanoTime()) && cast.isCurrent();
    }

    public void clearIceLanceFollowUp() {
        followUp = null;
    }

    @Override
    public void allTargetClear() {
        clearIceLanceFollowUp();
        super.allTargetClear();
    }

    /** Called with the old and new tile of an accepted player walk. */
    public void onPlayerWalk(User player, CMap terrain, int oldX, int oldY, int x, int y,
            long steppedAtNanos) {
        final IceLanceFollowUp cast = followUp;
        if (cast != null && cast.terrain == terrain) {
            cast.onWalk(player, oldX, oldY, x, y, steppedAtNanos);
        }
    }

    static boolean crossesAttackLine(int originX, int originY, int aimX, int aimY,
            int oldX, int oldY, int x, int y) {
        final int dx = aimX - originX;
        final int dy = aimY - originY;
        if (onAttackLineTile(dx, dy, oldX - originX, oldY - originY)) return false;
        if (onAttackLineTile(dx, dy, x - originX, y - originY)) return true;

        // A diagonal walk can cut the ray without landing on a line tile.
        final int oldSide = dx * (oldY - originY) - dy * (oldX - originX);
        final int newSide = dx * (y - originY) - dy * (x - originX);
        if (oldSide == 0 || newSide == 0 || Integer.signum(oldSide) == Integer.signum(newSide)) {
            return false;
        }
        final int rayLength = newSide - oldSide;
        final int intersection = (oldX - originX) * (y - oldY) - (oldY - originY) * (x - oldX);
        // Strict endpoints exclude the monster's tile and the primary target's tile.
        return rayLength > 0 ? intersection > 0 && intersection < rayLength
                : intersection < 0 && intersection > rayLength;
    }

    private static boolean onAttackLineTile(int dx, int dy, int x, int y) {
        final int absX = Math.abs(dx);
        final int absY = Math.abs(dy);
        final boolean xMajor = absX >= absY;
        final int major = xMajor ? absX : absY;
        final int minor = xMajor ? absY : absX;
        final int along = xMajor ? (dx < 0 ? -x : x) : (dy < 0 ? -y : y);
        final int across = xMajor ? (dy < 0 ? -y : y) : (dx < 0 ? -x : x);
        return along > 0 && along < major && across == (along * minor + major / 2) / major;
    }

    private final class IceLanceFollowUp implements WheelTask {
        private final CMap terrain;
        private final long originTile;
        private final int originX;
        private final int originY;
        private final int aimX;
        private final int aimY;
        // Registration and life can change independently. Same-map steps
        // preserve both, so a moving player can still receive the follow-up.
        private final long casterId = CWorld.getInstance().smartIdOf(CIceMan.this);
        private final long casterLife = User.focusWaveLifeOf(CIceMan.this);
        private final long primaryId;
        private final long primaryLife;
        private final int primarySession;
        private final int range;
        private final int leverage;
        private final int actionGeneration = npcActionGeneration();
        private final long startedAt;
        private final long durationNanos;
        private volatile long crossingId;
        private long crossingLife;
        private int crossingSession;
        private int crossingTeleportEpoch;

        IceLanceFollowUp(CMap terrain, long originTile, long aimTile, User primary, int range,
                int leverage, long startedAt, long durationNanos) {
            this.terrain = terrain;
            this.originTile = originTile;
            originX = tileX(originTile);
            originY = tileY(originTile);
            aimX = tileX(aimTile);
            aimY = tileY(aimTile);
            primaryId = CWorld.getInstance().smartIdOf(primary);
            primaryLife = User.focusWaveLifeOf(primary);
            primarySession = primary.getSessionStamp();
            this.range = range;
            this.leverage = leverage;
            this.startedAt = startedAt;
            this.durationNanos = durationNanos;
        }

        private boolean isDuringAnimation(long time) {
            final long elapsed = time - startedAt;
            return elapsed >= 0 && elapsed < durationNanos;
        }

        private boolean isCurrent() {
            return followUp == this && actionGeneration == npcActionGeneration()
                    && aiEngineIsRunning() && getCurrentHp() > 0
                    && getHiddenStatus() == HIDDEN_STATUS_NONE && supports(getNpcId())
                    && getTarget() instanceof User primary && primary.getSessionStamp() == primarySession
                    && primary.getMap() == terrain && !primary.isDead() && !primary.get_teleport()
                    && !primary.isLogoutStarted() && publishedTileOn(terrain) == originTile
                    && casterLife == User.focusWaveLifeOf(CIceMan.this) && primaryLife == User.focusWaveLifeOf(primary)
                    && CWorld.getInstance().findObjectBySmartId(casterId) == CIceMan.this
                    && CWorld.getInstance().findObjectBySmartId(primaryId) == primary;
        }

        private boolean canTarget(User player) {
            return player.getId() != (int) primaryId && player.getMap() == terrain && player.getCurrentHp() > 0
                    && !player.isDead() && !player.isGhost() && !player.isGmInvis()
                    && !player.isPrivateShop() && !player.isLogoutStarted() && !player.get_teleport()
                    && canSeeCombatTarget(player);
        }

        private boolean canReach(int x, int y) {
            return Math.max(Math.abs(x - originX), Math.abs(y - originY)) <= range
                    && terrain.isRayTraceable(originX, originY, x, y);
        }

        private void onWalk(User player, int oldX, int oldY, int x, int y, long steppedAtNanos) {
            if (crossingId != 0 || !isDuringAnimation(steppedAtNanos) || !isCurrent() || !canTarget(player)
                    || !crossesAttackLine(originX, originY, aimX, aimY, oldX, oldY, x, y)) return;

            final long id = CWorld.getInstance().smartIdOf(player);
            final long life = User.focusWaveLifeOf(player);
            final int session = player.getSessionStamp();
            final int teleportEpoch = player.teleportTimerEpoch();
            if (id == 0 || !canReach(x, y)) return;
            final long position = player.publishedTileOn(terrain);
            if (position == NO_PUBLISHED_TILE || tileX(position) != x || tileY(position) != y) return;
            synchronized (this) {
                if (crossingId != 0 || !isCurrent() || !samePlayer(player, id, life, session, teleportEpoch)) return;
                crossingLife = life;
                crossingSession = session;
                crossingTeleportEpoch = teleportEpoch;
                crossingId = id;
                if (!CNPCServer.getInstance().postNpcWheelTask(CIceMan.this, this)) crossingId = 0;
            }
        }

        private boolean samePlayer(User player, long id, long life, int session, int teleportEpoch) {
            return player.getSessionStamp() == session && player.teleportTimerEpoch() == teleportEpoch
                    && User.focusWaveLifeOf(player) == life && CWorld.getInstance().smartIdOf(player) == id;
        }

        @Override
        public boolean isCancelled() {
            return !isCurrent();
        }

        @Override
        public void run() {
            final long id = crossingId;
            if (id == 0 || !isCurrent()) return;
            final CWorldObject object = CWorld.getInstance().findObjectBySmartId(id);
            if (!(object instanceof User player) || !canTarget(player)
                    || User.focusWaveLifeOf(player) != crossingLife
                    || player.getSessionStamp() != crossingSession
                    || player.teleportTimerEpoch() != crossingTeleportEpoch) return;

            final long position = player.publishedTileOn(terrain);
            if (position != NO_PUBLISHED_TILE && canReach(tileX(position), tileY(position)) && isCurrent()
                    && samePlayer(player, id, crossingLife, crossingSession, crossingTeleportEpoch)) {
                CSkillAction2.castIceLanceFollowUp(CIceMan.this, player, leverage);
            }
        }
    }
}
