package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import com.sun.management.ThreadMXBean;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.world.effect.CEffectSpawn;

public class AllocationCheck {
    private static final int COUNT=1000;
    private static final int[] IDS={9415,9416,81162,81168,81182,200020,551162,771162,881162,900055,50000066,460000353};
    private static final boolean AFTER = true;
    private static final CEffect[] old = new CEffect[COUNT];
    private static final ThreadMXBean MX = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final CWorld world=CWorld.getInstance();
    private static final CCreature actor=new CCreature();

    static void cast(int id,int i) {
        CCreatureController.ActionBroadcastSkillUse(actor,id,120000);
    }

    static long batch(){
        int first=IdFactory.getInstance().nextId();
        long start=MX.getCurrentThreadAllocatedBytes();
        for(int i=0; i<COUNT; i++) cast(IDS[i%IDS.length],i);
        long allocated=MX.getCurrentThreadAllocatedBytes()-start;
        int ids=IdFactory.getInstance().nextId()-first-1;
        int expected=AFTER?0:COUNT;
        if(ids!=expected || world.values().size()!=1+expected || world.getAllNpc().size()!=expected)
            throw new AssertionError(ids+" "+world.values().size()+" "+world.getAllNpc().size());
        if(!AFTER) for(int i=0;i<COUNT;i++) {
            old[i].deleteMe();
            old[i]=null;
        }
        if(world.values().size()!=1 || !world.getAllNpc().isEmpty()) throw new AssertionError("residue");
        return allocated;
    }
    static void run(){
        Config.PC_RECOGNIZE_RANGE=20;
        CObjectDB.LoadNPC();
        actor.setId(99999);
        actor.SetPos(32768,32768,CWorldMap.getInstance().getMap((short)0));
        world.storeAndEnterWorld(actor);
        batch();batch();
        long[] samples=new long[5];
        for(int i=0;i<samples.length;i++) samples[i]=batch();
        System.out.println("SAMPLES "+Arrays.toString(samples));
        Arrays.sort(samples);
        System.out.println("RESULT count="+COUNT+" ids="+(AFTER?0:COUNT)+" worldEffects="+(AFTER?0:COUNT)
                +" medianBytes="+samples[2]+" bytesPerCall="+samples[2]/(double)COUNT);
        world.leaveAndRemoveObject(actor);
        if(!world.values().isEmpty()) throw new AssertionError("residue");
        System.out.println("PASS burst cleanup");
    }
    public static void main(String[] args) {
        try{run();}catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
