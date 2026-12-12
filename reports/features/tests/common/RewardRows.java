import java.io.*;
import java.nio.file.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.lang.reflect.Proxy;
import java.util.*;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.monsterbook.MonsterBookManager;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceBonusInfo;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info.SystemT.RewardT;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public class RewardRows {
    interface Read<T> { Object apply(T rs) throws SQLException; }
    static final Path root=Path.of(".");
    static int count,failures;
    static void require(boolean valid,String msg) {
        if(!valid)throw new AssertionError(msg);
    }
    static byte[] encode(Object entry) {
        if (entry==null)return new byte[0];
        try(var writer=ProtoWriter.borrow()){
            switch(entry){
                case AttendanceBonusInfo info -> info.writeTo(writer);
                case RewardT reward -> reward.saveBody(writer);
                case RewardT.ItemRewardT item -> item.saveBody(writer);
                default -> throw new AssertionError();
            }
            return writer.bodyBytes();
        }
    }
    static void verify(DataOutputStream out,String table, Read<CDefinitionScript.Rows> script, Read<ResultSet> jdbc,
            String... columns)throws Exception {
        try (var rs=CDefinitionScript.open(table)){
            int rows=0,totalBytes=0;
            var calls=new ArrayList<String>();
            int[] interrupt={-1};
            var fail=new SQLException("intentional column failure");
            var view=(ResultSet)Proxy.newProxyInstance(RewardRows.class.getClassLoader(),new Class<?>[]{ResultSet.class},
                (proxy,method,args)->{
                    require(method.getName().equals("getInt"),"unexpected cursor operation");
                    String col=(String)args[0];calls.add(col);
                    if(calls.size()==interrupt[0])throw fail;
                    return rs.getInt(col);
                });
            while(rs.next()) {
                calls.clear();
                Object a=script.apply(rs),b=jdbc.apply(view);
                require(calls.equals(Arrays.asList(columns)),table+" order");
                byte[] body=encode(a);
                require(Arrays.equals(body,encode(b)),table+" bytes");
                require((a==null)==table.equals("missing") && (b==null)==(a==null),table+" missing");
                if(a instanceof RewardT grade) {
                    require(grade.get_item_id()==rs.getInt("reward_need_item_id") &&
                            ((RewardT)b).get_item_id()==grade.get_item_id(),"item id");
                    require(grade.get_reward_exp()==rs.getInt("reward_exp_percent")*MonsterBookManager.BQS_WQ_STD_EXP,"exp");
                }
                if(a instanceof RewardT.ItemRewardT item) {
                    require(item.get_item_id()==rs.getInt("reward_item_id") &&
                            ((RewardT.ItemRewardT)b).get_item_id()==item.get_item_id(),"reward id");
                }
                out.writeInt(body.length);out.write(body);totalBytes+=body.length;
                if(rows==0) {
                    for(int pos=1;pos<=columns.length;pos++) {
                        calls.clear();interrupt[0]=pos;
                        try {jdbc.apply(view);throw new AssertionError("failure swallowed");}
                        catch(SQLException actual){require(actual==fail && calls.size()==pos,"failure changed"); failures++;}
                    }
                    interrupt[0]=-1;
                }
                rows++;count++;
            }
            require(rows>0,"empty "+table);
            System.out.println(table+" rows="+rows+" encoded="+totalBytes);
        }
    }
    public static void main(String[] args)throws Exception {
        MonsterBookManager.BQS_WQ_STD_EXP=721306;
        Files.writeString(root.resolve("missing.tsv"),"@columns\titem_id\tcount\n@keys\n999999999\t1\n");
        System.setProperty("rkern.definition.missing",root.resolve("missing.tsv").toString());
        try (var out=new DataOutputStream(Files.newOutputStream(root.resolve("rewards.bin")))){
            for (String name:List.of("attendance_item","attendance_item_pc","missing"))
                verify(out,name,AttendanceBonusInfo::newInstance,AttendanceBonusInfo::newInstance,"item_id","count");
            verify(out,"mbook_wq_reward_info",RewardT::newInstance,RewardT::newInstance,"reward_grade","reward_exp_percent","reward_need_item_id");
            verify(out,"mbook_wq_reward_items",RewardT.ItemRewardT::newInstance,RewardT.ItemRewardT::newInstance,"reward_item_id","reward_amount");
        }
        System.out.println("PASS total="+count+" script/JDBC matched, injected failures="+failures);
    }
}
