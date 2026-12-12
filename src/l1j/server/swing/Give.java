/**
 *
 * @author user
 */

package l1j.server.swing;

import l1j.server.server.datatables.CObjectDB;
import javax.swing.JOptionPane;

import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.L1Item;

public class Give extends javax.swing.JFrame {

	/** Creates new form Give */
	public Give(L1PcInstance pcc) {
		initComponents(pcc.getName());
		setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);        
		this.setSize(221,this.getHeight()); // 274
		this.setLocation(300, 300);
		this.setResizable(false);
		this.setVisible(true);
	}

	@SuppressWarnings("unchecked")
	// 
	private void initComponents(String playerName) {

		PcName = new javax.swing.JLabel();
		ItemNum1 = new javax.swing.JLabel();
		ItemCount1 = new javax.swing.JLabel();
		ItemNum = new javax.swing.JTextField();
		ItemCount = new javax.swing.JTextField();
		ItemEn1 = new javax.swing.JLabel();
		ItemEn = new javax.swing.JTextField();
		GiveOk = new javax.swing.JButton();
		GiveCancel = new javax.swing.JButton();

		setTitle("아이템주기");

		PcName.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
		PcName.setText(playerName);

		ItemNum1.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
		ItemNum1.setText("아이템 번호");

		ItemCount1.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
		ItemCount1.setText("아이템 수량");

		ItemEn1.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
		ItemEn1.setText("아이템 인챈");
		ItemEn.setText("0");
		
		GiveOk.setText("선물주기");
		GiveOk.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent evt) {
				GiveOkActionPerformed(evt);
			}
		});

		GiveCancel.setText("취소");
		GiveCancel.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent evt) {
				GiveCancelActionPerformed(evt);
			}
		});

		javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
		getContentPane().setLayout(layout);
		layout.setHorizontalGroup(
				layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
				.addGroup(layout.createSequentialGroup()
				.addGap(28, 28, 28)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
				.addComponent(ItemNum1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(ItemCount1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(ItemEn1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(GiveOk, javax.swing.GroupLayout.Alignment.TRAILING))
				.addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
				.addComponent(ItemEn, javax.swing.GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(ItemCount, javax.swing.GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(ItemNum, javax.swing.GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(GiveCancel, javax.swing.GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE))
				.addGap(24, 24, 24))
				.addGroup(layout.createSequentialGroup()
				.addGap(76, 76, 76)
				.addComponent(PcName, javax.swing.GroupLayout.PREFERRED_SIZE, 67, javax.swing.GroupLayout.PREFERRED_SIZE)
				.addContainerGap(78, Short.MAX_VALUE))
		);
		layout.setVerticalGroup(
				layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
				.addGroup(layout.createSequentialGroup()
				.addContainerGap()
				.addComponent(PcName)
				.addGap(18, 18, 18)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
				.addComponent(ItemNum1)
				.addComponent(ItemNum, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
				.addComponent(ItemCount1)
				.addComponent(ItemCount, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
				.addComponent(ItemEn1)
				.addComponent(ItemEn, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
				.addComponent(GiveOk)
				.addComponent(GiveCancel))
				.addContainerGap(22, Short.MAX_VALUE))
		);
		pack();
	}

	private void GiveOkActionPerformed(java.awt.event.ActionEvent evt) {
		final int itemId;
		final int count;
		final int enchant;
		try {
			itemId = Integer.parseInt(ItemNum.getText().trim());
			count = Integer.parseInt(ItemCount.getText().trim());
			enchant = Integer.parseInt(ItemEn.getText().trim());
		} catch (NumberFormatException invalid) {
			JOptionPane.showMessageDialog(this, "아이템 번호, 수량, 인챈을 숫자로 입력하세요.");
			return;
		}

		L1PcInstance pc = CWorld.getInstance().getPlayer(PcName.getText());
		if (pc == null || pc.isLogoutStarted()) {
			JOptionPane.showMessageDialog(this, "해당 캐릭터가 접속 중이 아닙니다.");
			return;
		}
		L1Item template = CObjectDB.GetItem(itemId);
		if (template == null) {
			JOptionPane.showMessageDialog(this, "아이템 번호를 확인하세요.");
			return;
		}
		if (count <= 0 || count > CInventory.MAX_AMOUNT || enchant < -128 || enchant > 127
				|| !AccessoryEnchantCap.canCreate(itemId, enchant)) {
			JOptionPane.showMessageDialog(this, "수량과 인챈 범위를 확인하세요.");
			return;
		}

		final int granted;
		try {
			granted = grant(pc.getInventory(), template, count, enchant);
		} catch (RuntimeException failure) {
			java.util.logging.Logger.getLogger(Give.class.getName()).log(java.util.logging.Level.WARNING,
					"Manager grant failed for character " + pc.getId() + ", item " + itemId, failure);
			JOptionPane.showMessageDialog(this, "지급 중 오류가 발생했습니다. 다시 지급하기 전에 보유 수량을 확인하세요.");
			dispose();
			return;
		}
		if (granted == 0) {
			JOptionPane.showMessageDialog(this, "지급 실패. 인벤토리 공간과 무게를 확인하세요.");
			return;
		}
		String name = template.getName();
		if (template.getType2() == 1 || template.getType2() == 2) {
			name = (enchant >= 0 ? "+" : "") + enchant + " " + name;
		}
		try {
			SC_SystemMessage.SafeSend(pc, "운영자가 " + name + " " + granted + "개를 지급했습니다.");
		} finally {
			JOptionPane.showMessageDialog(this, pc.getName() + " — " + name + " " + granted + "/" + count + "개 지급");
			dispose();
		}
	}

	private static int grant(CUserInventory inventory, L1Item template, int requested, int enchant) {
		synchronized (inventory) {
			if (inventory.getOwner().isLogoutStarted()) return 0;
			// Probe with a detached image. Only the inventory registers rows it keeps.
			L1ItemInstance probe = new L1ItemInstance(template);
			int count = Math.min(requested, CInventory.MAX_AMOUNT - inventory.GetItemAmount(template.getItemId()));
			if (!template.isStackable()) count = Math.min(count, CUserInventory.MAX_SIZE - inventory.getSize());
			if (count <= 0) return 0;
			if (inventory.CheckAddable(probe, count, false) != CInventory.OK) {
				// Preserve partial grants without iterating once per unit of a large stack.
				int low = 0;
				int high = count - 1;
				while (low < high) {
					int mid = low + (high - low + 1) / 2;
					if (inventory.CheckAddable(probe, mid, false) == CInventory.OK) low = mid;
					else high = mid - 1;
				}
				count = low;
			}
			if (count == 0 || inventory.CreateOrAddItem(template.getItemId(), count, enchant) == null) return 0;
			return count;
		}
	}

	private void GiveCancelActionPerformed(java.awt.event.ActionEvent evt) {		
		dispose();
	}

	private javax.swing.JButton GiveCancel;
	private javax.swing.JButton GiveOk;
	private javax.swing.JTextField ItemCount;
	private javax.swing.JLabel ItemCount1;
	private javax.swing.JTextField ItemEn;
	private javax.swing.JLabel ItemEn1;
	private javax.swing.JTextField ItemNum;
	private javax.swing.JLabel ItemNum1;
	private javax.swing.JLabel PcName;
}
