import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.fishing.CFishingDB;

/** Compare the real reward selectors for every possible draw, without starting a fishing session. */
public final class FishServiceCheck {
    static final boolean updated = Boolean.getBoolean("rkern.services");
    static final Class<?> db = CFishingDB.class;
    static final int[] ids = {9991,41293,41294,41305,41306,87058,87059,600229,4100293,4200293};
    static final class Rod extends CItem {
        int id, charge;
        @Override public int getItemId() { return id; }
        @Override public int getChargeCount() { return charge; }
    }
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static Method method(Class<?> c, String name, Class<?>... types) throws Exception {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m;
    }
    static Object value(Object o, String key) throws Exception {
        return method(o.getClass(),key).invoke(o);
    }
    static void add(MessageDigest hash, long v) {
        for (int i=0;i<8;i++) { hash.update((byte)v); v>>>=8; }
    }
    static void rods() throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        var lookup = method(db,updated?"FindFishingRod":"getRod",int.class);
        var special = method(db,"selectSpecialDrop",boolean.class,int.class,int.class);
        var unique = new IdentityHashMap<Object,Integer>();
        var item = new Rod();
        check(lookup.invoke(null,0)==null && !CFishingDB.hasCharge(item));
        for (int id : ids) {
            Object spec = lookup.invoke(null,id);
            check(spec==lookup.invoke(null,id) && (int)value(spec,"id")==id);
            item.id = id;
            for (int charge=-1;charge<=1;charge++) {
                item.charge=charge;
                boolean requires=(boolean)value(spec,"requiresCharge");
                check(CFishingDB.hasCharge(item)==(!requires || charge>0));
                add(hash, CFishingDB.hasCharge(item)?1:0);
            }
            for (String k : new String[]{"baitless","unlimited","showIcon"})
                add(hash,(boolean)value(spec,k)?1:0);
            for (int seed : new int[]{10,27}) {
                Config.FISH_TIME1=seed; Config.FISH_TIME2=seed+3;
                Config.FISH_EXP1=seed*10; Config.FISH_EXP2=seed*31;
                add(hash,(int)value(spec,"seconds"));
                add(hash,(int)value(spec,"directExp"));
            }
            add(hash,(int)value(spec,"replacement"));
            byte kind=(byte)value(spec,"expType");
            add(hash,kind);
            int mode=updated?-1:(int)value(spec,"mode");
            boolean growth=updated?(boolean)value(spec,"growth"):mode==0;
            boolean normal=updated?(boolean)value(spec,"normal"):mode==7;
            add(hash,growth?1:0);
            add(hash,normal?1:0);
            Object dist = updated ? value(spec,"distribution") :
                    method(db,"fishingRewardTable",int.class,byte.class).invoke(null,mode,kind);
            Method draw = updated ? method(dist.getClass(),"selectDrop",int.class) :
                    method(db,"selectDrop",int[].class,int.class);
            if (updated) {
                var f=dist.getClass().getDeclaredField("pairs");
                f.setAccessible(true);
                unique.put(dist,((int[])f.get(dist)).length);
            } else unique.put(dist,((int[])dist).length);
            for (int chance=1;chance<=10000;chance++)
                add(hash,updated?(int)draw.invoke(dist,chance):(int)draw.invoke(null,dist,chance));
            if (growth) {
                Config.FISH_COMS=true;
                for (int limit : new int[]{0,1,137,1000,1001}) {
                    for (int chance=1;chance<=1000;chance++)
                        add(hash,(int)special.invoke(null,kind==1,chance,limit));
                    if (limit==0 || limit==1001) {
                        Config.Fishchance1=limit;
                        Config.Fishchance=1001-limit;
                        int rolled=updated?(int)value(spec,"rollFishingDrop") :
                                (int)method(db,"rollFishingDrop",int.class,byte.class).invoke(null,mode,kind);
                        check(rolled==(int)special.invoke(null,kind==1,1,kind==1?limit:1001-limit));
                    }
                }
                Config.FISH_COMS=false;
            }
        }
        check(unique.size()==8);
        System.out.println("OBSERVATION distributionTables=8 intSlots="+unique.values().stream().mapToInt(i->i).sum());
        System.out.println("PASS fishing 10 rods, 100000 draws, 15000 special draws, charge and dynamic settings sha256="
                +HexFormat.of().formatHex(hash.digest()));
    }

    static void experience(Path src) throws Exception {
        var data=src.resolve("script/definitions/fishing_exp_info.tsv");
        String property="rkern.definition.fishing_exp_info";
        System.setProperty(property,data.toString());
        var lookup=method(db,"getExperience",int.class,int.class);
        var loaded=db.getDeclaredField("experience");
        loaded.setAccessible(true);
        check(CFishingDB.ReloadExperience());
        int count=0;
        for (Object[] r : (Object[][])loaded.get(null)) count+=r.length;
        check(count==(updated?35:84));
        var hash=MessageDigest.getInstance("SHA-256");
        for (int kind=0;kind<5;kind++) for (int level=-1;level<=128;level++) {
            var rate=lookup.invoke(null,kind,level);
            add(hash,rate==null?0:1);
            if (rate!=null) for (String k : new String[]{"baseExp","multiplier","ainRatio"})
                add(hash,Double.doubleToLongBits((double)value(rate,k)));
        }
        System.out.println("OBSERVATION fishingExperienceRecords="+count);
        System.out.println("PASS fishing 650 level/type lookups sha256="+HexFormat.of().formatHex(hash.digest()));

        var file=Files.createTempFile("fish-check-", ".tsv");
        try {
            System.setProperty(property,file.toString());
            String header=String.join("\n",Files.readAllLines(data).subList(0,3))+"\n";
            Files.writeString(file,header+"성장낚시\t4\t7\t11\t1\t1\n성장낚시\t2\t5\t9\t1\t1\n"
                    +"성장낚시\t6\t8\t9\t1\t1\n성장낚시\t10\t10\t9\t1\t1\n");
            check(CFishingDB.ReloadExperience());
            for (int i=2;i<=10;i++) {
                var r=lookup.invoke(null,1,i);
                if (i==9) check(r==null);
                else check((double)value(r,"baseExp")==((i>=4 && i<=7)?11:9));
            }
            Object good=loaded.get(null);
            Logger.getLogger(db.getName()).setLevel(Level.OFF);
            Files.writeString(file,header+"성장낚시\t9\t1\t1\t1\t1\n");
            check(!CFishingDB.ReloadExperience() && loaded.get(null)==good);
            System.out.println("PASS first row, adjacent equal rates, overlap, gaps and failed reload rollback");
        } finally {
            System.clearProperty(property);
            Files.deleteIfExists(file);
        }
    }
    public static void main(String[] args) {
        try {
            rods();
            experience(Path.of(args[0]));
        } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
