package l1j.server.server.model.npc.ai;

import l1j.server.Config;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.GameRandom;

/** Immutable parameters shared by all instances of one NPC class. */
public record CNpcSpecialAction(AIClass aiClass, int dx, int dy, int range, int scatter,
        int hpPercent, int wakeAction, int waitMs, int cut1, int cut2, int cut3, int cut4) {
    enum AIClass { MoveShip, SandStorm, FieldTrap, AncientGuardian }
    enum Event { HasAction, Execute, CheckCondition, HpChanged }

    public CNpcSpecialAction {
        final boolean noMovement = dx == 0 && dy == 0;
        final boolean noGuardian = hpPercent == 0 && wakeAction == 0 && waitMs == 0;
        final boolean noTrap = cut1 == 0 && cut2 == 0 && cut3 == 0 && cut4 == 0;
        final boolean valid = switch (aiClass) {
            case MoveShip -> !noMovement && dx >= -32 && dx <= 32 && dy >= -32 && dy <= 32
                    && range == 0 && scatter == 0 && noGuardian && noTrap;
            case SandStorm -> noMovement && range >= 1 && range <= 15 && scatter >= 1
                    && scatter <= 64 && noGuardian && noTrap;
            case FieldTrap -> noMovement && range >= 1 && range <= 15 && scatter == 0 && noGuardian
                    && cut1 >= 1 && cut1 <= cut2 && cut2 <= cut3 && cut3 <= cut4 && cut4 <= 101;
            case AncientGuardian -> noMovement && range == 0 && scatter == 0 && noTrap
                    && hpPercent >= 1 && hpPercent <= 99 && wakeAction >= 0 && wakeAction <= 255
                    && waitMs >= 1 && waitMs <= 60_000;
        };
        if (!valid) throw new IllegalArgumentException("Invalid parameters for " + aiClass);
    }

    public static boolean HasSpecialAction(L1NpcInstance npc) {
        return CNPCAIManager.HandleEvent(npc, Event.HasAction);
    }

    public static void Execute(L1NpcInstance npc) {
        CNPCAIManager.HandleEvent(npc, Event.Execute);
    }

    public static void OnCreated(L1NpcInstance npc, int npcId) {
        if (npcId == CNPCAIManager.ANCIENT_GUARDIAN) npc.setStatus(6);
    }

    public static void OnTransform(L1NpcInstance npc, int previousId, int nextId) {
        if (previousId == CNPCAIManager.ANCIENT_GUARDIAN && npc.getStatus() == 6) npc.setStatus(0);
        OnCreated(npc, nextId);
    }

    public static boolean CheckCondition(L1NpcInstance npc) {
        return npc.getNpcId() == CNPCAIManager.ANCIENT_GUARDIAN
                && CNPCAIManager.HandleEvent(npc, Event.CheckCondition);
    }

    public static void OnHpChanged(L1NpcInstance npc, int hp) {
        if (hp > 0 && npc.getNpcId() == CNPCAIManager.ANCIENT_GUARDIAN)
            CNPCAIManager.HandleEvent(npc, Event.HpChanged);
    }

    boolean HandleEvent(L1NpcInstance npc, Event event) {
        switch (event) {
            case HasAction -> { return aiClass != AIClass.AncientGuardian; }
            case Execute -> {
                switch (aiClass) {
                    case MoveShip -> MoveShip(npc);
                    case SandStorm -> SandStorm(npc);
                    case FieldTrap -> FieldTrap(npc);
                    case AncientGuardian -> { }
                }
            }
            case CheckCondition -> {
                if (aiClass != AIClass.AncientGuardian) return false;
                if (HpPercent(npc) > hpPercent) {
                    npc.setSleepTime(waitMs);
                    return true;
                }
                // A newly raised threshold may be met without another HP write.
                if (npc.getStatus() == 6) Awaken(npc);
            }
            case HpChanged -> {
                if (aiClass == AIClass.AncientGuardian) Awaken(npc);
            }
        }
        return false;
    }

    private void Awaken(L1NpcInstance npc) {
        synchronized (npc) {
            if (npc.getNpcId() != CNPCAIManager.ANCIENT_GUARDIAN || npc.isDestroyed() || npc.isDead()
                    || npc.getCurrentHp() <= 0 || npc.getStatus() != 6 || HpPercent(npc) > hpPercent) return;
            // Claim the awakening before emitting the one-shot animation.
            npc.setStatus(0);
            SC_DoActionGFX.broadcast(npc, wakeAction);
        }
    }

    private static int HpPercent(final L1NpcInstance npc) {
        // Preserve the original truncation and floating-point boundary.
        return (int) (((double) npc.getCurrentHp() / (double) npc.getMaxHp()) * 100D);
    }

    private void MoveShip(final L1NpcInstance npc) {
        if (Config.seadunship == 1) {
            final int dir = npc.moveDirection(npc.getX() + dx, npc.getY() + dy);
            npc.setDirectionMove(dir);
        }
    }

    private void SandStorm(final L1NpcInstance npc) {
        for (CWorldObject obj : npc.getKnownObjects()) {
            if (obj instanceof L1PcInstance pc && !pc.isDead() && npc.getTileLineDistance(pc) <= range) {
                final L1Location loc = pc.randomLocation(scatter, true);
                pc.TeleportToLocation(loc.getX(), loc.getY(), (short) loc.getMapId(),
                        pc.getHeading(), 169, true, pc.getAutoHunt());
            }
        }
    }

    private void FieldTrap(final L1NpcInstance npc) {
        for (CWorldObject obj : npc.getKnownObjects()) {
            if (obj instanceof L1PcInstance pc && !pc.isDead() && npc.getTileLineDistance(pc) <= range) {
                final int chance = GameRandom.nextInt(100) + 1;
                if (chance < cut1) pc.TeleportToLocation(33445, 33130, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
                else if (chance < cut2) pc.TeleportToLocation(33428, 33244, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
                else if (chance < cut3) pc.TeleportToLocation(33474, 33165, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
                else if (chance < cut4) pc.TeleportToLocation(33495, 33197, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
            }
        }
    }
}
