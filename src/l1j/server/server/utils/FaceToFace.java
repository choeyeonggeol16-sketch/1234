// 캐릭터와 마주 보고 있는 상대를 찾는다.
package l1j.server.server.utils;

import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public class FaceToFace {

    private FaceToFace() {
    }

    public static User faceToFace(User pc) {
        int pcX = pc.getX();
        int pcY = pc.getY();
        int pcHeading = pc.getHeading();
        List<User> players = CWorld.getInstance().getClusterGrid().queryNearbyPlayers(pc, 1);

        if (players.size() == 0) {
            SC_ServerMessage.send(pc, 93);
            return null;
        }
        for (User target : players) {
            int targetX = target.getX();
            int targetY = target.getY();
            int targetHeading = target.getHeading();
            if (pcHeading == 0 && pcX == targetX && pcY == (targetY + 1)) {
                if (targetHeading == 4) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 1 && pcX == (targetX - 1)
                    && pcY == (targetY + 1)) {
                if (targetHeading == 5) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 2 && pcX == (targetX - 1) && pcY == targetY) {
                if (targetHeading == 6) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 3 && pcX == (targetX - 1)
                    && pcY == (targetY - 1)) {
                if (targetHeading == 7) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 4 && pcX == targetX && pcY == (targetY - 1)) {
                if (targetHeading == 0) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 5 && pcX == (targetX + 1)
                    && pcY == (targetY - 1)) {
                if (targetHeading == 1) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 6 && pcX == (targetX + 1) && pcY == targetY) {
                if (targetHeading == 2) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            } else if (pcHeading == 7 && pcX == (targetX + 1)
                    && pcY == (targetY + 1)) {
                if (targetHeading == 3) {
                    return target;
                } else {
                    SC_ServerMessage.send(pc, 91, target.getName());
                    return null;
                }
            }
        }
        SC_ServerMessage.send(pc, 93);
        return null;
    }
}
