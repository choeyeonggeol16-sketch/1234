package l1j.server.server.model.network.core.sc.packet;
import static joinchecks.Trace.*;
import l1j.server.server.model.Instance.L1PcInstance;
public final class SC_NewCreateItem {
  public static boolean sendSubtype(L1PcInstance pc,int code,int result) {add("ui:"+code+":"+result);return true;}
  public static boolean sendSubtypeObjid(L1PcInstance pc,int code,int setting,int type) {add("info:"+code+":"+setting+":"+type);return true;}
}
