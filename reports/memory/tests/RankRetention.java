import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.rank.loader.RankLoadManager;
import l1j.server.server.model.rank.loader.RankUserLoader;

public final class RankRetention {
    static final class FailedDeletion extends RuntimeException {}
    static class Player extends L1PcInstance {
        boolean logout;
        boolean fail;
        int experience;
        final CUserInventory inv = new CUserInventory(this) {
            @Override public synchronized void DeleteAllItemsByClassID(int id) {
                if (fail) throw new FailedDeletion();
                super.DeleteAllItemsByClassID(id);
            }
        };
        Player(int id) {
            setId(id);
            setName("Rank"+id);
            experience = id;
        }
        @Override public boolean isGm() {return false;}
        @Override public boolean isLogoutStarted() {return logout;}
        @Override public CUserInventory getInventory() {return inv;}
        @Override public int getExp() {return experience;}
    }
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static List<WeakReference<Player>> populate(RankUserLoader ranks, int start, boolean fail, boolean refresh) {
        var refs = new ArrayList<WeakReference<Player>>();
        for (int i=start; i<start+64; i++) {
            Player pc = new Player(i);
            ranks.onUser(pc);
            check(ranks.get(i).get_characterInstance() == pc, "login");
            pc.fail = fail;
            pc.logout = true;
            pc.experience = i+17;
            try {
                ranks.offUser(pc);
                check(!fail, "missing error");
            } catch (FailedDeletion e) {
                check(fail, "unexpected error");
            }
            if (refresh) ranks.onUser(pc);
            refs.add(new WeakReference<>(pc));
        }
        return refs;
    }
    static long held(List<WeakReference<Player>> refs) throws Exception {
        for (int i=0; i<4; i++) {
            System.gc();
            Thread.sleep(50);
        }
        return refs.stream().filter(ref -> ref.get()!=null).count();
    }
    public static void main(String[] args) throws Exception {
        Logger.getLogger("").setLevel(Level.OFF);
        RankLoadManager.MRK_SYS_MINLEVEL = 0;
        RankLoadManager.MRK_TOPPROTECTION_ID = 5558;
        RankUserLoader ranks = RankUserLoader.getInstance();
        boolean fixed = args[0].equals("after");
        var normal = populate(ranks,1000,false,false);
        var errors = populate(ranks,2000,true,false);
        var late = populate(ranks,3000,false,true);
        long ctl = held(normal), failed = held(errors), stale = held(late);
        System.out.printf("rank %s normal=%d/64 deletionFailure=%d/64 lateOnUser=%d/64 rows=%d%n",
                args[0],ctl,failed,stale,ranks.createSnapshot().size());
        check(ctl==0 && failed==(fixed ? 0:64) && stale==(fixed ? 0:64),"weak references");
        check(ranks.createSnapshot().size() == 192, "lost offline record");
        for (var record : ranks.createSnapshot()) {
            check(record.get_exp()==record.get_objectId()+17,"changed rank exp");
            if(fixed) check(record.get_characterInstance()==null, "improperly attached");
        }
        var old = new Player(4000);
        var current = new Player(4000);
        ranks.onUser(old);
        old.logout = true;
        ranks.onUser(current);
        ranks.offUser(old);
        check(ranks.get(4000).get_characterInstance() == current,"replacement evicted");
        if (fixed) {
            ranks.onUser(old);
            check(ranks.get(4000).get_characterInstance() == current,"old refresh replaced live player");
        }
        System.out.println("rank EXP preserved, replacement session retained");
        ranks.dispose();
        check(held(errors)+held(late)==0, "control disposal");
    }
}
