package l1j.server.server.model.network.core.sc.packet;
import static joinchecks.Trace.*;
import l1j.server.server.model.Instance.L1PcInstance;
public final class SC_SystemMessage {
  public static boolean send(L1PcInstance pc,String msg){add("system:"+msg);return true;}
}
