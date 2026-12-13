package l1j.server.swing;
 
import java.awt.Color;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import l1j.server.Server;
import l1j.server.server.model.Instance.CManager;

public class ServerStart extends JFrame { 

	private static final long serialVersionUID = 1L;
	
	private static CManager _mngr;
	
	public ServerStart() {
		
		if (_mngr == null) {
			_mngr = CManager.getInstance();
		}
		
		javax.swing.JLabel status = chocco.first;
		PublishStatus(status, "로딩 중", Color.red, false);
		if (!Server.startGameServer()) {
			PublishStatus(status, "서버 초기화 실패", Color.red, false);
			return;
		}
		Server.ClosingMent();
		PublishStatus(status, "오픈 완료", Color.green, true);
	}

	private static void PublishStatus(javax.swing.JLabel target, String text, Color color, boolean ready) {
		if (target == null) return;
		javax.swing.SwingUtilities.invokeLater(() -> {
			if (target != chocco.first) return;
			target.setText(text);
			target.setForeground(color);
			if (ready) JOptionPane.showMessageDialog(javax.swing.SwingUtilities.getWindowAncestor(target),
					"서버 가동 완료", "", JOptionPane.INFORMATION_MESSAGE);
		});
	}
}
