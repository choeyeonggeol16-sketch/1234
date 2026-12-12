package l1j.server.server.model;

import java.lang.instrument.Instrumentation;

public class PledgeSize {
    static Instrumentation size;
    public static void premain(String opts, Instrumentation inst) { size=inst; }
    public static void main(String[] args) throws Exception {
        L1Clan c=new L1Clan();
        c.addLoadedClanMember("Player", 1, 29);
        System.out.printf("JVM shallow sizes in bytes: L1Clan=%d roster=%d member=%d%n",size.getObjectSize(c),size.getObjectSize(PledgeTest.roster(c)),size.getObjectSize(c.GetDbMember(29)));
    }
}
