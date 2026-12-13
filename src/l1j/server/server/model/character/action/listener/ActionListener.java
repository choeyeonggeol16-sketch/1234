// 요청한 행동을 등록된 명령과 대조하고 실행할 동작을 찾는다.
package l1j.server.server.model.character.action.listener;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public interface ActionListener {
	public boolean eqauls_action(String action);
	public String to_action(User pc, CWorldObject target);
	public ActionListener deep_copy();
	public ActionListener deep_copy(ActionListener listener);
	public ActionListener drain(ActionListener listener);
	public boolean is_action();
	public void dispose();
}
