// 출석 보상을 종류별 묶음으로 구성한다.
package l1j.server.server.packets.Protocol.MainServer.Proto.Attend;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedList;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public class AttendanceBonusGroup {

    public static AttendanceBonusGroup newInstance(ResultSet rs, int index) throws SQLException{
        AttendanceBonusGroup group = new AttendanceBonusGroup();
        group._attendaceIndex = index;
        group.add_bonuses(AttendanceBonusInfo.newInstance(rs));
        return group;
    }

    public static AttendanceBonusGroup newInstance(CDefinitionScript.Rows rs, int index) throws SQLException{
        AttendanceBonusGroup group = new AttendanceBonusGroup();
        group._attendaceIndex = index;
        AttendanceBonusInfo bonus = AttendanceBonusInfo.newInstance(rs);
        if (bonus == null) throw new SQLException("Unknown attendance item");
        group.add_bonuses(bonus);
        return group;
    }

    private int _attendaceIndex;
    private LinkedList<AttendanceBonusInfo> _bonuses = new LinkedList<AttendanceBonusInfo>();

    public int get_attendaceIndex(){ return _attendaceIndex; }

    public LinkedList<AttendanceBonusInfo> get_bonuses(){ return _bonuses; }
    public void add_bonuses(AttendanceBonusInfo val){
        _bonuses.add(val);
    }

    public void writeTo(ProtoWriter w){
        w.int32(1, _attendaceIndex);
        for(AttendanceBonusInfo val : _bonuses){
            w.msg(2);
            val.writeTo(w);
            w.end();
        }
    }
}
