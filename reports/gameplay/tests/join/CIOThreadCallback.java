package l1j.server.server.model.network.thread;
import static joinchecks.Trace.*;
import l1j.server.server.model.network.core.connection.CUserSocket;
public final class CIOThreadCallback {
  private static final CIOThreadCallback instance=new CIOThreadCallback();
  public static CIOThreadCallback getInstance() { return instance; }
  public boolean completeSession(CUserSocket client,Runnable action) { add("callback");completion=action;return true; }
}
