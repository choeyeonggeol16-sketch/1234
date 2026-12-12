package l1j.server.server.model.character.companion.instance;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.teleport.CCharacterTeleport;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.instance.shared.EffectTriggerInstance;
import l1j.server.server.shared.geometry.GamePoint;

public final class CompanionTeleportHandler {
	
    public static boolean TeleportCompanion(User owner, CCompanion companion,
            int x, int y, CMap map) {
        if (owner.get_companion() != companion || owner.getMap() != map) return false;
        final CWorld world = CWorld.getInstance();
        final List<User> oldViewers = world.borrowVisiblePlayerFast(companion);
        companion.set_is_teleporting(true);
        try {
            final ArrayList<EffectTriggerInstance> triggers = companion.get_triggers();
            final GamePoint point = GamePoint.newInstance(x, y, 2, (short) map.getId());
            if (!CCharacterTeleport.TeleportNpc(companion, point.x, point.y, map, owner.getHeading())) return false;
            hideCompanionFromViewer(owner, companion, triggers);
            for (User viewer : oldViewers) {
                if (viewer != owner) hideCompanionFromViewer(viewer, companion, triggers);
            }

            final int landingX = companion.getX(), landingY = companion.getY();
            if (triggers != null) {
                // The trigger list is a snapshot. Detached triggers stay hidden.
                triggers.removeIf(trigger -> trigger == null
                        || !world.relocateVisibleObject(trigger, landingX, landingY, map));
            }

            companion.onPerceive(owner);
            showCompanionToViewer(owner, companion, triggers);
            final List<User> viewers = world.borrowVisiblePlayerFast(companion);
            try {
                for (User viewer : viewers) {
                    if (viewer != owner) showCompanionToViewer(viewer, companion, triggers);
                }
            } finally {
                world.releaseVisiblePlayerFast(viewers);
            }
            return true;
        } finally {
            companion.set_is_teleporting(false);
            world.releaseVisiblePlayerFast(oldViewers);
        }
    }

	private static void hideCompanionFromViewer(
	        User viewer,
	        CCompanion companion,
	        ArrayList<EffectTriggerInstance> triggers) {

	    if (viewer == null) {
	        return;
	    }

	    viewer.outOfSight(companion);

	    if (triggers != null) {
	        for (EffectTriggerInstance trigger : triggers) {
	            if (trigger != null) {
	                viewer.outOfSight(trigger);
	            }
	        }
	    }
	}
	private static void showCompanionToViewer(
	        User viewer,
	        CCompanion companion,
	        ArrayList<EffectTriggerInstance> triggers) {

	    if (viewer == null) {
	        return;
	    }

	    if (viewer.canSeeObject(companion)) {
	        viewer.inSight(companion);
	    }

	    if (triggers != null) {
	        for (EffectTriggerInstance trigger : triggers) {
	            if (trigger != null && viewer.canSeeObject(trigger)) {
	                viewer.inSight(trigger);
	            }
	        }
	    }
	}

}
