package l1j.server.server.datatables;

import static l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager.START_TICKET_ITEM_ID;

import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager;
import l1j.server.server.model.item.CDefinitionScript;

import l1j.server.server.model.item.EquipmentBaseOptions;
import l1j.server.server.model.item.drop.ItemDropStruct;
import l1j.server.server.templates.CNPCClassConst.DropDefinition;
import l1j.server.server.model.item.EtcItemBaseOptions;
import l1j.server.server.model.item.EquipmentBaseOptions.Field;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.TLongObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.map.hash.TLongObjectHashMap;
import java.lang.ref.WeakReference;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.model.inventory.CSetItem;
import l1j.server.server.model.Instance.CAuctionBoard;
import l1j.server.server.model.Instance.CBoard;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CCata;
import l1j.server.server.model.Instance.CCrown;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CDwarf;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CFieldObject;
import l1j.server.server.model.Instance.CFurniture;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CHousekeeper;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemFactory;
import l1j.server.server.model.Instance.CShopKeeper;
import l1j.server.server.model.Instance.CMobTrap;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.CDoppelganger;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.model.npc.CTripleArrowArcher;
import l1j.server.server.model.npc.ai.CClanHelpTable;
import l1j.server.server.model.Instance.CNPCCashShop;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.CPeople;
import l1j.server.server.model.Instance.CQuest;
import l1j.server.server.model.world.instance.raid.CRaidDoor;
import l1j.server.server.model.Instance.CRaidPortal;
import l1j.server.server.model.Instance.CRequest;
import l1j.server.server.model.Instance.CScarecrow;
import l1j.server.server.model.Instance.CSignBoard;
import l1j.server.server.model.npc.teleport.CTeleporter;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.CMessenger;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.item.search.template.TableFindItemFilter;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputItem;
import l1j.server.server.templates.CArmor;
import l1j.server.server.templates.CArmorSet;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.templates.CRaceTicket;
import l1j.server.server.templates.CWeapon;
import l1j.server.server.utils.eKind;

/**
 * Prototype and creation owner. Item IDs and NPC IDs are separate namespaces.
 * The existing SQL loaders are retained as the typed stores, not copied.
 * Live object identity and registration remain owned by CWorld/IdFactory.
 */
public final class CObjectDB {
    private static final Logger LOG = Logger.getLogger(CObjectDB.class.getName());

    private CObjectDB() {}

    // Independent lazy holders preserve the existing startup dependencies.
    private static final class Items {
        private static volatile ItemData current = new ItemData();
    }

    private static final class Npcs {
        private static volatile NpcData current = new NpcData();
    }

    private static final class Sets {
        private static volatile SetData current = loadInitialSets();

        private static SetData loadInitialSets() {
            try {
                return SetData.load(false);
            } catch (SQLException | RuntimeException failure) {
                LOG.log(Level.SEVERE, "Could not load armor_set on startup", failure);
                return new SetData(new CArmorSet[0], true);
            }
        }
    }

    private static final class RaceTickets {
        private static final ConcurrentHashMap<Integer, CRaceTicket> TEMPLATES = new ConcurrentHashMap<>();
    }

    public static void RegisterRaceTicket(CRaceTicket ticket) {
        if (RaceTickets.TEMPLATES.putIfAbsent(ticket.getItemId(), ticket) != null)
            throw new IllegalStateException("Duplicate race ticket template " + ticket.getItemId());
    }

    public static void RemoveRaceTicket(int id) {
        RaceTickets.TEMPLATES.remove(id);
    }

    public static ItemData LoadItem() {
        return Items.current;
    }

    public static NpcData LoadNPC() {
        return Npcs.current;
    }

    /** Load both drop tables as NPC prototype data, not on the death path. */
    public static void LoadNPCDropData() {
        if (!NpcDrops.loaded) NpcDrops.EnsureLoaded();
    }

    public static void ReloadNPCDropData() {
        NpcDrops.Load();
    }

    public static CNpcClassDropData BindNPCDropData(int classId) {
        return NpcDrops.Bind(classId);
    }

    public static DropDefinition GetNPCDropDefinition(int classId) {
        final CNPCClassConst npc = GetNPC(classId);
        if (npc != null) return npc.GetDropDefinition();
        LoadNPCDropData();
        return NpcDrops.GetDropDefinition(classId);
    }

    public static final class CNpcClassDropData {
        private final int classId;
        private volatile DropDefinition snapshot = DropDefinition.EMPTY;

        private CNpcClassDropData(int classId) { this.classId = classId; }
        public int GetClassId() { return classId; }
        public DropDefinition GetSnapshot() { return snapshot; }

        /** Direct class reference; load only on the pre-start fallback path. */
        public DropDefinition GetLoadedSnapshot() {
            if (!NpcDrops.loaded) NpcDrops.EnsureLoaded();
            return snapshot;
        }
    }

    // A dedicated lock preserves the previous loader's lock domain and allows
    // old and new templates of the same NPC ID to share reload publication.
    private static final class NpcDrops {
        private static final TIntObjectMap<CNpcClassDropData> classes = new TIntObjectHashMap<>(4096);
        private static volatile boolean loaded;

        private static synchronized void EnsureLoaded() {
            if (!loaded) Load();
        }

        private static synchronized CNpcClassDropData Bind(int classId) {
            CNpcClassDropData holder = classes.get(classId);
            if (holder == null) {
                holder = new CNpcClassDropData(classId);
                classes.put(classId, holder);
            }
            return holder;
        }

        // Only used while compiling one reload. List equality includes order and repeated entries.
        private record DropGroup(List<ItemDropStruct> items, ItemDropStruct adena) {
            DropDefinition compile() {
                return new DropDefinition(items.toArray(ItemDropStruct[]::new), adena);
            }
        }

        /** Complete both reads and compile every definition before publication.
         * A failed read/compile leaves all old definitions intact. No old map is cleared. */
        private static synchronized void Load() {
            final Map<ItemDropStruct, ItemDropStruct> records = new HashMap<>();
            final TIntObjectMap<ArrayList<ItemDropStruct>> normal = new TIntObjectHashMap<>(2048);
            final TIntObjectMap<ItemDropStruct> adena = new TIntObjectHashMap<>(1024);
            try {
                try (var rs = CDefinitionScript.open("droplist")) {
                    while (rs.next()) {
                        final int id = rs.getInt("mobId");
                        ArrayList<ItemDropStruct> rows = normal.get(id);
                        if (rows == null) {
                            rows = new ArrayList<>(8);
                            normal.put(id, rows);
                        }
                        rows.add(ReadDrop(rs, records));
                    }
                }
                try (var rs = CDefinitionScript.open("droplist_adena")) {
                    while (rs.next()) adena.put(rs.getInt("mobId"), ReadDrop(rs, records));
                }
            } catch (Exception failure) {
                DatabaseFactory.logOperationFailure(CObjectDB.class, "Load", failure);
                throw new IllegalStateException("NPC drop reload failed; previous definitions retained", failure);
            }

            // The per-mob lists are complete and no longer mutated. Neither lookup table is retained.
            final Map<DropGroup, DropDefinition> shared = new HashMap<>();
            final TIntObjectMap<DropDefinition> next = new TIntObjectHashMap<>(Math.max(16, normal.size() + adena.size()));
            for (int id : normal.keys()) {
                DropGroup group = new DropGroup(normal.get(id), adena.get(id));
                next.put(id, shared.computeIfAbsent(group, DropGroup::compile));
            }
            for (int id : adena.keys()) {
                if (next.containsKey(id)) continue;
                DropGroup group = new DropGroup(List.of(), adena.get(id));
                next.put(id, shared.computeIfAbsent(group, DropGroup::compile));
            }
            // Allocate any new holders before replacing a published definition.
            for (int id : next.keys()) Bind(id);
            for (int id : classes.keys()) {
                final DropDefinition definition = next.get(id);
                classes.get(id).snapshot = definition == null ? DropDefinition.EMPTY : definition;
            }
            loaded = true;
        }

        private static ItemDropStruct ReadDrop(CDefinitionScript.Rows rs,
                Map<ItemDropStruct, ItemDropStruct> records) throws SQLException {
            ItemDropStruct row = new ItemDropStruct(rs.getInt("itemId"), rs.getInt("min"),
                    rs.getInt("max"), rs.getInt("chance"));
            ItemDropStruct previous = records.putIfAbsent(row, row);
            return previous == null ? row : previous;
        }

        private static synchronized DropDefinition GetDropDefinition(int npcId) {
            final CNpcClassDropData holder = classes.get(npcId);
            return holder == null ? DropDefinition.EMPTY : holder.GetSnapshot();
        }
    }

    public static SetData LoadSetItem() {
        return Sets.current;
    }

    public static void PostLoad() {
        CSetItem.PostLoad();
    }

    // Publish one completed loader generation; do not mutate an older reader's
    // set list. The item generation is published only after equipment validation.
    public static synchronized void ReloadItem() {
        Items.current = new ItemData();
    }

    public static synchronized void ReloadNPC() {
        Npcs.current = new NpcData();
    }

    public static synchronized boolean ReloadSetItem() {
        try {
            Sets.current = SetData.load(true);
            return true;
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Keeping the previous armor_set generation", failure);
            return false;
        }
    }

    public static CItemConstInfo GetItem(int classId) {
        return LoadItem().getTemplate(classId);
    }

    public static CNPCClassConst GetNPC(int classId) {
        return LoadNPC().getTemplate(classId);
    }

    public static CItem CreateItem(int classId) {
        return CreateItem(classId, true);
    }

    public static CItem CreateItem(int classId, boolean identified) {
        return CreateItem(GetItem(classId), identified);
    }

    public static CItem CreateItem(CItemConstInfo template, boolean identified) {
        return CreateItem(template, true, identified);
    }

    public static CItem CreateItem(CItemConstInfo template) {
        // Legacy template/name overloads leave the instance's default unchanged.
        return CreateItem(template, false, false);
    }

    private static CItem CreateItem(CItemConstInfo template, boolean setIdentified, boolean identified) {
        if (template == null) return null;
        CItem item = CItemFactory.Add(IdFactory.getInstance().nextId(), template);
        item.setBless(template.getBless());
        if (setIdentified) item.setIdentified(identified);
        CWorld.getInstance().storeObject(item);
        return item;
    }

    // Resolve once when the prototype's implementation is assigned. The
    // spawn path uses only the primitive discriminator, including clones.
    private static final int NPC_UNSET = 0;
    private static final int NPC_CONTEXT_REQUIRED = -1;
    private static final int NPC_MONSTER = 1;
    private static final int NPC_SHOPKEEPER = 2;
    private static final int NPC_BASE = 3;
    private static final int NPC_TELEPORTER = 4;
    private static final int NPC_HOUSEKEEPER = 5;
    private static final int NPC_FIELDOBJECT = 6;
    private static final int NPC_GUARD = 7;
    private static final int NPC_EFFECT = 8;
    private static final int NPC_MERCHANT = 9;
    private static final int NPC_DWARF = 10;
    private static final int NPC_CASTLEGUARD = 11;
    private static final int NPC_PEOPLE = 12;
    private static final int NPC_DOOR = 13;
    private static final int NPC_BOARD = 14;
    private static final int NPC_FURNITURE = 15;
    private static final int NPC_SIGNBOARD = 16;
    private static final int NPC_SCARECROW = 17;
    private static final int NPC_TOWER = 18;
    private static final int NPC_QUEST = 19;
    private static final int NPC_CATA = 20;
    private static final int NPC_GUARDIAN = 21;
    private static final int NPC_RAIDPORTAL = 22;
    private static final int NPC_RAIDDOOR = 23;
    private static final int NPC_CROWN = 24;
    private static final int NPC_AUCTIONBOARD = 25;
    private static final int NPC_REQUEST = 27;
    private static final int NPC_NPCCASHSHOP = 28;
    private static final int NPC_MOBTRAP = 29;
    private static final int NPC_MESSENGER = 30;
    private static final int NPC_DOPPELGANGER = 31;

    public static int ResolveNPCType(String impl) {
        if (impl == null) return NPC_UNSET;
        return switch (impl) {
            case "CMonster", "L1Monster", "L1MonsterInstance" -> NPC_MONSTER;
            case "CDoppelganger", "L1Doppelganger", "L1DoppelgangerInstance" -> NPC_DOPPELGANGER;
            case "CShopKeeper", "L1Merchant", "L1MerchantInstance" -> NPC_SHOPKEEPER;
            case "CNPC", "L1Npc", "L1NpcInstance" -> NPC_BASE;
            case "CTeleporter", "L1Teleporter", "L1TeleporterInstance" -> NPC_TELEPORTER;
            case "CHousekeeper", "L1Housekeeper", "L1HousekeeperInstance" -> NPC_HOUSEKEEPER;
            case "CFieldObject", "L1FieldObject", "L1FieldObjectInstance" -> NPC_FIELDOBJECT;
            case "CGuard", "L1Guard", "L1GuardInstance" -> NPC_GUARD;
            case "CEffect", "L1Effect", "L1EffectInstance" -> NPC_EFFECT;
            case "CMerchant", "L1NpcShop", "L1NpcShopInstance" -> NPC_MERCHANT;
            case "CDwarf", "L1Dwarf", "L1DwarfInstance" -> NPC_DWARF;
            case "CCastleGuard", "L1CastleGuard", "L1CastleGuardInstance" -> NPC_CASTLEGUARD;
            case "CPeople", "L1People", "L1PeopleInstance" -> NPC_PEOPLE;
            case "CDoor", "L1Door", "L1DoorInstance" -> NPC_DOOR;
            case "CBoard", "L1Board", "L1BoardInstance" -> NPC_BOARD;
            case "CFurniture", "L1Furniture", "L1FurnitureInstance" -> NPC_FURNITURE;
            case "CSignBoard", "CSignboard", "L1Signboard", "L1SignboardInstance" -> NPC_SIGNBOARD;
            case "CScarecrow", "L1Scarecrow", "L1ScarecrowInstance" -> NPC_SCARECROW;
            case "CControlTower", "CTower", "L1Tower", "L1TowerInstance" -> NPC_TOWER;
            case "CQuest", "L1Quest", "L1QuestInstance" -> NPC_QUEST;
            case "CCata", "L1Cata", "L1CataInstance" -> NPC_CATA;
            case "CGuardian", "L1Guardian", "L1GuardianInstance" -> NPC_GUARDIAN;
            case "CRaidPortal", "L1RaidPortal", "L1RaidPortalInstance" -> NPC_RAIDPORTAL;
            case "CRaidDoor", "L1RaidDoor", "L1RaidDoorInstance" -> NPC_RAIDDOOR;
            case "CCrown", "L1Crown", "L1CrownInstance" -> NPC_CROWN;
            case "CAuctionBoard", "L1AuctionBoard", "L1AuctionBoardInstance" -> NPC_AUCTIONBOARD;
            case "CRequest", "L1Request", "L1RequestInstance" -> NPC_REQUEST;
            case "CNPCCashShop", "CNpcCashShop", "L1NpcCashShop", "L1NpcCashShopInstance" -> NPC_NPCCASHSHOP;
            case "CMobTrap", "L1MobTrap", "L1MobTrapInstance" -> NPC_MOBTRAP;
            case "CMessenger", "Messenger", "MessengerInstance" -> NPC_MESSENGER;
            // These prototypes need a separate owner or are retired.
            case "CPet", "L1Pet", "L1PetInstance",
                 "CTowerFromLfc", "L1TowerFromLfc", "L1TowerFromLfcInstance",
                 "CMagicDoll", "L1Doll", "L1DollInstance",
                 "CSupport", "L1Support", "L1SupportInstance",
                 "CSummon", "L1Summon", "L1SummonInstance",
                 "CCompanion", "L1Companion", "L1CompanionInstance",
                 "CFollower", "L1Follower", "L1FollowerInstance",
                 "CClanJoin", "L1ClanJoin", "L1ClanJoinInstance",
                 "CManager", "L1Manager", "L1ManagerInstance",
                 "CTrap", "L1Trap", "L1TrapInstance",
                 "User", "L1Pc", "L1PcInstance",
                 "CItem", "L1Item", "L1ItemInstance" -> NPC_CONTEXT_REQUIRED;
            // Unimplemented event templates and unknown legacy names retain the monster fallback.
            default -> NPC_MONSTER;
        };
    }

    public static boolean IsWarehouseNPC(CNPCClassConst template) {
        final String impl = template.getImpl();
        return "CDwarf".equalsIgnoreCase(impl) || "L1Dwarf".equalsIgnoreCase(impl);
    }

    public static boolean IsMonsterPrototype(CNPCClassConst template) {
        final String impl = template.getImpl();
        return "CMonster".equals(impl) || "L1Monster".equals(impl);
    }

    public static boolean CreatesMonster(CNPCClassConst template) {
        if (template == null) return false;
        final int type = template.getCreationType();
        return type == NPC_MONSTER || type == NPC_DOPPELGANGER;
    }

    public static CNPC CreateNPC(int classId) {
        return CreateNPC(GetNPC(classId));
    }

    public static CNPC CreateNPC(CNPCClassConst template) {
        if (template == null) return null;
        try {
            return constructNPC(template, template.getCreationType(), true);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            LOG.log(Level.SEVERE, "CreateNPC failed - npcId: " + template.get_npcId(), failure);
            return null;
        }
    }

    /**
     * Resolve the former single-argument display and wand constructors before
     * any item debit. A direct spawn does not apply the AI-specific monster
     * substitutions or turn unknown names into spawnable monsters.
     */
    public static java.util.function.Supplier<CNPC> DirectNPCConstructor(CNPCClassConst template) {
        final int type = template.getCreationType();
        final String impl = template.getImpl();
        if (impl == null || impl.endsWith("Instance") || switch (type) {
            case NPC_MONSTER -> !IsMonsterPrototype(template);
            case NPC_UNSET, NPC_CONTEXT_REQUIRED, NPC_DOPPELGANGER, NPC_TELEPORTER,
                    NPC_MERCHANT, NPC_DOOR, NPC_RAIDDOOR -> true;
            default -> false;
        }) throw new IllegalArgumentException("No direct NPC constructor for " + impl);
        return () -> constructNPC(template, type, false);
    }

    private static CNPC constructNPC(CNPCClassConst template, int type, boolean specialized) {
        return switch (type) {
            case NPC_MONSTER -> specialized ? createMonster(template) : new CMonster(template);
            case NPC_DOPPELGANGER -> new CDoppelganger(template);
            case NPC_SHOPKEEPER -> new CShopKeeper(template);
            case NPC_BASE -> new CNPC(template);
            case NPC_TELEPORTER -> new CTeleporter(template);
            case NPC_HOUSEKEEPER -> new CHousekeeper(template);
            case NPC_FIELDOBJECT -> new CFieldObject(template);
            case NPC_GUARD -> new CGuard(template);
            case NPC_EFFECT -> new CEffect(template);
            case NPC_MERCHANT -> new CMerchant(template);
            case NPC_DWARF -> new CDwarf(template);
            case NPC_CASTLEGUARD -> new CCastleGuard(template);
            case NPC_PEOPLE -> new CPeople(template);
            case NPC_DOOR -> new CDoor(template);
            case NPC_BOARD -> new CBoard(template);
            case NPC_FURNITURE -> new CFurniture(template);
            case NPC_SIGNBOARD -> new CSignBoard(template);
            case NPC_SCARECROW -> new CScarecrow(template);
            case NPC_TOWER -> new CControlTower(template);
            case NPC_QUEST -> new CQuest(template);
            case NPC_CATA -> new CCata(template);
            case NPC_GUARDIAN -> new CGuardian(template);
            case NPC_RAIDPORTAL -> new CRaidPortal(template);
            case NPC_RAIDDOOR -> new CRaidDoor(template);
            case NPC_CROWN -> new CCrown(template);
            case NPC_AUCTIONBOARD -> new CAuctionBoard(template);
            case NPC_REQUEST -> new CRequest(template);
            case NPC_NPCCASHSHOP -> new CNPCCashShop(template);
            case NPC_MOBTRAP -> new CMobTrap(template);
            case NPC_MESSENGER -> new CMessenger(template);
            case NPC_CONTEXT_REQUIRED, NPC_UNSET -> {
                LOG.log(Level.WARNING, "CreateNPC requires a specialized creation path: npcId="
                        + template.get_npcId() + ", impl=" + template.getImpl());
                yield null;
            }
            default -> throw new IllegalStateException("Invalid NPC creation type: " + template.getCreationType());
        };
    }

    private static CMonster createMonster(CNPCClassConst template) {
        if (template.is_doppel()
                && (IsMonsterPrototype(template) || "L1MonsterInstance".equals(template.getImpl()))) {
            return new CDoppelganger(template);
        }
        if (CTripleArrowArcher.supports(template.get_npcId())) {
            return new CTripleArrowArcher(template);
        }
        if (CIceMan.supports(template.get_npcId())) {
            return new CIceMan(template);
        }
        return new CMonster(template);
    }

    // Per-catalog live names. Restorable IDs belong to the session, not to one
    // catalog generation. Never hold this lock over SQL or inventory operations.
    private static final class CDogFightTickets {
        private static final class NamedTicket extends WeakReference<CEtcItem> {
            final CItemConstInfo base;
            final String name;
            boolean sold;

            NamedTicket(CItemConstInfo base, CEtcItem item) {
                super(item);
                this.base = base;
                name = item.getName();
            }
        }

        private final TIntObjectMap<NamedTicket> names = new TIntObjectHashMap<>();
        private final CEtcItem[] recent = new CEtcItem[128];

        synchronized void Register(CItemConstInfo template, CEtcItem ticket) {
            names.put(ticket.getItemId(), new NamedTicket(template, ticket));
        }

        // A delivery may finish just after the round was retired. In that case
        // restore its label, without altering a newer registration of the ID.
        synchronized void Update(CEtcItem ticket, boolean sold, CItemConstInfo base) {
            int id = ticket.getItemId();
            NamedTicket entry = names.get(id);
            if (entry != null && entry.get() != ticket) return;
            if (sold) {
                if (entry == null) {
                    if (base == null || !DogFightTicketIdManager.CanRestore(id)) return;
                    entry = new NamedTicket(base, ticket);
                    names.put(id, entry);
                }
                entry.sold = true;
            } else if (entry != null && !entry.sold) {
                names.remove(id);
            }
        }

        synchronized CEtcItem Find(int id, CItemConstInfo base) {
            NamedTicket entry = names.get(id);
            if (entry != null) {
                CEtcItem item = entry.get();
                if (item != null) return item;
                item = ItemData.CopyDogFightTicket(entry.base, id, entry.name);
                NamedTicket copy = new NamedTicket(entry.base, item);
                copy.sold = entry.sold;
                names.put(id, copy);
                return item;
            }
            if (base == null || !DogFightTicketIdManager.CanRestore(id)) return null;
            int slot = id & (recent.length - 1);
            CEtcItem ticket = recent[slot];
            if (ticket == null || ticket.getItemId() != id) {
                ticket = ItemData.CopyDogFightTicket(base, id, DogFightTicketIdManager.GetTicketName(id));
                recent[slot] = ticket;
            }
            return ticket;
        }
    }

    public static final class ItemData {
        private static final Logger _log = Logger.getLogger(ItemData.class.getName());
        private static final int CRAFT_INDEX_THRESHOLD = 32;
        private static final String EQUIPMENT_METADATA =
                "item_id, name, name_id, type, material, weight, invgfx, grdgfx, itemdesc_id, "
                + "use_royal, use_knight, use_elf, use_mage, use_darkelf, use_dragonknight, "
                + "use_blackwizard, use_warrior, bless, trade, cant_delete";

        private final CDogFightTickets dogFight = new CDogFightTickets();
        private volatile boolean legacyTickets;
        private TIntObjectMap<CItemConstInfo> _allTemplates;
        public final TIntObjectMap<CEtcItem> _etcitems;
        public final TIntObjectMap<CWeapon> _weapons;
        public final TIntObjectMap<CArmor> _armors;
        private final TIntObjectMap<List<CItemConstInfo>> descriptionItems;
        private final TIntObjectMap<TLongObjectMap<CItemConstInfo>> largeCraftGroups;
    	
        // Keep the first match in template traversal order. Only exact names with
        // multiple matches need a list. Space-insensitive lookups only use the first.
        private final Map<String, CItemConstInfo> firstByName = new HashMap<>();
        private final Map<String, CItemConstInfo> firstByCompactName = new HashMap<>();
        private final Map<String, List<CItemConstInfo>> duplicateNames = new HashMap<>();

        // Static catalog only. Resolve runtime race and arena tickets by ID.
        public TIntObjectMap<CItemConstInfo> getAllTemplates() {
    		return _allTemplates;
    	}

    	ItemData() {
            final EquipmentBaseOptions baseOptions = EquipmentBaseOptions.load();
            final CWeaponEnchantMagic.Catalog weaponTriggers = CWeaponEnchantMagic.loadCatalog();
            _etcitems = allEtcItem(EtcItemBaseOptions.load());
            _weapons = allWeapon(baseOptions, weaponTriggers);
            _armors = allArmor(baseOptions);
            descriptionItems = buildFastLookupTable();
            largeCraftGroups = buildCraftGroups(descriptionItems);
    	}

        private TIntObjectMap<CEtcItem> allEtcItem(EtcItemBaseOptions definitions) {
            TIntObjectMap<CEtcItem> result = new TIntObjectHashMap<CEtcItem>(3072);
            try (var rs = CDefinitionScript.open("etcitem")) {

    			while (rs.next()) {
                    CEtcItem item = new CEtcItem();
    				item.setItemId(rs.getInt("item_id"));
                    final EtcItemBaseOptions.Row options = definitions.requireRow(item.getItemId());
    				item.setName(rs.getString("name"));
    				item.setNameId(rs.getString("name_id"));
    				item.setType(parseEtcType(rs.getString("item_type")));
    				item.setUseType(parseUseType(rs.getString("use_type")));
    				item.setType2(0);
    				item.setMaterial(parseMaterial(rs.getString("material")));
    				item.setWeight(rs.getInt("weight"));
    				item.setGfxId(rs.getInt("invgfx"));
    				item.setGroundGfxId(rs.getInt("grdgfx"));
    				item.setItemDescId(rs.getInt("itemdesc_id"));
                    item.setMinLevel(options.minLevel());
                    item.setMaxLevel(options.maxLevel());
    				item.setBless(rs.getInt("bless"));
    				item.setTradable(rs.getInt("trade") == 0);
    				item.setCantDelete(rs.getInt("cant_delete") == 1);
                    item.setHitModifier(options.hit());
                    item.setDmgModifier(options.damage());
    				item.set_stackable(rs.getInt("stackable") == 1);
                    item.setMaxChargeCount(options.maxCharges());
    				item.set_locx(rs.getInt("locx"));
    				item.set_locy(rs.getInt("locy"));
    				item.set_mapid(rs.getShort("mapid"));
    				item.set_delayid(rs.getInt("delay_id"));
                    item.set_delaytime(options.delayTime());
    				item.set_delayEffect(rs.getInt("delay_effect"));
                    item.setFoodVolume(options.foodVolume());
    				item.setToBeSavedAtOnce(rs.getInt("save_at_once") == 1);
    				item.setEndedTimeMessage(rs.getBoolean("isEndedTimeMessage"));

    				if (Config.IS_VALIDITEMID) {
    					if (_weapons != null && _weapons.containsKey(item.getItemId()))
    						System.out.println(String.format("ETCITEM %d(%s)이 무기와 겹칩니다.", item.getItemId(), item.getName()));
    					if (_armors != null && _armors.containsKey(item.getItemId()))
    						System.out.println(String.format("ETCITEM %d(%s)이 방어구와 겹칩니다.", item.getItemId(), item.getName()));
    				}
    				result.put(item.getItemId(), item);
    			}
    		} catch (SQLException e) {
                throw new IllegalStateException("Cannot load ETC item metadata", e);
    		}
    		return result;
    	}

        private TIntObjectMap<CWeapon> allWeapon(EquipmentBaseOptions definitions, CWeaponEnchantMagic.Catalog triggers) {
            TIntObjectMap<CWeapon> result = new TIntObjectHashMap<CWeapon>(512);
            try (var rs = CDefinitionScript.open("weapon")) {

    			while (rs.next()) {
                    CWeapon weapon = new CWeapon();
    				weapon.setItemId(rs.getInt("item_id"));
                    final EquipmentBaseOptions.Row options = definitions.requireRow(true, weapon.getItemId());
    				weapon.setName(rs.getString("name"));
    				weapon.setNameId(rs.getString("name_id"));
                    final String weaponType = rs.getString("type");
                    final int type = parseWeaponType(weaponType);
                    weapon.setType(type);
                    if (type == 0) System.out.println("invalid item weapon Id " + weaponType);
                    weapon.setType1(WeaponMotion(type));
    				weapon.setType2(1);
    				weapon.setUseType(1);
    				weapon.setMaterial(parseMaterial(rs.getString("material")));
    				weapon.setWeight(rs.getInt("weight"));
    				weapon.setGfxId(rs.getInt("invgfx"));
    				weapon.setGroundGfxId(rs.getInt("grdgfx"));
    				weapon.setItemDescId(rs.getInt("itemdesc_id"));
                    weapon.setDmgSmall(options.integer(Field.dmg_small));
                    weapon.setDmgLarge(options.integer(Field.dmg_large));
                    weapon.set_safeenchant(options.integer(Field.safenchant));
    				weapon.setUseRoyal(rs.getInt("use_royal") != 0);
    				weapon.setUseKnight(rs.getInt("use_knight") != 0);
    				weapon.setUseElf(rs.getInt("use_elf") != 0);
    				weapon.setUseMage(rs.getInt("use_mage") != 0);
    				weapon.setUseDarkelf(rs.getInt("use_darkelf") != 0);
    				weapon.setUseDragonKnight(rs.getInt("use_dragonknight") != 0);
    				weapon.setUseBlackwizard(rs.getInt("use_blackwizard") != 0);
    				weapon.setUse전사(rs.getInt("use_warrior") != 0);
                    weapon.setHitModifier(options.integer(Field.hitmodifier));
                    weapon.setDmgModifier(options.integer(Field.dmgmodifier));
                    weapon.set_addstr(options.signedByte(Field.add_str));
                    weapon.set_adddex(options.signedByte(Field.add_dex));
                    weapon.set_addcon(options.signedByte(Field.add_con));
                    weapon.set_addint(options.signedByte(Field.add_int));
                    weapon.set_addwis(options.signedByte(Field.add_wis));
                    weapon.set_addcha(options.signedByte(Field.add_cha));
                    weapon.set_addhp(options.integer(Field.add_hp));
                    weapon.set_addmp(options.integer(Field.add_mp));
                    weapon.set_addhpr(options.integer(Field.add_hpr));
                    weapon.set_addmpr(options.integer(Field.add_mpr));
                    weapon.set_addsp(options.integer(Field.add_sp));
                    weapon.set_mdef(options.integer(Field.m_def));
                    weapon.setDoubleDmgChance(options.integer(Field.double_dmg_chance));
                    weapon.setEnchantDamagePerLevel(options.integer(Field.enchant_damage_per_level));
                    weapon.setMagicDmgModifier(options.integer(Field.magicdmgmodifier));
                    weapon.set_canbedmg(options.integer(Field.canbedmg));
                    weapon.setMinLevel(options.integer(Field.min_lvl));
                    weapon.setMaxLevel(options.integer(Field.max_lvl));
    				weapon.setBless(rs.getInt("bless"));
    				weapon.setTradable(rs.getInt("trade") == 0);
    				weapon.setCantDelete(rs.getInt("cant_delete") == 1);
                    weapon.setHasteItem(options.integer(Field.haste_item) != 0);
                    weapon.setMaxUseTime(options.integer(Field.max_use_time));
                    weapon.setMagicName(options.magicName());
                    weapon.setEnchantMagic(triggers.forItem(weapon.getItemId()));
                    weapon.setEndedTimeMessage(options.bool(Field.isEndedTimeMessage));
                    weapon.set_missile_critical_probability(options.integer(Field.missile_critical_probability));
                    weapon.set_melee_critical_probability(options.integer(Field.melee_critical_probability));

    				if (Config.IS_VALIDITEMID) {
    					if (_etcitems != null && _etcitems.containsKey(weapon.getItemId()))
    						System.out.println(String.format("무기 %d(%s)이 etcItem과 겹칩니다.", weapon.getItemId(), weapon.getName()));
    					if (_armors != null && _armors.containsKey(weapon.getItemId()))
    						System.out.println(String.format("무기 %d(%s)이 방어구와 겹칩니다.", weapon.getItemId(), weapon.getName()));
    				}

    				result.put(weapon.getItemId(), weapon);
    			}
    		} catch (SQLException e) {
                throw new IllegalStateException("Cannot load weapon metadata", e);
    		}
    		return result;
    	}

        private TIntObjectMap<CArmor> allArmor(EquipmentBaseOptions definitions) {
            TIntObjectMap<CArmor> result = new TIntObjectHashMap<CArmor>(1024);
            try (var rs = CDefinitionScript.open("armor")) {

    			while (rs.next()) {
                    CArmor armor = new CArmor();
    				armor.setItemId(rs.getInt("item_id"));
                    final EquipmentBaseOptions.Row options = definitions.requireRow(false, armor.getItemId());
    				armor.setName(rs.getString("name"));
    				armor.setNameId(rs.getString("name_id"));
                    final String armorType = rs.getString("type");
                    armor.setType(parseArmorType(armorType));
                    armor.setType2(2);
                    armor.setUseType(parseUseType(armorType));
    				armor.set장신구처리(rs.getInt("acctype"));
    				armor.setGrade(rs.getInt("grade"));
    				armor.setMaterial(parseMaterial(rs.getString("material")));
    				armor.setWeight(rs.getInt("weight"));
    				armor.setGfxId(rs.getInt("invgfx"));
    				armor.setGroundGfxId(rs.getInt("grdgfx"));
    				armor.setItemDescId(rs.getInt("itemdesc_id"));
                    armor.set_ac(options.integer(Field.ac));
                    armor.set_safeenchant(options.integer(Field.safenchant));
    				armor.setUseRoyal(rs.getInt("use_royal") != 0);
    				armor.setUseKnight(rs.getInt("use_knight") != 0);
    				armor.setUseElf(rs.getInt("use_elf") != 0);
    				armor.setUseMage(rs.getInt("use_mage") != 0);
    				armor.setUseDarkelf(rs.getInt("use_darkelf") != 0);
    				armor.setUseDragonKnight(rs.getInt("use_dragonknight") != 0);
    				armor.setUseBlackwizard(rs.getInt("use_blackwizard") != 0);
    				armor.setUse전사(rs.getInt("use_warrior") != 0);
                    armor.set_addstr(options.signedByte(Field.add_str));
                    armor.set_addcon(options.signedByte(Field.add_con));
                    armor.set_adddex(options.signedByte(Field.add_dex));
                    armor.set_addint(options.signedByte(Field.add_int));
                    armor.set_addwis(options.signedByte(Field.add_wis));
                    armor.set_addcha(options.signedByte(Field.add_cha));
                    armor.set_addhp(options.integer(Field.add_hp));
                    armor.set_addmp(options.integer(Field.add_mp));
                    armor.set_addhpr(options.integer(Field.add_hpr));
                    armor.set_addmpr(options.integer(Field.add_mpr));
                    armor.set_addsp(options.integer(Field.add_sp));
                    armor.set_addeinhasadper(options.integer(Field.add_einhasadper));
                    armor.setMinLevel(options.integer(Field.min_lvl));
                    armor.setMaxLevel(options.integer(Field.max_lvl));
                    armor.set_mdef(options.integer(Field.m_def));
                    armor.setWeightReduction(options.integer(Field.weight_reduction));
                    armor.set_damage_reduction(options.integer(Field.damage_reduction));
                    armor.setHitRate(options.integer(Field.hit_rate));
                    armor.setDmgRate(options.integer(Field.dmg_rate));
                    armor.setBowHitRate(options.integer(Field.bow_hit_rate));
                    armor.setBowDmgRate(options.integer(Field.bow_dmg_rate));
                    armor.setHasteItem(options.integer(Field.haste_item) != 0);
    				armor.setBless(rs.getInt("bless"));
    				armor.setTradable(rs.getInt("trade") == 0);
    				armor.setCantDelete(rs.getInt("cant_delete") == 1);
                    armor.set_defense_earth(options.integer(Field.defense_earth));
                    armor.set_defense_water(options.integer(Field.defense_water));
                    armor.set_defense_wind(options.integer(Field.defense_wind));
                    armor.set_defense_fire(options.integer(Field.defense_fire));
    				
                    armor.getSpecialStats().putResist(eKind.ABILITY.value(), options.integer(Field.ability_resis));
                    armor.getSpecialStats().putPierce(eKind.ABILITY.value(), options.integer(Field.ability_pierce));
                    armor.getSpecialStats().putResist(eKind.SPIRIT.value(), options.integer(Field.spirit_resis));
                    armor.getSpecialStats().putPierce(eKind.SPIRIT.value(), options.integer(Field.spirit_pierce));
                    armor.getSpecialStats().putResist(eKind.DRAGON_SPELL.value(), options.integer(Field.dragonS_resis));
                    armor.getSpecialStats().putPierce(eKind.DRAGON_SPELL.value(), options.integer(Field.dragonS_pierce));
                    armor.getSpecialStats().putResist(eKind.FEAR.value(), options.integer(Field.fear_resis));
                    armor.getSpecialStats().putPierce(eKind.FEAR.value(), options.integer(Field.fear_pierce));
                    armor.getSpecialStats().putResist(eKind.ALL.value(), options.integer(Field.all_resis));
                    armor.getSpecialStats().putPierce(eKind.ALL.value(), options.integer(Field.all_pierce));

                    armor.set_regist_calcPcDefense(options.integer(Field.PVPcalcPcDefense));
                    armor.set_regist_PVPweaponTotalDamage(options.integer(Field.PVPweaponTotalDamage));
                    armor.setMaxUseTime(options.integer(Field.max_use_time));
                    armor.setMagicName(options.magicName());
                    armor.setEndedTimeMessage(options.bool(Field.isEndedTimeMessage));
                    armor.set_missile_critical_probability(options.integer(Field.missile_critical_probability));
                    armor.set_melee_critical_probability(options.integer(Field.melee_critical_probability));
                    armor.setMagicHitup(options.integer(Field.magic_hit_up));

    				if (Config.IS_VALIDITEMID) {
    					if (_etcitems != null && _etcitems.containsKey(armor.getItemId()))
    						System.out.println(String.format("방어구 %d(%s)이 etcItem과 겹칩니다.", armor.getItemId(), armor.getName()));
    					if (_weapons != null && _weapons.containsKey(armor.getItemId()))
    						System.out.println(String.format("방어구 %d(%s)이 무기와 겹칩니다.", armor.getItemId(), armor.getName()));
    				}

    				result.put(armor.getItemId(), armor);
    			}
    		} catch (SQLException e) {
                throw new IllegalStateException("Cannot load armor metadata", e);
    		}
    		return result;
    	}

        public void initRace() {
            // Static entries inside the race interval are real items. The allocator
            // skips them, so they must also survive startup cleanup.
            StringBuilder filter = new StringBuilder(" WHERE item_id > 8000000 AND item_id < ")
                    .append(START_TICKET_ITEM_ID);
            for (int id : _allTemplates.keys()) {
                if (id > 8_000_000 && id < START_TICKET_ITEM_ID) filter.append(" AND item_id <> ").append(id);
            }
            String[] tables = { "character_items", "character_elf_warehouse", "character_warehouse",
                    "clan_warehouse", "character_package_warehouse" };
            try (Connection con = DatabaseFactory.getInstance().getConnection()) {
                for (String table : tables) {
                    try (PreparedStatement statement = con.prepareStatement("DELETE FROM " + table + filter)) {
                        statement.executeUpdate();
                    }
                }
            } catch (Exception e) {
                _log.log(Level.SEVERE, "ItemData initRace error", e);
            }
        }

        private TIntObjectMap<List<CItemConstInfo>> buildFastLookupTable() {
            _allTemplates = new TIntObjectHashMap<CItemConstInfo>(_etcitems.size() + _weapons.size() + _armors.size());
    		_allTemplates.putAll(_etcitems);
    		_allTemplates.putAll(_weapons);
    		_allTemplates.putAll(_armors);
    		
            final TIntObjectMap<List<CItemConstInfo>> descriptions = new TIntObjectHashMap<>(_allTemplates.size());
    		
    		int[] keys = _allTemplates.keys();
    		for (int key : keys) {
                CItemConstInfo item = _allTemplates.get(key);
                if (item == null) continue;

                // Preserve the same template-key order as findItemId on a cache miss.
                final int description = item.getItemDescId();
                List<CItemConstInfo> matching = descriptions.get(description);
                if (matching == null) {
                    matching = new ArrayList<>(1);
                    descriptions.put(description, matching);
                }
                matching.add(item);

                final String name = item.getName();
                if (name == null) continue;
                final CItemConstInfo first = firstByName.putIfAbsent(name, item);
                if (first != null) {
                    List<CItemConstInfo> matches = duplicateNames.get(name);
                    if (matches == null) {
                        matches = new ArrayList<>(2);
                        matches.add(first);
                        duplicateNames.put(name, matches);
                    }
                    matches.add(item);
                }
                firstByCompactName.putIfAbsent(compactName(name), item);
            }
            var entries = descriptions.iterator();
            while (entries.hasNext()) {
                entries.advance();
                entries.setValue(List.copyOf(entries.value()));
            }
            return descriptions;
    	}

        private static TIntObjectMap<TLongObjectMap<CItemConstInfo>> buildCraftGroups(
                TIntObjectMap<List<CItemConstInfo>> descriptions) {
            final TIntObjectMap<TLongObjectMap<CItemConstInfo>> groups = new TIntObjectHashMap<>();
            descriptions.forEachEntry((description, items) -> {
                if (items.size() > CRAFT_INDEX_THRESHOLD) {
                    final TLongObjectMap<CItemConstInfo> byAppearance = new TLongObjectHashMap<>();
                    for (CItemConstInfo item : items) {
                        byAppearance.putIfAbsent(craftAppearance(item.getGfxId(), item.getBless()), item);
                    }
                    groups.put(description, byAppearance);
                }
                return true;
            });
            return groups;
        }

        private static long craftAppearance(int icon, int bless) {
            return ((long) icon << 32) | Integer.toUnsignedLong(bless);
        }

        private CItemConstInfo FindItem(int id) {
            final CItemConstInfo item = _allTemplates.get(id);
            if (item != null || (id < START_TICKET_ITEM_ID && !legacyTickets)) return item;
            return dogFight.Find(id, _allTemplates.get(DogFightSettings.TICKET_ITEM_ID));
        }

        public CItemConstInfo getTemplate(int id) {
            final CItemConstInfo item = FindItem(id);
            if (item != null || id <= 8_000_000 || id >= START_TICKET_ITEM_ID) return item;
            return RaceTickets.TEMPLATES.get(id);
        }

        public CItem createItem(int itemId) {
    		return createItem(itemId, true);
    	}

        public CItem createItem(int itemId, boolean identified) {
    		return CObjectDB.CreateItem(getTemplate(itemId), identified);
    	}

        public CItem createItem(CItemConstInfo temp) {
    		return CObjectDB.CreateItem(temp);
    	}

        private static String compactName(String name) {
            return name.replace(" ", "").toLowerCase();
        }

        public ArrayList<CItemConstInfo> findItemByName(String name) {
            List<CItemConstInfo> matches = duplicateNames.get(name);
            if (matches != null) return new ArrayList<>(matches);
            CItemConstInfo item = firstByName.get(name);
            if (item == null) return new ArrayList<>(0);
            ArrayList<CItemConstInfo> result = new ArrayList<>(1);
            result.add(item);
            return result;
        }

        public CItem createItem(String itemName) {
    		return createItem(getTemplate(findItemIdByName(itemName)));
    	}

        public CItemConstInfo create_dogfight_ticket(CItemConstInfo item, int new_item_id, String name) {
            if (_allTemplates.containsKey(new_item_id)
                    || (new_item_id < START_TICKET_ITEM_ID && RaceTickets.TEMPLATES.containsKey(new_item_id)))
                throw new IllegalArgumentException("Reserved item ID " + new_item_id);
            CEtcItem etc = CopyDogFightTicket(item, new_item_id, name);
            dogFight.Register(item, etc);
            // Explicit legacy templates may predate the current allocator.
            if (new_item_id < START_TICKET_ITEM_ID) legacyTickets = true;
            return etc;
        }

        public void SettleDogFightTicket(CItemConstInfo item, boolean sold) {
            if (item instanceof CEtcItem ticket)
                dogFight.Update(ticket, sold, _allTemplates.get(DogFightSettings.TICKET_ITEM_ID));
        }

        private static CEtcItem CopyDogFightTicket(CItemConstInfo item, int new_item_id, String name) {
            CEtcItem etc = new CEtcItem();
            etc.setItemId(new_item_id);
    		etc.setName(name);
    		etc.setNameId(name);
    		etc.setType(item.getType());
    		etc.setUseType(item.getUseType());
    		etc.setType2(0);
    		etc.setMaterial(item.getMaterial());
    		etc.setWeight(item.getWeight());
    		etc.setGfxId(item.getGfxId());
    		etc.setGroundGfxId(item.getGroundGfxId());
    		etc.setItemDescId(item.getItemDescId());
    		etc.setMinLevel(item.getMinLevel());
    		etc.setMaxLevel(item.getMaxLevel());
    		etc.setBless(item.getBless());
    		etc.setTradable(item.isTradable());
    		etc.setCantDelete(item.isCantDelete());
    		etc.setDmgSmall(item.getDmgSmall());
    		etc.setDmgLarge(item.getDmgLarge());
    		etc.set_stackable(item.isStackable());
    		etc.setMaxChargeCount(item.getMaxChargeCount());
    		etc.set_locx(item.get_locx());
    		etc.set_locy(item.get_locy());
    		etc.set_mapid(item.get_mapid());
    		etc.set_delayid(item.get_delayid());
    		etc.set_delaytime(item.get_delaytime());
    		etc.set_delayEffect(item.get_delayEffect());
    		etc.setFoodVolume(item.getFoodVolume());
    		etc.setToBeSavedAtOnce(item.isToBeSavedAtOnce());
    		etc.set_missile_critical_probability(item.get_missile_critical_probability());
    		etc.set_melee_critical_probability(item.get_melee_critical_probability());
    		etc.setHitModifier(item.getHitModifier());
    		etc.setDmgModifier(item.getDmgModifier());
            return etc;
        }

        public boolean findItemId(int id) {
            return FindItem(id) != null;
        }

        // 이미 정규화된 문자열은 재사용하고 기존 대소문자 비교 규칙을 유지한다.
        private static String FoldType(String value) {
            final int length = value.length();
            for (int i = 0; i < length; i++) {
                final char ch = value.charAt(i);
                final char folded = Character.toLowerCase(Character.toUpperCase(ch));
                if (ch == folded) continue;
                final char[] chars = value.toCharArray();
                chars[i] = folded;
                for (int j = i + 1; j < length; j++)
                    chars[j] = Character.toLowerCase(Character.toUpperCase(chars[j]));
                return new String(chars);
            }
            return value;
        }

        private static int WeaponType(String key) {
            return switch (key) {
                case "sword" -> 1;
                case "dagger" -> 2;
                case "tohandsword" -> 3;
                case "bow" -> 4;
                case "spear" -> 5;
                case "blunt" -> 6;
                case "staff" -> 7;
                case "throwingknife" -> 8;
                case "arrow" -> 9;
                case "gauntlet" -> 10;
                case "claw" -> 11;
                case "edoryu" -> 12;
                case "singlebow" -> 13;
                case "singlespear" -> 14;
                case "tohandblunt" -> 15;
                case "tohandstaff" -> 16;
                case "keyring" -> 17;
                case "chainsword" -> 18;
                default -> 0;
            };
        }

        // 무기 분류 번호에서 기존 모션 번호를 구한다.
        private static int WeaponMotion(int type) {
            return switch (type) {
                case 1 -> 4;
                case 2 -> 46;
                case 3 -> 50;
                case 4, 13 -> 20;
                case 5, 14 -> 24;
                case 6, 15 -> 11;
                case 7, 16 -> 40;
                case 8 -> 2922;
                case 9 -> 66;
                case 10 -> 62;
                case 11, 17 -> 58;
                case 12 -> 54;
                case 18 -> 83;
                default -> 0;
            };
        }

        public static int parseWeaponId(String s) {
            final int type = WeaponType(FoldType(s));
            if (type == 0) System.out.println("invalid item weapon Id " + s);
            return WeaponMotion(type);
        }

        public static int parseWeaponType(String s) {
            final int type = WeaponType(FoldType(s));
            if (type == 0) System.out.println("invalid item weapon type " + s);
            return type;
        }



        public static int parseArmorType(String s) {
            return switch (FoldType(s)) {
                case "none" -> 0;
                case "helm" -> 1;
                case "armor" -> 2;
                case "t" -> 3;
                case "cloak" -> 4;
                case "glove" -> 5;
                case "boots" -> 6;
                case "shield" -> 7;
                case "amulet" -> 8;
                case "ring" -> 9;
                case "belt" -> 10;
                case "ring2" -> 11;
                case "earring" -> 12;
                case "garder" -> 13;
                case "ron" -> 14;
                case "pair" -> 15;
                case "ron2" -> 28;
                case "should" -> 29;
                case "badge" -> 30;
                default -> {
                    System.out.println("invalid item armor type " + s);
                    yield 0;
                }
            };
        }

        public static int parseEtcType(String s) {
            return switch (FoldType(s)) {
                case "arrow" -> 0;
                case "wand" -> 1;
                case "light" -> 2;
                case "gem" -> 3;
                case "totem" -> 4;
                case "firecracker" -> 5;
                case "potion" -> 6;
                case "food" -> 7;
                case "scroll" -> 8;
                case "questitem" -> 9;
                case "spellbook" -> 10;
                case "petitem" -> 11;
                case "other" -> 12;
                case "material" -> 13;
                case "event" -> 14;
                case "sting" -> 15;
                case "treasure_box" -> 16;
                case "teleport_scroll" -> 17;
                default -> {
                    System.out.println("invalid item etc type " + s);
                    yield -1;
                }
            };
        }

        public static int parseMaterial(String s) {
            return switch (FoldType(s)) {
                case "none" -> 0;
                case "liquid" -> 1;
                case "web" -> 2;
                case "vegetation" -> 3;
                case "animalmatter" -> 4;
                case "paper" -> 5;
                case "cloth" -> 6;
                case "leather" -> 7;
                case "wood" -> 8;
                case "bone" -> 9;
                case "dragonscale" -> 10;
                case "iron" -> 11;
                case "steel" -> 12;
                case "copper" -> 13;
                case "silver" -> 14;
                case "gold" -> 15;
                case "platinum" -> 16;
                case "mithril" -> 17;
                case "blackmithril" -> 18;
                case "glass" -> 19;
                case "gemstone" -> 20;
                case "mineral" -> 21;
                case "oriharukon" -> 22;
                default -> {
                    System.out.println("invalid item material " + s);
                    yield 0;
                }
            };
        }

        public static int parseUseType(String s) {
            return switch (FoldType(s)) {
                case "none" -> -1;
                case "normal" -> 0;
                case "weapon" -> 1;
                case "armor" -> 2;
                case "spell_long" -> 5;
                case "ntele" -> 6;
                case "identify" -> 7;
                case "res" -> 8;
                case "teleport" -> 9;
                case "letter" -> 12;
                case "letter_w" -> 13;
                case "choice" -> 14;
                case "instrument" -> 15;
                case "sosc" -> 16;
                case "spell_short" -> 17;
                case "t" -> 18;
                case "cloak" -> 19;
                case "glove" -> 20;
                case "boots" -> 21;
                case "helm" -> 22;
                case "ring" -> 23;
                case "amulet" -> 24;
                case "shield", "garder" -> 25;
                case "dai" -> 26;
                case "zel" -> 27;
                case "blank" -> 28;
                case "btele" -> 29;
                case "spell_buff" -> 30;
                case "ccard" -> 31;
                case "ccard_w" -> 32;
                case "vcard" -> 33;
                case "vcard_w" -> 34;
                case "wcard" -> 35;
                case "wcard_w" -> 36;
                case "belt" -> 37;
                case "spell_long2" -> 39;
                case "earring" -> 40;
                case "fishing_rod" -> 42;
                case "ron" -> 44;
                case "acczel" -> 46;
                case "healing" -> 51;
                case "tam" -> 68;
                case "ron2" -> 74;
                case "pair" -> 70;
                case "magic_doll" -> 73;
                case "should" -> 75;
                case "petp" -> 77;
                case "badge" -> 78;
                case "jj" -> 79;
                default -> Integer.parseInt(s);
            };
        }

        public List<CItemConstInfo> findItemId(TableFindItemFilter filter) {
            List<CItemConstInfo> list = new LinkedList<CItemConstInfo>();
    		for (int key : _allTemplates.keys()) {
                CItemConstInfo item = _allTemplates.get(key);
    			if (item == null)
    				continue;

    			if (!filter.isFilter(item))
    				list.add(item);
    		}
    		return list;
    	}

        public List<CItemConstInfo> findDescCachedItems(final int itemDescId) {
            return descriptionItems.get(itemDescId);
    	}

        public int findItemIdByName(String name) {
            CItemConstInfo item = firstByName.get(name);
            return item == null ? 0 : item.getItemId();
        }

        public int findItemIdByNameWithoutSpace(String name) {
            CItemConstInfo item = name == null ? null : firstByCompactName.get(compactName(name));
            return item == null ? 0 : item.getItemId();
        }

    	public String findItemIdByName(int itemid) {
            CItemConstInfo item = FindItem(itemid);
    		if (item != null)
    			return item.getName();
    		return null;
    	}

        public CItemConstInfo findCraftCachedItem(final CraftOutputItem outputItem){
            final int description = outputItem.get_nameId();
            List<CItemConstInfo> items = findDescCachedItems(description);
    		if(items == null)
    			return null;
    		
    		int iconId = outputItem.get_iconId();
    		int bless = outputItem.get_bless();
            if (items.size() > CRAFT_INDEX_THRESHOLD) {
                return largeCraftGroups.get(description).get(craftAppearance(iconId, bless));
            }
            for (int i = 0; i < items.size(); i++) {
                CItemConstInfo item = items.get(i);
    			if(item.getGfxId() != iconId)
    				continue;
    			
    			if(item.getBless() != bless)
    				continue;
    			
    			return item;
    		}
    		return null;
    	}
    }

    public static final class NpcData {
        private static final Logger _log = Logger.getLogger(NpcData.class.getName());

    	private final boolean _initialized;

        private final TIntObjectMap<CNPCClassConst> _npcs = new TIntObjectHashMap<CNPCClassConst>(4096);

    	private static final Map<String, Integer> _familyTypes = buildFamily();

    	public boolean isInitialized() {
    		return _initialized;
    	}

    	NpcData() {
    		loadNpcData();
            CClanHelpTable.publishCatalog(_familyTypes.size());
    		_initialized = true;
    	}

    	private void loadNpcBorn() {
    		try (var rs = CDefinitionScript.open("npc_born")) {

    			while (rs.next()) {
    				int npcid = rs.getInt("npcid");
                    CNPCClassConst npc = getTemplate(npcid);
    				if (npc == null) {
    					_log.warning(String.format("[npc_born load fail] 엔피씨 아이디를 찾을 수 없습니다: %d", npcid));
    					continue;
    				}
    				npc.createBorn(rs.getInt("action"), rs.getInt("probability"));
    			}
    		} catch (Exception e) {
                throw new IllegalStateException("Cannot load NPC born definitions", e);
    		}
    	}

        private static int readNpcDefinitionInt(CDefinitionScript.Rows rs, String column) throws SQLException {
            final String raw = rs.getString(column);
            try {
                if (raw == null || raw.isBlank()) throw new NumberFormatException("missing value");
                return Integer.parseInt(raw.strip());
            } catch (NumberFormatException invalid) {
                throw new SQLException("NPC " + rs.getInt("npcid") + " invalid " + column, invalid);
            }
        }

    	private void loadNpcData() {
    		try (var rs = CDefinitionScript.open("npc")) {

                // Keep exact text shared across prototypes without retaining a global intern table.
                final Map<String, String> text = new HashMap<>();
                final boolean hasClassId = rs.hasColumn("class_id");
                if (!hasClassId) _log.warning("[NPC class_id] npc definition class_id missing");
    			while (rs.next()) {
                    CNPCClassConst npc = new CNPCClassConst();
    				int npcId = rs.getInt("npcid");
    				npc.set_npcId(npcId);
                    npc.set_class_id(hasClassId ? rs.getInt("class_id") : 0);
     
                npc.set_name(text.computeIfAbsent(rs.getString("name"), value -> value));
                npc.set_nameid(text.computeIfAbsent(rs.getString("nameid"), value -> value));
                npc.setImpl(text.computeIfAbsent(rs.getString("impl"), value -> value));

    				npc.set_gfxid(rs.getInt("gfxid"));
    				npc.set_level(rs.getInt("lvl"));
    				npc.set_hp(rs.getInt("hp"));
    				npc.set_mp(rs.getInt("mp"));
    				npc.set_ac(rs.getInt("ac"));
    				npc.set_str(rs.getInt("str"));
    				npc.set_con(rs.getInt("con"));
    				npc.set_dex(rs.getInt("dex"));
    				npc.set_wis(rs.getInt("wis"));
    				npc.set_int(rs.getInt("intel"));
                    npc.set_cha(rs.getInt("cha"));
                    npc.setNcMagicStats(readNpcDefinitionInt(rs, "magic_level"),
                            readNpcDefinitionInt(rs, "magic_bonus"), readNpcDefinitionInt(rs, "magic_evasion"));
                    npc.setElementDamageRates(readNpcDefinitionInt(rs, "fire_resistance"),
                            readNpcDefinitionInt(rs, "water_resistance"), readNpcDefinitionInt(rs, "air_resistance"),
                            readNpcDefinitionInt(rs, "earth_resistance"));
    				npc.set_mr(rs.getInt("mr"));
    				npc.set_exp(rs.getInt("exp"));
    				npc.set_lawful(rs.getInt("lawful"));
                npc.set_size(text.computeIfAbsent(rs.getString("size"), value -> value));
    				npc.set_weakAttr(rs.getInt("weakAttr"));
    				npc.set_ranged(rs.getInt("ranged"));
    				npc.setTamable(rs.getBoolean("tamable"));
    				npc.setUseAction(rs.getString("use_action"));
    				npc.set_undead(rs.getInt("undead"));
    				npc.set_poisonatk(rs.getInt("poison_atk"));
    				npc.set_paralysisatk(rs.getInt("paralysis_atk"));
    				npc.set_agro(rs.getBoolean("agro"));
    				npc.set_agrososc(rs.getBoolean("agrososc"));
    				npc.set_agrocoi(rs.getBoolean("agrocoi"));

    				Integer family = _familyTypes.get(rs.getString("family"));
    				npc.set_family(family == null ? 0 : family.intValue());

    				int agrofamily = rs.getInt("agrofamily");
    				if (npc.get_family() == 0 && agrofamily == 1) {
    					npc.set_agrofamily(0);
    				} else {
    					npc.set_agrofamily(agrofamily);
    				}

    				npc.set_agrogfxid1(rs.getInt("agrogfxid1"));
    				npc.set_agrogfxid2(rs.getInt("agrogfxid2"));
    				npc.set_picupitem(rs.getBoolean("picupitem"));
    				npc.set_digestitem(rs.getInt("digestitem"));
    				npc.set_hprinterval(rs.getInt("hprinterval"));
    				npc.set_hpr(rs.getInt("hpr"));
    				npc.set_mprinterval(rs.getInt("mprinterval"));
    				npc.set_mpr(rs.getInt("mpr"));
    				npc.set_teleport(rs.getBoolean("teleport"));
    				npc.set_randomlevel(rs.getInt("randomlevel"));
    				npc.set_randomhp(rs.getInt("randomhp"));
    				npc.set_randommp(rs.getInt("randommp"));
    				npc.set_randomac(rs.getInt("randomac"));
    				npc.set_randomexp(rs.getInt("randomexp"));
    				npc.set_randomlawful(rs.getInt("randomlawful"));
    				npc.set_damagereduction(rs.getInt("damage_reduction"));
    				npc.set_hard(rs.getBoolean("hard"));
    				npc.set_doppel(rs.getBoolean("doppel"));
    				npc.set_IsTU(rs.getBoolean("IsTU"));
    				npc.set_IsErase(rs.getBoolean("IsErase"));
    				npc.setBowActId(rs.getInt("bowActId"));
    				npc.setKarma(rs.getInt("karma"));
    				npc.setTransformId(rs.getInt("transform_id"));
    				npc.setTransformGfxId(rs.getInt("transform_gfxid"));
    				npc.setLightSize(rs.getInt("light_size"));
    				npc.setAmountFixed(rs.getBoolean("amount_fixed"));
    				npc.setChangeHead(rs.getBoolean("change_head"));
    				npc.setDoor(rs.getInt("spawnlist_door"));
    				npc.setCantResurrect(rs.getBoolean("cant_resurrect"));
    				npc.setShapeChange(rs.getBoolean("shape_change"));


    				_npcs.put(npcId, npc);
    			}
    		} catch (SQLException e) {
                throw new IllegalStateException("Cannot load NPC definitions", e);
            }
            loadNpcBorn();
    	}

        public CNPCClassConst getTemplate(int id) {
    		return _npcs.get(id);
    	}

        public CNPC newNpcInstance(int id) {
            CNPCClassConst npcTemp = getTemplate(id);
    		if (npcTemp == null) {
    			return null;
    		}
    		return newNpcInstance(npcTemp);
    	}

        public CNPC newNpcInstance(CNPCClassConst npcTemp) {
    		return CObjectDB.CreateNPC(npcTemp);
    	}

    	public static Map<String, Integer> buildFamily() {
    		Map<String, Integer> result = new HashMap<String, Integer>(256);
    		try (var rs = CDefinitionScript.open("npc")) {

    			int id = 1;
    			while (rs.next()) {
    				String family = rs.getString("family");
    				if (family != null && !family.isBlank() && !result.containsKey(family)) result.put(family, id++);
    			}
    		} catch (SQLException e) {
                throw new IllegalStateException("Cannot load NPC family definitions", e);
    		}
    		return result;
    	}

    	public int findNpcIdByName(String name) {
    		int nl = name.length();
            for (CNPCClassConst npc : _npcs.valueCollection()) {
    			String s = npc.get_name();
    			if (s.length() != nl)
    				continue;

    			if (s.equals(name))
    				return npc.get_npcId();
    		}
    		return 0;
    	}

    	public int findNpcIdByNameWithoutSpace(String name) {
            for (CNPCClassConst npc : _npcs.valueCollection()) {
                if (matchesCompactName(npc.get_name(), name)) {
    				return npc.get_npcId();
    			}
    		}
    		return 0;
    	}

        // The caller supplies a compact key. Skip literal spaces only in the
        // stored name, without making a temporary string per candidate.
        private static boolean matchesCompactName(String stored, String key) {
            int space = stored.indexOf(' ');
            if (space < 0) return stored.equals(key);
            if (key == null || key.length() >= stored.length() || !key.regionMatches(0, stored, 0, space))
                return false;
            int pos = space;
            for (int i = space + 1; i < stored.length(); i++) {
                char ch = stored.charAt(i);
                if (ch == ' ') continue;
                if (pos == key.length() || key.charAt(pos) != ch) return false;
                pos++;
            }
            return pos == key.length();
        }
    }

    public static final class SetData {
        private final CArmorSet[] rows;
        private final CSetItem.Definitions definitions;

        private SetData(CArmorSet[] rows, boolean strict) {
            this.rows = rows;
            definitions = CSetItem.buildDefinitions(rows, strict);
        }

        private static SetData load(boolean strict) throws SQLException {
            final List<CArmorSet> loaded = new ArrayList<>();
            try (var results = CDefinitionScript.open("armor_set")) {
                fillTable(results, loaded);
            }
            final SetData data = new SetData(loaded.toArray(CArmorSet[]::new), strict);
            LOG.config("갑옷 세트(ArmorSet) 정보 " + loaded.size() + "건 로드 완료");
            return data;
        }

        private static void fillTable(CDefinitionScript.Rows rs, List<CArmorSet> loaded) throws SQLException {
            final boolean hasMeleeDamage = rs.hasColumn("melee_damage");
            final boolean hasDamageReduction = rs.hasColumn("damage_reduction");
            final boolean hasMeleeHit = rs.hasColumn("melee_hit");
            final boolean hasRangedDamage = rs.hasColumn("ranged_damage");
            final boolean hasSpellPower = rs.hasColumn("spell_power");
    		while (rs.next()) {
                CArmorSet as = new CArmorSet();
    			as.setId(rs.getInt("id"));
    			as.setSets(rs.getString("sets"));
    			as.set_main_id(rs.getInt("main_id"));
    			as.setPolyId(rs.getInt("polyid"));
    			as.setAc(rs.getInt("ac"));
    			as.setHp(rs.getInt("hp"));
    			as.setMp(rs.getInt("mp"));
    			as.setHpr(rs.getInt("hpr"));
    			as.setMpr(rs.getInt("mpr"));
    			as.setMr(rs.getInt("mr"));
    			as.setStr(rs.getInt("str"));
    			as.setDex(rs.getInt("dex"));
    			as.setCon(rs.getInt("con"));
    			as.setWis(rs.getInt("wis"));
    			as.setCha(rs.getInt("cha"));
    			as.setIntl(rs.getInt("intl"));
    			as.set_defense_water(rs.getInt("defense_water"));
    			as.set_defense_earth(rs.getInt("defense_earth"));
    			as.set_defense_wind(rs.getInt("defense_wind"));
    			as.set_defense_fire(rs.getInt("defense_fire"));
				if (hasMeleeDamage) as.setMeleeDamage(rs.getInt("melee_damage"));
				if (hasDamageReduction) as.setDamageReduction(rs.getInt("damage_reduction"));
				if (hasMeleeHit) as.setMeleeHit(rs.getInt("melee_hit"));
				if (hasRangedDamage) as.setRangedDamage(rs.getInt("ranged_damage"));
				if (hasSpellPower) as.setSpellPower(rs.getInt("spell_power"));
    			
    			loaded.add(as);
    		}
    	}

        public CSetItem.Definitions definitions() {
            return definitions;
        }

        public CArmorSet[] getAllList() {
            return rows.clone();
        }
    }
}
