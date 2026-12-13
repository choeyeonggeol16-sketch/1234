// 관리 창에서 선택한 대상에게 아이템을 지급한다.
package l1j.server.swing;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.GroupLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextField;
import javax.swing.LayoutStyle;
import javax.swing.SwingConstants;
import javax.swing.WindowConstants;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.CItemConstInfo;

public class Give extends JFrame {

	public Give(User pcc) {
		initComponents(pcc.getName());
		setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		this.setSize(221,this.getHeight());
		this.setLocation(300, 300);
		this.setResizable(false);
		this.setVisible(true);
	}

	@SuppressWarnings("unchecked")
	private void initComponents(String playerName) {

		PcName = new JLabel();
		ItemNum1 = new JLabel();
		ItemCount1 = new JLabel();
		ItemNum = new JTextField();
		ItemCount = new JTextField();
		ItemEn1 = new JLabel();
		ItemEn = new JTextField();
		GiveOk = new JButton();
		GiveCancel = new JButton();

		setTitle("아이템주기");

		PcName.setHorizontalAlignment(SwingConstants.CENTER);
		PcName.setText(playerName);

		ItemNum1.setHorizontalAlignment(SwingConstants.CENTER);
		ItemNum1.setText("아이템 번호");

		ItemCount1.setHorizontalAlignment(SwingConstants.CENTER);
		ItemCount1.setText("아이템 수량");

		ItemEn1.setHorizontalAlignment(SwingConstants.CENTER);
		ItemEn1.setText("아이템 인챈");
		ItemEn.setText("0");

		GiveOk.setText("선물주기");
		GiveOk.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent evt) {
				GiveOkActionPerformed(evt);
			}
		});

		GiveCancel.setText("취소");
		GiveCancel.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent evt) {
				GiveCancelActionPerformed(evt);
			}
		});

		GroupLayout layout = new GroupLayout(getContentPane());
		getContentPane().setLayout(layout);
		layout.setHorizontalGroup(
				layout.createParallelGroup(GroupLayout.Alignment.LEADING)
				.addGroup(layout.createSequentialGroup()
				.addGap(28, 28, 28)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.LEADING, false)
				.addComponent(ItemNum1, GroupLayout.DEFAULT_SIZE, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(ItemCount1, GroupLayout.DEFAULT_SIZE, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(ItemEn1, GroupLayout.DEFAULT_SIZE, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
				.addComponent(GiveOk, GroupLayout.Alignment.TRAILING))
				.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.TRAILING)
				.addComponent(ItemEn, GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(ItemCount, GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(ItemNum, GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE)
				.addComponent(GiveCancel, GroupLayout.DEFAULT_SIZE, 81, Short.MAX_VALUE))
				.addGap(24, 24, 24))
				.addGroup(layout.createSequentialGroup()
				.addGap(76, 76, 76)
				.addComponent(PcName, GroupLayout.PREFERRED_SIZE, 67, GroupLayout.PREFERRED_SIZE)
				.addContainerGap(78, Short.MAX_VALUE))
		);
		layout.setVerticalGroup(
				layout.createParallelGroup(GroupLayout.Alignment.LEADING)
				.addGroup(layout.createSequentialGroup()
				.addContainerGap()
				.addComponent(PcName)
				.addGap(18, 18, 18)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
				.addComponent(ItemNum1)
				.addComponent(ItemNum, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
				.addComponent(ItemCount1)
				.addComponent(ItemCount, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
				.addComponent(ItemEn1)
				.addComponent(ItemEn, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE))
				.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED)
				.addGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
				.addComponent(GiveOk)
				.addComponent(GiveCancel))
				.addContainerGap(22, Short.MAX_VALUE))
		);
		pack();
	}

	private void GiveOkActionPerformed(ActionEvent evt) {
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

		User pc = CWorld.getInstance().getPlayer(PcName.getText());
		if (pc == null || pc.isLogoutStarted()) {
			JOptionPane.showMessageDialog(this, "해당 캐릭터가 접속 중이 아닙니다.");
			return;
		}
		CItemConstInfo template = CObjectDB.GetItem(itemId);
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
			Logger.getLogger(Give.class.getName()).log(Level.WARNING,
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

	private static int grant(CUserInventory inventory, CItemConstInfo template, int requested, int enchant) {
		synchronized (inventory) {
			if (inventory.getOwner().isLogoutStarted()) return 0;
			CItem probe = new CItem(template);
			int count = Math.min(requested, CInventory.MAX_AMOUNT - inventory.GetItemAmount(template.getItemId()));
			if (!template.isStackable()) count = Math.min(count, CUserInventory.MAX_SIZE - inventory.getSize());
			if (count <= 0) return 0;
			if (inventory.CheckAddable(probe, count, false) != CInventory.OK) {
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

	private void GiveCancelActionPerformed(ActionEvent evt) {
		dispose();
	}

	private JButton GiveCancel;
	private JButton GiveOk;
	private JTextField ItemCount;
	private JLabel ItemCount1;
	private JTextField ItemEn;
	private JLabel ItemEn1;
	private JTextField ItemNum;
	private JLabel ItemNum1;
	private JLabel PcName;
}
