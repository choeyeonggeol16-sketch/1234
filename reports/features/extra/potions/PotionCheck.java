package l1j.server.server.model.item.function;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.skill.CSkillId;
import java.util.*;
import java.util.logging.*;
import static test.Trace.*;

public final class PotionCheck {
    static class PC extends User {
        int restriction;
        boolean paralyzed;
        @Override public boolean isParalyzed(){return paralyzed;}
        @Override public boolean isSleeped(){return false;}
        @Override public boolean isDead(){return false;}
        @Override public short getMapId(){return 13005;}
        @Override public boolean hasSkillEffect(int id) {
            if(id==CSkillId.쉐도우제약 || id==CSkillId.버닝샷)log.add("check:"+id);
            return id==restriction;
        }
        @Override public void setSkillEffect(int id,int time){log.add("effect:"+id+":"+time);}
        @Override public void applySkillModifierFromOwner(int id,long val){log.add("modifier:"+id+":"+val);}
        @Override public int getSkillEffectTimeSec(int id){return 7;}
        @Override public int getHasteItemEquipped(){return 1;}
    }
    static int tests;
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what+" "+log);}
    static void print(String label) {System.out.println(++tests+" "+label+" "+log);log.clear();}
    static void potion(int n,PC p) {
        switch(n) {
            case 0 -> ManaPotionEffects.useBluePotion(p,40015);
            case 1 -> ManaPotionEffects.useWisdomPotion(p,40016);
            case 2 -> MovementPotionEffects.useGreenPotion(p,40013);
            case 3 -> MovementPotionEffects.useBravePotion(p,40014);
            case 4 -> MovementPotionEffects.useFruit(p,713);
            case 5 -> ProtectivePotionEffects.useBlessOfEva(p,40032);
            case 6 -> ProtectivePotionEffects.useBlindPotion(p);
        }
    }
    static void potions(PC p) {
        Logger root=Logger.getLogger("");
        for(Handler h:root.getHandlers())root.removeHandler(h);
        root.addHandler(new Handler() {
            public void publish(LogRecord rec) {
                if(rec.getLoggerName().endsWith("PotionEffects"))
                    log.add("warning:"+rec.getLoggerName()+":"+rec.getMessage()+":"+rec.getThrown().getClass().getSimpleName());
            }
            public void flush(){}
            public void close(){}
        });
        int[] sounds={190,750,191,751,7110,190};
        for(boolean muted:new boolean[]{false,true}) {
            p.restriction=muted?CSkillId.DECAY_POTION:-1;
            for(boolean failed:new boolean[]{false,true}) {
                fail=failed;
                for(int n=0;n<7;n++) {
                    potion(n,p);
                    if(muted)check(log.get(0).equals("message:698") && log.size()==(failed?2:1),"decay");
                    else if(n<6) {
                        int i=log.indexOf("sound:99:"+sounds[n]);
                        int j=log.indexOf("broadcast:99:"+sounds[n]);
                        check(i>=0 && j>i,"delivery order");
                    }
                    check(failed==log.stream().anyMatch(s->s.startsWith("warning:")),"warning");
                    print("potion "+n+" restricted="+muted+" failed="+failed);
                }
            }
        }
        fail=false;p.restriction=-1;
    }
    static void flutes(PC p,CItem item) {
        var use=new ItemActionContext(null,p,item,30,0,0,0,"",0);
        check(PetAndSummonItems.handlePlayRaceFlute(use)==ItemActionResult.STOP,"race flute");
        check(PetAndSummonItems.handleSpecialFlute(use)==ItemActionResult.STOP,"special flute");
        check(log.size()==2 && log.get(0).equals(log.get(1)) && log.get(0).contains("구형 펫"),"notices");print("flutes");
    }
    static void towers(PC pc,CItem item) {
        for(int skill:new int[]{CSkillId.쉐도우제약,CSkillId.버닝샷,-1}) {
            pc.restriction=skill;
            boolean blocked=skill!=-1;
            int probes=skill==CSkillId.쉐도우제약?1:2;
            check(!DominationTowerReturnHandler.getInstance().handleReturn(pc,item),"unexpected return");
            check(log.size()==probes+1 && log.getLast().startsWith(blocked?"unlock:":"text:"),"tower predicate");
            print("domination "+skill);
            OmanAmuletHandler.getInstance().clickItem(pc,0);
            check(log.size()>=probes && log.getLast().startsWith("unlock:")==blocked,"amulet predicate");print("amulet "+skill);
        }
        pc.paralyzed=true;
        OmanAmuletHandler.getInstance().clickItem(pc,830012);
        check(!DominationTowerReturnHandler.getInstance().handleReturn(pc,null) && log.isEmpty(),"prechecks");print("prechecks");
    }
    public static void main(String[] args) {
        PC p=new PC();p.setId(99);
        CItem item=new CItem(CObjectDB.GetItem(40308),1);
        potions(p);flutes(p,item);towers(p,item);
        System.out.println("OK "+tests);
    }
}
