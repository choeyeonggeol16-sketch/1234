package l1j.server.server.model.network.core.cs.packet;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static cardtest.Trace.*;
import l1j.server.Config;
import l1j.server.server.Account;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.Card.CTransformCardDB;

public final class CardCheck {
    static class Acc extends Account {
        public int getTransformCard(int id){int v=super.getTransformCard(id);log("read "+id+" "+v);return v;}
    }
    static class Inv extends CUserInventory {
        Inv(Pc pc){super(pc);}
        public boolean HaveItemByClassId(int id,int count){log("have "+id+" "+count);return pc.has;}
    }
    static Pc pc;
    static Acc acc;
    static class Pc extends L1PcInstance {
        final Inv inv = new Inv(this);
        boolean busy,dead,inviz,gm,has;
        int sex,job,sprite,level;
        public Account getAccount(){return acc;}
        public CUserInventory getInventory(){ return inv==null?super.getInventory():inv; }
        public int getLevel(){return level;}
        public boolean isItemTransferBusy(){return busy;}
        public boolean isDead(){return dead;}
        public boolean isInvisble(){return inviz;}
        public boolean isGm(){return gm;}
        public byte get_sex(){return (byte)sex;}
        public int getCurrentSpriteId(){return sprite;}
        public boolean isCrown(){return job==0;}
        public boolean isKnight(){return job==1;}
        public boolean isElf(){return job==2;}
        public boolean isWizard(){return job==3;}
        public boolean isDarkelf(){return job==4;}
        public boolean isWarrior(){return job==5;}
        public boolean isDragonknight(){return job==6;}
        public boolean isBlackwizard(){return job==7;}
        public void sendPackets(String msg){log("string "+msg);}
    }
    static int cases,lists,receipts,transforms,sounds,random;
    static PrintStream out;
    static void init(int scenario, int first) {
        pc.job=scenario%9; pc.sex=scenario%2; pc.sprite=pc.sex==0 ? 21070 : 21066;
        pc.level=scenario==7 ? 47 : 48;
        pc.dead=scenario==3;pc.busy=scenario==4;pc.has=scenario!=5;pc.inviz=scenario==6;pc.gm=scenario==8;
        safe=scenario!=9; commit=scenario!=10; dice=24; draw=7;
        pc.영웅합성확률증가=pc.전설합성확률증가=pc.신화합성확률증가=true;
        Config.sole_possible=Config.myth_possible=scenario==11?1:0;
        for(int id=1;id<=301;id++) if(CTransformCardDB.slot(id)>=0){
            acc.setTransformCard(id,switch(scenario){case 0 -> 0;case 1 -> 1;case 12 -> id%6;case 13 -> id;default -> 3;});
        }
        int a=scenario==12?0:first;
        acc.setInfo_card_a(a); acc.setInfo_card_b(scenario==13?0:first+1);
        acc.setInfo_card_c(scenario==14?0:first+2);acc.setInfo_card_d(first+3);
    }
    static void invoke(String command) {
        events.clear();
        boolean used=NpcLocalCommands.dispatchLocalCommand(pc,command);
        log("used "+used+" "+acc.getInfo_card_a()+" "+acc.getInfo_card_b()+" "+acc.getInfo_card_c()+" "+acc.getInfo_card_d()
            +" "+pc.영웅합성확률증가+" "+pc.전설합성확률증가+" "+pc.신화합성확률증가);
        cases++;
        out.println(cases+" "+command+" "+events);
        for(String e:events){
            if(e.startsWith("list "))lists++;
            if(e.startsWith("receipt "))receipts++;
            if(e.startsWith("transform "))transforms++;
            if(e.startsWith("sound "))sounds++;
            if(e.startsWith("random "))random++;
        }
    }
    public static void main(String[] args)throws Exception {
        CWorld.getInstance();
        CompanionClassInfo.do_load();
        acc=new Acc();
        pc=new Pc();pc.setId(27);
        Config.hero_cost=100;Config.legend_cost=200;Config.myth_cost=300;
        Config.sole_per=Config.legend_per=Config.myth_per=50;
        Config.sole_per_potion=Config.legend_per_potion=Config.myth_per_potion=2;
        var commands=Files.readAllLines(Path.of("commands.txt.ref"));
        if(commands.size()!=242)throw new AssertionError();
        commands.addAll(List.of("neiyuilm","neiyuilt","neifirl","neifirmy","classmythm","neiherot","neilegendt",
            "neimytht","neitrees","neigetreem01","neigetreem02","neigetreem03","neigetreem04","neicolle","neicolle2",
            "rnalce1","rnalce00","rnalce001","rnalce+1","rnalce37","rnalce１２","rnllsce100","rnllsce135","rnllch3",
            "rnmysce212","xrnmysce211","rnmych5","rsnmyguide01","rsnmyguide00","rsnmyguide0","rsnmyguide33","rsnmyguide9x","nenormal00","nelowp1","nelowp19","none"));
        var md=MessageDigest.getInstance("SHA-256");
        try(var ps=new PrintStream(new DigestOutputStream(Files.newOutputStream(Path.of(args[0])),md))){
            out=ps;
            for(int s=0;s<15;s++)for(String command:commands){
                init(s,command.startsWith("rnll")?101:command.startsWith("rnmy")?201:1);
                invoke(command);
            }
            for(int job=0;job<9;job++)for(int sex=0;sex<=1;sex++)for(int alt=0;alt<=1;alt++)
                for(String command:new String[]{"classmythm","rnmyl01","rnlll15","rnmym01"}){
                    init(2,201);pc.job=job;pc.sex=sex;pc.sprite=alt==0 ? 0 : sex==0?21070:21066;
                    invoke(command);
                }
            int[] firsts={1,101,201};
            String[] paths={"rnlpolysh","rnllsh","rnmysh"};
            for(int g=0;g<3;g++){
                for(int sex=0;sex<2;sex++)for(int hit=0;hit<2;hit++){
                    int total=g==0?36:g==2 || hit==1 ?11:23;
                    for(int roll=0;roll<total;roll++){
                        init(8,firsts[g]);pc.sex=sex;draw=roll;dice=hit==1?51:52;invoke(paths[g]);
                    }
                }
                for(int id=0;id<=305;id++){
                    init(2,firsts[g]);acc.setInfo_card_a(id);invoke(paths[g]);
                }
            }
        }
        if(lists<100 || receipts<200 || transforms<100 || random<400)throw new AssertionError("coverage");
        System.out.printf("PASS cases=%d lists=%d receipts=%d transforms=%d sounds=%d draws=%d SHA256=%s%n",
            cases,lists,receipts,transforms,sounds,random,HexFormat.of().formatHex(md.digest()));
    }
}
