package l1j.server.server.model.world.event.bugrace;

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.logging.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.datatables.CObjectDB;

public class RaceEquivalence {
    static final Class<CBugRace> type=CBugRace.class;
    static final Path file=Path.of("config/bug_race.properties");
    static final String a="BugBasicSpeed=178\nBugMinRate=2.4\nBugMaxRates=7.1,6.6,5.7,5.1,4.1\nIsAutoTumble=false\nMaxTumbleProbability=8\n";
    static final String b="BugBasicSpeed=312\nBugMinRate=0.8\nBugMaxRates=9.2,8.1,7.2,6.1,5.4\nIsAutoTumble=true\nMaxTumbleProbability=1\n";
    static CBugRace race;
    static boolean updated;
    static Class<?> db;
    static Field field(Class<?> c,String name) throws Exception {
        var f=c.getDeclaredField(name); f.setAccessible(true); return f;
    }
    static Object fieldValue(Object o, String name)throws Exception{return field(o.getClass(),name).get(o);}
    static Method method(Class<?> c,String name,Class<?>...args)throws Exception {
        var m=c.getDeclaredMethod(name,args);m.setAccessible(true);return m;
    }
    static void check(boolean condition,String issue){if(!condition)throw new AssertionError(issue);}
    static void config(String text)throws Exception{Files.writeString(file,text);CBugRace.load_config();}
    static Object settings()throws Exception{
        return updated?method(db,"settings").invoke(null):field(type,"settings").get(null);
    }
    static String snapshot()throws Exception{
        Object s=settings();
        Object rates=fieldValue(s,"maxRates");
        return fieldValue(s,"speed")+" "+fieldValue(s,"minRate")+" "+
            (rates instanceof double[] arr ? Arrays.toString(arr) : rates.toString())+" "+
            fieldValue(s,"autoTumble")+" "+fieldValue(s,"tumbleProbability");
    }
    static void sample(int speed)throws Exception {
        System.out.println("settings "+snapshot());
        method(type,"sleepTime").invoke(race);
        method(type,"initWinRate").invoke(race);
        int[] counts={800,50,60,10,80};
        System.arraycopy(counts,0,race._ticketCount,0,5);
        method(type,"SettingRate").invoke(race);
        var deltas=Map.of("매우좋음",-2,"좋음",-1,"나쁨",1,"매우나쁨",2,"보통",0);
        var lanes=race.GetLaneStates();
        check(lanes.length==5,"lane count");
        for(int i=0;i<5;i++)check(race.getSpeed(i)==speed+deltas.get(lanes[i].condition()),"speed");
        System.out.println("lanes "+Arrays.toString(lanes));
        System.out.println("adjusted odds "+Arrays.toString(race._ration));
    }
    static class Rider extends L1NpcInstance{
        final int[] moves=new int[8];
        Rider(){super(CObjectDB.GetNPC(13));}
        @Override public long setDirectionMove(int dir){
            moves[dir]++;
            setX(getX()+new int[]{0,1,1,1,0,-1,-1,-1}[dir]);
            setY(getY()+new int[]{-1,-1,0,1,1,1,0,-1}[dir]);
            return 0;
        }
    }
    static void runCourse()throws Exception {
        var roster=(List<?>)fieldValue(race,updated?"runnerOrder":"_bugs");
        check(roster.size()==20,"roster size");
        for(Object row:roster)
            System.out.println("runner "+fieldValue(row,"id")+" "+fieldValue(row,updated?"sprite":"gfx")+" "+fieldValue(row,"name"));
        var actors=(L1NpcInstance[])fieldValue(race,"_littleBugBear");
        var tasks=(Object[])fieldValue(race,"activeRunners");
        var runType=tasks.getClass().getComponentType();
        var create=runType.getDeclaredConstructor(CBugRace.class,int.class);
        create.setAccessible(true);
        int epoch=(int)fieldValue(race,"clockEpoch");
        var run=method(runType,"run",int.class);
        var automatic=method(runType,"autoTumble",L1NpcInstance.class);
        for(int lane=0;lane<5;lane++){
            int x,y;
            if(updated){
                Object track=method(db,"track",int.class).invoke(null,lane);
                x=(int)fieldValue(track,"startX");y=(int)fieldValue(track,"startY");
            }else{
                x=((int[])fieldValue(race,"Start_X"))[lane];
                y=((int[])fieldValue(race,"Start_Y"))[lane];
            }
            var r=new Rider();r.setX(x);r.setY(y);
            actors[lane]=r;
            tasks[lane]=create.newInstance(race,lane);
            int speed=107+lane;
            race.setSpeed(lane,speed);
            int turns=0,steps=0;
            check(!(boolean)automatic.invoke(tasks[lane],r),"auto tumble disabled");
            while(r.getX()!=33527 && steps++<160){
                CInstanceWork.delay=0L;
                run.invoke(tasks[lane],epoch);
                if(CInstanceWork.delay==1L) turns++;
                else check(CInstanceWork.delay==speed,"delay");
            }
            check(turns==4 && r.getX()==33527,"finish");
            System.out.println("track "+lane+" from="+x+","+y+" to="+r.getX()+","+r.getY()+
                " moves="+Arrays.toString(r.moves)+" turns="+turns+" speed="+speed);
            check(race.TumbleLane(lane),"staff tumble");
            var forced=method(runType,"forcedTumble");
            check((boolean)forced.invoke(tasks[lane]) && !(boolean)forced.invoke(tasks[lane]),"staff tumble consumed once");
        }
        config(b);
        for(int i=0;i<5;i++){
            check(race.getSpeed(i)==107+i,"reload overwrote staff speed");
            ((double[])fieldValue(race,"_winRate"))[i]=-1;
            actors[i].setX(33521);
            check((boolean)automatic.invoke(tasks[i],actors[i]),"tumble allowed");
            actors[i].setX(33522);
            check(!(boolean)automatic.invoke(tasks[i],actors[i]),"protected finish");
        }
        System.out.println("reload preserved staff speeds, forced tumble, final section threshold");
    }
    public static void main(String[] args)throws Exception{
        updated=args[0].equals("after");
        if(updated)db=Class.forName(type.getPackageName()+".CMonRaceDB");
        String url="jdbc:h2:mem:offrace;MODE=MySQL;DB_CLOSE_DELAY=-1";
        try(var pool=new HikariDataSource();var c=java.sql.DriverManager.getConnection(url);var sql=c.createStatement()){
            pool.setJdbcUrl(url);pool.setMaximumPoolSize(2);
            field(DatabaseFactory.class,"DATABASE_POOL").set(null,pool);
            sql.execute("CREATE TABLE bug_history (round INT)");
            CompanionClassInfo.do_load();
            Files.writeString(file,a);
            race=CBugRace.getInstance();
            race.Init(System.currentTimeMillis());
            sample(178);
            runCourse();
            sample(312);
            Object old=settings();
            String valid=snapshot();
            String[] bad={"BugBasicSpeed=4","BugMinRate=NaN","BugMinRate=10","BugMinRate=-0.1",
                "BugMaxRates=1,2,3,4","BugMaxRates=1,2,3,4,11","BugMaxRates=1,2,3,4,NaN",
                "BugMaxRates=1,2,3,4,0.9","MaxTumbleProbability=0","BugBasicSpeed=oops"};
            for(String text:bad){
                config(text+"\n");
                check(settings()==old && snapshot().equals(valid),"bad reload "+text);
            }
            System.out.println("invalid reloads retained last good snapshot="+bad.length);
            config("");sample(250);
            if(updated){
                var values=(List<?>)fieldValue(old,"maxRates");
                try{values.clear();throw new AssertionError("mutable odds");}catch(UnsupportedOperationException expected){}
                var catalog=(List<?>)field(db,"RUNNERS").get(null);
                try{catalog.clear();throw new AssertionError("mutable catalog");}catch(UnsupportedOperationException expected){}
            }
        }
    }
}
