// 전체 파티원 명단을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_PARTY_MEMBER_LIST extends ProtoPacket {

    public static final class Member {
        public final String name;
        public final int accountId, objectId, gameClass, gender;
        public final int hpRatio, mpRatio, world, location;
        public final long partyMark, aliveTimeStamp;
        public final int serverNo;

        private Member(String name, int accountId, int objectId, int gameClass, int gender,
                int hpRatio, int mpRatio, int world, int location,
                long partyMark, long aliveTimeStamp, int serverNo) {
            this.name = name;
            this.accountId = accountId;
            this.objectId = objectId;
            this.gameClass = gameClass;
            this.gender = gender;
            this.hpRatio = hpRatio;
            this.mpRatio = mpRatio;
            this.world = world;
            this.location = location;
            this.partyMark = partyMark;
            this.aliveTimeStamp = aliveTimeStamp;
            this.serverNo = serverNo;
        }

        public static Member from(User pc, int markNo) {
            return new Member(
                    pc.getName(),
                    0,
                    pc.getId(),
                    pc.getClassNumber(),
                    pc.get_sex(),
                    (int) pc.getCurrentHpPercent(),
                    (int) pc.getCurrentMpPercent(),
                    pc.getMapId(),
                    pc.getLongLocation(),
                    markNo,
                    System.currentTimeMillis(),
                    0);
        }

        public void body(ProtoWriter w) {
            writeMember(w, name, accountId, objectId, gameClass, gender, hpRatio, mpRatio,
                    world, location, partyMark, aliveTimeStamp, serverNo);
        }
    }

    private static void writeMember(ProtoWriter w, String name, int accountId, int objectId,
            int gameClass, int gender, int hpRatio, int mpRatio, int world, int location,
            long partyMark, long aliveTimeStamp, int serverNo) {
        w.string(1, name)
         .uint32(2, accountId)
         .uint32(3, objectId)
         .int32(4, gameClass)
         .int32(5, gender)
         .int32(6, hpRatio)
         .int32(7, mpRatio)
         .int32(8, world)
         .int32(9, location)
         .int64(10, partyMark)
         .uint64(11, aliveTimeStamp)
         .uint32(12, serverNo);
    }

    static void writeMemberFrom(ProtoWriter w, User pc, int mark) {
        writeMember(w, pc.getName(), 0, pc.getId(), pc.getClassNumber(), pc.get_sex(),
                (int) pc.getCurrentHpPercent(), (int) pc.getCurrentMpPercent(), pc.getMapId(),
                pc.getLongLocation(), mark, System.currentTimeMillis(), 0);
    }

    private final String _leaderName;
    private final List<Member> _members;

    public SC_PARTY_MEMBER_LIST(String leaderName, List<Member> members) {
        _leaderName = (leaderName != null) ? leaderName : "";
        _members = members;
    }

    public static SC_PARTY_MEMBER_LIST empty() {
        return new SC_PARTY_MEMBER_LIST("", List.of());
    }

    @Override
    public int msgId() {
        return ProtoMsg.SC_PARTY_MEMBER_LIST;
    }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _leaderName, _members);
    }

    public static void writeFields(ProtoWriter w, String _leaderName, List<Member> _members) {
        w.string(1, _leaderName);
        for (Member member : _members) {
            w.msg(2);
            member.body(w);
            w.end();
        }
    }

    private static void writeMembers(ProtoWriter writer, String leader, User[] members,
            IntUnaryOperator marks, boolean connectedOnly) {
        writer.string(1, leader);
        for (int i = 0; i < members.length; i++) {
            User member = members[i];
            if (connectedOnly && (member == null || member.getNetConnection() == null)) continue;
            writer.msg(2);
            writeMemberFrom(writer, member, marks.applyAsInt(i));
            writer.end();
        }
    }

    public static boolean sendMembers(User recipient, String leader, User[] members,
            IntUnaryOperator marks) {
        long capacity = 128L + nameBytes(leader);
        for (User member : members) capacity += 256L + nameBytes(member.getName());
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_PARTY_MEMBER_LIST, Proto.capacityBound(capacity));
        if (writer == null) return false;
        try {
            writeMembers(writer, leader, members, marks, false);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeConnectedMembers(String leader, User[] members,
            Map<Integer, Integer> marks) {
        return encodeConnectedMembers(leader, members, i -> marks.getOrDefault(members[i].getId(), 0));
    }

    public static byte[] encodeConnectedMembers(String leader, User[] members, IntUnaryOperator marks) {
        try (ProtoWriter writer = ProtoWriter.borrow()) {
            writeMembers(writer, leader, members, marks, true);
            return writer.finishWithTrailer(ProtoMsg.SC_PARTY_MEMBER_LIST);
        }
    }

    public static byte[] encodeEmpty() {
        return encodeFields("", List.of());
    }

    public static boolean sendFields(User recipient, String _leaderName, List<Member> _members) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _leaderName, _members);
    }

    public static boolean sendFields(CUserSocket recipient, String _leaderName, List<Member> _members) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_PARTY_MEMBER_LIST, capacityFor(_leaderName, _members));
        if (writer == null) return false;
        try {
            writeFields(writer, _leaderName, _members);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(String _leaderName, List<Member> _members) {
        try (ProtoWriter writer = ProtoWriter.borrow()) {
            writeFields(writer, _leaderName, _members);
            return writer.finishWithTrailer(ProtoMsg.SC_PARTY_MEMBER_LIST);
        }
    }

    private static boolean sendCtor(CUserSocket protoRecipient, String leaderName, List<Member> members) {
        String proto49_leaderName = null;
        List<Member> proto49_members = null;

            proto49_leaderName = (leaderName != null) ? leaderName : "";
            proto49_members = members;

        return sendFields(protoRecipient, proto49_leaderName, proto49_members);
    }

    public static boolean sendEmpty(CUserSocket protoRecipient) {
        return sendFields(protoRecipient, "", List.of());
    }

    public static boolean sendEmpty(User protoRecipient) {
        return sendEmpty(protoRecipient == null ? null : protoRecipient.getNetConnection());
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, String leaderName, List<Member> members) { return sendCtor(protoRecipient, leaderName, members); }

    public static boolean sendConstructed(User protoRecipient, String leaderName, List<Member> members) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), leaderName, members); }

    private static int capacityFor(String leader, List<Member> members) {
        long bytes = 128L + nameBytes(leader);
        if (members != null) for (int i = 0, n = members.size(); i < n; i++) {
            Member member = members.get(i);
            bytes += 256L + nameBytes(member.name);
        }
        return Proto.capacityBound(bytes);
    }

    private static long nameBytes(String name) {
        return name == null ? 0L : 2L * name.length();
    }
}
