// 지정된 위치에 마법 효과나 불길을 생성한다.
package l1j.server.server.model.world.effect;

import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.templates.CNPCClassConst;

public class CEffectSpawn {

    private static final CEffectSpawn INSTANCE = new CEffectSpawn();

    private CEffectSpawn() {
    }

    public static CEffectSpawn getInstance() {
        return INSTANCE;
    }

    public void spawnSkillEffect(CCreature target, int effectId, int durationMs) {
        if (target == null || durationMs <= 0) return;
        final CMap map = target.getMap();
        final long tile = target.publishedTileOn(map);
        if (tile == CWorldObject.NO_PUBLISHED_TILE || CWorld.getInstance().findObject(target.getId()) != target) return;
        final int x = CWorldObject.tileX(tile);
        final int y = CWorldObject.tileY(tile);
        final int spriteId = CObjectDB.LoadNPC().getSkillVisualSprite(effectId);
        if (spriteId > 0) {
            CSkillVisual.spawn(spriteId, durationMs, x, y, map);
        } else {
            spawnEffect(effectId, durationMs, x, y, (short) map.getId());
        }
    }

    public CEffect spawnEffect(int npcid, int time, int locX, int locY, short mapId) {
        CNPCClassConst template = CObjectDB.GetNPC(npcid);
        if (template == null) {
            return null;
        }
        CEffect effect = null;
        CWorld world = null;
        try {
            effect = new CEffect(template);
            effect.setId(IdFactory.getInstance().nextId());
            effect.setCurrentSprite(template.get_gfxid());
            effect.setX(locX);
            effect.setY(locY);
            effect.setHomeX(locX);
            effect.setHomeY(locY);
            effect.setHeading(0);
            effect.setMap(mapId);

            world = CWorld.getInstance();
            if (!world.storeAndEnterWorldIfAbsent(effect)) return null;
            if (effect.isDestroyed() || world.findObject(effect.getId()) != effect) return null;

            effect.startDamageTimer();

            if (template.get_gfxid() == 17235) {
                NpcEffectPlayback.action(effect, ActionCodes.ACTION_Walk, time / 2000, 2000L);
                NpcEffectPlayback.sound(effect, 7454, time / 1000, 1000L);
            }

            effect.startTimedDelete(time);
            return effect;
        } catch (Exception | Error failure) {
            if (effect != null && world != null && world.findObject(effect.getId()) == effect) {
                try {
                    effect.deleteMe();
                } catch (RuntimeException cleanup) {
                    if (failure != cleanup) failure.addSuppressed(cleanup);
                } finally {
                    if (world.findObject(effect.getId()) == effect) {
                        try {
                            world.leaveAndRemoveObject(effect);
                        } catch (RuntimeException cleanup) {
                            if (failure != cleanup) failure.addSuppressed(cleanup);
                        }
                    }
                }
            }
            if (failure instanceof Error error) throw error;
            failure.printStackTrace();
            return null;
        }
    }

    public void doSpawnFireWall(CCreature cha, int targetX, int targetY) {
        CNPCClassConst firewall = CObjectDB.GetNPC(81157);
        int duration = CSkillDB.getInstance().getTemplate(
                CSkillId.FIRE_WALL).getBuffDuration();

        if (firewall == null) {
            throw new NullPointerException("FireWall data not found:npcid=81157");
        }

        CCreature base = cha;
        for (int i = 0; i < 8; i++) {
            int a = base.targetDirection(targetX, targetY);
            int x = base.getX();
            int y = base.getY();
            switch (a) {
            case 1: x++; y--; break;
            case 2: x++; break;
            case 3: x++; y++; break;
            case 4: y++; break;
            case 5: x--; y++; break;
            case 6: x--; break;
            case 7: x--; y--; break;
            case 0: y--; break;
            default: break;
            }
            if (!base.isAttackPosition(x, y, 1)) {
                x = base.getX();
                y = base.getY();
            }
            CMap map = CWorldMap.getInstance().getMap(cha.getMapId());
            if (map == null || !map.isInMap(x, y) || !map.isArrowPassable(x, y, cha.getHeading())) {
                break;
            }

            CEffect effect = spawnEffect(
                    81157, duration * 1000, x, y, cha.getMapId());
            if (effect == null) {
                break;
            }

            final var grid = CWorld.getInstance().getClusterGrid();
            final var nearby = grid.borrowNearby(effect, 0);
            try {
                for (int index = 0; index < nearby.size(); index++) {
                    if (nearby.get(index) instanceof CEffect other && other != effect
                            && other.getNpcId() == 81157 && other.getMapId() == effect.getMapId()
                            && other.getX() == x && other.getY() == y) {
                        other.deleteMe();
                    }
                }
            } finally {
                grid.releaseNearby(nearby);
            }
            if (targetX == x && targetY == y) {
                break;
            }
            base = effect;
        }
    }
}
