package l1j.server.server.model.item;

import l1j.server.server.datatables.CObjectDB;
import java.io.File;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.Unmarshaller;
import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import l1j.server.Config;
import java.util.ArrayList;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.RandomBoxItemAnnouncer.Announcement;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.L1EtcItem;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

@XmlAccessorType(XmlAccessType.FIELD)
public class L1TreasureBox {

	private static Logger _log = Logger.getLogger(L1TreasureBox.class.getName());

	@XmlAccessorType(XmlAccessType.FIELD)
	@XmlRootElement(name = "TreasureBoxList")
	private static class TreasureBoxList implements Iterable<L1TreasureBox> {
		@XmlElement(name = "TreasureBox")
		private List<L1TreasureBox> _list;

		public Iterator<L1TreasureBox> iterator() {
			return _list.iterator();
		}
	}

	@XmlAccessorType(XmlAccessType.FIELD)
	private static class Item {
		@XmlAttribute(name = "ItemId")
		private int _itemId;

		@XmlAttribute(name = "Count")
		private int _count;

		@XmlAttribute(name = "Enchant")
		private int _enchant;

		@XmlAttribute(name = "Attr")
		private int _attr;

		@XmlAttribute(name = "Identi")
		private boolean _identified;
		
		@XmlAttribute(name = "Time")
		private int _time;
		
		@XmlAttribute(name = "Bless")
		private int _bless = 1;
		
		private int _chance;

		@XmlAttribute(name = "Chance")
		private void setChance(double chance) {
			_chance = (int) (chance * 10000);
		}

		public int getItemId() {
			return _itemId;
		}

		public int getCount() {
			return _count;
		}

		// 아이템 인첸트 레벨
		public int getEnchant() {
			return _enchant;
		}

		// 속성 인첸트 레벨
		public int getAttr() {
			return _attr;
		}

		// 확인 상태
		public boolean getIdentified() {
			return _identified;
		}

		public double getChance() {
			return _chance;
		}
		
		public int getTime(){
			return _time;
		}
		
		public int getBless(){
			return _bless;
		}
	}

	enum TYPE {
		RANDOM, SPECIFIC, RANDOM_SPECIFIC
	}

	private static final String PATH = "./data/xml/Item/TreasureBox.xml";

	// Build a complete new definition snapshot before publishing it. A reload
	// must not keep definitions deleted from the XML or expose a partial map.
	private static volatile HashMap<Integer, L1TreasureBox> _dataMap = new HashMap<>();

	public static L1TreasureBox get(int id) {
		return _dataMap.get(id);
	}

	@XmlAttribute(name = "ItemId")
	private int _boxId;

	@XmlAttribute(name = "Type")
	private TYPE _type;

	private int getBoxId() {
		return _boxId;
	}

	private TYPE getType() {
		return _type;
	}

	@XmlElement(name = "Item")
	private CopyOnWriteArrayList<Item> _items;

	private List<Item> getItems() {
		return _items;
	}

	private int _totalChance;

	private int getTotalChance() {
		return _totalChance;
	}

	private void init() {
		for (Item each : getItems()) {
			_totalChance += each.getChance();
			if (CObjectDB.GetItem(each.getItemId()) == null) {
				getItems().remove(each);
				_log.warning("아이템 ID " + each.getItemId() + " 의 템플릿이 발견되지 않았습니다.");
				System.out.println("아이템 ID " + each.getItemId() + " 의 템플릿이 발견되지 않았습니다.");
			}
		}
		if (getType() == TYPE.RANDOM && getTotalChance() != 1000000) {
			_log.warning("ID " + getBoxId() + "의 확률의 합계가 100%가 되지 않습니다.");
			System.out.println("ID " + getBoxId() + "의 확률의 합계가 100%가 되지 않습니다.");
		}
	}

	public static boolean load() {
		// System.out.print("■ 트래져박스 데이터 .......................... ");
		try {
			JAXBContext context = JAXBContext.newInstance(L1TreasureBox.TreasureBoxList.class);

			Unmarshaller um = context.createUnmarshaller();

			File file = new File(PATH);
			TreasureBoxList list = (TreasureBoxList) um.unmarshal(file);

			final HashMap<Integer, L1TreasureBox> next = new HashMap<>();
			for (L1TreasureBox each : list) {
				each.init();
				next.put(each.getBoxId(), each);
			}
			_dataMap = next;
			return true;
		} catch (Exception e) {
			_log.log(Level.SEVERE, PATH + "의 로드에 실패.", e);
			return false;
			//System.exit(0);
		}
		// System.out.println("■ 로딩 정상 완료 " + timer.get() + "ms");
	}


    // Invalid/unconfigured boxes fail closed rather than using the legacy reward-first path.
    public boolean supportsAtomicOpen() { return true; }

    private static final int[] ERZABE_REWARDS = {3000090,3000096,41148};
    private static final int[] SANDWORM_REWARDS = {3000092,3000091,3000095,3000094,210125,5559};
    private static final int[] ANCIENT_WEAPON_ENCHANT = {
        0,0,0,1,1,1,2,2,0,0,0,1,1,1,2,2,3,3,3,1,2,3,4,4,0,0,0,1,
        1,1,2,2,0,0,0,1,1,1,2,6,3,3,3,1,2,3,4,4,5,1,2,3,7
    };
    private static final int[] ANCIENT_ARMOR_ENCHANT = {
        0,0,0,1,1,1,2,2,0,0,0,1,1,1,2,2,3,3,3,1,2,3,4,4,0,0,0,1,
        1,1,2,2,0,0,0,1,1,1,2,2,3,3,3,1,2,3,4,4,5
    };

    public void openAtomic(L1PcInstance pc, L1ItemInstance source) {
        openAtomic(pc,source,null);
    }

    /** All inventory and optional clan SQL changes commit in one CacheD receipt.
     * The callback (also used by starter support items) runs only after owner replay.
     */
    public void openAtomic(L1PcInstance pc, L1ItemInstance source, Runnable afterCommitted) {
        openAtomic(pc, source, null, afterCommitted);
    }

    /** Optional item-use settlement is staged before the same inventory COMMIT.
     * The callback must only stage SQL, never change live owner state.
     */
    public void openAtomic(L1PcInstance pc, L1ItemInstance source,
                           java.util.function.Consumer<L1InventoryTransaction> prepareSettlement,
                           Runnable afterCommitted) {
        if (pc == null || source == null || source.getItemId() != getBoxId()
                || pc.getInventory().GetByServerID(source.getId()) != source) return;
        final int boxId=getBoxId();
        final boolean erzabe=boxId==30102 && pc._ErzabeBox;
        final boolean sandworm=boxId==30103 && pc._SandwormBox;
        if (!erzabe && !sandworm && (_type==null || _items==null || _items.isEmpty())) {
            SC_SystemMessage.send(pc,"보물상자 보상 설정을 확인해 주세요.");return;
        }
        if (!erzabe && !sandworm && _type!=TYPE.SPECIFIC && _totalChance<=0) {
            SC_SystemMessage.send(pc,"보물상자 확률 설정을 확인해 주세요.");return;
        }
        final int roll=(erzabe || sandworm || _type==TYPE.SPECIFIC) ? -1
                : GameRandom.nextInt(_totalChance);
        final int specialReward=erzabe ? ERZABE_REWARDS[GameRandom.nextInt(ERZABE_REWARDS.length)]
                : sandworm ? SANDWORM_REWARDS[GameRandom.nextInt(SANDWORM_REWARDS.length)] : 0;
        final int delay=((L1EtcItem)source.getItem()).get_delayEffect();
        final long now=System.currentTimeMillis();
        final l1j.server.server.model.L1Clan clan=(_type==TYPE.SPECIFIC
                && boxId==Config.보스한입상자번호 && Config.혈맹포인트여부2
                && pc.getClanid()!=0) ? pc.getClan() : null;
        final int pointDelta=clan==null ? 0 : Config.혈맹포인트카운트22;
        final int clanId=clan==null ? 0 : clan.getClanId();
        final String clanName=clan==null ? null : clan.getClanName();
        try (L1InventoryTransaction tx=L1InventoryTransaction.begin(
                pc,CacheD.accountOrderKey("item-use:"+pc.getId()))) {
            if (delay>0 && afterCommitted==null) tx.change(source,image->image.SetLastUsedMillis(now));
            else if (!tx.debit(source,1)) return;
            final ArrayList<Announcement> outputs=new ArrayList<>();
            if (specialReward!=0) {
                prepareReward(tx,outputs,specialReward,1,0,0,1,0,now,true);
            } else {
                int chance=0;
                boolean picked=false;
                for (Item spec : getItems()) {
                    final boolean selected;
                    if (_type==TYPE.SPECIFIC) selected=true;
                    else if (_type==TYPE.RANDOM_SPECIFIC && spec.getChance()==0) selected=true;
                    else if (!picked) {
                        chance=Math.addExact(chance,(int)spec.getChance());
                        selected=roll<chance;
                        if(selected) picked=true;
                    } else selected=false;
                    if (!selected) continue;
                    int enchant=spec.getEnchant();
                    if (boxId==3000045)
                        enchant=ANCIENT_WEAPON_ENCHANT[GameRandom.nextInt(ANCIENT_WEAPON_ENCHANT.length)];
                    else if (boxId>=3000038 && boxId<=3000044)
                        enchant=ANCIENT_ARMOR_ENCHANT[GameRandom.nextInt(ANCIENT_ARMOR_ENCHANT.length)];
                    prepareReward(tx,outputs,spec.getItemId(),spec.getCount(),enchant,
                            _type==TYPE.SPECIFIC ? spec.getAttr():0,spec.getBless(),
                            spec.getTime(),now,spec.getChance()>0);
                    // Legacy RANDOM_SPECIFIC terminates after random success:
                    // fixed rewards later in XML were never awarded.
                    if (_type!=TYPE.SPECIFIC && spec.getChance()>0) break;
                }
            }
            if (outputs.isEmpty()) {
                SC_SystemMessage.send(pc,"보물상자 보상을 확인하지 못했습니다.");return;
            }
            if (pointDelta>0)
                l1j.server.server.datatables.ClanTable.stageWarPointDelta(tx,clan,pointDelta);
            if (prepareSettlement != null) prepareSettlement.accept(tx);
            tx.onFailure(()->SC_SystemMessage.send(pc,
                    "보물상자 사용을 저장하지 못했습니다. 보유 아이템을 확인해 주세요."));
            final TYPE boxType = _type;
            final Runnable onCommitted=()->{
                if(erzabe) pc._ErzabeBox=false;
                if(sandworm) pc._SandwormBox=false;
                if(pointDelta>0) clan.addWarPointCommitted(pointDelta);
                RandomBoxItemAnnouncer.announceCommitted(pc, boxId, boxType, erzabe || sandworm, outputs);
                try { SC_SkillSound.send(pc,pc.getId(),470); }
                catch(RuntimeException e){_log.log(Level.WARNING,"Treasure sound failed",e);}
                try { pc.getSharedReuseDelaysOfItems().UseDelayShareItem(source); }
                catch(RuntimeException e){_log.log(Level.WARNING,"Treasure item delay failed",e);}
                if(afterCommitted!=null) {
                    try { afterCommitted.run(); }
                    catch(RuntimeException e){
                        _log.log(Level.SEVERE,"Committed treasure follow-up failed",e);
                        if(prepareSettlement!=null) throw e;
                    }
                }
            };
            if(prepareSettlement==null) tx.commit(onCommitted);
            else tx.commitAfterInventoryRelease(onCommitted);
        } catch(RuntimeException failure) {
            _log.log(Level.WARNING,"Atomic treasure preparation failed: "+boxId+" / "+pc.getId(),failure);
            SC_SystemMessage.send(pc,"보물상자 처리를 확정하지 못했습니다. 아이템 상태를 확인해 주세요.");
        }
    }

    private void prepareReward(L1InventoryTransaction tx,ArrayList<Announcement> outputs,
                               int itemId,int count,int enchant,int attr,int bless,
                               int minutes,long now,boolean randomReward) {
        if(count<=0) throw new IllegalStateException("Nonpositive treasure reward: "+itemId);
        // Never register a speculative reward in CWorld before its DB receipt.
        // ItemTable.createItem() publishes immediately and leaves a ghost on rollback.
        final l1j.server.server.templates.L1Item template=CObjectDB.GetItem(itemId);
        if(template==null) throw new IllegalStateException("Missing treasure reward: "+itemId);
        L1ItemInstance reward=new L1ItemInstance(template,count);
        reward.setId(l1j.server.server.IdFactory.getInstance().nextId());
        reward.setEnchantLevel(enchant);reward.setBless(bless);
        reward.setIdentified(true);
        if(_type==TYPE.SPECIFIC) reward.setAttrEnchantLevel(attr);
        if(minutes>0) reward.SetEndTimeMillis(Math.addExact(now,
                Math.multiplyExact(60000L,(long)minutes)));
        L1ItemInstance staged=tx.grant(reward);
        if(staged==null) throw new IllegalStateException("Cannot prepare treasure grant: "+itemId);
        outputs.add(new Announcement(staged.getId(),itemId,reward.getLogName(),reward.getName(),randomReward));
    }
}
