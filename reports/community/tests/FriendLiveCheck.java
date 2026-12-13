import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.util.*;
import l1j.server.server.Opcodes;
import l1j.server.server.model.CFriends;
import l1j.server.server.model.CFriends.FriendSnapshot;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Buddy;
import l1j.server.server.storage.CUserDb;

public final class FriendLiveCheck {
    static final boolean AFTER = Boolean.getBoolean("rkern.community");
    static void check(boolean b) { if(!b) throw new AssertionError(); }
    static final Charset MS949=Charset.forName("MS949");
    static CUserSocket socket() throws Exception {
        return CUserSocket.class.getDeclaredConstructor().newInstance();
    }
    static Object get(CUserSocket c,String field) throws Exception { return CUserSocket.class.getField(field).get(c); }
    static void verify(FriendSnapshot snapshot) throws Exception {
        var c=socket();
        check(SC_Buddy.sendSnapshot(c,snapshot));
        byte[] wire=(byte[])get(c,"wire");
        var out=ByteBuffer.allocate(wire.length).order(ByteOrder.LITTLE_ENDIAN);
        out.position(2);
        out.put((byte)Opcodes.S_EXTENDED_PROTOBUF).putInt(0x01080151);
        if(snapshot!=null) for(String text:snapshot.names()) {
            byte[] name=text.getBytes(MS949);
            out.put((byte)0x12).put((byte)(name.length+6)).put((byte)10).put((byte)name.length).put(name)
               .put((byte)16).put((byte)0).putShort((short)26);
        }
        out.putShort((short)0);
        check(!out.hasRemaining() && Arrays.equals(wire,out.array()));
    }
    static void run() throws Exception {
        var list=new CFriends(7);
        verify(null); verify(list.Snapshot());
        var db=CUserDb.getInstance();
        for(int i=0;i<128;i++) {
            check(list.AddFriend(100+i,"old"+i));
            if(i!=4) db.publishIdentity(100+i,"새이름"+i,"test");
        }
        var old=list.Snapshot();
        list.RefreshFriendNames(); list.RefreshFriendNames();
        var current=list.Snapshot();
        for(int i=0;i<128;i++) {
            check(current.ids()[i]==100+i && old.names()[i].equals("old"+i));
            check(current.names()[i].equals(i==4?"old4":"새이름"+i));
        }
        db.publishIdentity(227,"LastName","test"); list.RefreshFriendNames();
        check(list.GetFriendDbId("lastname")==227 && list.RemoveFriend(101) && list.GetFriendCount()==127);
        verify(current); verify(list.Snapshot());
        String[] names={"","ASCII","한글","漢字","a\0b","😀","\ud800","\udc00","a".repeat(255),"한".repeat(128)};
        verify(new FriendSnapshot(new int[names.length],names));
        for(String flag:new String[]{"connected","live","reserve","accept","throwCommit"}) {
            var c=socket();
            boolean fail=flag.equals("throwCommit");
            CUserSocket.class.getField(flag).setBoolean(c,fail);
            try { check(!SC_Buddy.sendSnapshot(c,current) && !fail); }
            catch(IllegalStateException ex) { check(fail); }
            check((int)get(c,"aborts")==((fail||flag.equals("accept"))?1:0));
        }
        var c=socket();
        var messages=(List<?>)get(c,"messages");
        var meter=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long total=0;
        for(int i=0;i<1500;i++) {
            if(i==500) total=meter.getCurrentThreadAllocatedBytes();
            check(SC_Buddy.sendSnapshot(c,current));
            messages.clear();
        }
        total=(meter.getCurrentThreadAllocatedBytes()-total)/1000;
        if(AFTER) check(total<10000);
        System.out.println("OBSERVATION friend size=128 bytesPerSend="+total+" includes fake socket");
        System.out.println("PASS friend rename by ID, missing identity, stable snapshot, MS949 wire bytes, frame failures");
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
