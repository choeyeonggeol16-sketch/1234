package l1j.server.server.model.Instance;

import java.util.ArrayList;

import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;
import l1j.server.server.model.shop.dynamic.DynamicShopStorage;
import l1j.server.server.templates.L1Npc;

public class CMerchant extends L1NpcInstance {
    private static final long serialVersionUID = 1L;

    private int _state;
    private volatile ArrayList<DynamicShopItem> m_SellingGoods;
    private volatile ArrayList<DynamicShopItem> m_BuyingGoods;
    private String _shopName;

    public CMerchant(L1Npc template) {
        super(template);
    }

    @Override
    public void onPerceive(L1PcInstance perceivedFrom) {
        if (perceivedFrom == null) return;
        if (SC_WorldPutObject.get(perceivedFrom.getNetConnection(), this)) {
            perceivedFrom.addKnownObject(this);
        }
    }

    @Override
    public void onTalkAction(L1PcInstance player) {
    }

    public int getState() {
        return _state;
    }

    public void setState(int state) {
        _state = state;
    }

    @Override
    public String getShopName() {
        return _shopName;
    }

    public void setShopName(String name) {
        _shopName = name;
    }

    @Override
    public void disposeShopInfo() {
        disposeSellings();
        disposePurchasings();
    }

    @Override
    public ArrayList<DynamicShopItem> getSellings() {
        return m_SellingGoods;
    }

    public void setSellings(ArrayList<DynamicShopItem> list) {
        m_SellingGoods = list;
    }

    public DynamicShopItem findSellings(int objid) {
        return findListing(m_SellingGoods, objid);
    }

    public void updateSellings(int objid, int count) {
        updateListing(m_SellingGoods, objid, count);
    }

    public void addSellings(DynamicShopItem item) {
        if (m_SellingGoods == null) m_SellingGoods = new ArrayList<>(7);
        m_SellingGoods.add(item);
    }

    public void disposeSellings() {
        m_SellingGoods = null;
    }

    @Override
    public ArrayList<DynamicShopItem> getPurchasings() {
        return m_BuyingGoods;
    }

    public void setPurchasings(ArrayList<DynamicShopItem> list) {
        m_BuyingGoods = list;
    }

    public DynamicShopItem findPurchasings(int objid) {
        return findListing(m_BuyingGoods, objid);
    }

    public void updatePurchasings(int objid, int count) {
        updateListing(m_BuyingGoods, objid, count);
    }

    public void addPurchasings(DynamicShopItem item) {
        if (m_BuyingGoods == null) m_BuyingGoods = new ArrayList<>(7);
        m_BuyingGoods.add(item);
    }

    public void disposePurchasings() {
        m_BuyingGoods = null;
    }

    private static DynamicShopItem findListing(ArrayList<DynamicShopItem> list, int objid) {
        if (list == null) return null;
        for (int i = 0, size = list.size(); i < size; i++) {
            DynamicShopItem item = list.get(i);
            if (item.objId == objid) return item;
        }
        return null;
    }

    private void updateListing(ArrayList<DynamicShopItem> list, int objid, int count) {
        DynamicShopItem item = findListing(list, objid);
        if (item == null) return;
        if (item.count <= count) {
            list.remove(item);
            DynamicShopStorage.deleteProcess(this, item.objId);
        } else {
            item.count -= count;
            DynamicShopStorage.updateProcess(this, item);
        }
    }
}
