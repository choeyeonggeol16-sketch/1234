// 아이템 제작에 필요한 조건과 재료 및 결과 정보를 묶는다.
package l1j.server.server.packets.Protocol.MainServer.Proto.Craft;

import java.io.IOException;
import java.util.Map;

import l1j.server.server.packets.Protocol.MainServer.Proto.CRecipeDB;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoInputStream;

public class Craft {

    private int _id;
    private CraftAttr _attr;
    private int _requiredClasses;
    private CraftRequiredQuestList _requiredQuests;
    private CraftRequiredSpriteList _requiredSprites;
    private CraftRequiredItemList _requiredItems;
    private CraftInputList _inputs;
    private CraftOutputList _outputs;
    private int _batchDelaySec;

    public static Map<Integer, Craft> all() { return CRecipeDB.all(); }

    static byte[] readSub(ProtoInputStream in) throws IOException {
        byte[] b = in.readBytes();
        return b == null ? new byte[0] : b;
    }

    public int get_id(){ return _id; }
    public void set_id(int v){ _id = v; }
    public CraftAttr get_attr(){ return _attr; }
    public void set_attr(CraftAttr v){ _attr = v; }
    public int get_requiredClasses(){ return _requiredClasses; }
    public void set_requiredClasses(int v){ _requiredClasses = v; }
    public CraftRequiredQuestList get_requiredQuests(){ return _requiredQuests; }
    public void set_requiredQuests(CraftRequiredQuestList v){ _requiredQuests = v; }
    public CraftRequiredSpriteList get_requiredSprites(){ return _requiredSprites; }
    public void set_requiredSprites(CraftRequiredSpriteList v){ _requiredSprites = v; }
    public CraftRequiredItemList get_requiredItems(){ return _requiredItems; }
    public void set_requiredItems(CraftRequiredItemList v){ _requiredItems = v; }
    public CraftInputList get_inputs(){ return _inputs; }
    public void set_inputs(CraftInputList v){ _inputs = v; }
    public CraftOutputList get_outputs(){ return _outputs; }
    public void set_outputs(CraftOutputList v){ _outputs = v; }
    public int get_batchDelaySec(){ return _batchDelaySec; }
    public void set_batchDelaySec(int v){ _batchDelaySec = v; }

    public static Craft parse(ProtoInputStream in) throws IOException {
        Craft c = new Craft();
        while(!in.isAtEnd()){
            int tag = in.readTag();
            switch(tag >>> 3){
            case 1: c._id = in.readInt32(); break;
            case 2: c._attr = CraftAttr.parse(in.readSlice()); break;
            case 3: c._requiredClasses = in.readInt32(); break;
            case 4: c._requiredQuests = CraftRequiredQuestList.parse(in.readSlice()); break;
            case 5: c._requiredSprites = CraftRequiredSpriteList.parse(in.readSlice()); break;
            case 6: c._requiredItems = CraftRequiredItemList.parse(in.readSlice()); break;
            case 7: c._inputs = CraftInputList.parse(in.readSlice()); break;
            case 8: c._outputs = CraftOutputList.parse(in.readSlice()); break;
            case 9: c._batchDelaySec = in.readInt32(); break;
            default: in.skipField(tag); break;
            }
        }
        return c;
    }

    public static Craft getCraft(int craftId){
        return all().get(craftId);
    }

    public void writeTo(ProtoWriter w){
        w.int32(1, _id);
        if(_attr != null){ w.msg(2); _attr.writeTo(w); w.end(); }
        w.int32(3, _requiredClasses);
        if(_requiredQuests != null){ w.msg(4); _requiredQuests.writeTo(w); w.end(); }
        if(_requiredSprites != null){ w.msg(5); _requiredSprites.writeTo(w); w.end(); }
        if(_requiredItems != null){ w.msg(6); _requiredItems.writeTo(w); w.end(); }
        if(_inputs != null){ w.msg(7); _inputs.writeTo(w); w.end(); }
        if(_outputs != null){ w.msg(8); _outputs.writeTo(w); w.end(); }
        w.int32(9, _batchDelaySec);
    }
}
