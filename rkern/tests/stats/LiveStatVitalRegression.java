import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import l1j.server.Config;
import l1j.server.TextMapReader;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import sun.misc.Unsafe;

/** Tests real production state and notification masks; no live DB or client. */
public final class LiveStatVitalRegression {
    static int checks;
    private static void check(boolean ok, String label) {
        ++checks;
        if (!ok) throw new AssertionError(label);
    }
    private static Field field(Class<?> owner, String name) throws Exception {
        Field f=owner.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private static int bonus(int v) {
        return (v>=25?50:0)+(v>=35?100:0)+(v>=45?150:0);
    }
    private static long packed(int con, int wis) {
        return ((long)(con & 255)<<32) | ((long)(wis & 255)<<24);
    }
    private static void base(L1PcInstance pc, int con, int wis) {
        pc.ResetPrimaryStats(13,13,con,13,wis,13);
        pc.addBaseMaxHp((short)(1000-pc.getBaseMaxHp()),false);
        pc.addBaseMaxMp(500-pc.getBaseMaxMp(),false);
    }
    private static void run() throws Exception {
        Unsafe unsafe=(Unsafe)field(Unsafe.class,"theUnsafe").get(null);
        MapsTable empty=(MapsTable)unsafe.allocateInstance(MapsTable.class);
        field(MapsTable.class,"_maps").set(empty,Map.of());
        field(MapsTable.class,"_instance").set(null,empty);
        Arrays.fill((int[][])field(TextMapReader.class,"MAP_INFO").get(null),null);
        Config.CACHE_MAP_FILES=false; Config.GMCODE=9999; Config.SUB_GMCODE=8888;
        var pc=new L1PcInstance();
        base(pc,24,24);
        for(int con=0;con<=127;con++) {
            for(int delta=-50;delta<=50;delta++) {
                pc.ResetPrimaryStats(13,13,con,13,con,13);
                pc.AddStatBonuses(0,0,delta,0,delta,0,false);
                int expected=bonus(Math.clamp(con+delta,0,127));
                check(pc.getMaxHp()==1000+expected,"legacy CON threshold "+con+"/"+delta);
                check(pc.getMaxMp()==500+expected,"legacy WIS threshold "+con+"/"+delta);
                pc.AddStatBonuses(0,0,-delta,0,-delta,0,false);
                check(pc.getMaxHp()==1000+bonus(con)&&pc.getMaxMp()==500+bonus(con),"reversible gear");
            }
        }
        base(pc,24,24);
        pc.AddStatBonusCon(1); pc.AddStatBonusWis(1);
        check(pc.getMaxHp()==1050&&pc.getMaxMp()==550,"single-stat gear");
        pc.setCurrentHp(1050); pc.setCurrentMp(550);
        pc.AddStatBonusCon(-1); pc.AddStatBonusWis(-1);
        check(pc.getCurrentHp()==1000&&pc.getCurrentMp()==500,"clamp gear removal");
        pc.setCurrentHp(900); pc.setCurrentMp(400);
        int flags=pc.setPumpedSkillModifiers(0,0,0,0,packed(1,1),0L,0,0L,0L,0);
        check((flags&768)==768&&pc.getMaxHp()==1050&&pc.getMaxMp()==550,"pumped limits and vital notification flags");
        check(pc.getCurrentHp()==900&&pc.getCurrentMp()==400,"max increase must not heal");
        pc.setCurrentHp(1050); pc.setCurrentMp(550);
        flags=pc.setPumpedSkillModifiers(0,0,0,0,0L,0L,0,0L,0L,0);
        check((flags&768)==768&&pc.getCurrentHp()==1000&&pc.getCurrentMp()==500,"pumped removal clamps and notifies");
        pc.setPumpedSkillModifiers(50,50,0,0,0L,0L,0,0L,0L,0);
        pc.setCurrentHp(1050); pc.setCurrentMp(550);
        flags=pc.setPumpedSkillModifiers(0,0,0,0,packed(1,1),0L,0,0L,0L,0);
        check(pc.getCurrentHp()==1050&&pc.getCurrentMp()==550,"combined replacement must not transiently clip");
        check((flags&768)==0,"unchanged effective maxima not published by modifier batch");
        pc.SetSkillPrimaryStats(0L,true);
        check(pc.getCurrentHp()==1000&&pc.getCurrentMp()==500,"direct primary-skill removal clamps");
        pc.AddStatBonuses(0,0,3,0,3,0,false);
        var projection=pc.projectStatResetVitals(1200,700,32,42);
        check(projection.hp()==1350&&projection.mp()==1000,"reset projection includes existing equipment");
        pc.ResetPrimaryStats(13,13,32,13,42,13);
        pc.addBaseMaxHp((short)200,false); pc.addBaseMaxMp(200,false);
        check(pc.getMaxHp()==projection.hp()&&pc.getMaxMp()==projection.mp(),"projection equals applied reset");
        pc.AddStatBonuses(0,0,-3,0,-3,0,false);
        pc.ResetPrimaryStats(13,13,24,13,24,13);
        pc.SetStatCon(45); pc.SetStatWis(45);
        pc.setCurrentHp(pc.getMaxHp()); pc.setCurrentMp(pc.getMaxMp());
        pc.SetStatCon(34); pc.SetStatWis(34);
        check(pc.getCurrentHp()==1250&&pc.getCurrentMp()==750,"permanent stat decrease clamps");
        pc.addBaseMaxMp(Integer.MAX_VALUE);
        check(pc.getBaseMaxMp()==32767,"overflow-safe base MP");
        pc.addBaseMaxMp(Integer.MIN_VALUE);
        check(pc.getBaseMaxMp()==0,"negative base MP clamps");
        System.out.println("PASS LiveStatVitalRegression: "+checks+" assertions");
    }
    public static void main(String[] args) {
        try { run(); System.exit(0); }
        catch(Throwable t) {t.printStackTrace(); System.exit(1);}
    }
}
