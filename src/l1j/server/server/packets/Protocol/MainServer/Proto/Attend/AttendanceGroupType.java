package l1j.server.server.packets.Protocol.MainServer.Proto.Attend;

import l1j.server.server.model.Attendance.VipAttendanceDB;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_BONUS_GROUP_INFO;

public enum AttendanceGroupType{
    NORMAL(0),
    PC_CAFE(1);

    private final int value;
    private final int _checkSum;
    AttendanceGroupType(int val){
        value = val;
        _checkSum = 1 << val;
    }
    public int toInt(){
        return value;
    }
    
    public int toCheckSum(){
        return _checkSum;
    }
    
    public boolean isCheckSum(int val){
        return (val & _checkSum) == _checkSum;
    }
    
    public boolean equals(AttendanceGroupType v){
        return value == v.value;
    }
    
    public int getBonusSize(){
        return VipAttendanceDB.getBonusSize(this);
    }

    public void setGroupInfo(SC_ATTENDANCE_BONUS_GROUP_INFO gInfo){
        VipAttendanceDB.setGroupInfo(this, gInfo);
    }

    public void send(L1PcInstance pc){
        VipAttendanceDB.send(pc, this);
    }

    public AttendanceBonusGroup getBonus(int index) {
        return VipAttendanceDB.getBonus(this, index);
    }
    
    public static AttendanceGroupType fromInt(int i){
        switch(i){
        case 0:
            return NORMAL;
        case 1:
            return PC_CAFE;
        default:
            return null;
        }
    }
}
