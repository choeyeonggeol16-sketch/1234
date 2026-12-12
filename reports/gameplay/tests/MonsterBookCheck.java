package l1j.server.server.model.monsterbook;

import java.lang.reflect.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.util.*;
import java.util.logging.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.item.CDefinitionScript;

public final class MonsterBookCheck {
    static final Path OUT = Path.of(".");
    static final String DEF = "rkern.definition.mbook_";
    static final String INFO = DEF+"information", EXP = DEF+"reward_info", ITEM = DEF+"reward_items";
    static String run;
    static boolean baseline;
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static Object field(Object object, String name) throws Exception {
        var f=object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }
    static Object thresholds(MonsterBookCard card) throws Exception {
        return field(card,baseline ? "bookSteps":"trophyTable");
    }
    static void verifyCard(MonsterBookCard card, CDefinitionScript.Rows rs) throws Exception {
        check(card.getCriteriaId()==rs.getInt("criteria_id"), "card id");
        check(card.getNpcId()==rs.getInt("npc_id") && Objects.equals(card.getNpcName(),rs.getString("npc_name")), "npc");
        check(card.getWeekDifficulty()==rs.getInt("week_difficulty") && card.getWeekCompletedCount()==rs.getInt("week_completed_count"), "weekly");
        check(card.getTeleportX()==rs.getInt("tel_x") && card.getTeleportY()==rs.getInt("tel_y")
            && card.getTeleportMapId()==rs.getShort("tel_mapId"),"teleport");
        check((int)field(card,"teleport_need_item_id")==rs.getInt("tel_need_item_id")
            && (int)field(card,"teleport_need_item_amount")==rs.getInt("tel_need_item_amount"),"cost");
        int[] values={rs.getInt("book_step_first"),rs.getInt("book_step_second"),rs.getInt("book_step_third")};
        for (int level=0;level<3;level++) {
            check(card.getBookStep(level)==values[level],"threshold");
            int achievementId=card.getAchievementId()+level;
            check(MonsterBookManager.criteriaIdToAchievementId(card.getCriteriaId(),level+1)==achievementId &&
                MonsterBookManager.achievementIdToCriteriaId(achievementId)==card.getCriteriaId() &&
                MonsterBookManager.achievementIdToAchievementLevel(achievementId)==level+1,"achievement conversion");
        }
    }
    static void userCard(MonsterBookCard card) {
        var p=UserCard.newInstance(card);
        for (int level=0;level<3;level++) {
            long goal=card.getBookStep(level);
            for (long start:new long[]{0,goal-2,goal-1,goal,goal+1,Long.MAX_VALUE}) {
                p.setProgress(card.getCriteriaId(),start);
                boolean complete=p.onUpdateIsComplete(card);
                check(complete==(start==goal-1) && p.getCurrentQuantity()==(start>=goal?start:start+1),"boundary");
            }
            p.increase_current_achievement_level();
        }
        for (int level:new int[]{-1,3,4,Integer.MAX_VALUE}) {
            p.set_current_ahcievement_level(level);
            p.setProgress(card.getCriteriaId(),0);
            check(!p.onUpdateIsComplete(card) && p.getCurrentQuantity()==0,"bad level");
            try { card.getBookStep(level); throw new AssertionError("invalid index"); }
            catch (ArrayIndexOutOfBoundsException expected) {}
        }
        check(!UserCard.newInstance().onUpdateIsComplete(card) && !p.onUpdateIsComplete(null),"absent progress");
    }
    static void snapshot(UserMonsterBook book,int level) throws Exception {
        byte[] bytes=book.save();
        check(Arrays.equals(bytes,UserMonsterBook.load(bytes).save()),"save round trip");
        Files.write(OUT.resolve(run+"-"+level+".bin"),bytes);
        System.out.println("level="+level+" encoded="+bytes.length+" sha256="+HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(bytes)));
    }
    static void progression(List<MonsterBookCard> cards, Set<Integer> npcIds) throws Exception {
        CompanionClassInfo.do_load();
        MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=true;
        var pc=new L1PcInstance(); pc.setId(70123);
        var book=UserMonsterBook.newInstance(); book.set_object_id(pc.getId());
        pc.SetMonsterBook(book);
        for (int level=0;level<3;level++) {
            for (var card:cards) {
                if (level==0) book.add_progresses(UserCard.newInstance(card));
                var p=book.get_progress(card.getCriteriaId());
                check(p.get_current_ahcievement_level()==level,"level before");
                p.setProgress(card.getCriteriaId(),card.getBookStep(level)-1L);
                check(book.BeginReward(pc,card,card.getAchievementId()+level)!=null,"early reward");
            }
            for (int npc:npcIds) {
                book.IncrementMonsterCardKillCount(pc,npc);
                book.IncrementMonsterCardKillCount(pc,npc);
            }
            for (var card:cards) {
                int id=card.getCriteriaId(), achievement=card.getAchievementId()+level;
                var p=book.get_progress(id);
                check(p.getCurrentQuantity()==card.getBookStep(level),"saturation");
                var completed=book.get_achievement(achievement);
                check(completed!=null && !completed.get_get_reward(),"completion");
                completed.set_completed_time(1700000000L+achievement);
                check(book.BeginReward(pc,card,achievement)==null && book.HasPendingReward(),"admission");
                check(book.BeginReward(pc,card,achievement)!=null,"pending");
                book.CancelReward(achievement);
                check(book.BeginReward(pc,card,achievement)==null,"retry");
                book.CompleteReward(pc,id,achievement,level);
                check(completed.get_get_reward() && p.get_current_ahcievement_level()==level+1
                        && !book.HasPendingReward() && book.BeginReward(pc,card,achievement)!=null, "finish");
            }
            snapshot(book,level);
        }
        var end=book.save();
        for (int npc:npcIds) book.IncrementMonsterCardKillCount(pc,npc);
        check(Arrays.equals(end,book.save()),"post completion");
        System.out.println("ordinary progress transitions="+3*cards.size()+" user-card boundary cases="+18*cards.size());
    }
    static void cards() throws Exception {
        var script=MonsterBookScript.getInstance();
        var cards=new ArrayList<MonsterBookCard>();
        Map<Integer,List<MonsterBookCard>> npc=new LinkedHashMap<>(), week=new HashMap<>();
        var tables=Collections.newSetFromMap(new IdentityHashMap<>());
        var patterns=new HashSet<List<Integer>>();
        try (var rs=CDefinitionScript.open("mbook_information")) {
            ResultSet sql=(ResultSet)Proxy.newProxyInstance(MonsterBookCheck.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},(obj,method,args)->switch(method.getName()) {
                    case "getInt" -> rs.getInt((String)args[0]);
                    case "getShort" -> rs.getShort((String)args[0]);
                    case "getString" -> rs.getString((String)args[0]);
                    default -> throw new UnsupportedOperationException(method.toString());
                });
            while (rs.next()) {
                var card=script.GetCard(rs.getInt("criteria_id"));
                verifyCard(card,rs);
                verifyCard(MonsterBookCard.newInstance(rs),rs);
                verifyCard(MonsterBookCard.newInstance(sql),rs);
                userCard(card);
                cards.add(card);
                npc.computeIfAbsent(card.getNpcId(),k->new ArrayList<>()).add(card);
                if (card.getWeekDifficulty()>=0 && card.getWeekDifficulty()<3)
                    week.computeIfAbsent(card.getWeekDifficulty(),k->new ArrayList<>()).add(card);
                tables.add(thresholds(card));
                patterns.add(List.of(card.getBookStep(0),card.getBookStep(1),card.getBookStep(2)));
            }
        }
        check(!cards.isEmpty() && tables.size()==(baseline?cards.size():patterns.size()),"sharing");
        for (var n:npc.entrySet()) check(script.GetCardsByNpcId(n.getKey()).equals(n.getValue()),"npc index");
        for (var w:week.entrySet()) {
            var mutable=script.createWeeks(w.getKey());
            check(mutable.equals(w.getValue()),"weekly order");
            mutable.clear();
            check(script.createWeeks(w.getKey()).equals(w.getValue()),"weekly snapshot");
        }
        check(script.GetCard(-1)==null && script.GetCardsByNpcId(-1).isEmpty() && script.createWeeks(-1).isEmpty(),"unknown");
        System.out.println("cards="+cards.size()+" NPCs="+npc.size()+" shared NPCs="+npc.values().stream().filter(v->v.size()>1).count()+
            " weekly="+week.values().stream().mapToInt(List::size).sum()+" distinct threshold objects="+tables.size());
        progression(cards,npc.keySet());
        Path broken=OUT.resolve("broken.tsv");
        Files.writeString(broken,"@columns\tcriteria_id\n@keys\tcriteria_id\n1\n");
        System.setProperty(INFO,broken.toString());
        try { MonsterBookScript.reload(); throw new AssertionError("invalid cards"); }
        catch (IllegalStateException expected) {}
        finally {System.clearProperty(INFO);}
        check(MonsterBookScript.getInstance()==script,"card reload atomic");
        MonsterBookScript.reload();
        var next=MonsterBookScript.getInstance();
        check(next!=script && !tables.contains(thresholds(next.GetCard(cards.getFirst().getCriteriaId()))),"independent generation");
        System.out.println("failed card reload keeps old script; valid reload has independent thresholds");
    }
    static List<?> rewardsAt(MonsterBookRewardDB db,int level) throws Exception {
        if (baseline) return (List<?>)((Map<?,?>)field(db,"_rewards")).get(level+1);
        Object rewards=field(db,"rewards");
        var method=rewards.getClass().getDeclaredMethod("forLevel",int.class); method.setAccessible(true);
        return (List<?>)method.invoke(rewards,level);
    }
    static String rewards(MonsterBookRewardDB db) throws Exception {
        StringJoiner groups=new StringJoiner(";");
        for (int level=0;level<3;level++) {
            StringJoiner values=new StringJoiner(",");
            for (Object row:rewardsAt(db,level)) {
                check(((MonsterBookReward)row).getGrade()==level+1,"reward grade");
                if (row instanceof MonsterBookExpReward exp) values.add("exp="+exp.getExp());
                else if (row instanceof MonsterBookItemReward item) values.add(item.getItemId()+"x"+item.getAmount());
                else throw new AssertionError("reward type");
            }
            groups.add("grade"+(level+1)+":"+values);
        }
        return groups.toString();
    }
    static void rewardDefinitions() throws Exception {
        var old=MonsterBookRewardDB.getInstance();
        var defaults=rewards(old);
        System.out.println("rewards "+defaults);
        Path items=OUT.resolve("items.tsv"),exp=OUT.resolve("exp.tsv");
        Files.writeString(exp,"@columns\treward_grade\treward_exp\n@keys\treward_grade\n2\t456\n1\t123\n");
        Files.writeString(items,"@columns\treward_grade\treward_item_id\treward_amount\n@keys\treward_grade\treward_item_id\n2\t708\t8\n2\t800112\t7\n");
        System.setProperty(EXP,exp.toString());
        System.setProperty(ITEM,items.toString());
        MonsterBookRewardDB.reload();
        var current=MonsterBookRewardDB.getInstance();
        var custom=rewards(current);
        check(custom.equals("grade1:exp=123;grade2:exp=456,708x8,800112x7;grade3:"),"custom reward order");
        check(rewards(old).equals(defaults),"old generation retained");
        var outstanding=rewardsAt(old,0);
        old.dispose();
        check(current==MonsterBookRewardDB.getInstance(),"dispose stale generation");
        check(outstanding.isEmpty()==baseline,"outstanding reward snapshot");
        System.out.println("old reward list size after dispose="+outstanding.size());
        Files.writeString(items,"@columns\treward_grade\treward_item_id\treward_amount\n@keys\n4\t708\t1\n");
        try { MonsterBookRewardDB.reload(); throw new AssertionError("invalid reward"); }
        catch (IllegalStateException expected) {}
        finally { System.clearProperty(EXP); System.clearProperty(ITEM); }
        check(current==MonsterBookRewardDB.getInstance() && rewards(current).equals(custom),"failed reward reload");
        MonsterBookRewardDB.reload();
        check(rewards(MonsterBookRewardDB.getInstance()).equals(defaults),"restore defaults");
        Files.writeString(OUT.resolve(run+"-rewards.txt"),defaults+"\n"+custom+"\n");
        System.out.println("custom order, empty grade, failed reward reload and restored defaults OK");
    }
    public static void main(String[] args) throws Exception {
        run=args[0]; baseline=run.equals("before");
        cards();
        rewardDefinitions();
    }
}
