package l1j.server.server.model.world;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class CWorldWork {
    public static CServerTimer scheduleRequired(Runnable r,long ms){log("schedule "+ms); r.run(); return null;}
}
