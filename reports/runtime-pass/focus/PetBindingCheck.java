import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;

/** Bind the production statements into H2, varying pet state between parameter calls. */
public final class PetBindingCheck {
    static final String COLUMNS = "object_id,control_object_id,class_name,companion_name,friend_ship_guage,"
            + "friend_ship_marble,level,exp,keep_exp,current_hp,current_mp,max_hp,max_mp,lawful,tier,str,con,"
            + "intel,elixir_use_count,is_oblivion,name_changed_count";
    static Method bind;
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static <T> T make(Class<T> type) throws Exception {
        var ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
    static void change(CPet pet, int n) throws Exception {
        field(CCreature.class,"_name").set(pet, "보리" + n);
        pet.set_friend_ship_guage(100+n);
        pet.set_friend_ship_marble(200+n);
        field(CCreature.class,"_level").setInt(pet, 300+n);
        pet.setExp(400+n);
        pet.set_keep_exp(500+n);
        field(CCreature.class,"_currentHp").setInt(pet, 600+n);
        field(CCreature.class,"_currentMp").setInt(pet, 700+n);
        field(CCreature.class,"m_nMaxHP").setInt(pet, 800+n);
        field(CCreature.class,"m_nMaxMP").setInt(pet, 900+n);
        pet.setLawful(-1000-n);
        pet.set_tier(1100+n);
        field(CCreature.class,"m_AddedStatStr").setInt(pet, 1200+n);
        field(CCreature.class,"m_AddedStatCon").setInt(pet, 1300+n);
        field(CCreature.class,"m_AddedStatInt").setInt(pet, 1400+n);
        pet.set_elixir_use_count(1500+n);
        pet.set_is_oblivion(n > 21);
        pet.set_name_changed_count(1700+n);
    }
    static CPet pet() throws Exception {
        CPet pet = make(CPet.class);
        pet.setId(77);
        pet.set_control_object_id(78);
        var info = make(CompanionClassInfo.class);
        info.set_class_name("테스트");
        field(CPet.class,"m_class_info").set(pet, info);
        change(pet, 0);
        return pet;
    }
    static Object expected(int index) {
        if (index <= 3) return switch(index) { case 1 -> 77; case 2 -> 78; default -> "테스트"; };
        int part = (index-4)%18;
        return switch(part) {
            case 0 -> "보리" + index;
            case 6,7,8,9,12,13,14 -> part*100;
            case 10 -> -1000-index;
            case 16 -> index > 21 ? 1 : 0;
            default -> part*100 + index;
        };
    }
    static void exercise(Connection con, boolean upsert, int failAt) throws Exception {
        CPet pet = pet();
        String sql = (String)field(CPet.class,upsert ? "UPSERT_PET" : "INSERT_PET").get(null);
        int total = upsert ? 39 : 21;
        final SQLException injected = new SQLException("expected " + failAt);
        List<Object> calls = new ArrayList<>();
        try (var ps = con.prepareStatement(sql)) {
            check(ps.getParameterMetaData().getParameterCount() == total, "placeholder count");
            PreparedStatement trace = (PreparedStatement) Proxy.newProxyInstance(PetBindingCheck.class.getClassLoader(),
                    new Class<?>[] {PreparedStatement.class}, (proxy, method, args) -> {
                        int index = (int) args[0];
                        check(index == calls.size()+1, "index sequence");
                        Object value = expected(index);
                        check(method.getName().equals(value instanceof String ? "setString" : "setInt"), "type " + index);
                        check(Objects.equals(value,args[1]), "value " + index + " wanted=" + value + " got=" + args[1]);
                        calls.add(args[1]);
                        if (failAt == index) throw injected;
                        method.invoke(ps, args);
                        change(pet, index+1);
                        return null;
                    });
            try {
                bind.invoke(pet, trace, upsert);
                check(failAt == 0 && calls.size() == total, "complete binding");
            } catch (InvocationTargetException e) {
                if (e.getCause() != injected) throw e;
                check(calls.size() == failAt, "failure boundary");
                return;
            }
            check(ps.executeUpdate() > 0, "no SQL change");
            try (var st = con.createStatement(); var rs = st.executeQuery("SELECT " + COLUMNS + " FROM companion_instance")) {
                check(rs.next(), "missing row");
                for (int i=1; i<=21; i++) {
                    int ordinal = upsert && i>3 ? i+18 : i;
                    check(Objects.equals(rs.getObject(i), expected(ordinal)), "persisted column " + i);
                }
                check(!rs.next(), "extra row");
            }
            System.out.println((upsert?"UPSERT":"INSERT") + " parameters=" + calls.size() + " values=" + calls);
        }
    }
    public static void main(String[] args) throws Exception {
        bind = CPet.class.getDeclaredMethod("bindPet", PreparedStatement.class, boolean.class);
        bind.setAccessible(true);
        try (var con = DriverManager.getConnection("jdbc:h2:mem:pet;MODE=MySQL;NON_KEYWORDS=LEVEL,EXP,CON")) {
            try (var st = con.createStatement()) {
                var schema = new StringBuilder("CREATE TABLE companion_instance(");
                for (String name : COLUMNS.split(",")) {
                    schema.append(name).append(name.endsWith("_name") ? " VARCHAR(80)," : " INT,");
                }
                st.execute(schema + "PRIMARY KEY(object_id))");
            }
            for (boolean upsert : new boolean[]{false,true}) {
                exercise(con, upsert, 0);
                for (int i=1; i<=(upsert?39:21); i++) exercise(con, upsert, i);
            }
        }
        System.out.println("PASS H2 INSERT and duplicate-key UPSERT, 21 columns, order and types, seven frozen fields, 60 fail-fast cases");
    }
}
