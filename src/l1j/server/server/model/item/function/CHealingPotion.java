// 회복 물약별 회복량 범위와 연출 정보를 불러온다. (GPL 3 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.item.function;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.File;
import java.util.Iterator;
import java.util.List;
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
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CPCParamDB;

@XmlAccessorType(XmlAccessType.FIELD)
public class CHealingPotion {

	private static final Logger _log = Logger.getLogger(CHealingPotion.class.getName());

	@XmlAccessorType(XmlAccessType.FIELD)
	@XmlRootElement(name = "ItemEffectList")
	private static class ItemEffectList implements Iterable<CHealingPotion> {
		@XmlElement(name = "Item")
		private List<CHealingPotion> _list;

		public Iterator<CHealingPotion> iterator() {
			return _list.iterator();
		}
	}

	@XmlAccessorType(XmlAccessType.FIELD)
	private static class Effect {
		@XmlAttribute(name = "Min")
		private int _min;

		private int getMin() {
			return _min;
		}

		@XmlAttribute(name = "Max")
		private int _max;

		private int getMax() {
			return _max;
		}

		@XmlAttribute(name = "GfxId")
		private int _gfxid;

		private int getGfxId() {
			return _gfxid;
		}

		@XmlAttribute(name = "MapId")
		private int _mapid;

		private int getMapId() {
			return _mapid;
		}
	}

	private static final String _path = "./data/xml/Item/HealingPotion.xml";

	private static volatile Int2ObjectMap<CHealingPotion> _dataMap = new Int2ObjectOpenHashMap<>();

	public static CHealingPotion get(int id) {
		return _dataMap.get(id);
	}

	@XmlAttribute(name = "ItemId")
	private int _itemId;

	private int getItemId() {
		return _itemId;
	}

	@XmlAttribute(name = "Remove")
	private int _remove;

	private int getRemove() {
		return _remove;
	}

	@XmlElement(name = "Effect")
	private Effect[] _effects;

	private Effect[] getEffects() {
		return _effects;
	}

	private static boolean loadXml(Int2ObjectMap<CHealingPotion> dataMap) {
		try {
			JAXBContext context = JAXBContext.newInstance(CHealingPotion.ItemEffectList.class);

			Unmarshaller um = context.createUnmarshaller();

			File file = new File(_path);
			ItemEffectList list = (ItemEffectList) um.unmarshal(file);

			for (CHealingPotion each : list) {
				if (CObjectDB.GetItem(each.getItemId()) == null) {
					System.out.print("아이템 ID " + each.getItemId() + " 의 템플릿이 발견되지 않았습니다.");
				} else {
					dataMap.put(each.getItemId(), each);
				}
			}
			return true;
		} catch (Exception e) {
			_log.log(Level.SEVERE, _path + "의 로드에 실패.", e);
			return false;
		}
	}

	public static synchronized void load() {
		Int2ObjectMap<CHealingPotion> dataMap = new Int2ObjectOpenHashMap<>(_dataMap);
		if (loadXml(dataMap)) _dataMap = dataMap;
	}

	public static synchronized void reload() {
		Int2ObjectMap<CHealingPotion> dataMap = new Int2ObjectOpenHashMap<>();
		if (loadXml(dataMap)) _dataMap = dataMap;
	}

	public boolean use(User pc, CItem item) {
		if (pc == null || item == null || pc.isItemTransferBusy()
				|| pc.getInventory().GetByServerID(item.getId()) != item
				|| item.getCount() <= 0) return false;
		if (pc.hasSkillEffect(CSkillId.DECAY_POTION)) {
			SC_ServerMessage.send(pc, 698);
			return false;
		}

		int maxChargeCount = item.getItem().getMaxChargeCount();
		int chargeCount = item.getChargeCount();
		if ((maxChargeCount > 0 && chargeCount <= 0)
				|| (getRemove() > 0 && (chargeCount > 0
						? chargeCount < getRemove() : item.getCount() < getRemove()))) {
			SC_ServerMessage.send(pc, 79);
			return false;
		}

		Effect effect = null;
		Effect[] effects = getEffects();
		for (int i = 0, n = effects.length; i < n; i++) {
			Effect each = effects[i];
			if (each.getMapId() != 0 && pc.getMapId() != each.getMapId()) {
				continue;
			}
			effect = each;
			break;
		}

		if (effect == null) {
			SC_ServerMessage.send(pc, 79);
			return false;
		}

		cancelAbsoluteBarrier(pc);
		long ss = SC_SkillSound.pack(pc.getId(), effect.getGfxId());
		SC_SkillSound.sendPacked(pc, ss);
		SC_SkillSound.broadcastPacked(pc, ss);

		SC_ServerMessage.send(pc, 77);

		int chance = effect.getMax() - effect.getMin();
		double healHp = effect.getMin();
		if (chance > 0) {
			healHp += GameRandom.nextInt(chance) + 1;
		}

		int addHealHpPer = pc.GetPotionRecRate() + CPCParamDB.hpPotionRecoveryBonus(pc.GetTotalStatCon(), pc.GetStatCon());

		int addHealHp = pc.GetPotionRecAmt();

		addHealHpPer = Math.min(100, addHealHpPer);

		healHp += (int)(healHp * (addHealHpPer / 100.0)) + addHealHp;

		if (pc.hasSkillEffect(CSkillId.DESPERADO)) {

			int 데페공격자레벨 = pc.Desperadolevel;

			int 회복악화방어 = pc.GetHealDefence();

			double 저하율 = ((100.0 - 데페공격자레벨) + 회복악화방어) / 100.0;

			저하율 = Math.max(0.0, Math.min(1.0, 저하율));

			healHp = (int) (healHp * 저하율);
		}

		if (pc.hasSkillEffect(CSkillId.POLLUTE_WATER)) {
			healHp /= 2;
		}

		if (pc.hasSkillEffect(CSkillId.게일디버프)) {
			healHp -= healHp * (Config.게일디버프 * 0.01);
		}

		if (pc.hasSkillEffect(CSkillId.혈맹버프회복)) {
			healHp +=  healHp *  (Config.혈맹버프회복 * 0.01);
		}

		if (pc.hasSkillEffect(CSkillId.PAP_DEATH_PORTION)) {
			pc.receiveDamage(pc, (int) healHp);
		} else {
            pc.healHp((int) healHp);
		}

		if (getRemove() > 0) {
			if (chargeCount > 0) {
				item.setChargeCount(chargeCount - getRemove());
				pc.getInventory().updateItem(item, CUserInventory.COL_CHARGE_COUNT);
			} else {
				pc.getInventory().DeleteItemAmount(item, getRemove());
			}
		}
		return true;
	}

	private void cancelAbsoluteBarrier(User pc) {
		if (pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) {
			pc.removeSkillEffect(CSkillId.ABSOLUTE_BARRIER);
			SC_PacketBox.send(pc, SC_PacketBox.UNLIMITED_ICON1, 43, false);
		}
	}
}
