import java.nio.file.Path;
import java.lang.reflect.Modifier;
import java.util.Objects;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CNPCClassConst;

/** Keep the compatibility labels literal. Run unchanged on both builds. */
public final class ActorFactoryCheck {
    private static boolean migrated;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static void expect(Object actor, String type, String label) {
        String actual = actor == null ? "null" : actor.getClass().getSimpleName();
        check(Objects.equals(actual,type),label+" expected "+type+", got "+actual);
    }
    private static void exercise(CNPCClassConst template, String type, boolean direct) {
        String label = template.getImpl();
        expect(CObjectDB.CreateNPC(template),type,label);
        if (direct) {
            expect(CObjectDB.DirectNPCConstructor(template).get(),type,"direct "+label);
        } else {
            try {
                CObjectDB.DirectNPCConstructor(template);
                throw new AssertionError("accepted direct "+label);
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().endsWith(String.valueOf(label)),label);
            }
        }
    }
    private static void row(String label, String type, boolean direct) {
        var template = CObjectDB.GetNPC(50000063).clone();
        template.setImpl(label);
        check(template.getCreationType()==CObjectDB.ResolveNPCType(label), label);
        exercise(template,type,direct);
    }
    private static void aliases(String oldType, String nextType, String legacy) {
        String type = migrated ? nextType : oldType;
        row(oldType,type,true);
        row(legacy,type,true);
        row(legacy+"Instance",type,false);
        // Before migration these future spellings were unknown to the factory.
        row(nextType,migrated ? type : "CMonster",migrated);
    }
    public static void main(String[] args) throws Exception {
        var defs=Path.of(args[0],"script","definitions").toAbsolutePath();
        System.setProperty("rkern.definition.npc",defs.resolve("npc.tsv").toString());
        System.setProperty("rkern.definition.npc_born",defs.resolve("npc_born.tsv").toString());
        var base=CObjectDB.class.getMethod("CreateNPC",int.class).getReturnType();
        String pkg=base.getPackageName()+".";
        migrated=base.getClassLoader().getResource(pkg.replace('.','/')+"CControlTower.class")!=null;
        String pet=migrated ? "CPet":"CCompanion";
        var petType=Class.forName(pkg+pet,false,base.getClassLoader());
        check(base.isAssignableFrom(petType) && Modifier.isPrivate(petType.getDeclaredConstructor().getModifiers()),pet);
        System.out.println("BUILD "+(migrated?"new":"old")+" owner-only "+petType.getName());
        aliases("CTower","CControlTower","L1Tower");
        aliases("CSignboard","CSignBoard","L1Signboard");
        aliases("CNpcCashShop","CNPCCashShop","L1NpcCashShop");
        String messenger=migrated?"CMessenger":"MessengerInstance";
        row("CMessenger",messenger,true);
        row("Messenger",messenger,true);
        row("MessengerInstance",messenger,false);
        for (String label : new String[]{"CPet","CCompanion","L1Companion","L1CompanionInstance","L1Pet","L1PetInstance"}) {
            check(CObjectDB.ResolveNPCType(label)<0,label);
            row(label,"null",false);
        }
        for (String label : new String[]{"CMJMessenger","MJMessenger","MJMessengerInstance","CMJTower","CMJRaidPoison","NotAnNPC"}) {
            row(label,"CMonster",false);
        }
        int towers=0, signs=0, messages=0;
        try (var rows=CDefinitionScript.open("npc")) {
            while (rows.next()) {
                int id=rows.getInt("npcid");
                String impl=rows.getString("impl");
                String type;
                boolean direct=true;
                if (id==50000063 || id==50000064) {
                    check("CMJMessenger".equals(impl),"changed impl "+id);
                    type="CMonster"; direct=false; messages++;
                } else if ("CTower".equals(impl) || "CControlTower".equals(impl)) {
                    type=migrated?"CControlTower":"CTower"; towers++;
                } else if ("CSignboard".equals(impl) || "CSignBoard".equals(impl)) {
                    type=migrated?"CSignBoard":"CSignboard"; signs++;
                } else continue;
                exercise(CObjectDB.GetNPC(id),type,direct);
                expect(CObjectDB.CreateNPC(id),type,"by ID "+id);
            }
        }
        check(towers==8 && signs==17 && messages==2,"real NPC counts");
        System.out.println("PASS aliases=27 regular and direct creation, rejection, owner-only pet, unknown fallback");
        System.out.println("PASS NPC templates and ID lookup towers=8 signs=17 CMJMessenger=2 original monster fallback");
    }
}
