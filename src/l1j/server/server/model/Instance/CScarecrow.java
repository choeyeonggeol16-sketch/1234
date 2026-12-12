package l1j.server.server.model.Instance;

import l1j.server.server.model.HateInfoList;


import l1j.server.Config;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.item.Exp.CalcExp;

import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.CNPCClassConst;

import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
public class CScarecrow extends CNPC {

	private static final long serialVersionUID = 1L;

	public CScarecrow(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User player) {
		CAttackAction.attackScarecrow(player, this);
	}

	/** Reward hook: called only for a confirmed hit, before damage is calculated. */
	public void onTrainingHitBeforeDamage(User player) {
		if (player.getLevel() < Config.SCARELEVEL && !player.isNoPlayerCK()) {
			CalcExp.calcExp(player, getId(), HateInfoList.Snapshot.Single(player, 1, 0), getExp());
		}
	}

	/** Training display and rotation hook; no HP commit for the scarecrow. */
	public void onTrainingHitAfterDamage(User player, int dmg) {
		if (getNpcId() == 7320088) {
			SC_SystemMessage.send(player, "\\aH현재 물리대미지 : [ \\aA" + dmg + "\\aH ]");
		}
		if (getHeading() < 7) {
			setHeading(getHeading() + 1);
		} else {
			setHeading(0);
		}
		SC_ChangeHeading.broadcast(this);
	}

	@Override
	public void onTalkAction(User playerInstance) {}
	public void onFinalAction() {}
	public void doFinalAction() {}
}
