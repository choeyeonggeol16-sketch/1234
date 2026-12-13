// 레이드에 참가한 캐릭터에게 경험치를 지급한다.
package l1j.server.server.model.world.instance.raid.compensator;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.User;

public class ExpCompensator implements CompensatorElement{
	private int _exp;

	public ExpCompensator(int exp){
		_exp = exp;
	}

	@Override
	public void compensate(Object obj) {
		if(_exp <= 0)
			return;

		try{
			User pc = (User)obj;
            final double credit = _exp * Config.RATE_XP * ExpTable.getPenaltyRate(pc.getLevel());
            if (!Double.isFinite(credit) || credit < 1.0) return;
            pc.addExp((int) credit);
			pc.save();
		}catch(Exception e){
			e.printStackTrace();
		}
	}
}
