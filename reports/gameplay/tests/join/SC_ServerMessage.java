package l1j.server.server.model.network.core.sc.packet;
import static joinchecks.Trace.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
public final class SC_ServerMessage {
  public static boolean send(L1PcInstance pc,int code) {add("server:"+code);return true;}
  public static CSharedBroadcast.NativeWireWriter nativeWriter(int code,String name){add("notice:"+code);throw new IllegalStateException("simulate notification failure");}
}
