package l1j.server.server.model.item.doll;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.ItemScript;

public final class DollRegistry {
    private static final Logger _log = Logger.getLogger(DollRegistry.class.getName());
    
    public enum MagicMode { 
        MAGIC, 
        MAGIC2 
    }
    
    public enum CombatProc {
        NONE, DEATH, BLACK, WOLF, DESEL, HAL, AU, BEHE,
        RULER1, RULER1_DAILY, RULER2, RULER2_DAILY, RULER3, RULER3_DAILY, RULER4, RULER4_DAILY
    }

    public static final class DisplayEntry {
        private final DollOption option; 
        private final int value;
        
        private DisplayEntry(DollOption option, int value) {
            this.option = option;
            this.value = value;
        }
        
        public DollOption getOption() {
            return option;
        } 
        
        public int getValue() {
            return value;
        }
    }
    
    public static final class Profile {
        private final int dollType; 
        private final String name; 
        private final int[] runtime;
        private final DisplayEntry[] display; 
        private final DisplayEntry[] direct;
        private final MagicMode magicMode; 
        private final String magicText;
        private final CombatProc proc;
        private final int hpTick;
        private final int mpTick;
        
        private Profile(int t, String n, int[] r, DisplayEntry[] d, DisplayEntry[] a, MagicMode mm, String mt,
                CombatProc proc, int hpTick, int mpTick) {
            dollType = t;
            name = n;
            runtime = r;
            display = d;
            direct = a;
            magicMode = mm;
            magicText = mt;
            this.proc = proc;
            this.hpTick = Math.max(0, hpTick);
            this.mpTick = Math.max(0, mpTick);
        }
        
        public int getDollType() {
            return dollType;
        } 
        
        public String getName() {
            return name;
        }
        
        public int getRuntimeValue(DollOption o) {
            return o == null ? 0 : runtime[o.ordinal()];
        }
        
        public int displayCount() {
            return display.length;
        } 
        
        public DisplayEntry displayAt(int i) {
            return display[i];
        }
        
        public MagicMode getMagicMode() {
            return magicMode;
        } 
        
        public String getMagicText() {
            return magicText;
        }
        
        public int hpTick() { return hpTick; }
        public int mpTick() { return mpTick; }

        CombatProc combatProc() { return proc; }

        void applyDirect(L1PcInstance pc, int sign) {
            for (int i = 0; i < direct.length; i++) {
                final DisplayEntry entry = direct[i];
                final int value = entry.getValue();
                if (value != 0) entry.getOption().apply(pc, value * sign);
            }
        }
    }
    
    /** Compatibility type for older callers; CDoll is the sole implementation. */
    public interface Def {
        int getItemId();
        int getNpcId();
        int getDollType();
        String getName();
        int getCrystalCost();
        int getMaxLevelExclusive();
        Profile getProfile();
    }

    private static final class OD { 
        int runtime, display;
        boolean hasRuntime, hasDisplay; 
    }
    
    private static final class PD { 
        final int type; 
        final String name; 
        final EnumMap<DollOption, OD> o = new EnumMap<>(DollOption.class); 
        MagicMode mm; 
        String mt;
        CombatProc proc = CombatProc.NONE;
        int hpTick = -1;
        int mpTick = -1;
        
        PD(int t, String n) {
            type = t;
            name = n;
        } 
        
        OD get(DollOption k) {
            OD d = o.get(k);
            if (d == null) {
                d = new OD();
                o.put(k, d);
            }
            return d;
        } 
    }
    
    private static final class ID { 
        final int item, npc, type, cost, max; 
        
        ID(int i, int n, int t, int c, int m) {
            item = i;
            npc = n;
            type = t;
            cost = c;
            max = m;
        } 
    }
    
    private static final class Builder {
        final Map<Integer, PD> ps = new HashMap<>(); 
        final Map<Integer, ID> is = new HashMap<>();
        
        PB doll(int item, int npc, int type, String name, int cost, int max) {
            if (item <= 0 || npc <= 0 || type <= 0 || type >= 128 || name.isBlank() || cost < 0 || max < 0) {
                throw new IllegalArgumentException("Invalid doll definition for item " + item);
            }
            if (is.containsKey(item)) throw new IllegalStateException("duplicate itemId=" + item);
            
            PD p = ps.get(type);
            if (p == null) {
                p = new PD(type, name);
                ps.put(type, p);
            }
            is.put(item, new ID(item, npc, type, cost, max));
            return new PB(p);
        }
        
        R freeze() {
            Profile[] bt = new Profile[128];
            for (PD p : ps.values()) {
                int[] rv = new int[DollOption.values().length];
                int dc = 0, ac = 0;
                
                for (Map.Entry<DollOption, OD> e : p.o.entrySet()) {
                    if (e.getValue().hasRuntime) {
                        rv[e.getKey().ordinal()] = e.getValue().runtime;
                        if (e.getKey().isDirectCapable()) ac++;
                    }
                    if (e.getValue().hasDisplay) dc++;
                }
                
                DisplayEntry[] de = new DisplayEntry[dc], ae = new DisplayEntry[ac];
                int di = 0, ai = 0;
                
                for (DollOption k : DollOption.values()) {
                    OD d = p.o.get(k);
                    if (d == null) continue;
                    
                    if (d.hasDisplay) de[di++] = new DisplayEntry(k, d.display);
                    if (d.hasRuntime && k.isDirectCapable()) ae[ai++] = new DisplayEntry(k, d.runtime);
                    
                    if (d.hasRuntime && d.hasDisplay) {
                        int a = d.runtime, b = d.display;
                        if (a != b) _log.warning("[DOLL LEGACY SPLIT] type=" + p.type + " name=" + p.name + " option=" + k + " runtime=" + a + " display=" + b);
                    } else if (!d.hasRuntime && d.hasDisplay && k.isDirectCapable()) {
                        _log.warning("[DOLL DISPLAY ONLY] type=" + p.type + " name=" + p.name + " option=" + k + " display=" + d.display);
                    }
                }
                bt[p.type] = new Profile(p.type, p.name, rv, de, ae, p.mm, p.mt, p.proc, p.hpTick, p.mpTick);
            }
            
            Map<Integer, CDoll> bi = new HashMap<>(is.size() * 2);
            for (ID d : is.values()) {
                Profile p = bt[d.type];
                if (p == null) throw new IllegalStateException("no profile type=" + d.type);
                bi.put(d.item, new CDoll(d.item, d.npc, d.cost, d.max, p));
            }
            return new R(Collections.unmodifiableMap(bi), bt);
        }
    }
    
    private static final class PB { 
        final PD p; 
        
        PB(PD p) {
            this.p = p;
        } 
        
        void check(DollOption o) {
            if (!o.canDisplay()) throw new IllegalStateException("no tooltip writer: " + o + " type=" + p.type);
        }
        
        PB both(DollOption o, int v) {
            check(o);
            OD x = p.get(o);
            if (x.hasRuntime || x.hasDisplay) dup(o);
            x.runtime = v;
            x.display = v;
            x.hasRuntime = true;
            x.hasDisplay = true;
            return this;
        }

        PB runtimeOnly(DollOption o, int v) {
            OD x = p.get(o);
            if (x.hasRuntime) dup(o);
            x.runtime = v;
            x.hasRuntime = true;
            return this;
        }

        PB magic(MagicMode m, String s) {
            if (p.mt != null) throw new IllegalStateException("duplicate magic type=" + p.type);
            p.mm = m;
            p.mt = s;
            return this;
        } 
        
        void dup(DollOption o) {
            throw new IllegalStateException("duplicate option type=" + p.type + " option=" + o);
        }
    }
    
    private static final class R { 
        final Map<Integer, CDoll> bi; 
        final Profile[] bt; 
        
        R(Map<Integer, CDoll> i, Profile[] t) {
            bi = i;
            bt = t;
        } 
    }
    
    private static final Profile[] BY_TYPE;
    
    static {
        final R catalog = ItemScript.load("doll-options.txt", "rkern.doll.options", (source, reader) -> {
            final Builder builder = new Builder();
            final ItemScript.RowReader parser = new ItemScript.RowReader() {
                private PB profile;

                @Override
                public void read(String[] row) {
                    if ("doll".equals(row[0])) {
                        ItemScript.requireFields(row, 7);
                        profile = builder.doll(Integer.parseInt(row[1]), Integer.parseInt(row[2]),
                                Integer.parseInt(row[3]), row[4], Integer.parseInt(row[5]), Integer.parseInt(row[6]));
                        return;
                    }
                    if (profile == null) throw new IllegalArgumentException("Entry without a doll profile");
                    if ("proc".equals(row[0])) {
                        ItemScript.requireFields(row, 2);
                        if (profile.p.proc != CombatProc.NONE) throw new IllegalArgumentException("Duplicate doll proc");
                        profile.p.proc = CombatProc.valueOf(row[1]);
                        return;
                    }
                    if (row[0].equals("hp-tick") || row[0].equals("mp-tick")) {
                        ItemScript.requireFields(row, 2);
                        final int value = Integer.parseInt(row[1]);
                        final boolean hp = row[0].equals("hp-tick");
                        if (value < 0 || (hp ? profile.p.hpTick : profile.p.mpTick) >= 0) {
                            throw new IllegalArgumentException("Invalid or duplicate " + row[0]);
                        }
                        if (hp) profile.p.hpTick = value;
                        else profile.p.mpTick = value;
                        return;
                    }
                    ItemScript.requireFields(row, 3);
                    switch (row[0]) {
                        case "both" -> profile.both(DollOption.valueOf(row[1]), Integer.parseInt(row[2]));
                        case "runtime" -> profile.runtimeOnly(DollOption.valueOf(row[1]), Integer.parseInt(row[2]));
                        case "magic" -> profile.magic(MagicMode.valueOf(row[1]), row[2]);
                        default -> throw new IllegalArgumentException("Unknown doll entry " + row[0]);
                    }
                }
            };
            ItemScript.readRows(source, reader, parser);
            if (builder.is.isEmpty()) throw new IllegalStateException("Empty doll script " + source);
            return builder.freeze();
        });
        BY_TYPE = catalog.bt;
        SpriteDB.install(catalog.bi);
    }

    public static void initialize() {
        // Compile the doll definitions at startup.
    }

    private DollRegistry() {}
    
    public static CDoll byItemId(int itemId) {
        return SpriteDB.getInfo(itemId);
    }
    
    public static Profile byType(int type) {
        return type > 0 && type < BY_TYPE.length ? BY_TYPE[type] : null;
    }
    
    public static void applyDirect(L1PcInstance pc, int type, int sign) {
        final Profile profile = byType(type);
        if (profile != null && pc != null && sign != 0) profile.applyDirect(pc, sign);
    }

    public static int runtimeValue(int type, DollOption option) {
        Profile p = byType(type);
        return p == null ? 0 : p.getRuntimeValue(option);
    }
    
    public static CombatProc combatProc(int type) {
        final Profile profile = byType(type);
        return profile == null ? CombatProc.NONE : profile.proc;
    }

    public static int size() {
        return SpriteDB.size();
    }
}