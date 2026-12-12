import java.util.*;
import java.sql.*;
import java.lang.reflect.Proxy;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.listener.npc.*;
import l1j.server.server.model.CNeigeSaveChar;
import l1j.server.server.model.item.collection.loader.*;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookInfo;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import static l1j.server.server.model.item.collection.loader.CollectionSystemLoader.calls;
public class Smaller {
    static class Pc extends User {
        @Override public void sendPackets(String text){calls.append("msg[").append(text.replace("\n","\\n")).append("]");}
        @Override public void setFindchar(String name){calls.append("set[").append(name).append("]");}
    }
    static void check(boolean value){ if (!value)throw new AssertionError(); }
    static void weekly()throws Exception{
        try(var rows=CDefinitionScript.open("mbook_wq_information")){
            while(rows.next()) {
                List<String> cols=new ArrayList<>();
                var fail=new SQLException("injected");
                int[] at={0};
                var sql=(ResultSet)Proxy.newProxyInstance(Smaller.class.getClassLoader(),new Class<?>[]{ResultSet.class},
                    (o,m,a)->{
                        String column=(String)a[0];cols.add(m.getName()+column);
                        if(at[0]==cols.size())throw fail;
                        if(m.getName().equals("getInt"))return rows.getInt(column);
                        if(m.getName().equals("getDouble"))return rows.getDouble(column);
                        throw new AssertionError();
                    });
                var x=WeeklyMonsterBookInfo.newInstance(rows);var y=WeeklyMonsterBookInfo.newInstance(sql);
                check(x.get_start_level()==y.get_start_level());
                check(cols.equals(List.of("getIntstart_level","getDoublecompletion_rate")));
                System.out.print("weekly "+x.get_start_level());
                for(double d:new double[]{0,1,11,15.5,-9.25,199.99,123456789.9,Integer.MAX_VALUE}) {
                    check(x.calc_amount(d)==y.calc_amount(d) && x.calc_amount((int)d)==y.calc_amount((int)d));
                    System.out.print(" "+x.calc_amount(d)+"/"+x.calc_amount((int)d));
                }
                System.out.println();
                for(int i=1;i<=2;i++){
                    cols.clear();at[0]=i;
                    try {WeeklyMonsterBookInfo.newInstance(sql);throw new AssertionError();}
                    catch(SQLException e){ check(e==fail && cols.size()==i); }
                }
            }
        }
    }
    static void actions(Pc pc) {
        for(var listener:List.of(NpcActionListener.newInstance(),CombatActionListener.newInstance(),TeleporterActionListener.newInstance(),DungeonTimeActionListener.newInstance())){
            listener.set_result_actions(new String[]{"success","closed","low","buff","cafe","item"});
            calls.setLength(0);
            check("buff".equals(listener.result_no_buff(pc)));
            check("cafe".equals(listener.result_no_pc_buff(pc)));
            String logged=calls.toString();
            check(logged.equals(listener.getClass()==NpcActionListener.class?"":"msg[입장 조건을 충족하지 않습니다.]msg[PC방 이용권을 사용중에만 사용 가능한 행동입니다.]"));
            System.out.println("action "+listener.getClass().getSimpleName()+" "+logged);
        }
    }
    static void commands(Pc pc){
        String[] input={null,""," ","    ","1","2 ","3   ","1 user","2 user","3 user","2  user","1 user name","1 missing","1 user ","0 user","3\tuser","3\nuser"," 1 user","4 user","user","user name","user  name"," user ","\t","3  ","1 모험가","-1 user","2147483648 x"};
        int total=0;
        for(boolean dead:new boolean[]{false,true}){
            pc.setDead(dead);
            for(String s:input) {
                calls.setLength(0);
                CNeigeSaveChar.commands(pc,s);
                calls.append('|');
                CollectionLoadManager.commands(pc,s);
                System.out.println("commands "+dead+" "+total+" "+calls);
                total+=2;
            }
        }
        System.out.println("PASS command calls="+total);
    }
    public static void main(String[] args)throws Exception{
        weekly();CompanionClassInfo.do_load();
        Pc pc=new Pc();pc.setId(987);actions(pc);commands(pc);
    }
}
