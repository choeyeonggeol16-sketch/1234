import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Random;
import l1j.server.server.storage.cached.CAccount;
import l1j.server.server.storage.cached.CUser;

public final class AccountDbCheck {
    static final String ACCOUNT="many-characters";
    static volatile Object sink;
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static CUser row(int n) {
        var u=new CUser("char"+n);
        u.bind(ACCOUNT,10000+n);
        return u;
    }
    static void verify() {
        var account=new CAccount(ACCOUNT);
        var ref=new HashMap<Integer,CUser>();
        var random=new Random(87913);
        CUser[] rows=new CUser[127];
        for(int i=0;i<rows.length;i++) rows[i]=row(i);
        for(int k=0;k<30000;k++) {
            int id=random.nextInt(k%3==0?127:6);
            var u=rows[id];
            if(random.nextBoolean()) {
                account.setCharacter(u);
                ref.put(u.objectId,u);
                account.setCharacter(u);
                var duplicate=row(id);
                try { account.setCharacter(duplicate); throw new AssertionError(); }
                catch(IllegalStateException expected) {}
                check(!account.deleteCharacter(u.objectId,duplicate));
            } else check(account.deleteCharacter(u.objectId,u)==ref.remove(u.objectId,u));
            check(account.characterCount()==ref.size() && account.hasCharacters()!=ref.isEmpty());
            check(account.character(u.objectId)==ref.get(u.objectId));
            check(!account.deleteCharacter(0,null));
            if(k%250==249) {
                for(var item:ref.values()) check(account.character(item.objectId)==item);
                for(var item:ref.values()) check(account.deleteCharacter(item.objectId,item));
                ref.clear();
                check(!account.hasCharacters() && account.characterCount()==0);
            }
        }
        var wrong=new CUser("outside");
        wrong.bind("other",10000);
        try { account.setCharacter(wrong); throw new AssertionError(); }
        catch(IllegalArgumentException expected) {}
        check(!account.hasCharacters());
        System.out.println("PASS 30000 account operations, duplicate and wrong owner checks, promotion, removal and empty reuse");
    }
    static void measure() {
        var mx=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        var account=new CAccount(ACCOUNT);
        var first=row(0);
        var second=row(1);
        for(int n=1;n<=2;n++) {
            long[] samples=new long[5];
            for(int r=-3;r<samples.length;r++) {
                long start=mx.getCurrentThreadAllocatedBytes();
                for(int i=0;i<10000;i++) {
                    account.setCharacter(first);
                    if(n==2) account.setCharacter(second);
                    sink=account;
                    if(n==2) check(account.deleteCharacter(first.objectId,first));
                    var remaining=n==2?second:first;
                    check(account.character(remaining.objectId)==remaining);
                    check(account.deleteCharacter(remaining.objectId,remaining));
                }
                if(r>=0) samples[r]=mx.getCurrentThreadAllocatedBytes()-start;
            }
            Arrays.sort(samples);
            System.out.println("OBSERVATION characters="+n+" cycles=10000 allocated="+samples[2]+" samples="+Arrays.toString(samples));
            check((samples[2]<10000)==Boolean.getBoolean("rkern.dbwork"));
        }
        sink=null;
        System.out.println("PASS single and overlapping account detach cycles");
    }
    public static void main(String[] args) { verify(); measure(); }
}
