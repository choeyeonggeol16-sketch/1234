// 펫이 배운 기술과 숙련 정보를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Companion.Proto;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public final class SC_COMPANION_SKILL_NOTI extends ProtoPacket {

    public static final class Skill {
        private int _id;
        private int _enchant;
        private int _bit;

        public static Skill newInstance() {
            return new Skill();
        }

        public int get_id()             { return _id; }
        public void set_id(int val)     { _bit |= 0x1; _id = val; }
        public boolean has_id()         { return (_bit & 0x1) == 0x1; }
        public int get_enchant()        { return _enchant; }
        public void set_enchant(int val){ _bit |= 0x2; _enchant = val; }
        public boolean has_enchant()    { return (_bit & 0x2) == 0x2; }

        public Skill deep_copy() {
            Skill sk = newInstance();
            sk.set_id(_id);
            sk.set_enchant(_enchant);
            return sk;
        }

        void body(ProtoWriter w) {
            if (has_id())
                w.uint32(1, _id);
            if (has_enchant())
                w.uint32(2, _enchant);
        }
    }

    private List<Skill> _skills;

    private SC_COMPANION_SKILL_NOTI() {}

    public static SC_COMPANION_SKILL_NOTI newInstance() {
        return new SC_COMPANION_SKILL_NOTI();
    }

    public void add_skills(Skill val) {
        if (!has_skills())
            _skills = new ArrayList<>();
        _skills.add(val);
    }
    public boolean has_skills() { return _skills != null; }
    public List<Skill> get_skills() { return _skills; }

    public static void send(User master, ArrayList<Skill> skills) {
        if (master == null || skills == null) return;
        List<Skill> notiWire_skills = null;

        for (Skill sk : skills)
            {
            Skill proto975_arg0 = sk.deep_copy();

                if (!(notiWire_skills != null)) notiWire_skills = new ArrayList<>();
                notiWire_skills.add(proto975_arg0);
            }
        SC_COMPANION_SKILL_NOTI.sendFields(master, notiWire_skills);
    }

    public static void send(User master, CPet companionInstance) {
        send(master, companionInstance.get_all_skills());
    }

    public static void send(User master, Skill skill) {
        if (master == null || skill == null) return;
        List<Skill> notiWire_skills = null;

        {
        Skill proto976_arg0 = skill.deep_copy();

            if (!(notiWire_skills != null)) notiWire_skills = new ArrayList<>();
            notiWire_skills.add(proto976_arg0);
        }
        SC_COMPANION_SKILL_NOTI.sendFields(master, notiWire_skills);
    }

    @Override
    public int msgId() { return ProtoMsg.SC_COMPANION_SKILL_NOTI; }

    @Override
    protected void body(ProtoWriter w) {
        if (has_skills()) {
            for (Skill val : _skills) {
                w.msg(1);
                val.body(w);
                w.end();
            }
        }
    }

    public static void writeFields(ProtoWriter w, List<Skill> _skills) {
        if ((_skills != null)) {
                for (Skill val : _skills) {
                    w.msg(1);
                    val.body(w);
                    w.end();
                }
            }
    }

    public static boolean sendFields(User recipient, List<Skill> _skills) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _skills);
    }

    public static boolean sendFields(CUserSocket recipient, List<Skill> _skills) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_COMPANION_SKILL_NOTI, Proto.capacityBound(128L + (_skills == null ? 0L : 64L * _skills.size())));
        if (writer == null) return false;
        try {
            writeFields(writer, _skills);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(List<Skill> _skills) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _skills);
        return writer.finishWithTrailer(ProtoMsg.SC_COMPANION_SKILL_NOTI);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        List<Skill> proto24_skills = null;

        return sendFields(protoRecipient, proto24_skills);
    }

    public static boolean sendNewInstance(CUserSocket protoRecipient) {
        return sendCtor(protoRecipient);
    }

    public static boolean sendNewInstance(User protoRecipient) {
        return sendNewInstance(protoRecipient == null ? null : protoRecipient.getNetConnection());
    }
    public static boolean sendConstructed(CUserSocket protoRecipient) { return sendCtor(protoRecipient); }

    public static boolean sendConstructed(User protoRecipient) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection()); }

}
