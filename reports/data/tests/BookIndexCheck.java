package l1j.server.server.model.monsterbook;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.CompletedAchievement;

public final class BookIndexCheck {
    static Instrumentation inst;
    public static void premain(String args, Instrumentation i) { inst = i; }

    static final Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    static long footprint(Object o) throws Exception {
        if(o == null || !visited.add(o)) return 0;
        long bytes = inst.getObjectSize(o);
        if(o instanceof Object[] refs) {
            for (Object ref : refs) bytes += footprint(ref);
        } else if (!o.getClass().isArray()) {
            for(Class<?> c=o.getClass(); c!=null && c!=Object.class; c=c.getSuperclass()) {
                for(Field f : c.getDeclaredFields()) {
                    if(Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    bytes += footprint(f.get(o));
                }
            }
        }
        return bytes;
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static MessageDigest sha;
    static UserCard progress(int id, long n) {
        UserCard p=UserCard.newInstance();
        p.set_current_ahcievement_level(2);
        p.setProgress(id,n);
        return p;
    }
    static CompletedAchievement award(int id) {
        var a=CompletedAchievement.newInstance(id);
        a.set_completed_time(1700000000L+id);
        a.set_get_reward((id & 1)==0);
        return a;
    }
    static void snapshot(String label,List<Integer> ids, int stages) throws Exception {
        var book=UserMonsterBook.newInstance();
        book.set_object_id(500);
        for(int id:ids) {
            book.add_progresses(progress(id,100L+id));
            for(int i=1;i<=stages;i++) book.add_achievements(award(MonsterBookManager.criteriaIdToAchievementId(id,i)));
        }
        for(int id:ids) {
            check(book.get_progress(id).getCurrentQuantity()==100L+id);
            for(int i=1;i<=stages;i++) {
                int a=MonsterBookManager.criteriaIdToAchievementId(id,i);
                check(book.get_achievement(a).get_completed_time()==1700000000L+a);
            }
        }
        byte[] body=book.save();
        sha.update(body);
        var restored=UserMonsterBook.load(body);
        check(Arrays.equals(body,restored.save()));
        visited.clear();
        System.out.println("size "+label+" entries="+ids.size()+" stages="+stages+" bytes="+footprint(restored)+" objects="+visited.size());
        check(Arrays.equals(book.resetProgress(),ids.stream().mapToInt(Integer::intValue).distinct().sorted().toArray()));
        check(Arrays.equals(restored.resetProgress(),ids.stream().mapToInt(Integer::intValue).distinct().sorted().toArray()));
        check(Arrays.equals(book.save(),restored.save()));
    }
    static void randomChecks() {
        var book=UserMonsterBook.newInstance();
        book.set_object_id(501);
        book.set_decks_version(1000);
        var keys=new TreeSet<Integer>();
        var random=new Random(11037L);
        int[] edge={0,1,2,62,63,64,65,126,127,128,129,-1,-2,-63,-64,-65,Integer.MIN_VALUE,Integer.MAX_VALUE};
        for (int i=0;i<5000;i++) {
            int id=i<edge.length?edge[i]: i%5==0 ? random.nextInt() : random.nextInt(4096)-2048;
            check((book.get_progress(id)==null)==keys.add(id));
            var p=progress(id,i);
            var a=award(id);
            book.add_progresses(p);
            book.add_achievements(a);
            check(book.get_progress(id)==p && book.get_achievement(id)==a);
        }
        byte[] before=book.save();
        sha.update(before);
        check(Arrays.equals(before,UserMonsterBook.load(before).save()));
        check(Arrays.equals(book.resetProgress(),keys.stream().mapToInt(Integer::intValue).toArray()));
        book.dispose();
    }
    static void mergeChecks(List<Integer> ids) {
        var source=UserMonsterBook.newInstance();
        var saved=UserMonsterBook.newInstance();
        saved.set_object_id(11);
        source.set_object_id(11);
        source.MarkSnapshotAdmitted();
        for(int id:ids) {
            source.add_progresses(progress(id,id));
            source.add_achievements(award(id));
            if((id&1)==0) saved.add_progresses(progress(id,id+1));
        }
        var update=source._PrepareUpdateMonsterBookDB(false);
        check(update.changesOnly());
        sha.update(update.body());
        var changes=UserMonsterBook.load(update.body());
        check(saved.MergeChangedCards(changes));
        check(!saved.MergeChangedCards(changes));
        for(int id:ids) check(saved.get_progress(id).getCurrentQuantity()==id+1-(id&1));
        sha.update(saved.save());
        source.MarkSnapshotAdmitted();
        source.add_progresses(progress(ids.getFirst(),0));
        check(!source._PrepareUpdateMonsterBookDB(false).changesOnly());
    }
    public static void main(String[] args) throws Exception {
        sha=MessageDigest.getInstance("SHA-256");
        var ids=new ArrayList<Integer>();
        try(var lines=Files.lines(Path.of(args[0],"script/definitions/mbook_information.tsv"))) {
            lines.skip(3).forEach(line -> ids.add(Integer.parseInt(line.split("\t",2)[0])));
        }
        check(ids.size()==637);
        Collections.shuffle(ids,new Random(1234L));
        for(int count:new int[]{0,1,5,10,30,100,300,637}) {
            snapshot("mixed",ids.subList(0,count),1);
        }
        snapshot("progress",ids,0);
        snapshot("complete",ids,3);
        randomChecks();
        mergeChecks(ids);
        System.out.println("PASS catalog=637 mixed insertions=5000 full, delta, merge, replay, reset SHA256="+HexFormat.of().formatHex(sha.digest()));
    }
}
