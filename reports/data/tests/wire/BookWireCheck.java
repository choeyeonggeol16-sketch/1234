package l1j.server.server.model.monsterbook;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.CompletedAchievement;

public class BookWireCheck {
    static class Player extends User {
        final CUserSocket receiver = new CUserSocket();
        @Override public CUserSocket getNetConnection() { return receiver; }
    }
    public static void main(String[] args)throws Exception {
        var ids=new ArrayList<Integer>();
        try(var lines=Files.lines(Path.of(args[0],"script/definitions/mbook_information.tsv"))) {
            lines.skip(3).forEach(line -> ids.add(Integer.parseInt(line.split("\t",2)[0])));
        }
        Player pc=new Player();
        Collections.shuffle(ids,new Random(785L));
        int events=0;
        for (int stages : new int[]{0,1,2,3}) {
            var b=UserMonsterBook.newInstance();
            b.set_object_id(1);
            b.send_bqs_batch(pc,false);
            for(int id:ids) {
                var c=UserCard.newInstance(); c.setProgress(id,100L+id); c.set_current_ahcievement_level(stages); b.add_progresses(c);
                for(int stage=1;stage<=stages;stage++){
                    var a=CompletedAchievement.newInstance(MonsterBookManager.criteriaIdToAchievementId(id,stage));
                    a.set_completed_time(1700000000L+id);a.set_get_reward((id&1)==0);b.add_achievements(a);
                }
                if(events++%50==0)b.send_bqs_batch(pc,false);
            }
            b.send_bqs_batch(pc,false);
            UserMonsterBook.load(b.save()).send_bqs_batch(pc,false);
        }
        var sha=MessageDigest.getInstance("SHA-256");
        int bytes=0;
        for(byte[] frame:pc.receiver.messages){
            sha.update((byte)(frame.length>>>8));sha.update((byte)frame.length);
            sha.update(frame);bytes+=frame.length;
        }
        if (pc.receiver.aborts!=0 || pc.receiver.commits!=126) throw new AssertionError(pc.receiver.commits);
        System.out.println("PASS frames="+pc.receiver.commits+" bytes="+bytes+" SHA256="+HexFormat.of().formatHex(sha.digest()));
    }
}
