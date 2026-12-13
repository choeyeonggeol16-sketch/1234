// 파티 관리 요청을 처리한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.CParty;
import l1j.server.server.model.CReplyChecker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_PARTY_CONTROL_REQ {
    private CS_PARTY_CONTROL_REQ() {}

    public enum ePartyControlType {
        Command_InvatePartyNormalById(0, 0),
        Command_InvatePratyRandomById(1, 1),
        Command_InvateChatParty(2, 0),
        Command_TransforLeader(3, 0),
        Command_InvatePartyNormal(4, 0),
        Command_InvatePartyRandom(5, 1),
        Command_TransforMark(6, 0),
        Command_KickUser(7, 0);

        private final int value;
        private final int partyServerType;

        ePartyControlType(int val, int serverType) {
            value = val;
            partyServerType = serverType;
        }
        public int toInt() { return value; }
        public int getPartyServerType() { return partyServerType; }

        public static ePartyControlType fromInt(int i) {
            switch (i) {
            case 0: return Command_InvatePartyNormalById;
            case 1: return Command_InvatePratyRandomById;
            case 2: return Command_InvateChatParty;
            case 3: return Command_TransforLeader;
            case 4: return Command_InvatePartyNormal;
            case 5: return Command_InvatePartyRandom;
            case 6: return Command_TransforMark;
            case 7: return Command_KickUser;
            default: return null;
            }
        }
    }

    public static void handleRequest(CUserSocket client,  ProtoReader r) {
        int controlTypeVal = -1;
        int targetObjectId = 0;
        String targetUserName = null;
        int targetMark = 0;

        try {
            while (!r.isAtEnd()) {
                int tag = r.tag();
                switch (tag) {
                case 0x08: controlTypeVal = r.varint32(); break;
                case 0x10: targetObjectId = r.varint32(); break;
                case 0x1A: targetUserName = r.readString(); break;
                case 0x20: targetMark = r.varint32(); break;
                default:
                    r.skip(tag & 7);
                    break;
                }
            }
        } catch (Exception e) {
            System.out.println("[CS_PARTY_CONTROL_REQ] parse fail: " + e);
            return;
        }
        if (controlTypeVal < 0) return;
        ePartyControlType type = ePartyControlType.fromInt(controlTypeVal);
        if (type == null) return;

        User pc = client.getActiveChar();
        if (pc == null) return;

        User target = targetUserName == null ? null : CWorld.getInstance().getPlayer(targetUserName);

        try {
            switch (type) {
            case Command_InvatePartyNormalById:
            case Command_InvatePratyRandomById:
            case Command_InvatePartyNormal:
            case Command_InvatePartyRandom: {
                if (pc.getMapId() == 621 || !pc.is_world()) {
                    pc.sendPackets("해당 맵에서는 파티 기능을 사용 할 수 없습니다.");
                    return;
                }
                if (target == null || (targetObjectId > 0 && target.getId() != targetObjectId)) {
                    pc.sendPackets("알 수 없는 대상입니다.");
                    return;
                }
                if (target.getId() == pc.getId()) {
                    pc.sendPackets("자기 자신에게는 초대할 수 없습니다.");
                    return;
                }
                if (target.isInParty()) {
                    pc.sendPackets(415);
                    return;
                }
                CParty party = pc.getParty();
                if (party != null) {
                    if (!party.isLeader(pc)) {
                        pc.sendPackets(416);
                        return;
                    }
                }
                final int kind = (party == null ? type.getPartyServerType() : party.GetRoutingType()) == 1
                        ? CReplyChecker.RANDOM_PARTY : CReplyChecker.PARTY;
                if (!CReplyChecker.AttachReplyChecker(pc, target, kind))
                    pc.sendPackets("이미 승인 대기 중이거나 초대할 수 없는 상태입니다.");
                break;
            }
            case Command_InvateChatParty: {

                if (pc.getMapId() == 621 || !pc.is_world()) {
                    pc.sendPackets("해당 맵에서는 파티 기능을 사용 할 수 없습니다.");
                    return;
                }
                if (target == null || (targetObjectId > 0 && target.getId() != targetObjectId)) {
                    pc.sendPackets("알 수 없는 대상입니다.");
                    return;
                }
                if (target.getId() == pc.getId()) {
                    pc.sendPackets("자기 자신에게는 초대할 수 없습니다.");
                    return;
                }
                if (target.isInChatParty()) {
                    pc.sendPackets(415);
                    return;
                }
                final var chatParty = pc.getChatParty();
                if (chatParty != null && !chatParty.isLeader(pc)) {
                    pc.sendPackets(416);
                    return;
                }
                if (!CReplyChecker.AttachReplyChecker(pc, target, CReplyChecker.CHAT_PARTY))
                    pc.sendPackets("이미 승인 대기 중이거나 초대할 수 없는 상태입니다.");
                break;
            }
            case Command_TransforLeader: {
                CParty party = pc.getParty();
                if (party == null) {
                    System.out.println(String.format("파티 없는 사용자가 파티장 위임 : %s", pc.getName()));
                    return;
                }
                if (!party.isLeader(pc)) {
                    System.out.println(String.format("파티장 아닌 사용자가 파티장 위임 : %s", pc.getName()));
                    return;
                }
                if (target == null || target.getId() != targetObjectId) {
                    pc.sendPackets("알 수 없는 대상입니다.");
                    return;
                }
                party.HandOverMaster(pc, target);
                break;
            }
            case Command_TransforMark: {
                CParty party = pc.getParty();
                if (party == null) {
                    System.out.println(String.format("파티 없는 사용자가 표식 설정 : %s", pc.getName()));
                    return;
                }
                if (!party.isLeader(pc)) {
                    System.out.println(String.format("파티장 아닌 사용자가 표식 설정 : %s", pc.getName()));
                    return;
                }
                if (target == null || target.getId() != targetObjectId) {
                    pc.sendPackets("알 수 없는 대상입니다.");
                    return;
                }
                party.setPartyMark(pc, target, targetMark);
                break;
            }
            case Command_KickUser: {
                CParty party = pc.getParty();
                if (party == null) {
                    System.out.println(String.format("파티 없는 사용자가 파티원 추방 : %s", pc.getName()));
                    return;
                }
                if (!party.isLeader(pc)) {
                    System.out.println(String.format("파티장 아닌 사용자가 파티원 추방 : %s", pc.getName()));
                    return;
                }
                if (target == null) {
                    pc.sendPackets("알 수 없는 대상입니다.");
                    return;
                }
                party.kickMember(target);
                break;
            }
            }
        } catch (Exception e) {
            e.printStackTrace();
            System.out.println(String.format("[CS_PartyControlReq] 케릭터 이름 : %s", pc.getName()));
        }
    }
}
