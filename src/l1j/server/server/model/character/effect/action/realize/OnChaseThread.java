package l1j.server.server.model.character.effect.action.realize;

import l1j.server.server.shared.GameRandom;


import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.action.EffectModel;

public final class OnChaseThread extends OnEffectThread {
    private User target;
    private int count;
    private boolean initialDelayElapsed;
    public OnChaseThread(EffectModel model, CNPC owner) { super(model, owner); }

    @Override protected void initializePattern() {
        if (players == null || players.isEmpty()) return;
        for (int i = 0; i < 10; i++) {
            final User pc = players.get(GameRandom.nextInt(players.size()));
            if (pc != null && !pc.isDead() && pc.getMapId() == owner.getMapId()) {
                target = pc;
                return;
            }
        }
    }

    @Override protected long executeStep() {
        if (target == null || target.isDead() || target.getMapId() != owner.getMapId()) return -1L;
        // The original first chase hit happened after the first delay.
        if (!initialDelayElapsed) {
            initialDelayElapsed = true;
            return model.getDelay();
        }
        applyPoint(target.getX(), target.getY(), model.getImpact());
        return ++count < model.getRange() ? model.getDelay() : -1L;
    }
}
