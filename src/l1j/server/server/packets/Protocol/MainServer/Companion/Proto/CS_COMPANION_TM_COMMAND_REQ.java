// 펫의 공격 대상과 행동 방식을 변경한다.
package l1j.server.server.packets.Protocol.MainServer.Companion.Proto;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.companion.basic.joke.CompanionJokeInfo;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CompanionT.eCommand;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoReader;

public final class CS_COMPANION_TM_COMMAND_REQ {

    private CS_COMPANION_TM_COMMAND_REQ() {}

    public static void handleRequest(CUserSocket client, ProtoReader r) {
        eCommand command = null;
        int targetId = 0;
        boolean hasCommand = false;
        try {
            while (!r.isAtEnd()) {
                int tag = r.tag();
                switch (tag) {
                case (1 << 3) | 0:
                    command = eCommand.fromInt(r.varint32());
                    hasCommand = true;
                    break;
                case (2 << 3) | 0:
                    targetId = r.varint32();
                    break;
                default:
                    r.skip(tag & 7);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return;
        }

        if (!hasCommand || command == null) return;

        try {
            User master = client.getActiveChar();
            if (master == null) return;

            CPet companion = master.get_companion();
            if (companion == null) return;

            switch (command) {
            case TM_Attack: {
                CWorldObject obj = CWorld.getInstance().findObject(targetId);
                if (obj != null && obj instanceof CCreature)
                    companion.set_target((CCreature) obj);
                break;
            }
            case TM_PullBack:
                companion.RequestPullBack(master);
                break;
            case Joke: {
                companion.send_action(67);
                CompanionJokeInfo jInfo = CompanionJokeInfo.find_joke_info(
                        companion.get_class_info().get_class_name(), companion.getLevel());
                if (jInfo != null && jInfo.get_joke_effect() > 0)
                    companion.send_effect(jInfo.get_joke_effect());
                break;
            }
            case Happy:
                companion.send_action(68);
                break;
            case TM_Aggressive:
            case TM_GetItem:
            case TM_Defensive:
                companion.set_command_state(command);
                break;
            default:
                System.out.println(command);
                break;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
