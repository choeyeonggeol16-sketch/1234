// 제작에 필요한 퀘스트 목록을 담는다.
package l1j.server.server.packets.Protocol.MainServer.Proto.Craft;

import java.io.IOException;

import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoInputStream;

public class CraftRequiredQuestList {

    private boolean _andOr;
    private int _count;
    private long _flag1;
    private long _flag2;

    public boolean get_andOr(){ return _andOr; }
    public void set_andOr(boolean v){ _andOr = v; }
    public int get_count(){ return _count; }
    public void set_count(int v){ _count = v; }
    public long get_flag1(){ return _flag1; }
    public void set_flag1(long v){ _flag1 = v; }
    public long get_flag2(){ return _flag2; }
    public void set_flag2(long v){ _flag2 = v; }

    public static CraftRequiredQuestList parse(ProtoInputStream in) throws IOException {
        CraftRequiredQuestList q = new CraftRequiredQuestList();
        while(!in.isAtEnd()){
            int tag = in.readTag();
            switch(tag >>> 3){
            case 1: q._andOr = in.readBool(); break;
            case 2: q._count = in.readInt32(); break;
            case 3: parseFlag(in, q); break;
            default: in.skipField(tag); break;
            }
        }
        return q;
    }

    private static void parseFlag(ProtoInputStream in, CraftRequiredQuestList target) throws IOException {
        byte[] b = in.readBytes();
        ProtoInputStream sub = ProtoInputStream.newInstance(b == null ? new byte[0] : b);
        while(!sub.isAtEnd()){
            int tag = sub.readTag();
            switch(tag >>> 3){
            case 1: target._flag1 = sub.readInt64(); break;
            case 2: target._flag2 = sub.readInt64(); break;
            default: sub.skipField(tag); break;
            }
        }
    }

    public void writeTo(ProtoWriter w){
        w.bool(1, _andOr);
        w.int32(2, _count);
        w.msg(3);
        w.int64(1, _flag1);
        w.int64(2, _flag2);
        w.end();
    }
}
