package l1j.server.server.model.npc;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.templates.L1Npc;

public final class CTripleArrowArcher extends L1MonsterInstance {
    private static final long serialVersionUID = 1L;
    private static final int DARK_ARCHER = 8500118;
    private static final int FORGOTTEN_ISLAND_DARK_ELF = 707019;
    private static final int SHOT_INTERVAL_MS = 100;
    private static final int FALLBACK_ARROW_GFX = 66;

    // NPC owner state. Holding the registered identity avoids keeping a stale target reference.
    private int shotsRemaining;
    private int volleyNpcId;
    private int volleyGeneration;
    private long volleySourceLife;
    private long volleyTargetId;
    private long volleyTargetLife;
    private int volleyTargetSession;
    private int volleyRange;
    private int volleyLeverage;

    public CTripleArrowArcher(L1Npc template) {
        super(template);
    }

    public static boolean supports(int npcId) {
        return npcId == DARK_ARCHER || npcId == FORGOTTEN_ISLAND_DARK_ELF;
    }

    public boolean isTripleArrowSlot(int slot) {
        return switch (getNpcId()) {
            case DARK_ARCHER -> slot == 1;
            case FORGOTTEN_ISLAND_DARK_ELF -> slot == 0;
            default -> false;
        };
    }

    public record ChanceCatalog(int darkArcher, int forgottenIslandDarkElf) {
        public int chancePercent(int npcId) {
            return switch (npcId) {
                case DARK_ARCHER -> darkArcher;
                case FORGOTTEN_ISLAND_DARK_ELF -> forgottenIslandDarkElf;
                default -> 0;
            };
        }
    }

    public static ChanceCatalog loadTripleArrowChances() {
        return ItemScript.load("npc-triple-arrow.txt", "rkern.npc.tripleArrow.path", (source, reader) -> {
            final int[] chances = {-1, -1};
            ItemScript.readRows(source, reader, row -> {
                ItemScript.requireFields(row, 2);
                final int npcId = Integer.parseInt(row[0]);
                final int index = switch (npcId) {
                    case DARK_ARCHER -> 0;
                    case FORGOTTEN_ISLAND_DARK_ELF -> 1;
                    default -> throw new IllegalArgumentException("Unsupported Triple Arrow NPC " + npcId);
                };
                final int chance = Integer.parseInt(row[1]);
                if (chance < 0 || chance > 100 || chances[index] != -1) {
                    throw new IllegalArgumentException("Duplicate NPC or chance outside 0..100: " + npcId);
                }
                chances[index] = chance;
            });
            if (chances[0] == -1 || chances[1] == -1) {
                throw new IllegalStateException(source + ": missing chance for one or both Triple Arrow NPCs");
            }
            return new ChanceCatalog(chances[0], chances[1]);
        });
    }

    public boolean beginTripleArrow(L1Character target, int range, int leverage) {
        if (shotsRemaining != 0 || !canFireAt(target, range)) {
            return false;
        }
        final long targetId = CWorld.getInstance().smartIdOf(target);
        if (targetId == 0L) {
            return false;
        }
        volleyNpcId = getNpcId();
        volleyGeneration = npcActionGeneration();
        volleySourceLife = L1PcInstance.focusWaveLifeOf(this);
        volleyTargetId = targetId;
        volleyTargetLife = L1PcInstance.focusWaveLifeOf(target);
        volleyTargetSession = sessionOf(target);
        volleyRange = range;
        volleyLeverage = leverage;
        shotsRemaining = 3;
        fireArrow(target);
        _mobSkillSleepTime = SHOT_INTERVAL_MS;
        return true;
    }

    @Override
    public void onTarget() {
        if (shotsRemaining > 0) {
            final L1Character target = getTarget();
            if (volleyNpcId == getNpcId() && volleyGeneration == npcActionGeneration()
                    && volleySourceLife == L1PcInstance.focusWaveLifeOf(this)
                    && canFireAt(target, volleyRange)
                    && volleyTargetId == CWorld.getInstance().smartIdOf(target)
                    && volleyTargetLife == L1PcInstance.focusWaveLifeOf(target)
                    && volleyTargetSession == sessionOf(target)) {
                fireArrow(target);
                return;
            }
            shotsRemaining = 0;
        }
        super.onTarget();
    }

    private boolean canFireAt(L1Character target, int range) {
        if (target == null || target != getTarget() || isDead() || isDestroyed() || getCurrentHp() <= 0
                || target.isDead() || target.getCurrentHp() <= 0 || dMoveTo.isReturningHome(this)
                || !CCreatureSkillMod.CanActNpc(this) || !canSeeCombatTarget(target)) {
            return false;
        }
        if (target instanceof L1PcInstance pc
                && (pc.isGhost() || pc.isGmInvis() || pc.isLogoutStarted() || pc.get_teleport())) {
            return false;
        }
        if (target instanceof L1NpcInstance npc && npc.isDestroyed()) {
            return false;
        }
        final L1Map terrain = getMap();
        final long origin = publishedTileOn(terrain);
        final long destination = target.publishedTileOn(terrain);
        if (origin == CWorldObject.NO_PUBLISHED_TILE || destination == CWorldObject.NO_PUBLISHED_TILE) {
            return false;
        }
        final int x = CWorldObject.tileX(destination);
        final int y = CWorldObject.tileY(destination);
        final int distance = Math.max(Math.abs(x - CWorldObject.tileX(origin)),
                Math.abs(y - CWorldObject.tileY(origin)));
        return distance >= 2 && distance <= range && glanceCheck(x, y);
    }

    private static int sessionOf(L1Character target) {
        return target instanceof L1PcInstance pc ? pc.getSessionStamp() : 0;
    }

    private void fireArrow(L1Character target) {
        final int configuredGfx = getArrowGfxId();
        --shotsRemaining;
        CAttackAction.attackNpcTripleArrowShot(this, target, volleyLeverage, EActionCodes.alt_attack_bow.toInt(),
                configuredGfx > 0 ? configuredGfx : FALLBACK_ARROW_GFX);
        setSleepTime(shotsRemaining > 0 ? SHOT_INTERVAL_MS : getCurrentSpriteInterval(EActionCodes.attack));
    }
}
