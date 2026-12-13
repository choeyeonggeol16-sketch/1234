// 거래 목록에 표시할 상품의 가격과 수량, 강화 상태를 보관한다.
package l1j.server.server.model.shop.dynamic;

import java.sql.ResultSet;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.shop.NpcShopManager;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CShopItem;

public class DynamicShopItem {
    public final int chargeCount;
    public final int durability;

    public DynamicShopItem() {
        this(0, 0);
    }

    DynamicShopItem(int chargeCount, int durability) {
        this.chargeCount = chargeCount;
        this.durability = durability;
    }

	public int 		objId;
	public int 		itemId;
	public String	name;
	public int 		invId;
	public int 		count;
	public int 		price;
	public int		iden;
	public int 		enchant;
	public int 		attr;
	public boolean 	isPurchase;

	public static DynamicShopItem create(NpcShopManager.ShopEntry e, int objId){
        CItemConstInfo item = CObjectDB.LoadItem().getTemplate(e.itemId);
	    if(item == null){
	        return null;
	    }
	    DynamicShopItem ditem = new DynamicShopItem();
	    ditem.objId		= objId;
	    ditem.itemId	= e.itemId;
	    ditem.name		= item.getName();
	    ditem.invId		= item.getGfxId();
	    ditem.count		= (int) e.count;
	    ditem.price		= (int) e.price;
	    ditem.iden		= item.getBless();
	    ditem.enchant	= e.enchant;
	    ditem.attr		= 0;
	    ditem.isPurchase	= e.purchase;
	    return ditem;
	}

	public static DynamicShopItem create(CShopItem sitem, int i, boolean isPurchase){
        CItemConstInfo item			= CObjectDB.LoadItem().getTemplate(sitem.getItemId());
		DynamicShopItem ditem	= new DynamicShopItem();
		ditem.objId			= i;
		ditem.itemId		= sitem.getItemId();
		ditem.name			= item.getName();
		ditem.invId			= item.getGfxId();
		ditem.count			= sitem.get_count();
		ditem.price			= sitem.getPrice();
		ditem.iden			= item.getBless();
		ditem.enchant		= sitem.getEnchant();
		ditem.attr			= 0;
		ditem.isPurchase	= isPurchase;
		return ditem;
	}

	public static DynamicShopItem create(CItem item, int count, int price, boolean isPurchase){
		DynamicShopItem ditem	= new DynamicShopItem(item.getChargeCount(), item.get_durability());
		ditem.objId			= item.getId();
		ditem.itemId		= item.getItemId();
		ditem.name			= item.getName();
		ditem.invId			= item.get_gfxid();
		ditem.count			= count;
		ditem.price			= price;
		if(!item.isIdentified())	ditem.iden	= -1;
		else						ditem.iden	= item.getBless();
		ditem.enchant		= item.getEnchantLevel();
		ditem.attr			= item.getAttrEnchantLevel();
		ditem.isPurchase	= isPurchase;
		return ditem;
	}

	public static DynamicShopItem create(ResultSet rs) throws Exception{
		DynamicShopItem ditem	= new DynamicShopItem();
		ditem.objId 	= rs.getInt("item_objid");
		ditem.itemId	= rs.getInt("item_id");
		ditem.name		= rs.getString("Item_name");
		ditem.invId		= rs.getInt("invgfx");
		ditem.count		= rs.getInt("count");
		ditem.price		= rs.getInt("price");
		ditem.iden		= DynamicShopStorage.getAppIden2PackIden(rs.getInt("iden"));
		ditem.enchant	= rs.getInt("enchant");
		ditem.attr		= rs.getInt("attr");
		ditem.isPurchase= rs.getBoolean("type");
		return ditem;
	}
}
