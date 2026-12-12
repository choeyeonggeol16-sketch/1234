package joinchecks;
import java.util.*;
import l1j.server.server.model.L1Clan;
import l1j.server.server.storage.cached.CTransaction;
public final class Trace {
  public static final List<String> events=new ArrayList<>();
  public static Runnable job, completion, success, failure;
  public static CTransaction.Mutation mutation;
  public static boolean rejectJob, rejectTx;
  public static String db="ok";
  public static L1Clan.JoinPolicy stored;
  public static L1Clan active;
  public static Runnable duringWrite;
  public static void add(String event) {events.add(event);}
  public static void reset() {events.clear(); job=completion=success=failure=duringWrite=null; mutation=null; rejectJob=rejectTx=false; db="ok"; stored=null;}
}
