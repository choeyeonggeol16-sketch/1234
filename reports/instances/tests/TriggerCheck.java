package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.*;
import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.instance.shared.EffectTriggerInstance;

public final class TriggerCheck {
    static final ArrayList<Integer> calls = new ArrayList<>();
    static EffectTriggerInstance effect;
    static boolean record, nest, fail;
    static long visits;

    static final class Viewer extends User {
        @Override public CUserSocket getNetConnection() {
            visits++;
            if (record) calls.add(getId());
            if (fail) { fail=false; throw new DeliberateError(); }
            if (nest) { nest=false; effect.do_action(2); }
            return null; // Only traverse recipients. No sockets or live network.
        }
    }
    static final class DeliberateError extends Error {}
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static long measure(boolean movement) {
        var mx = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples = new long[5];
        record=false;
        Config.PC_RECOGNIZE_RANGE=20;
        for(int j=-2;j<samples.length;j++) {
            visits=0;
            long start=mx.getCurrentThreadAllocatedBytes();
            for (int i=0;i<12000;i++) {
                if (movement) effect.do_move(32768+(i&1),32768,3);
                else effect.do_action(3);
            }
            long n=mx.getCurrentThreadAllocatedBytes()-start;
            if(j>=0)samples[j]=n;
            check(movement ? visits>=12000L*32 : visits==12000L*32);
        }
        Arrays.sort(samples);
        System.out.printf("ALLOC %s bytes=%d runs=%s%n",movement?"triggerMove":"triggerAction",samples[2],Arrays.toString(samples));
        return samples[2];
    }
    public static void main(String[] args) throws Exception {
        CWorld world=CWorld.getInstance();
        int range=Config.PC_RECOGNIZE_RANGE;
        effect=EffectTriggerInstance.newInstance(31,10,2,32768,32768,(short)0);
        var viewers = new ArrayList<Viewer>();
        for(int i=0;i<32;i++) {
            Viewer v=new Viewer();
            v.setId(100+i);
            v.SetPos(32768+(i%8),32768+(i/8),effect.getMap());
            world.getClusterGrid().enterSilently(v);
            viewers.add(v);
        }
        try {
            record=true;
            long hash=17;
            for(int r:new int[]{-5,-2,-1,0,1,2,4,7,20,50}) {
                Config.PC_RECOGNIZE_RANGE=r;
                var expected=world.getRecognizePlayer(effect).stream().map(User::getId).toList();
                calls.clear();
                effect.do_action(3);
                check(calls.equals(expected));
                hash=hash*31+calls.hashCode();
                calls.clear();
                effect.do_move(32769,32768,2);
                check(effect.getX()==32769);
                // Movement can also run world visibility callbacks before the effect fanout.
                var after=world.getRecognizePlayer(effect).stream().map(User::getId).toList();
                check(calls.size()>=after.size() && calls.subList(calls.size()-after.size(),calls.size()).equals(after));
                hash=hash*31+calls.hashCode();
                effect.do_move(32768,32768,6);
            }
            Config.PC_RECOGNIZE_RANGE=20;
            var expected=new ArrayList<>(world.getRecognizePlayer(effect).stream().map(User::getId).toList());
            check(expected.size()==32);
            calls.clear(); nest=true; effect.do_action(3);
            expected.addAll(1,new ArrayList<>(expected));
            check(calls.equals(expected));
            var outer=world.borrowVisiblePlayerFast(effect);
            try {
                fail=true;
                try { effect.do_action(3); throw new AssertionError(); }
                catch(DeliberateError ok) {check(!fail);}
            } finally { world.releaseVisiblePlayerFast(outer); }
            System.out.printf("PASS 32 viewers, 10 ranges, move/action order, nested and failed callbacks hash=%d%n",hash);
            measure(false);
            measure(true);
            System.out.println("PASS 12000 actions and 12000 moves per run, 32 viewers each");
        } finally {
            for (Viewer v:viewers) world.getClusterGrid().leaveSilently(v);
            world.removeObject(effect);
            Config.PC_RECOGNIZE_RANGE=range;
        }
    }
}
