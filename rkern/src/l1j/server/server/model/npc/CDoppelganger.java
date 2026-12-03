package l1j.server.server.model.npc;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.transform.CTransformCombatData;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.types.Point;

/** Monster that adopts the appearance and fighting style of its current opponent. */
public final class CDoppelganger extends L1MonsterInstance {
    private static final long serialVersionUID = 1L;
    private static final long TRANSFORM_DELAY_MS = 1000L;
    private static final long IMITATION_INTERVAL_MS = 120L;
    private static final long ARROW_INTERVAL_MS = 100L;
    private static final int BOW_RANGE = 12;

    public record Form(int classType, int spriteId, int weaponAction, String name, String title,
                       int lawful, int moveSpeed, int braveSpeed, int attackRange) {}

    private record ClassSkill(int id, int chance, int range, boolean skipActive) {}

    // Class order is the local eight-class table, ending at Warrior.
    private static final ClassSkill[] CLASS_SKILLS = {
        new ClassSkill(L1SkillId.EMPIRE, 5, 1, true),
        new ClassSkill(L1SkillId.SHOCK_STUN, 5, 1, true),
        new ClassSkill(L1SkillId.TRIPLE_ARROW, 7, BOW_RANGE, false),
        new ClassSkill(L1SkillId.SUNBURST, 10, 4, false),
        null, // The reference uses normal weapon attacks for Dark Elf.
        new ClassSkill(L1SkillId.GUARD_BREAK, 5, 4, true),
        new ClassSkill(L1SkillId.PHANTASM, 5, 4, true),
        new ClassSkill(L1SkillId.HOWL, 7, 4, false)
    };

    private volatile Form form;
    private Form naturalAppearance;
    private L1PcInstance copiedTarget;
    private int previousMoveSpeed;
    private int previousBraveSpeed;
    private volatile long transformReadyAt;
    private volatile int formRevision;
    private long skillReadyAt;
    private L1PcInstance arrowTarget;
    private int arrowTargetSession;
    private long arrowTargetLife;
    private int arrowFormRevision;
    private int arrowsRemaining;

    public CDoppelganger(L1Npc template) {
        super(template);
    }

    public Form imitatedForm() {
        return form;
    }

    public synchronized Form appearanceForm() {
        final Form current = form;
        if (current != null) return current;
        final int sprite = super.getCurrentSpriteId();
        final int action = getStatus();
        final String name = super.getNameId();
        final String title = super.getTitle();
        final int lawful = super.getTempLawful();
        final int speed = getMoveSpeed();
        final int brave = getBraveSpeed();
        final int range = super.getAttackRange();
        if (!matches(naturalAppearance, -1, sprite, action, name, title, lawful, speed, brave, range)) {
            naturalAppearance = new Form(-1, sprite, action, name, title, lawful, speed, brave, range);
        }
        return naturalAppearance;
    }

    @Override
    public String getName() {
        final Form current = form;
        return current == null ? super.getName() : current.name();
    }

    @Override
    public String getNameId() {
        final Form current = form;
        return current == null ? super.getNameId() : current.name();
    }

    @Override
    public String getTitle() {
        final Form current = form;
        return current == null ? super.getTitle() : current.title();
    }

    @Override
    public int getTempLawful() {
        final Form current = form;
        return current == null ? super.getTempLawful() : current.lawful();
    }

    @Override
    public int getAttackRange() {
        final Form current = form;
        return current == null ? super.getAttackRange() : current.attackRange();
    }

    @Override
    public int getArrowGfxId() {
        final Form current = form;
        return current != null && current.attackRange() == BOW_RANGE
                ? CAttackAction.getArrowGfxId(current.spriteId()) : super.getArrowGfxId();
    }

    @Override
    public long getCurrentSpriteInterval(EActionCodes action) {
        final long delay = super.getCurrentSpriteInterval(action);
        if (form != null && (action == EActionCodes.walk
                || action == EActionCodes.attack || action == EActionCodes.attack_bow)) {
            return delay + IMITATION_INTERVAL_MS;
        }
        return delay;
    }

    @Override
    public void onItemUse() {
        super.onItemUse();
        updateForm(getTarget());
    }

    @Override
    public void onTarget() {
        final L1Character target = getTarget();
        updateForm(target);
        final long ready = transformReadyAt;
        final long delay = ready - System.nanoTime();
        if (ready != 0 && delay > 0L) {
            setSleepTime(TimeUnit.NANOSECONDS.toMillis(delay) + 1L);
            return;
        }
        if (arrowsRemaining > 0 && continueTripleArrow()) return;
        super.onTarget();
    }

    @Override
    public void tagertClear() {
        super.tagertClear();
        updateForm(getTarget());
    }

    @Override
    public void targetRemove(L1Character target) {
        super.targetRemove(target);
        if (getTarget() == null) updateForm(null);
    }

    @Override
    public void allTargetClear() {
        super.allTargetClear();
        updateForm(null);
    }

    private void updateForm(L1Character target) {
        if (isDead() || isDestroyed()) return;
        final L1PcInstance pc = target instanceof L1PcInstance candidate && validOpponent(candidate)
                ? candidate : null;
        synchronized (this) {
            if (target != getTarget() || isDead() || isDestroyed()) return;
            final Form previous = form;
            if (pc == null) {
                if (previous == null) return;
                copiedTarget = null;
                formRevision++;
                transformReadyAt = 0L;
                setCurrentSprite(getNpcTemplate().get_gfxid());
                setMoveSpeed(previousMoveSpeed);
                setBraveSpeed(previousBraveSpeed);
                form = null;
            } else {
                final int type = pc.getType();
                final int sprite = pc.getCurrentSpriteId();
                final int weapon = pc.getCurrentWeapon();
                final String name = pc.getName();
                final String title = pc.getTitle();
                final int lawful = pc.getLawful();
                final int speed = pc.getMoveSpeed();
                final int brave = pc.getBraveSpeed();
                final int range = copiedAttackRange(pc);
                if (copiedTarget == pc && matches(previous, type, sprite, weapon, name, title,
                        lawful, speed, brave, range)) return;

                final boolean changeShape = copiedTarget != pc || previous == null
                        || previous.spriteId() != sprite || previous.weaponAction() != weapon;
                if (previous == null) {
                    previousMoveSpeed = getMoveSpeed();
                    previousBraveSpeed = getBraveSpeed();
                }
                if (changeShape) {
                    formRevision++;
                    transformReadyAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TRANSFORM_DELAY_MS);
                }
                copiedTarget = pc;
                setCurrentSprite(sprite);
                setMoveSpeed(speed);
                setBraveSpeed(brave);
                form = new Form(type, sprite, weapon, name, title, lawful, speed, brave, range);
            }
        }
        publishAppearance();
    }

    private static boolean matches(Form previous, int type, int sprite, int weapon, String name,
            String title, int lawful, int speed, int brave, int range) {
        return previous != null && previous.classType() == type && previous.spriteId() == sprite
                && previous.weaponAction() == weapon && previous.lawful() == lawful
                && previous.moveSpeed() == speed && previous.braveSpeed() == brave && previous.attackRange() == range
                && Objects.equals(previous.name(), name) && Objects.equals(previous.title(), title);
    }

    private static int copiedAttackRange(L1PcInstance pc) {
        final var weapon = pc.getWeapon();
        if (weapon == null) return 1;
        return switch (CTransformCombatData.weaponAction(pc, weapon)) {
            case 20, 62 -> BOW_RANGE;
            case 24 -> 2; // Spear reach on the NPC attack grid.
            default -> 1;
        };
    }

    private void publishAppearance() {
        final int configuredRange = Config.PC_RECOGNIZE_RANGE;
        final int range = configuredRange == -1 ? Point.SCREEN_RADIUS : configuredRange;
        final CWorld world = CWorld.getInstance();
        final List<L1PcInstance> viewers = world.borrowVisiblePlayerFast(this, range);
        try {
            for (int i = 0, size = viewers.size(); i < size; i++) {
                final L1PcInstance viewer = viewers.get(i);
                if (viewer.knownsObject(this)) viewer.getCreatureController().RefreshDoppelganger(this);
            }
        } finally {
            world.releaseVisiblePlayerFast(viewers);
        }
    }

    public void refreshAppearanceFor(L1PcInstance viewer) {
        final var socket = viewer.getNetConnection();
        if (socket == null || !socket.isCurrentCharacter(viewer) || viewer.isLogoutStarted()
                || isDestroyed() || isDead() || !isPublishedIn(viewer.getMap()) || !viewer.canSeeObject(this)
                || !viewer.knownsObject(this) || CWorld.getInstance().findObject(getId()) != this) return;
        // Replacing the client's presentation must not call onPerceive or submit new hate.
        if (SC_RemoveObject.send(socket, this) && !SC_WorldPutObject.get(socket, this)) {
            viewer.removeKnownObject(this);
        }
    }

    public boolean tryImitatedSkill(L1Character target) {
        final Form current = form;
        final long now = System.nanoTime();
        if (current == null || !(target instanceof L1PcInstance pc) || copiedTarget != pc
                || !validOpponent(pc) || !CCreatureSkillMod.CanSpellNpcAction(this) || dMoveTo.isReturningHome(this)
                || skillReadyAt != 0L && now - skillReadyAt < 0L) return false;
        final int type = current.classType();
        if (type < 0 || type >= CLASS_SKILLS.length) return false;
        final ClassSkill skill = CLASS_SKILLS[type];
        if (skill == null || skill.skipActive() && pc.hasSkillEffect(skill.id())
                || skill.range() == 1 && current.attackRange() != 1
                || skill.id() == L1SkillId.TRIPLE_ARROW && current.attackRange() != BOW_RANGE
                || !isAttackPosition(pc, skill.range()) || GameRandom.nextInt(100) >= skill.chance()) return false;

        final CSkillDB skills = CSkillDB.getInstance();
        final var definition = skills.getNpcTemplate(skill.id());
        if (definition == null) return false;
        if (skill.id() == L1SkillId.TRIPLE_ARROW) {
            arrowTarget = pc;
            arrowTargetSession = pc.getSessionStamp();
            arrowTargetLife = L1PcInstance.focusWaveLifeOf(pc);
            arrowFormRevision = formRevision;
            arrowsRemaining = 3;
            skillReadyAt = now + TimeUnit.MILLISECONDS.toNanos(
                    Math.max(definition.getReuseDelay(), 3 * ARROW_INTERVAL_MS));
            return continueTripleArrow();
        }

        setHeading(targetDirection(pc.getX(), pc.getY()));
        if (!L1SkillUse.castNpc(this, skill.id(), pc.getId(), pc.getX(), pc.getY(), null,
                0, L1SkillUse.TYPE_NORMAL, 10, skills)) return false;
        final long delay = getCurrentSpriteInterval(EActionCodes.spell_dir) + 300L;
        setSleepTime(delay);
        skillReadyAt = now + TimeUnit.MILLISECONDS.toNanos(Math.max(definition.getReuseDelay(), delay));
        return true;
    }

    private boolean continueTripleArrow() {
        final L1PcInstance target = arrowTarget;
        if (target == null || target != getTarget() || !validOpponent(target)
                || target.getSessionStamp() != arrowTargetSession
                || L1PcInstance.focusWaveLifeOf(target) != arrowTargetLife
                || formRevision != arrowFormRevision
                || getAttackRange() != BOW_RANGE || !CCreatureSkillMod.CanSpellNpcAction(this)
                || dMoveTo.isReturningHome(this) || !isAttackPosition(target, BOW_RANGE)) {
            stopTripleArrow();
            return false;
        }
        if (arrowsRemaining == 3) SC_SkillSound.broadcast(this, getId(), 11764);
        attackTarget(target);
        if (--arrowsRemaining > 0) setSleepTime(ARROW_INTERVAL_MS);
        else stopTripleArrow();
        return true;
    }

    private void stopTripleArrow() {
        arrowsRemaining = 0;
        arrowTarget = null;
    }

    private boolean validOpponent(L1PcInstance pc) {
        return pc.getMap() == getMap() && !pc.isDead() && pc.getCurrentHp() > 0
                && !pc.isGhost() && !pc.isGmInvis() && !pc.isLogoutStarted() && !pc.get_teleport()
                && pc.isPublishedIn(getMap()) && canSeeCombatTarget(pc);
    }
}
