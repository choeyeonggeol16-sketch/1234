
package l1j.server.swing;

import l1j.server.server.datatables.CObjectDB;
import java.lang.ref.WeakReference;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;

import javax.swing.ImageIcon;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.SQLUtil;

public class infomation extends javax.swing.JFrame {
    private static int cnt = 0;
    private static final int size = 580;
	private ImageIcon logo =  new ImageIcon("data/img/logo.jpg");			// 매니져 로도이미지
	private ImageIcon king_e;
	
    /** Creates new form NewJFrame */
    public infomation(L1PcInstance pcc) {
        initComponents(pcc);
        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);	
        this.setSize(274, this.getHeight()); // 274
        this.setLocation(300, 300);
		this.setResizable(false);
		this.setVisible(true);
        requestPrivateWarehouseView(pcc.getAccountName());
        final L1Clan clan = pcc.getClan();
        if (clan != null) requestClanWarehouseView(clan.getClanName());
    }

    // The administrator is a read-only observer, not a player warehouse view.
    private void requestPrivateWarehouseView(final String owner) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> requestPrivateWarehouseView(owner));
            return;
        }
        if (!isShowing()) return;
        final javax.swing.table.TableModel model = jTable3.getModel();
        final WeakReference<infomation> viewRef = new WeakReference<>(this);
        final WeakReference<javax.swing.table.TableModel> modelRef = new WeakReference<>(model);
        final int tab = jTabbedPane1.indexOfComponent(jScrollPane3);
        if (tab < 0) return;
        final int rowLimit = model.getRowCount();
        jTabbedPane1.setTitleAt(tab, "창고(조회중)");
        try {
            // Same account FIFO as the warehouse SQL writes. No player session,
            // warehouse lease, item registration or CIO callback is required.
            CacheD.getInstance().submitDbJobOrdered(CacheD.accountOrderKey(owner), () -> {
                try {
                    completePrivateWarehouseView(viewRef, modelRef, readPrivateWarehouseRows(owner, rowLimit), null);
                } catch (Exception failure) {
                    completePrivateWarehouseView(viewRef, modelRef, null, failure);
                }
            });
        } catch (RuntimeException failure) {
            completePrivateWarehouseView(viewRef, modelRef, null, failure);
        }
    }

    private static Object[][] readPrivateWarehouseRows(String owner, int rowLimit) throws java.sql.SQLException {
        final Object[][] rows = new Object[rowLimit][4];
        try (Connection con = DatabaseFactory.getInstance().getConnection();
                PreparedStatement query = con.prepareStatement(
                        "SELECT item_id,item_name,enchantlvl,count,bless FROM character_warehouse "
                        + "WHERE account_name=? ORDER BY id LIMIT ?")) {
            query.setString(1, owner);
            query.setInt(2, rowLimit);
            try (ResultSet result = query.executeQuery()) {
                for (int row = 0; row < rowLimit && result.next(); row++) {
                    final var template = CObjectDB.GetItem(result.getInt(1));
                    rows[row][0] = template == null ? result.getString(2) : template.getName();
                    rows[row][1] = result.getInt(3);
                    rows[row][2] = (template == null ? result.getInt(5) : template.getBless()) == 0;
                    rows[row][3] = result.getInt(4);
                }
            }
        }
        return rows;
    }

    private static void completePrivateWarehouseView(WeakReference<infomation> viewRef,
            WeakReference<javax.swing.table.TableModel> modelRef, Object[][] rows, Exception failure) {
        if (failure != null) {
            java.util.logging.Logger.getLogger(infomation.class.getName()).log(
                    java.util.logging.Level.WARNING, "Administrator warehouse inspection failed", failure);
        }
        javax.swing.SwingUtilities.invokeLater(() -> {
            final infomation view = viewRef.get();
            final javax.swing.table.TableModel model = modelRef.get();
            if (view == null || model == null || !view.isShowing() || view.jTable3.getModel() != model) return;
            final int tab = view.jTabbedPane1.indexOfComponent(view.jScrollPane3);
            if (tab < 0) return;
            if (rows == null) {
                view.jTabbedPane1.setTitleAt(tab, "창고(실패)");
                view.jTabbedPane1.setToolTipTextAt(tab, "창고 조회 실패. 창을 다시 열어 주세요.");
                return;
            }
            for (int row = 0; row < Math.min(rows.length, model.getRowCount()); row++) {
                for (int col = 0; col < 4; col++) model.setValueAt(rows[row][col], row, col);
            }
            view.jTabbedPane1.setTitleAt(tab, "창고");
            view.jTabbedPane1.setToolTipTextAt(tab, null);
        });
    }

    private void requestClanWarehouseView(final String owner) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> requestClanWarehouseView(owner));
            return;
        }
        if (!isShowing()) return;
        final javax.swing.table.TableModel model = jTable5.getModel();
        final WeakReference<infomation> viewRef = new WeakReference<>(this);
        final WeakReference<javax.swing.table.TableModel> modelRef = new WeakReference<>(model);
        final int tab = jTabbedPane1.indexOfComponent(jLayeredPane2);
        if (tab < 0) return;
        final int limit = model.getRowCount();
        jTabbedPane1.setTitleAt(tab, "혈맹(조회중)");
        try {
            CacheD.getInstance().submitDbJobOrdered(CacheD.accountOrderKey("clan:" + owner), () -> {
                try (Connection con = DatabaseFactory.getInstance().getConnection();
                        PreparedStatement query = con.prepareStatement(
                                "SELECT item_id,item_name,enchantlvl,count FROM clan_warehouse WHERE clan_name=? ORDER BY id LIMIT ?")) {
                    query.setString(1, owner);
                    query.setInt(2, limit);
                    final Object[][] rows = new Object[limit][4];
                    try (ResultSet result = query.executeQuery()) {
                        for (int row = 0; row < limit && result.next(); row++) {
                            final var template = CObjectDB.GetItem(result.getInt(1));
                            rows[row][0] = template == null ? result.getString(2) : template.getName();
                            rows[row][1] = result.getInt(3);
                            rows[row][2] = template != null && template.getBless() == 0;
                            rows[row][3] = result.getInt(4);
                        }
                    }
                    completeClanWarehouseView(viewRef, modelRef, rows, null);
                } catch (Exception failure) {
                    completeClanWarehouseView(viewRef, modelRef, null, failure);
                }
            });
        } catch (RuntimeException failure) { completeClanWarehouseView(viewRef, modelRef, null, failure); }
    }

    private static void completeClanWarehouseView(WeakReference<infomation> viewRef,
            WeakReference<javax.swing.table.TableModel> modelRef, Object[][] rows, Exception failure) {
        if (failure != null) java.util.logging.Logger.getLogger(infomation.class.getName()).log(
                java.util.logging.Level.WARNING, "Administrator pledge warehouse inspection failed", failure);
        javax.swing.SwingUtilities.invokeLater(() -> {
            final infomation view = viewRef.get();
            final javax.swing.table.TableModel model = modelRef.get();
            if (view == null || model == null || !view.isShowing() || view.jTable5.getModel() != model) return;
            final int tab = view.jTabbedPane1.indexOfComponent(view.jLayeredPane2);
            if (tab < 0) return;
            if (rows == null) { view.jTabbedPane1.setTitleAt(tab, "혈맹(조회 실패)"); return; }
            for (int row = 0; row < Math.min(rows.length, model.getRowCount()); row++)
                for (int col = 0; col < 4; col++) model.setValueAt(rows[row][col], row, col);
            view.jTabbedPane1.setTitleAt(tab, "혈맹");
        });
    }

    /** This method is called from within the constructor to
     * initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is
     * always regenerated by the Form Editor.
     */
    @SuppressWarnings({ "unchecked", "serial" })

    private void initComponents(L1PcInstance pc) {

        popup = new javax.swing.JPopupMenu();
        jMenuItem1 = new javax.swing.JMenuItem();
        jMenuItem2 = new javax.swing.JMenuItem();
        jMenuItem3 = new javax.swing.JMenuItem();
        layout1 = new javax.swing.JLayeredPane();
        iframe1 = new javax.swing.JInternalFrame();
        img = new javax.swing.JLabel();
        account = new javax.swing.JLabel();
        name = new javax.swing.JLabel();
        level = new javax.swing.JLabel();
        hp = new javax.swing.JLabel();
        mp = new javax.swing.JLabel();
        ac = new javax.swing.JLabel();
        mr = new javax.swing.JLabel();
        account2 = new javax.swing.JLabel();
        name2 = new javax.swing.JLabel();
        level2 = new javax.swing.JLabel();
        jLabel12 = new javax.swing.JLabel();
        hp2 = new javax.swing.JLabel();
        mp2 = new javax.swing.JLabel();
        ac2 = new javax.swing.JLabel();
        jLabel16 = new javax.swing.JLabel();
        jLabel17 = new javax.swing.JLabel();
        jLabel18 = new javax.swing.JLabel();
        jLabel19 = new javax.swing.JLabel();
        jLabel20 = new javax.swing.JLabel();
        jLabel21 = new javax.swing.JLabel();
        jLabel22 = new javax.swing.JLabel();
        jLabel23 = new javax.swing.JLabel();
        jLabel24 = new javax.swing.JLabel();
        jLabel25 = new javax.swing.JLabel();
        jLabel26 = new javax.swing.JLabel();
        jLabel27 = new javax.swing.JLabel();
        jLabel28 = new javax.swing.JLabel();
        jLabel29 = new javax.swing.JLabel();
        jLabel2 = new javax.swing.JLabel();
        jLayeredPane1 = new javax.swing.JLayeredPane();
        jInternalFrame1 = new javax.swing.JInternalFrame();
        jTabbedPane1 = new javax.swing.JTabbedPane();
        jLayeredPane2 = new javax.swing.JLayeredPane();
        jLabel1 = new javax.swing.JLabel();
        jLabel3 = new javax.swing.JLabel();
        jLabel4 = new javax.swing.JLabel();
        jLabel5 = new javax.swing.JLabel();
        jLabel6 = new javax.swing.JLabel();
        jLabel7 = new javax.swing.JLabel();
        jLabel8 = new javax.swing.JLabel();
        jLabel9 = new javax.swing.JLabel();
        jLabel10 = new javax.swing.JLabel();
        jLabel11 = new javax.swing.JLabel();
        jLayeredPane3 = new javax.swing.JLayeredPane();
        jScrollPane5 = new javax.swing.JScrollPane();
        jTable5 = new javax.swing.JTable();
        jScrollPane1 = new javax.swing.JScrollPane();
        jTable1 = new javax.swing.JTable();
        jScrollPane2 = new javax.swing.JScrollPane();
        jTable2 = new javax.swing.JTable();
        jScrollPane3 = new javax.swing.JScrollPane();
        jTable3 = new javax.swing.JTable();

        jMenuItem1.setText("자세히보기");
        jMenuItem1.setToolTipText("정보창을 늘리고 줄일수 있습니다.");
        jMenuItem1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jMenuItem1ActionPerformed(evt);
            }
        });
        popup.add(jMenuItem1);

        jMenuItem2.setText("새로고침");
        jMenuItem2.setToolTipText("정보를 새로 업데이트합니다.");
        jMenuItem2.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jMenuItem2ActionPerformed(evt);
            }
        });
        popup.add(jMenuItem2);

        jMenuItem3.setText("종료");
        jMenuItem3.setToolTipText("종료");
        jMenuItem3.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jMenuItem3ActionPerformed(evt);
            }
        });
        popup.add(jMenuItem3);

        setTitle("Server Character Intomation");
        setBounds(new java.awt.Rectangle(0, 0, 0, 0));
        setResizable(false);
		

        iframe1.setForeground(new java.awt.Color(0, 0, 255));
        iframe1.setTitle("Character Infomation");
        iframe1.setToolTipText("캐릭터 정보창");
        iframe1.setFrameIcon(logo); // NOI18N
        iframe1.setVisible(true);
        iframe1.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                iframe1MouseClicked(evt);
            }
        });
        ImageIcon i3=new ImageIcon("C:/Documents and Settings/zzaz/My Documents/Icon/jisoo1021_1_m.gif");

        img.setBackground(new java.awt.Color(0, 0, 0));
        img.setForeground(new java.awt.Color(255, 255, 255));
        img.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
       String ClassId = "";
        switch(pc.getClassId()){
        case 0:ClassId = "data/img/남군주.jpg";break;
        case 1:ClassId = "data/img/여군주.jpg";break;
        case 61:ClassId = "data/img/남기사.jpg";break;
        case 48:ClassId = "data/img/여기사.jpg";break;
        case 138:ClassId = "data/img/남요정.jpg";break;
        case 37:ClassId = "data/img/여요정.jpg";break;
        case 734:ClassId = "data/img/남법사.jpg";break;
        case 1186:ClassId = "data/img/여법사.jpg";break;
        case 2786:ClassId = "data/img/남다엘.jpg";break;
        case 2796:ClassId = "data/img/여다엘.jpg";break;
        case 6658:ClassId = "data/img/남용기사.jpg";break;
        case 6661:ClassId = "data/img/여용기사.jpg";break;
        case 6671:ClassId = "data/img/남환술사.jpg";break;
        case 6650:ClassId = "data/img/여환술사.jpg";break;
        case 12490:ClassId = "data/img/남전사.jpg";break;
        case 12494:ClassId = "data/img/여전사.jpg";break;
        
        }
        king_e =  new ImageIcon(ClassId);
       img.setIcon(king_e);
       img.setHorizontalTextPosition(javax.swing.JLabel.CENTER);
        img.setBorder(javax.swing.BorderFactory.createEtchedBorder());

        account.setFont(new java.awt.Font("굴림", 1, 12));
        account.setForeground(new java.awt.Color(0, 0, 255));
        account.setText("계정명 : ");

        name.setFont(new java.awt.Font("굴림", 1, 12));
        name.setForeground(new java.awt.Color(0, 0, 255));
        name.setText("캐릭명 : ");

        level.setFont(new java.awt.Font("굴림", 1, 12));
        level.setForeground(new java.awt.Color(0, 0, 255));
        level.setText("레   벨 : ");

        hp.setFont(new java.awt.Font("굴림", 1, 12));
        hp.setForeground(new java.awt.Color(0, 0, 255));
        hp.setText("체   력 : ");

        mp.setFont(new java.awt.Font("굴림", 1, 12));
        mp.setForeground(new java.awt.Color(0, 0, 255));
        mp.setText("마   력 : ");

        ac.setFont(new java.awt.Font("굴림", 1, 12));
        ac.setForeground(new java.awt.Color(0, 0, 255));
        ac.setText("방어력 : ");

        mr.setFont(new java.awt.Font("굴림", 1, 12));
        mr.setForeground(new java.awt.Color(0, 0, 255));
        mr.setText("마법방어력 : ");       

        account2.setText(pc.getAccountName());

        name2.setText(pc.getName());	
		
        level2.setText(Integer.toString(pc.getLevel()));

        jLabel12.setText("Lv");

        hp2.setText(Integer.toString(pc.getMaxHp()));

        mp2.setText(Integer.toString(pc.getMaxMp()));

        ac2.setText(Integer.toString(pc.getAc()));

        jLabel16.setText(Integer.toString(pc.GetMDefend()));

        jLabel17.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel17.setForeground(new java.awt.Color(0, 153, 51));
        jLabel17.setText("* 캐릭터 스텟정보 *");

        jLabel18.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel18.setForeground(new java.awt.Color(0, 0, 255));
        jLabel18.setText("힘    : ");

        jLabel19.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel19.setForeground(new java.awt.Color(0, 0, 255));
        jLabel19.setText("덱스 : ");

        jLabel20.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel20.setForeground(new java.awt.Color(0, 0, 255));
        jLabel20.setText("콘    : ");

        jLabel21.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel21.setForeground(new java.awt.Color(0, 0, 255));
        jLabel21.setText("위즈       : ");

        jLabel22.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel22.setForeground(new java.awt.Color(0, 0, 255));
        jLabel22.setText("인트      : ");

        jLabel23.setFont(new java.awt.Font("굴림", 1, 12));
        jLabel23.setForeground(new java.awt.Color(0, 0, 255));
        jLabel23.setText("카리스마 : ");

        jLabel24.setText(Integer.toString(pc.GetStatStr()));

        jLabel25.setText(Integer.toString(pc.GetStatDex()));

        jLabel26.setText(Integer.toString(pc.GetStatCon()));

        jLabel27.setText(Integer.toString(pc.GetStatWis()));

        jLabel28.setText(Integer.toString(pc.GetStatInt()));

        jLabel29.setText(Integer.toString(pc.GetStatCha()));

        jLabel2.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel2.setForeground(new java.awt.Color(255, 0, 0));		
		String clas;
		switch(pc.getType()){
		    case 0:clas = "King";break;
			case 1:clas = "Knight";break;
			case 2:clas = "Elf";break;
			case 3:clas = "Wizard";break;
			case 4:clas = "Darkelf";break;			
			default:clas = "(에러)";break;
		}
        jLabel2.setText(clas);

        javax.swing.GroupLayout iframe1Layout = new javax.swing.GroupLayout(iframe1.getContentPane());
        iframe1.getContentPane().setLayout(iframe1Layout);
        iframe1Layout.setHorizontalGroup(
            iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(iframe1Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(iframe1Layout.createSequentialGroup()
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(img, javax.swing.GroupLayout.PREFERRED_SIZE, 103, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addGap(34, 34, 34)
                                .addComponent(jLabel2)))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(account)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(account2, javax.swing.GroupLayout.DEFAULT_SIZE, 69, Short.MAX_VALUE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(name)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(name2, javax.swing.GroupLayout.DEFAULT_SIZE, 69, Short.MAX_VALUE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(level)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(level2, javax.swing.GroupLayout.PREFERRED_SIZE, 25, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel12, javax.swing.GroupLayout.PREFERRED_SIZE, 19, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(hp)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(hp2, javax.swing.GroupLayout.DEFAULT_SIZE, 67, Short.MAX_VALUE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(mp)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(mp2, javax.swing.GroupLayout.DEFAULT_SIZE, 67, Short.MAX_VALUE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(ac)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(ac2, javax.swing.GroupLayout.PREFERRED_SIZE, 43, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(mr)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel16, javax.swing.GroupLayout.PREFERRED_SIZE, 43, javax.swing.GroupLayout.PREFERRED_SIZE)))
                        .addGap(105, 105, 105))
                    .addComponent(jLabel17)
                    .addGroup(iframe1Layout.createSequentialGroup()
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel18)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel24))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel19)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel25))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel20)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel26)))
                        .addGap(30, 30, 30)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel23)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel29))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel22)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel28))
                            .addGroup(iframe1Layout.createSequentialGroup()
                                .addComponent(jLabel21)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(jLabel27)))))
                .addContainerGap())
        );
        iframe1Layout.setVerticalGroup(
            iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(iframe1Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(iframe1Layout.createSequentialGroup()
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(account)
                            .addComponent(account2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(name)
                            .addComponent(name2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(level)
                            .addComponent(level2)
                            .addComponent(jLabel12))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(hp)
                            .addComponent(hp2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(mp)
                            .addComponent(mp2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(ac)
                            .addComponent(ac2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(mr)
                            .addComponent(jLabel16)))
                    .addGroup(iframe1Layout.createSequentialGroup()
                        .addComponent(img, javax.swing.GroupLayout.PREFERRED_SIZE, 125, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(jLabel2)))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jLabel17)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel18)
                    .addComponent(jLabel21)
                    .addComponent(jLabel24)
                    .addComponent(jLabel27))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel19)
                    .addComponent(jLabel22)
                    .addComponent(jLabel25)
                    .addComponent(jLabel28))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(iframe1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel20)
                    .addComponent(jLabel23)
                    .addComponent(jLabel26)
                    .addComponent(jLabel29))
                .addContainerGap(40, Short.MAX_VALUE))
        );

        iframe1.setBounds(0, 0, 270, 310);
        layout1.add(iframe1, javax.swing.JLayeredPane.DEFAULT_LAYER);
        try {
            iframe1.setMaximum(true);
        } catch (java.beans.PropertyVetoException e1) {
            e1.printStackTrace();
        }

        jInternalFrame1.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        jInternalFrame1.setTitle("Etc Infomation");
        jInternalFrame1.setToolTipText("기타 정보창");
        jInternalFrame1.setFrameIcon(logo); // NOI18N
        jInternalFrame1.setVisible(true);

        jLabel1.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel1.setForeground(new java.awt.Color(0, 0, 255));
        jLabel1.setText("아지트    : ");
        jLabel1.setBounds(10, 90, 70, 15);
        jLayeredPane2.add(jLabel1, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLabel3.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel3.setForeground(new java.awt.Color(0, 0, 255));
        jLabel3.setText("혈맹아디 : ");
        jLabel3.setBounds(10, 30, 70, 15);
        jLayeredPane2.add(jLabel3, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLabel4.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel4.setForeground(new java.awt.Color(0, 0, 255));
        jLabel4.setText("혈맹군주 : ");
        jLabel4.setBounds(10, 50, 70, 15);
        jLayeredPane2.add(jLabel4, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLabel5.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel5.setForeground(new java.awt.Color(0, 0, 255));
        jLabel5.setText("소유성    : ");
        jLabel5.setBounds(10, 70, 70, 15);
        jLayeredPane2.add(jLabel5, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLabel6.setFont(new java.awt.Font("굴림", 1, 12)); // NOI18N
        jLabel6.setForeground(new java.awt.Color(0, 0, 255));
        jLabel6.setText("혈맹이름 : ");
        jLabel6.setBounds(10, 10, 70, 15);
        jLayeredPane2.add(jLabel6, javax.swing.JLayeredPane.DEFAULT_LAYER);
        L1Clan clan = null;        
       if (pc.getClanname() != null){
            clan = CWorld.getInstance().getClan(pc.getClanid());
       }
		String Castle = "";
		String House = "";
		String ClanName = "";
		String ClanId = "";
		String LeaderName = "";
		if(clan != null){
		  House = mesod(Integer.toString(clan.getHouseId()));
		  ClanName = clan.getClanName();
		  ClanId = Integer.toString(clan.getClanId());
		  LeaderName = clan.getLeaderName();
			switch(clan.getCastleId()){
			case 1:Castle = "켄트성";break;
			case 2:Castle = "오크 요새";break;
			case 3:Castle = "윈다우드성";break;
			case 4:Castle = "기란성";break;
			case 5:Castle = "하이네성";break;
			case 6:Castle = "지저성";break;
			case 7:Castle = "아덴성";break;
			case 8:Castle = "디아드 요새";break;
			default:Castle = "(없음)";break;
		}
		}else if(clan == null){
			ClanName = "(혈맹 없음)";			
		}
		
        jLabel7.setText(House);
        jLabel7.setBounds(80, 90, 110, 15);
        jLayeredPane2.add(jLabel7, javax.swing.JLayeredPane.DEFAULT_LAYER);
       
        jLabel8.setText(ClanName);        
        jLabel8.setBounds(80, 10, 110, 15);
        jLayeredPane2.add(jLabel8, javax.swing.JLayeredPane.DEFAULT_LAYER);
        
        jLabel9.setText(ClanId);
        jLabel9.setBounds(80, 30, 110, 15);
        jLayeredPane2.add(jLabel9, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLabel10.setText(LeaderName);
        jLabel10.setBounds(80, 50, 110, 15);
        jLayeredPane2.add(jLabel10, javax.swing.JLayeredPane.DEFAULT_LAYER);		

        jLabel11.setText(Castle);
        jLabel11.setBounds(80, 70, 110, 15);
        jLayeredPane2.add(jLabel11, javax.swing.JLayeredPane.DEFAULT_LAYER);
        
		Object[][] layta1 = new Object[180][4];
        jTable5.setModel(new javax.swing.table.DefaultTableModel(layta1,          
            new String [] {
                "이름", "인챈", "축복", "갯수"
            }
        ) {
            @SuppressWarnings("rawtypes")
			Class[] types = new Class [] {
                java.lang.String.class, java.lang.Integer.class, java.lang.Boolean.class, java.lang.Integer.class
            };
            boolean[] canEdit = new boolean [] {
                false, false, false, false
            };

            @SuppressWarnings("rawtypes")
			public Class getColumnClass(int columnIndex) {
                return types [columnIndex];
            }

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        jTable5.getTableHeader().setReorderingAllowed(false);
        jScrollPane5.setViewportView(jTable5);
        jTable5.getColumnModel().getColumn(0).setResizable(false);
        jTable5.getColumnModel().getColumn(0).setPreferredWidth(220);
        jTable5.getColumnModel().getColumn(1).setResizable(false);
        jTable5.getColumnModel().getColumn(2).setResizable(false);
        jTable5.getColumnModel().getColumn(3).setResizable(false);
       

        jScrollPane5.setBounds(0, 0, 280, 140);
        jLayeredPane3.add(jScrollPane5, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jLayeredPane3.setBounds(0, 110, 280, 140);
        jLayeredPane2.add(jLayeredPane3, javax.swing.JLayeredPane.DEFAULT_LAYER);

        jTabbedPane1.addTab("혈맹", jLayeredPane2);		

        jTable1.setModel(new javax.swing.table.DefaultTableModel(skills(pc),
            new String [] {
                "스킬이름", "마법종류"
            }
        ) {
            @SuppressWarnings("rawtypes")
			Class[] types = new Class [] {
                java.lang.String.class, java.lang.String.class
            };
            boolean[] canEdit = new boolean [] {
                false, false
					
            };

            public Class getColumnClass(int columnIndex) {
                return types [columnIndex];
            }

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        jTable1.getTableHeader().setReorderingAllowed(false);
        jScrollPane1.setViewportView(jTable1);
        jTable1.getColumnModel().getColumn(0).setResizable(false);
        jTable1.getColumnModel().getColumn(1).setResizable(false);

        jTabbedPane1.addTab("스킬", jScrollPane1);		
		Object[][] layta = new Object[180][4];		
		int p = -1;
			for (Object itemObject : pc.getInventory().getItems()) {
			L1ItemInstance itemf = (L1ItemInstance) itemObject;	
		    layta[++p][0] = itemf.getName();			
			layta[p][1] = itemf.getEnchantLevel();
			if(itemf.getItem().getBless() == 0){layta[p][2] = true;
			}else{layta[p][2] = false;}			
			layta[p][3] = itemf.getCount();
				
		}
			
        jTable2.setModel(new javax.swing.table.DefaultTableModel(layta,           
            new String [] {
                "이름", "인챈", "축복", "갯수"
            }
        ) {
            Class[] types = new Class [] {
                java.lang.String.class, java.lang.Integer.class, java.lang.Boolean.class, java.lang.Integer.class
            };
            boolean[] canEdit = new boolean [] {
                false, false, false, false
            };

            public Class getColumnClass(int columnIndex) {
                return types [columnIndex];
            }

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        jTable2.getTableHeader().setReorderingAllowed(false);
        jScrollPane2.setViewportView(jTable2);
        jTable2.getColumnModel().getColumn(0).setResizable(false);
        jTable2.getColumnModel().getColumn(0).setPreferredWidth(220);
        jTable2.getColumnModel().getColumn(1).setResizable(false);
        jTable2.getColumnModel().getColumn(2).setResizable(false);
        jTable2.getColumnModel().getColumn(3).setResizable(false);

        jTabbedPane1.addTab("아이템", jScrollPane2); 		
        Object[][] layta2 = new Object[180][4];

    jTable3.setModel(new javax.swing.table.DefaultTableModel(layta2,           
        new String [] {
            "이름", "인챈", "축복", "갯수"
        }
        ) {
            Class[] types = new Class [] {
                java.lang.String.class, java.lang.Integer.class, java.lang.Boolean.class, java.lang.Integer.class
            };
            boolean[] canEdit = new boolean [] {
                false, false, false, false
            };

            public Class getColumnClass(int columnIndex) {
                return types [columnIndex];
            }

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        jTable3.getTableHeader().setReorderingAllowed(false);
        jScrollPane3.setViewportView(jTable3);
        jTable3.getColumnModel().getColumn(0).setResizable(false);
        jTable3.getColumnModel().getColumn(0).setPreferredWidth(220);
        jTable3.getColumnModel().getColumn(1).setResizable(false);
        jTable3.getColumnModel().getColumn(2).setResizable(false);
        jTable3.getColumnModel().getColumn(3).setResizable(false);

        jTabbedPane1.addTab("창고", jScrollPane3);

        javax.swing.GroupLayout jInternalFrame1Layout = new javax.swing.GroupLayout(jInternalFrame1.getContentPane());
        jInternalFrame1.getContentPane().setLayout(jInternalFrame1Layout);
        jInternalFrame1Layout.setHorizontalGroup(
            jInternalFrame1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jTabbedPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 286, Short.MAX_VALUE)
        );
        jInternalFrame1Layout.setVerticalGroup(
            jInternalFrame1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jTabbedPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 286, Short.MAX_VALUE)
        );

        jInternalFrame1.setBounds(0, 0, 290, 290);
        jLayeredPane1.add(jInternalFrame1, javax.swing.JLayeredPane.DEFAULT_LAYER);
        try {
            jInternalFrame1.setMaximum(true);
        } catch (java.beans.PropertyVetoException e1) {
            e1.printStackTrace();
        }

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addComponent(layout1, javax.swing.GroupLayout.PREFERRED_SIZE, 271, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jLayeredPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 292, Short.MAX_VALUE))
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jLayeredPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 312, Short.MAX_VALUE)
            .addComponent(layout1, javax.swing.GroupLayout.DEFAULT_SIZE, 312, Short.MAX_VALUE)
        );
		
        pack();
    }// </editor-fold>//GEN-END:initComponents

private void iframe1MouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_iframe1MouseClicked
// TODO add your handling code here:
    if(evt.getButton() == evt.BUTTON3){
        popup.show(iframe1, evt.getX(), evt.getY());
    }
}//GEN-LAST:event_iframe1MouseClicked
/** 크게작게하기 */
private void jMenuItem1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jMenuItem1ActionPerformed
// TODO add your handling code here:
    /** 크게하기 */
    if(cnt == 0){
        jMenuItem1.setText("간단히보기");
        cnt = 1;
        this.setSize(size, this.getHeight());
    }else{
        jMenuItem1.setText("자세히보기");
        cnt = 0;
        this.setSize(274, this.getHeight());
    }
}//GEN-LAST:event_jMenuItem1ActionPerformed

private void jMenuItem2ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jMenuItem2ActionPerformed
	/** 서버가 실행중이면 */
   // if(chocco.serverstart){
  //      javax.swing.JOptionPane.showMessageDialog(this, "서비스 준비중입니다.", "Server Message", javax.swing.JOptionPane.INFORMATION_MESSAGE);
	/** 서버가 실행중이지 않다면 */
  //  }else{
   //     javax.swing.JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", "Server Message", javax.swing.JOptionPane.ERROR_MESSAGE);
   // }     
}

private void jMenuItem3ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jMenuItem2ActionPerformed
	dispose();	
	//chocco.inf = false;
}

private String mesod(String id) {
		Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		String bong = "";
		try {
			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("SELECT location FROM house WHERE house_id=?");
			pstm.setString(1, id);
			rs = pstm.executeQuery();
			bong = rs.getString("location");
		} catch (Exception e) {
			e.getLocalizedMessage();
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
		return bong;
	}

    private String[][] skills(L1PcInstance pc) {
        int[] ids = pc.CopyAcquiredSkills();
        String[][] result = new String[Math.max(100, ids.length)][2];
        CSkillDB definitions = CSkillDB.getInstance();
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            L1Skills skill = definitions.getTemplate(id);
            result[i][0] = skill == null ? String.valueOf(id) : skill.getName();
            if (id >= 1 && id <= 80) result[i][1] = "일반마법";
            else if (id >= 87 && id <= 91) result[i][1] = "기사마법";
            else if (id >= 97 && id <= 111) result[i][1] = "흑정령마법";
            else if (id >= 113 && id <= 120) result[i][1] = "군주마법";
            else if (id >= 129 && id <= 176) result[i][1] = "정령마법";
            else if (id >= 177 && id <= 200) result[i][1] = "용언마법";
            else if (id >= 201 && id <= 224) result[i][1] = "환술마법";
            else result[i][1] = "잘못된정보";
        }
        return result;
    }


    private javax.swing.JLabel ac;
    private javax.swing.JLabel ac2;
    private javax.swing.JLabel account;
    private javax.swing.JLabel account2;
    private javax.swing.JLabel hp;
    private javax.swing.JLabel hp2;
    private javax.swing.JInternalFrame iframe1;
    private javax.swing.JLabel img;
    private javax.swing.JInternalFrame jInternalFrame1;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel10;
    private javax.swing.JLabel jLabel11;
    private javax.swing.JLabel jLabel12;
    private javax.swing.JLabel jLabel16;
    private javax.swing.JLabel jLabel17;
    private javax.swing.JLabel jLabel18;
    private javax.swing.JLabel jLabel19;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JLabel jLabel20;
    private javax.swing.JLabel jLabel21;
    private javax.swing.JLabel jLabel22;
    private javax.swing.JLabel jLabel23;
    private javax.swing.JLabel jLabel24;
    private javax.swing.JLabel jLabel25;
    private javax.swing.JLabel jLabel26;
    private javax.swing.JLabel jLabel27;
    private javax.swing.JLabel jLabel28;
    private javax.swing.JLabel jLabel29;
    private javax.swing.JLabel jLabel3;
    private javax.swing.JLabel jLabel4;
    private javax.swing.JLabel jLabel5;
    private javax.swing.JLabel jLabel6;
    private javax.swing.JLabel jLabel7;
    private javax.swing.JLabel jLabel8;
    private javax.swing.JLabel jLabel9;
    private javax.swing.JLayeredPane jLayeredPane1;
    private javax.swing.JLayeredPane jLayeredPane2;
    private javax.swing.JLayeredPane jLayeredPane3;
    private javax.swing.JMenuItem jMenuItem1;
    private javax.swing.JMenuItem jMenuItem2;
    private javax.swing.JMenuItem jMenuItem3;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JScrollPane jScrollPane3;
    private javax.swing.JScrollPane jScrollPane5;
    private javax.swing.JTabbedPane jTabbedPane1;
    private javax.swing.JTable jTable1;
    private javax.swing.JTable jTable2;
    private javax.swing.JTable jTable3;
    private javax.swing.JTable jTable5;
    private javax.swing.JLayeredPane layout1;
    private javax.swing.JLabel level;
    private javax.swing.JLabel level2;
    private javax.swing.JLabel mp;
    private javax.swing.JLabel mp2;
    private javax.swing.JLabel mr;
    private javax.swing.JLabel name;
    private javax.swing.JLabel name2;
    private javax.swing.JPopupMenu popup;

}
