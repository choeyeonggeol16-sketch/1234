package l1j.server.server.model;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import sun.misc.Unsafe;
public final class HateInfoRegression {
    private static final class Actor extends L1Character {
        int hash;
        volatile boolean dead;
        @Override public int hashCode(){ return hash; }
        @Override public boolean isDead(){ return dead; }
        @Override public int getCurrentHp(){ return dead ? 0 : 100; }
    }
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);Unsafe u=(Unsafe)f.get(null);
        Actor[] a=new Actor[80];
        for(int i=0;i<a.length;i++){a[i]=(Actor)u.allocateInstance(Actor.class);a[i].hash=3+(i%4)*4;a[i].setId(i+1);}
        HateInfoList h=new HateInfoList();Field lk=HateInfoList.class.getDeclaredField("lock");lk.setAccessible(true);
        check(h.IsEmpty()&&lk.get(h)==null&&!h.ContainsNonPositiveHate(a[0]),"idle");
        Random rnd=new Random(20261202);IdentityHashMap<Actor,Integer> model=new IdentityHashMap<>();
        for(int i=0;i<50000;i++){
            Actor x=a[rnd.nextInt(a.length)];int v=rnd.nextInt(201)-100;
            switch(rnd.nextInt(5)){
                case 0->{h.AddHateInfo(x,v);model.merge(x,v,Integer::sum);}
                case 1->{h.EnsureHateInfo(x);model.putIfAbsent(x,0);}
                case 2->{h.RemoveByCreature(x);model.remove(x);}
                case 3->{h.AddHateInfo(x,v,-v,false);model.put(x,v);}
                default->check(h.ContainsCreature(x)==model.containsKey(x),"member");
            }
            check(h.GetCount()==model.size()&&h.GetHateValue(x)==model.getOrDefault(x,0),"value/count");
            check(h.ContainsNonPositiveHate(x)==(model.containsKey(x)&&model.get(x)<=0),"zero");
            if((i&127)==0&&!model.isEmpty()){
                var snap=h.CopySnapshot();check(snap.GetCount()==model.size(),"snapshot");
                for(int j=0;j<snap.GetCount();j++)check(model.get(snap.GetCreature(j))==snap.GetHateValue(j),"pair");
                int max=model.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
                int min=model.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
                check(model.get(h.GetMaxElement())==max&&model.get(h.GetMinElement(0))==min,"extreme");
                check(model.get(h.GetNthElement(0,0,true))==min&&model.get(h.GetNthElement(0,0,false))==max,"rank");
            }
        }
        h.RemoveAllHateInfo();for(Actor x:a)h.AddHateInfo(x,7);
        a[0].dead=true;check(h.GetMaxElement()!=a[0]&&!h.ContainsCreature(a[0]),"death prune");a[0].dead=false;
        h.RemoveAllHateInfo();h.AddDropContribution(a[0],7,Integer.MAX_VALUE);h.AddDropContribution(a[0],3,1);
        var snap=h.CopySnapshot();h.RemoveAllHateInfo();check(snap.GetHateValue(0)==10&&snap.GetTemp(0)==Integer.MAX_VALUE,"saturation and clear");
        var p=Executors.newFixedThreadPool(8);
        try{
            var jobs=new ArrayList<Future<?>>();
            for(int t=0;t<8;t++)jobs.add(p.submit(()->{for(int i=0;i<20000;i++){
                h.AddDropContribution(a[0],1,1);h.EnsureHateInfo(a[1]);
                if((i&255)==0){var z=h.CopySnapshot();for(int j=0;j<z.GetCount();j++)if(z.GetCreature(j)==a[0])check(z.GetHateValue(j)==z.GetTemp(j),"atomic pair");}
            }}));
            for(var job:jobs)job.get(60,TimeUnit.SECONDS);
            check(h.GetHateValue(a[0])==160000&&h.GetHateValue(a[0],1)==160000,"exact updates");
        }finally{p.shutdownNow();}
        ArrayList<L1Character> buf=new ArrayList<>();h.CopyCreaturesTo(buf);check(buf.size()==2,"buffer");
        h.RemoveAllHateInfo();h.CopyCreaturesTo(buf);check(buf.isEmpty(),"clear");
        System.out.println("PASS 50000 randomized operations and 160000 concurrent updates");
    }
}
