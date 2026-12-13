import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

/** The launcher supplies a private empty working directory on Linux. */
public final class SpawnIdCheck {
    static final boolean FIXED=Boolean.getBoolean("rkern.encounters");
    static final String[] KEYS={"Fafu5ColorPearlId","FafuMyst5ColorPearlId","FafuTornarId","FafuSael1Id","FafuSael2Id"};
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static int[] read() throws Exception {
        var parse=RaidLoadManager.class.getDeclaredMethod("loadConfig");
        parse.setAccessible(true);
        parse.invoke(null);
        return new int[]{RaidLoadManager.MRS_SP_5COLOR_PEARL_ID, RaidLoadManager.MRS_SP_MYST_5COLOR_PEARL_ID,
                RaidLoadManager.MRS_SP_TORNAR_ID, RaidLoadManager.MRS_SP_SAEL1_ID, RaidLoadManager.MRS_SP_SAEL2_ID};
    }
    static long openCopies(Path local) throws Exception {
        try (var files=Files.list(Path.of("/proc/self/fd"))) {
            return files.filter(p -> {
                try { return Files.isSameFile(p,local); }
                catch(IOException e) { return false; }
            }).count();
        }
    }
    static void run(String src) throws Exception {
        for (String key : new String[]{"npc","npc_born"})
            System.setProperty("rkern.definition."+key,Path.of(src,"script","definitions",key+".tsv").toString());
        Path local=Files.createDirectory(Path.of("config")).resolve("mjraid.properties");
        Files.writeString(local,"# no spawn overrides\n");
        int[] defaults=read();
        int hits=0;
        for(int i=0;i<KEYS.length;i++) {
            check(defaults[i]==(FIXED?14212121:4039001)+i);
            if(CObjectDB.GetNPC(defaults[i])!=null) hits++;
        }
        System.out.println("OBSERVATION per-key defaults="+Arrays.toString(defaults)+" found="+hits);
        check(hits==(FIXED?5:0));
        for(int selected=0;selected<KEYS.length;selected++) {
            Files.writeString(local,KEYS[selected]+"="+(4039001+selected)+"\nFafuProductGenTime=129000\n");
            int[] mixed=read();
            for(int i=0;i<KEYS.length;i++) check(mixed[i]==(i==selected?4039001+i:defaults[i]));
            check(RaidLoadManager.MRS_SP_PRODUCT_TIME==129000L);
        }
        StringBuilder custom=new StringBuilder();
        for(int i=0;i<KEYS.length;i++) custom.append(KEYS[i]).append('=').append(14212125-i).append('\n');
        Files.writeString(local,custom);
        int[] ids=read();
        for(int i=0;i<KEYS.length;i++) check(ids[i]==14212125-i && CObjectDB.GetNPC(ids[i])!=null);
        check(openCopies(local)==0);
        System.out.println("PASS all five individual overrides, full override, timing and successful close");

        Files.writeString(local,"invalid=" + (char)92 + "uZZZZ\n");
        var stdout=System.out;
        var stderr=System.err;
        var errors=new ByteArrayOutputStream();
        try (var capture=new PrintStream(errors)) {
            System.setOut(capture);
            System.setErr(capture);
            for(int n=0;n<16;n++) read();
        } finally {
            System.setOut(stdout);
            System.setErr(stderr);
        }
        check(errors.toString().lines().filter(s->s.contains("java.lang.IllegalArgumentException:")).count()==16);
        long retained=openCopies(local);
        System.out.println("OBSERVATION malformedReads=16 descriptorsOpenImmediately="+retained);
        check(FIXED?retained==0:retained>0);
        System.out.println("PASS malformed properties error path and descriptor accounting");
    }
    public static void main(String[] args) {
        try { run(args[0]); } catch(Throwable t) {t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
