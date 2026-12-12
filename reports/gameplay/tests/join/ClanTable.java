package l1j.server.server.datatables;
import static joinchecks.Trace.*;
import java.sql.*;
import l1j.server.server.model.L1Clan;
import l1j.server.server.storage.cached.CTransaction;
public final class ClanTable {
  public static L1Clan.JoinPolicy writeJoinPolicy(int id,int setting,int type,String password) throws SQLException {
    add("write:"+id+":"+setting+":"+type);
    if (duringWrite!=null) duringWrite.run();
    if ("fail".equals(db)) throw new SQLException("write failed");
    if (!"ok".equals(db)) throw new CTransaction.OutcomeUnknownException("uncertain",null);
    return new L1Clan.JoinPolicy(setting,type,password==null?"kept":password);
  }
  public static L1Clan.JoinPolicy recoverJoinPolicy(int id) throws SQLException {
    if(active.getJoinPolicy().type()!=-1)throw new AssertionError("not suspended");
    add("recover:"+id);
    if ("lost".equals(db)) throw new SQLException("read failed");
    return stored;
  }
  public static void updateOnlineUser(L1Clan c) {add("roster:"+c.GetDbMemberCount());}
}
