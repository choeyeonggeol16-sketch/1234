package l1j.server.server.model.character.skill;

import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.map.CMap;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.types.Point;
import l1j.server.server.utils.GameUtils;

/** A monster's death skill, shared by all players in its blast radius. */
public final class CNpcDeathExplosion {
    private static final int RADIUS = 2;
    private static final int MIN_DAMAGE = 100;
    private static final int MAX_DAMAGE = 200;
    private static final int FIRE_DRAGON_NEST_MAP = 15440;
    private static final int ADEN_MAP = 4;

    private enum Profile {
        FIRE, WIND, WATER, EARTH, MIXED_FIRE
    }

    private final CMonster source;
    private final CMap terrain;
    private final int x;
    private final int y;
    private final Profile profile;

    private CNpcDeathExplosion(CMonster source, CMap terrain, long tile, Profile profile) {
        this.source = source;
        this.terrain = terrain;
        x = CWorldObject.tileX(tile);
        y = CWorldObject.tileY(tile);
        this.profile = profile;
    }

    private static Profile profileFor(int npcId) {
        return switch (npcId) {
            case 45263 -> Profile.FIRE;     // 폭탄 꽃
            case 7320176 -> Profile.WIND;   // 바람의 꽃
            case 7320180 -> Profile.WATER;  // 얼어붙은 꽃
            case 7320182 -> Profile.EARTH;  // 저주받은 꽃
            // 파이어 에그, 불타는 전사/궁수, 혼 켈베로스, 라바/마그마 골렘.
            case 45206, 45284, 45291, 45341, 45365, 7310091 -> Profile.MIXED_FIRE;
            default -> null;
        };
    }

    public static void onDeath(CMonster source) {
        final Profile profile = profileFor(source.getNpcId());
        if (profile == null) return;
        final CMap terrain = source.getMap();
        final int mapId = terrain.getId();
        if (profile == Profile.MIXED_FIRE && mapId != FIRE_DRAGON_NEST_MAP && mapId != ADEN_MAP) return;
        final long tile = source.publishedTileOn(terrain);
        if (tile == CWorldObject.NO_PUBLISHED_TILE) return;

        final CWorld world = CWorld.getInstance();
        final List<User> targets = world.borrowVisiblePlayerFast(source, RADIUS);
        try {
            if (targets.isEmpty()) return;
            final CNpcDeathExplosion explosion = new CNpcDeathExplosion(source, terrain, tile, profile);
            for (int i = 0, size = targets.size(); i < size; i++) {
                final User target = targets.get(i);
                if (!target.isDead()) target.getCreatureController().OnNpcDeathExplosion(explosion);
            }
        } finally {
            world.releaseVisiblePlayerFast(targets);
        }
    }

    /** Runs on the victim's controller so movement, wards and HP settle in order. */
    public void applyTo(User target, long victimLife) {
        if (victimLife != User.focusWaveLifeOf(target) || target.getCurrentHp() <= 0
                || target.isDead() || target.isGhost() || target.isLogoutStarted() || target.get_teleport()) return;
        final long tile = target.publishedTileOn(terrain);
        if (tile == CWorldObject.NO_PUBLISHED_TILE
                || Point.tileLineDistance(x, y, CWorldObject.tileX(tile), CWorldObject.tileY(tile)) > RADIUS
                || target.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER) || !CCreatureSkillMod.CanGetDamageHP(target)
                || GameUtils.isCounterMagic(target)) return;

        final int base = GameRandom.nextInt(MAX_DAMAGE - MIN_DAMAGE + 1) + MIN_DAMAGE;
        // Split the roll equally before applying the two independent defenses.
        final int magic = profile == Profile.MIXED_FIRE ? base / 2 : 0;
        final int magicDamage = magic != 0 && target.GetMDefendBySkill() > GameRandom.nextInt(100)
                ? magic / 2 : magic;
        final int elementalDamage = GameUtils.getAttrDamage(base - magic, resistanceOf(target));
        final int damage = (int) Math.min(Integer.MAX_VALUE, (long) magicDamage + elementalDamage);
        if (damage > 0) target.GotDamage(source, damage, false, false);
    }

    private int resistanceOf(User target) {
        return switch (profile) {
            case FIRE, MIXED_FIRE -> target.GetFireResist();
            case WIND -> target.GetWindResist();
            case WATER -> target.GetWaterResist();
            case EARTH -> target.GetEarthResist();
        };
    }
}
