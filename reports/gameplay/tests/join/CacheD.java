package l1j.server.server.storage;
import static joinchecks.Trace.*;
public final class CacheD {
  private static final CacheD instance=new CacheD();
  public static CacheD getInstance(){ return instance; }
  public static int accountOrderKey(String prefix,int id){ add("lane:"+prefix+id); return id; }
  public void submitDbJobOrdered(int id,Runnable task) {
    add("ordered:"+id);
    if (rejectJob) throw new IllegalStateException();
    job=task;
  }
}
