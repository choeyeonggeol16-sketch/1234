package l1j.server.server.model.network.core.sc.packet;
import static joinchecks.Trace.*;
import l1j.server.server.model.Instance.L1PcInstance;
public final class SC_MessageYN {
  public static boolean send(L1PcInstance pc,int code,String name) {add("approval:"+code+":"+name+":"+pc.getTempID());return true;}
}
