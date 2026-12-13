// 전리품 분배 대상과 연결된 캐릭터 정보를 관리하고 정리한다.
package l1j.server.server.model.item.drop;

import l1j.server.server.model.Instance.User;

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

    public void retire(User player) {
        if (actor == player) {
            actor = new Retired(player.getId(), player.getMapId(), player.getX(), player.getY());
        }
    }
}
