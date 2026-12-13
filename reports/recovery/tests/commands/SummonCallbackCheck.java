import l1j.server.server.model.CWorld;

public final class SummonCallbackCheck {
    static final boolean fixed=Boolean.getBoolean("rkern.recovery");
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        try {
            var pc=SummonRecoveryCheck.owner(835001);
            var a=new SummonCheck.Summon(pc);
            var b=new SummonCheck.Summon(pc);
            a.onFinalAction(pc,"stay");
            check(a.get_currentPetStatus()==3 && b.get_currentPetStatus()==3);
            b.onFinalAction(pc,"defensive");
            check(a.get_currentPetStatus()==2 && b.get_currentPetStatus()==2);
            a.onFinalAction(pc,"dismiss");
            SummonCheck.state(a,pc,false);
            SummonCheck.state(b,pc,true);
            boolean failed=false;
            try { a.onFinalAction(pc,"stay"); }
            catch(NullPointerException expected) { failed=true; }
            check(failed!=fixed && b.get_currentPetStatus()==2);
            System.out.println("OBSERVATION lateCommandException="+failed);
            var next=SummonRecoveryCheck.owner(835001);
            pc.getPetList().remove(b.getId());
            b.setMaster(next);
            next.addPet(b);
            b.onFinalAction(pc,"stay");
            System.out.println("OBSERVATION lateCommandChangedNewRoster="+(b.get_currentPetStatus()==3));
            check(b.get_currentPetStatus()==(fixed ? 2 : 3));
            b.onFinalAction(next,"alert");
            check(b.get_currentPetStatus()==5);
            b.onFinalAction(next,"dismiss");
            check(next.getPetList().isEmpty() && pc.getPetList().isEmpty());
            check(CWorld.getInstance().findObject(b.getId())==null);
            System.out.println("PASS active owner commands, stale callback and final dismissal");
        } catch(Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
