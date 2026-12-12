import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CHAR_STAT;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_TAM_WINDOW;

/** Compare the two encoders for identical input. Include the full form's base maximum. */
public final class WindowCheck {
    static MessageDigest digest;
    static int cases;
    static void same(byte[] expected, byte[] actual) {
        if (!Arrays.equals(expected, actual)) throw new AssertionError("mismatch at " + cases);
        digest.update((byte)(expected.length >> 8));
        digest.update((byte)expected.length);
        digest.update(expected);
        cases++;
    }
    static Constructor<?> ctor(Class<?> owner, Class<?>... params) throws Exception {
        var c = owner.getDeclaredConstructor(params);
        c.setAccessible(true);
        return c;
    }
    public static void main(String[] args) throws Exception {
        digest = MessageDigest.getInstance("SHA-256");
        var ints = new Class<?>[10];
        Arrays.fill(ints, int.class);
        var stat = ctor(SC_CHAR_STAT.class, ints);
        for (int mode : new int[]{1, 2, 3, 4})
            for (int type : new int[]{0,1,2,3,4,5,6,48,56,64,72,80,88,231,234})
                for (int level : new int[]{1,8,25,35,45,55,99})
                    for (int max : new int[]{-1,0,32767}) {
                        var packet=(SC_CHAR_STAT) stat.newInstance(mode,type,level,-5,3,11,0,71,13,max);
                        byte[] encoded=packet.encode();
                        // The primitive overload uses -1. Other cases compare full forms across builds.
                        same(encoded, max == -1 ?
                            SC_CHAR_STAT.encodeFields(mode,type,level,-5,3,11,0,71,13) : packet.encode());
                    }
        int stats=cases;
        for (int type : new int[]{0,1,2,3,4})
            for (long ms : new long[]{Long.MIN_VALUE,-1,0,1,999,1000,42000,2147483648000L,Long.MAX_VALUE}) {
                var packet=SC_TAM_WINDOW.createBuff(ms,type);
                int seconds=(int)Math.clamp(ms/1000L,0L,Integer.MAX_VALUE);
                same(packet.encode(),SC_TAM_WINDOW.encodeFields(1,seconds,type,null));
            }
        Class<?> snapshot=Class.forName(SC_TAM_WINDOW.class.getName()+"$TamCharacterSnapshot");
        var entry=ctor(snapshot,int.class,int.class,int.class,int.class,String.class,int.class,int.class);
        var account=ctor(SC_TAM_WINDOW.class,snapshot.arrayType());
        var direct=SC_TAM_WINDOW.class.getMethod("encodeFields",int.class,int.class,int.class,snapshot.arrayType());
        for (int n : new int[]{0,1,2,8,16}) {
            Object rows=Array.newInstance(snapshot,n);
            for(int i=0;i<n;i++) Array.set(rows,i,entry.newInstance(101+i,i+5,i%8,i%2,i==0?null:"계정"+i,1000*i,i));
            var packet=(SC_TAM_WINDOW)account.newInstance(rows);
            same(packet.encode(),(byte[])direct.invoke(null,2,0,0,rows));
        }
        System.out.println("PASS stats="+stats+" TAM="+(cases-stats)+" SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
}
