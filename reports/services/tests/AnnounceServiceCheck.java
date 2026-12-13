import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.world.announcement.CReservationAnnounceTimer;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;

/** Run the real loader and callbacks without starting the world worker or opening connections. */
public final class AnnounceServiceCheck {
    static final boolean updated = Boolean.getBoolean("rkern.services");
    static final String ID = "reservation-announcements";
    static final String KEY = "rkern.definition.servermacro";
    static final Path table = Path.of("macro.tsv").toAbsolutePath();
    static final String LEGACY = "@columns\tid\tmessage\tdelay\ttype";
    static final String DATED = LEGACY+"\tstartDate\tendDate";
    static final String KEYS = "\n@keys\tid\tmessage\n";
    static final long BASE = 2_000_000_000_000L;
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static CEvent regular() { return CEventManager.getInstance().GetEvent(ID); }
    static CEvent calendar() { return CEventManager.getInstance().GetEvent(ID+"-calendar"); }
    static boolean reload(String content) throws Exception {
        Files.writeString(table,content);
        System.setProperty(KEY,table.toString());
        return CReservationAnnounceTimer.Reload();
    }
    static long call(CEvent event,String name,long when) throws Exception {
        var run=event.getClass().getDeclaredMethod(name,long.class);
        run.setAccessible(true);
        return (long)run.invoke(event,when);
    }
    static boolean wall(CEvent event) throws Exception {
        var method=CEvent.class.getDeclaredMethod("usesWallClock");
        method.setAccessible(true);
        return (boolean)method.invoke(event);
    }
    static Object field(Object target,String name) throws Exception {
        var f=target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
    static List<?> groups(CEvent event) throws Exception { return (List<?>)field(event,"groups"); }
    static int firstId(CEvent event) throws Exception { return (int)field(groups(event).getFirst(),"id"); }
    static int cursor(CEvent event,int id) throws Exception {
        for (Object g:groups(event)) if ((int)field(g,"id")==id) return (int)field(g,"cursor");
        throw new AssertionError("missing "+id);
    }
    static void legacy(Path src) throws Exception {
        System.setProperty(KEY,src.resolve("script/definitions/servermacro.tsv").toString());
        check(CReservationAnnounceTimer.Reload());
        check(calendar()==null && !wall(regular()) && groups(regular()).size()==4);
        check(call(regular(),"Init",1000)==1801000 && firstId(regular())==3);
        check(call(regular(),"DoTickAction",1801000)==3601000);
        String legacy=LEGACY+KEYS+"7\tfirst\t1\t시스템\n5\tother\t0\t시스템\n7\tsecond\t8\t시스템\n";
        check(reload(legacy) && call(regular(),"Init",200)==1200 && firstId(regular())==5);
        check(call(regular(),"DoTickAction",1199)==1200 && cursor(regular(),7)==0);
        check(call(regular(),"DoTickAction",1250)==2250 && cursor(regular(),7)==1);
        check(reload(legacy) && call(regular(),"Init",1600)==2250 && cursor(regular(),7)==1);
        check(call(regular(),"DoTickAction",5800)==6800 && cursor(regular(),7)==0);
        check(reload(LEGACY+KEYS) && regular()==null && calendar()==null);
        System.out.println("PASS shipped 4 groups, interval clamp, first delay, tie order, rotation, reload and removal");
    }
    static void windows() throws Exception {
        String regular="6\tordinary\t3\t시스템\t0\t0\n";
        String one="7\tfirst\t10\t시스템\t2000000000\t2000000035\n";
        String two="7\tsecond\t10\t시스템\t2000000000\t2000000035\n";
        String shortRow="2\tshort\t7\t시스템\t2000000000\t2000000005\n";
        String mixed=DATED+KEYS+regular+one+two+shortRow;
        check(reload(mixed));
        CEvent relative=regular(), dated=calendar();
        check(wall(dated) && !wall(relative));
        check(call(relative,"Init",500)==3500);
        check(call(dated,"Init",BASE-500)==BASE && firstId(dated)==2);
        check(call(dated,"DoTickAction",BASE-1)==BASE && cursor(dated,7)==0);
        check(call(dated,"DoTickAction",BASE)==BASE+5000 && cursor(dated,7)==1);
        check(call(dated,"DoTickAction",BASE+5000)==BASE+10000 && groups(dated).size()==1);
        check(call(dated,"DoTickAction",BASE+27250)==BASE+30000 && cursor(dated,7)==0);
        check(call(dated,"DoTickAction",BASE+30000)==BASE+35000 && cursor(dated,7)==1);
        check(reload(mixed));
        check(call(regular(),"Init",900)==3500 && call(calendar(),"Init",BASE+30000)==BASE+35000);
        check(cursor(calendar(),7)==1 && groups(calendar()).size()==1);
        Object last=groups(calendar()).getFirst();
        check(call(calendar(),"DoTickAction",BASE+35000)==CEvent.DONE);
        check(groups(calendar()).isEmpty() && (int)field(last,"cursor")==1);
        check(reload(DATED+KEYS+one+two));
        check(regular()==null && call(calendar(),"Init",BASE+13000)==BASE+20000);
        check(call(calendar(),"DoTickAction",BASE+40000)==CEvent.DONE && groups(calendar()).isEmpty());
        check(reload(mixed) && call(calendar(),"Init",BASE+40000)==CEvent.DONE);
        check(groups(calendar()).isEmpty());
        CEvent previous=calendar(), previousRegular=regular();
        for (String bad:List.of(LEGACY+"\tstartDate"+KEYS, DATED+KEYS+one.replace("2000000035","2000000000"),
                DATED+KEYS+one.replace("2000000035","9223372036854775807"),
                DATED+KEYS+one.replace("2000000000","0.1").replace("2000000035","0.9"),
                DATED+KEYS+one+two.replace("2000000035","2000000040"),
                DATED+KEYS+one+two.replace("\t10\t","\t9\t"), DATED+KEYS+one+regular.replace("6\t","7\t"))) {
            check(!reload(bad) && calendar()==previous && regular()==previousRegular);
        }
        check(reload(LEGACY+KEYS) && regular()==null && calendar()==null);
        System.out.println("OBSERVATION dated groups=2 startInclusive endExclusive lateTickCoalesced=true staleGroups=0 invalidReloadsRejected=7");
    }
    static void example(Path sample) throws Exception {
        System.setProperty(KEY,sample.toString());
        check(CReservationAnnounceTimer.Reload());
        check(groups(regular()).size()==4 && groups(calendar()).size()==1);
        long start=java.time.OffsetDateTime.parse("2030-01-01T19:00:00+09:00").toInstant().toEpochMilli();
        long period=1800000L;
        check(call(calendar(),"Init",start-1)==start);
        for(int i=0;i<4;i++) {
            check(call(calendar(),"DoTickAction",start+i*period)==start+(i+1)*period);
            check(cursor(calendar(),5)==(i+1)%2);
        }
        check(call(calendar(),"DoTickAction",start+4*period)==CEvent.DONE);
        check(groups(calendar()).isEmpty());
        System.out.println("OBSERVATION example ordinary=4 dated=1 ticks=4 retiredAtEnd=true");
    }

    public static void main(String[] args) {
        try {
            Logger.getLogger(CReservationAnnounceTimer.class.getName()).setLevel(Level.OFF);
            legacy(Path.of(args[0]));
            if (updated) { windows(); example(Path.of(args[1])); }
        } catch(Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
