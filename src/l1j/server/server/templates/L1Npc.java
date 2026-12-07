package l1j.server.server.templates;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.datatables.CObjectDB.CNpcClassDropData;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.drop.ItemDropStruct;
import l1j.server.server.model.npc.ai.CNpcItemUse;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.shared.GameRandom;

public class L1Npc extends CWorldObject implements Cloneable {

	private static final long serialVersionUID = 1L;

	@Override
	public L1Npc clone() {
		try {
			return (L1Npc) (super.clone());
		} catch (Exception e) {
			e.printStackTrace();
			throw (new InternalError(e.getMessage()));
		}
	}

	public L1Npc() {
	}

	public static final int USE_ACTION_NONE 		= 0;
	public static final int USE_ACTION_MOVABLE 		= 1;
	public static final int USE_ACTION_ACTIONABLE 	= 2;
	private int _useAction;
	public int getUseAction(){
		return _useAction;
	}
	
	public void setUseAction(String s){
		if(s.equalsIgnoreCase("move"))
			_useAction = USE_ACTION_MOVABLE;
		else if(s.equalsIgnoreCase("action"))
			_useAction = USE_ACTION_ACTIONABLE;
		else if(s.equalsIgnoreCase("move and action"))
			_useAction = USE_ACTION_MOVABLE | USE_ACTION_ACTIONABLE;
		else
			_useAction = USE_ACTION_NONE;
	}
	
	public boolean isMovable(){
		return (_useAction & USE_ACTION_MOVABLE) > 0;
	}
	
	public boolean isActionable(){
		return (_useAction & USE_ACTION_ACTIONABLE) > 0;
	}
	
	public boolean isDynamic(){
		return isMovable() && isActionable();
	}
	
	private volatile int _npcid;
    // Like CNPCClassConst, the template owns a stable shared class-level drop reference.
    private transient volatile CNpcClassDropData m_DropData;

    /** CNPCClassConst-equivalent immutable drop data for this prototype. */
    public final DropDefinition GetDropDefinition() {
        return GetDropData().GetLoadedSnapshot();
    }

    public final CNpcClassDropData GetDropData() {
        final CNpcClassDropData data = m_DropData;
        if (data != null && data.GetClassId() == _npcid) return data;
        synchronized (this) {
            if (m_DropData == null || m_DropData.GetClassId() != _npcid)
                m_DropData = CObjectDB.BindNPCDropData(_npcid);
            return m_DropData;
        }
    }

    /** Complete immutable definition, published as one reference. */
    public static final class DropDefinition {
        public static final DropDefinition EMPTY = new DropDefinition(new ItemDropStruct[0], null);
        private final ItemDropStruct[] items;
        private final ItemDropStruct adena;
        private final int[] displayIds;
        private final boolean liveInventory;

        public DropDefinition(ItemDropStruct[] items, ItemDropStruct adena) {
            this.items = items.clone();
            this.adena = adena;
            final int[] sorted = new int[items.length];
            boolean live = false;
            for (int i = 0; i < items.length; i++) {
                final int id = items[i].itemClassId();
                sorted[i] = id;
                // Preserve the original living NPC's real potion/light inventory.
                final L1Item item = CObjectDB.GetItem(id);
                live |= id == L1ItemId.POTION_OF_HEALING
                        || id == L1ItemId.POTION_OF_EXTRA_HEALING
                        || id == L1ItemId.POTION_OF_GREATER_HEALING
                        || CNpcItemUse.IsHastePotion(id)
                        || (item != null && item.getType2() == 0 && item.getType() == 2);
            }
            liveInventory = live;
            Arrays.sort(sorted);
            displayIds = new int[Math.min(15, sorted.length)];
            for (int i = 0; i < displayIds.length; i++)
                displayIds[i] = sorted[sorted.length - 1 - i];
        }

        public int GetItemDropCount() { return items.length; }
        public ItemDropStruct GetItemDrop(int index) { return items[index]; }
        public ItemDropStruct GetAdenaDrop() { return adena; }
        public boolean RequiresLiveInventory() { return liveInventory; }
        public int GetDisplayItemCount() { return displayIds.length; }
        public int GetDisplayItemClassId(int index) { return displayIds[index]; }
    }

    // Client NPC kind ID for world-object field 39; zero preserves the old wire.
    private int _npc_class_id;

    public int get_npc_class_id() {
        return _npc_class_id;
    }

    public void set_class_id(int classId) {
        _npc_class_id = Math.max(0, classId);
    }

	public int get_npcId() {
		return _npcid;
	}

	public synchronized void set_npcId(int i) {
        final int previous = _npcid;
        if (previous == i) return;
        m_DropData = CObjectDB.BindNPCDropData(i);
        _npcid = i;
        CWorld.npcTemplateIdChanged(this, previous);
	}

	private String _name;

	public String get_name() {
		return _name;
	}

	public void set_name(String s) {
		_name = s;
	}

	private String _impl;
	private byte _creationType;

	public String getImpl() {
		return _impl;
	}

	public void setImpl(String s) {
		_impl = s;
		_creationType = (byte) CObjectDB.ResolveNPCType(s);
	}

	public int getCreationType() {
		// Older serialized templates may not contain the new discriminator.
		return _creationType == 0 && _impl != null
				? CObjectDB.ResolveNPCType(_impl) : _creationType;
	}

	private int _level;

	public int get_level() {
		return _level;
	}

	public void set_level(int i) {
		_level = i;
	}

	private int _hp;

	public int get_hp() {
		return _hp;
	}

	public void set_hp(int i) {
		_hp = i;
	}

	private int _mp;

	public int get_mp() {
		return _mp;
	}

	public void set_mp(int i) {
		_mp = i;
	}

	private int _ac;

	public int get_ac() {
		return _ac;
	}

	public void set_ac(int i) {
		_ac = i;
	}

	private byte _str;

	public byte get_str() {
		return _str;
	}

	public void set_str(byte i) {
		_str = i;
	}

	private byte _con;

	public byte get_con() {
		return _con;
	}

	public void set_con(byte i) {
		_con = i;
	}

	private byte _dex;

	public byte get_dex() {
		return _dex;
	}

	public void set_dex(byte i) {
		_dex = i;
	}

	private byte _wis;

	public byte get_wis() {
		return _wis;
	}

	public void set_wis(byte i) {
		_wis = i;
	}

	private byte _int;

	public byte get_int() {
		return _int;
	}

	public void set_int(byte i) {
		_int = i;
	}

	private int _mr;

	public int get_mr() {
		return _mr;
	}

	public void set_mr(int i) {
		_mr = i;
	}

	private int _exp;

	public int get_exp() {
		return _exp;
	}

	public void set_exp(int i) {
		_exp = i;
	}

	private int _lawful;

	public int get_lawful() {
		return _lawful;
	}

	public void set_lawful(int i) {
		_lawful = i;
	}

	private String _size;

	public String get_size() {
		return _size;
	}

	public void set_size(String s) {
		_size = s;
	}

	private int _weakAttr;

	public int get_weakAttr() {
		return _weakAttr;
	}

	public void set_weakAttr(int i) {
		_weakAttr= i;
	}

	
	private int _weakwater;

	public int get_weakwater() {
		return _weakwater;
	}

	public void set_weakwater(int i) {
		_weakwater = i;
	}

	private int _weakwind;

	public int get_weakwind() {
		return _weakwind;
	}

	public void set_weakwind(int i) {
		_weakwind = i;
	}

	private int _weakfire;

	public int get_weakfire() {
		return _weakfire;
	}

	public void set_weakfire(int i) {
		_weakfire = i;
	}

	private int _weakearth;

	public int get_weakearth() {
		return _weakearth;
	}

	public void set_weakearth(int i) {
		_weakearth = i;
	}
	
	private int _ranged;

	public int get_ranged() {
		return _ranged;
	}

	public void set_ranged(int i) {
		_ranged = i;
	}

	private boolean _agrososc;

	public boolean is_agrososc() {
		return _agrososc;
	}

	public void set_agrososc(boolean flag) {
		_agrososc = flag;
	}

	private boolean _agrocoi;

	public boolean is_agrocoi() {
		return _agrocoi;
	}

	public void set_agrocoi(boolean flag) {
		_agrocoi = flag;
	}

	private boolean _tameable;

	public boolean isTamable() {
		return _tameable;
	}

	public void setTamable(boolean flag) {
		_tameable = flag;
	}

	private boolean _agro;

	public boolean is_agro() {
		return _agro;
	}

	public void set_agro(boolean flag) {
		_agro = flag;
	}

	private int _gfxid;

	public int get_gfxid() {
		return _gfxid;
	}

	public void set_gfxid(int i) {
		_gfxid = i;
	}

	private String _nameid;

	public String get_nameid() {
		return _nameid;
	}

	public void set_nameid(String s) {
		_nameid = s;
	}

	private int _undead;

	public int get_undead() {
		return _undead;
	}

	public void set_undead(int i) {
		_undead = i;
	}

	private int _poisonatk;

	public int get_poisonatk() {
		return _poisonatk;
	}

	public void set_poisonatk(int i) {
		_poisonatk = i;
	}

	private int _paralysisatk;

	public int get_paralysisatk() {
		return _paralysisatk;
	}

	public void set_paralysisatk(int i) {
		_paralysisatk = i;
	}

	private int _family;

	public int get_family() {
		return _family;
	}

	public void set_family(int i) {
		_family = i;
	}

	private int _agrofamily;

	public int get_agrofamily() {
		return _agrofamily;
	}

	public void set_agrofamily(int i) {
		_agrofamily = i;
	}

	private int _agrogfxid1;

	public int is_agrogfxid1() {
		return _agrogfxid1;
	}

	public void set_agrogfxid1(int i) {
		_agrogfxid1 = i;
	}

	private int _agrogfxid2;

	public int is_agrogfxid2() {
		return _agrogfxid2;
	}

	public void set_agrogfxid2(int i) {
		_agrogfxid2 = i;
	}

	private boolean _picupitem;

	public boolean is_picupitem() {
		return _picupitem;
	}

	public void set_picupitem(boolean flag) {
		_picupitem = flag;
	}

	private int _digestitem;

	public int get_digestitem() {
		return _digestitem;
	}

	public void set_digestitem(int i) {
		_digestitem = i;
	}

	private int _hprinterval;

	public int get_hprinterval() {
		return _hprinterval;
	}

	public void set_hprinterval(int i) {
		_hprinterval = i;
	}

	private int _hpr;

	public int get_hpr() {
		return _hpr;
	}

	public void set_hpr(int i) {
		_hpr = i;
	}

	private int _mprinterval;

	public int get_mprinterval() {
		return _mprinterval;
	}

	public void set_mprinterval(int i) {
		_mprinterval = i;
	}

	private int _mpr;

	public int get_mpr() {
		return _mpr;
	}

	public void set_mpr(int i) {
		_mpr = i;
	}

	private boolean _teleport;

	public boolean is_teleport() {
		return _teleport;
	}

	public void set_teleport(boolean flag) {
		_teleport = flag;
	}

	private int _randomlevel;

	public int get_randomlevel() {
		return _randomlevel;
	}

	public void set_randomlevel(int i) {
		_randomlevel = i;
	}

	private int _randomhp;

	public int get_randomhp() {
		return _randomhp;
	}

	public void set_randomhp(int i) {
		_randomhp = i;
	}

	private int _randommp;

	public int get_randommp() {
		return _randommp;
	}

	public void set_randommp(int i) {
		_randommp = i;
	}

	private int _randomac;

	public int get_randomac() {
		return _randomac;
	}

	public void set_randomac(int i) {
		_randomac = i;
	}

	private int _randomexp;

	public int get_randomexp() {
		return _randomexp;
	}

	public void set_randomexp(int i) {
		_randomexp = i;
	}

	private int _randomlawful;

	public int get_randomlawful() {
		return _randomlawful;
	}

	public void set_randomlawful(int i) {
		_randomlawful = i;
	}

	private int _damagereduction;

	public int get_damagereduction() {
		return _damagereduction;
	}

	public void set_damagereduction(int i) {
		_damagereduction = i;
	}

	private boolean _hard;

	public boolean is_hard() {
		return _hard;
	}

	public void set_hard(boolean flag) {
		_hard = flag;
	}

	private boolean _doppel;

	public boolean is_doppel() {
		return _doppel;
	}

	public void set_doppel(boolean flag) {
		_doppel = flag;
	}

	private boolean _tu;

	public void set_IsTU(boolean i) {
		_tu = i;
	}

	public boolean get_IsTU() {
		return _tu;
	}

	private boolean _erase;

	public void set_IsErase(boolean i) {
		_erase = i;
	}

	public boolean get_IsErase() {
		return _erase;
	}

	private int bowActId = 0;

	public int getBowActId() {
		return bowActId;
	}

	public void setBowActId(int i) {
		bowActId = i;
	}

	private int _karma;

	public int getKarma() {
		return _karma;
	}

	public void setKarma(int i) {
		_karma = i;
	}

	private int _transformId;

	public int getTransformId() {
		return _transformId;
	}

	public void setTransformId(int transformId) {
		_transformId = transformId;
	}

	private int _transformGfxId;

	public int getTransformGfxId() {
		return _transformGfxId;
	}

	public void setTransformGfxId(int i) {
		_transformGfxId = i;
	}

	private int _lightSize;

	public int getLightSize() {
		return _lightSize;
	}

	public void setLightSize(int lightSize) {
		_lightSize = lightSize;
	}

	private boolean _amountFixed;

	public boolean isAmountFixed() {
		return _amountFixed;
	}

	public void setAmountFixed(boolean fixed) {
		_amountFixed = fixed;
	}

	private boolean _changeHead;

	public boolean getChangeHead() {
		return _changeHead;
	}

	public void setChangeHead(boolean changeHead) {
		_changeHead = changeHead;
	}
	
	private int doorId;
	
	public void setDoor(int doorId){
		this.doorId = doorId;
	}
	
	public int getDoor(){
		return doorId;
	}
	
	private boolean _isCantResurrect;

	public boolean isCantResurrect() {
		return _isCantResurrect;
	}
	public void setCantResurrect(boolean isCantResurrect) {
		_isCantResurrect = isCantResurrect;
	}

	private boolean _isShapeChange;
	
	public boolean isShapeChange() { return _isShapeChange; }
	public void setShapeChange(boolean a) { _isShapeChange = a; }
	
	private BornAction _born;
	public void createBorn(ResultSet rs) throws SQLException {
        createBorn(rs.getInt("action"), rs.getInt("probability"));
    }

    public void createBorn(int action, int probability) {
        _born = new BornAction();
        _born.bornAction = action;
        _born.probability_byMillion = probability * 10000;
    }
	
	public void doBornNpc(L1NpcInstance npc){
		if(_born != null)
			_born.doBorn(npc);
	}
	
	public long doProbabilityBornNpc(L1NpcInstance npc){		
		return (_born != null && GameRandom.isWinning(1000000, _born.probability_byMillion)) ? _born.doBornAndGetInterval(npc) : 0L;
	}
	
	public class BornAction{
		public int bornAction;
		public int probability_byMillion;
		public void doBorn(L1NpcInstance npc){
			npc.setParalysisTime((int)doBornAndGetInterval(npc));
		}
		
		public long doBornAndGetInterval(L1NpcInstance npc){			
			SC_WorldPutObject.broadcastNpc(npc);
			SC_DoActionGFX.broadcast(npc, bornAction);	
			return npc.getCurrentSpriteInterval(bornAction);
		}
	}
}
