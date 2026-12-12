package l1j.server.server.appcenter;
import static joinchecks.Trace.*;
public final class AppCenterService {
  public static void publishClanSettings(int id,String name,int setting,int type) {add("published:"+id+":"+setting+":"+type);}
}
