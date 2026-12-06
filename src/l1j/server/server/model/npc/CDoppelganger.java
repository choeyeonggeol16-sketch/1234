package l1j.server.server.model.npc;

import static l1j.server.server.model.character.animation.intervaldecorator.ActionIntervalDecoratorFactory.BRAVE_ACCELERATION;
import static l1j.server.server.model.character.animation.intervaldecorator.ActionIntervalDecoratorFactory.HASTE_ACCELERATION;
import static l1j.server.server.model.character.animation.intervaldecorator.ActionIntervalDecoratorFactory.HASTE_RETARDATION;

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
import l1j.server.server.model.character.skill.MovementSpeedEffects;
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
    private static final long ARROW_INTERVAL_MS = 100L;
    private static final int BOW_RANGE = 12;

    public record Form(int classType, int spriteId, int weaponAction, String name, String title,
                       int lawful, int moveSpeed, int braveSpeed, int attackRange) {}

    private record Imitation(Form form, L1PcInstance source) {}

    private record ClassSkill(int id, int range, boolean skipActive) {}

    // Class order is the local eight-class table, ending at Warrior.
    private static final ClassSkill[] CLASS_SKILLS = {
        new ClassSkill(L1SkillId.EMPIRE, 1, true),
        new ClassSkill(L1SkillId.SHOCK_STUN, 1, true),
        new ClassSkill(L1SkillId.TRIPLE_ARROW, BOW_RANGE, false),
        new ClassSkill(L1SkillId.SUNBURST, 4, false),
        null, // The reference uses normal weapon attacks for Dark Elf.
        new ClassSkill(L1SkillId.GUARD_BREAK, 4, true),
        new ClassSkill(L1SkillId.PHANTASM, 4, true),
        new ClassSkill(L1SkillId.HOWL, 4, false)
    };

    private volatile Imitation imitation;
    private Form naturalAppearance;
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
        final Imitation current = imitation;
        return current == null ? null : current.form();
    }

    public boolean canEchoChat(L1PcInstance speaker, Form expected) {
        final Imitation current = imitation;
        return current != null && current.form() == expected && current.source() == speaker
                && getTarget() == speaker
                && !isDead() && !isDestroyed() && isPublishedIn(speaker.getMap())
                && speaker.canSeeObject(this) && validOpponent(speaker);
    }

    public synchronized Form appearanceForm() {
        final Form current = imitatedForm();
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
        final Form current = imitatedForm();
        return current == null ? super.getName() : current.name();
    }

    @Override
    public String getNameId() {
        final Form current = imitatedForm();
        return current == null ? super.getNameId() : current.name();
    }

    @Override
    public String getTitle() {
        final Form current = imitatedForm();
        return current == null ? super.getTitle() : current.title();
    }

    @Override
    public int getTempLawful() {
        final Form current = imitatedForm();
        return current == null ? super.getTempLawful() : current.lawful();
    }

    @Override
    public int getAttackRange() {
        final Form current = imitatedForm();
        return current == null ? super.getAttackRange() : current.attackRange();
    }

    @Override
    public int getArrowGfxId() {
        final Form current = imitatedForm();
        return current != null && current.attackRange() == BOW_RANGE
                ? CAttackAction.getArrowGfxId(current.spriteId()) : super.getArrowGfxId();
    }

    @Override
    public long getCurrentSpriteInterval(EActionCodes action) {
        final Imitation current = imitation;
        if (current == null || action == null) return super.getCurrentSpriteInterval(action);
        final EActionCodes motion;
        final int weapon = current.form().weaponAction();
        if (action.is_walk()) {
            final EActionCodes equippedWalk = EActionCodes.fromInt(weapon);
            motion = equippedWalk != null && equippedWalk.is_walk() ? equippedWalk : EActionCodes.walk;
        } else if (action.is_attack()) {
            final EActionCodes equippedAttack = EActionCodes.fromInt(weapon + 1);
            motion = equippedAttack != null && equippedAttack.is_attack() ? equippedAttack : action;
        } else if (action == EActionCodes.spell_dir || action == EActionCodes.spell_nodir) {
            motion = action;
        } else {
            return super.getCurrentSpriteInterval(action);
        }

        final L1PcInstance source = current.source();
        final double interval = getCurrentSprite().getInterval(source, motion);
        if (interval <= 0) return super.getCurrentSpriteInterval(action);
        return (long) applyOwnSpeedEffects(interval, source, action.is_walk());
    }

    @Override
    public long getCurrentSpriteInterval(int action) {
        return getCurrentSpriteInterval(EActionCodes.fromInt(action));
    }

    private double applyOwnSpeedEffects(double interval, L1PcInstance source, boolean moving) {
        final boolean sourceHaste = source.isHaste();
        final boolean sourceSlow = !sourceHaste && source.hasSkillEffect(L1SkillId.SLOW);
        final boolean hasted = isHaste();
        if (hasted && !sourceHaste) {
            interval *= sourceSlow ? HASTE_ACCELERATION * HASTE_ACCELERATION : HASTE_ACCELERATION;
        } else if (!hasted && !sourceSlow && MovementSpeedEffects.activeSlow(this, 0) != 0) {
            interval *= sourceHaste ? HASTE_RETARDATION * HASTE_RETARDATION : HASTE_RETARDATION;
        }
        if (hasSkillEffect(L1SkillId.MOB_BERSERKERS)) {
            final int sourceBrave = SC_WorldPutObject.pcBraveMode(source);
            if (sourceBrave == 0 || !moving && sourceBrave == 4) interval *= BRAVE_ACCELERATION;
        }
        if (hasSkillEffect(L1SkillId.WIND_SHACKLE)
                && (moving || !source.hasSkillEffect(L1SkillId.WIND_SHACKLE))) {
            interval *= HASTE_RETARDATION;
        }
        return interval;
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
            final Imitation before = imitation;
            final Form previous = before == null ? null : before.form();
            if (pc == null) {
                if (previous == null) return;
                formRevision++;
                transformReadyAt = 0L;
                setCurrentSprite(getNpcTemplate().get_gfxid());
                setMoveSpeed(previousMoveSpeed);
                setBraveSpeed(previousBraveSpeed);
                imitation = null;
            } else {
                final int type = pc.getType();
                final int sprite = pc.getCurrentSpriteId();
                final int weapon = pc.getCurrentWeapon();
                final String name = pc.getName();
                final String title = pc.getTitle();
                final int lawful = pc.getLawful();
                final int speed = copiedMoveSpeed(pc);
                final int sourceBrave = SC_WorldPutObject.pcBraveMode(pc);
                final int brave = sourceBrave == 0 && hasSkillEffect(L1SkillId.MOB_BERSERKERS) ? 1 : sourceBrave;
                final int range = copiedAttackRange(pc);
                final boolean sameSource = before != null && before.source() == pc;
                if (sameSource && matches(previous, type, sprite, weapon, name, title,
                        lawful, speed, brave, range)) {
                    if (getMoveSpeed() != speed) setMoveSpeed(speed);
                    return;
                }

                final boolean changeShape = !sameSource
                        || previous.spriteId() != sprite || previous.weaponAction() != weapon;
                if (previous == null) {
                    previousMoveSpeed = getMoveSpeed();
                    previousBraveSpeed = getBraveSpeed();
                }
                if (changeShape) {
                    formRevision++;
                    transformReadyAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TRANSFORM_DELAY_MS);
                }
                setCurrentSprite(sprite);
                setMoveSpeed(speed);
                setBraveSpeed(brave);
                imitation = new Imitation(new Form(type, sprite, weapon, name, title, lawful,
                        speed, brave, range), pc);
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

    private int copiedMoveSpeed(L1PcInstance pc) {
        if (MovementSpeedEffects.activeHaste(this, 0) != 0 || hasSkillEffect(L1SkillId.MOB_BERSERKERS)) return 1;
        if (getMoveSpeed() == 2 && MovementSpeedEffects.activeSlow(this, 0) != 0) return 2;
        return pc.isHaste() ? 1 : pc.getMoveSpeed();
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
        final Imitation current = imitation;
        final long now = System.nanoTime();
        if (current == null || !(target instanceof L1PcInstance pc) || current.source() != pc
                || !validOpponent(pc) || !CCreatureSkillMod.CanSpellNpcAction(this) || dMoveTo.isReturningHome(this)
                || skillReadyAt != 0L && now - skillReadyAt < 0L) return false;
        final Form form = current.form();
        final int type = form.classType();
        if (type < 0 || type >= CLASS_SKILLS.length) return false;
        final ClassSkill skill = CLASS_SKILLS[type];
        if (skill == null || skill.skipActive() && pc.hasSkillEffect(skill.id())
                || skill.range() == 1 && form.attackRange() != 1
                || skill.id() == L1SkillId.TRIPLE_ARROW && form.attackRange() != BOW_RANGE
                || !isAttackPosition(pc, skill.range())) return false;

        final CSkillDB skills = CSkillDB.getInstance();
        final int chance = skills.doppelgangerSkillChance(type);
        if (chance == 0 || chance < 100 && GameRandom.nextInt(100) >= chance) return false;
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
