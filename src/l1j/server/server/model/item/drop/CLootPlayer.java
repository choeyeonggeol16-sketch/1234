package l1j.server.server.model.item.drop;

import l1j.server.server.model.Instance.User;

/** A stable drop ledger key for one player session. */
public final class CLootPlayer {
    public record Retired(int id, int mapId, int x, int y) {}

    private final int hash;
    private volatile Object actor;

    public CLootPlayer(User player) {
        hash = player.hashCode();
        actor = player;
    }

    @Override public int hashCode() {
        return hash;
    }

    public Object actor() {
        return actor;
    }

    /** The logout path has already finished moving the player and leaving the party. */
    public void retire(User player) {
        if (actor == player) {
            actor = new Retired(player.getId(), player.getMapId(), player.getX(), player.getY());
        }
    }
}
