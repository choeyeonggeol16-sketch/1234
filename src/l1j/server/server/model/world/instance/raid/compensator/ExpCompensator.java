package l1j.server.server.model.world.instance.raid.compensator;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;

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
			L1PcInstance pc = (L1PcInstance)obj;
            final double credit = _exp * Config.RATE_XP * ExpTable.getPenaltyRate(pc.getLevel());
            if (!Double.isFinite(credit) || credit < 1.0) return;
            // addExp applies the level transition. Save the resulting state
            // without a second login-style reconciliation.
            pc.addExp((int) credit);
			pc.save();
		}catch(Exception e){
			e.printStackTrace();
		}
	}
}
