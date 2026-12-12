package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

public abstract class RaidBossSkill{
	// bsr is boss skill range.
	public static final int BSRTYPE_ONCE	= 1;	// 한 대상만을
	public static final int BSRTYPE_LINE	= 2;	// 한 라인을
	public static final int BSRTYPE_FRONT	= 4;	// 전방
	public static final int BSRTYPE_RECT	= 8;	// 정 사각형
	public static final int BSRTYPE_SCREEN	= 16;	// 화면 내 전체.
	
	protected int			_actid; 
	protected int			_type;
	protected int			_range;
	protected int			_dmgMin;
	protected int			_dmgMax;
	protected int			_effectId;
	protected int			_ratio;
	protected boolean		_isMagic;

	public void setActionId(int actid){
		_actid 	= actid;
	}
	public void setType(int type){
		_type	= type;
	}
	public void setRange(int range){
		_range 	= range;
	}
	public void setDamageMin(int dmg){
		_dmgMin = dmg;
	}
	public void setDamageMax(int dmg){
		_dmgMax = dmg;
	}
	public void setEffectId(int effectId){
		_effectId = effectId;
	}
	public void setRatio(int raito){
		_ratio = raito;
	}
	public void setIsMagic(boolean b){
		_isMagic = b;
	}
	
	protected int getSafeActId(){
		return 19;
	}

	public void sleepAction(CNPC own, int actionId) throws Exception{
		EActionCodes code = EActionCodes.fromInt(actionId);
		if(code == null){
			Thread.sleep(500);
			return;
		}
		Thread.sleep(own.getCurrentSpriteInterval(code));
	}
	
	public void sleep(long l) throws Exception{
		Thread.sleep(l);
	}
	public abstract void action(CNPC own, ArrayList<User> pcs);
	public abstract void actionNoDelay(CNPC own, ArrayList<User> pcs);
	
	protected boolean isRange(CNPC own, User pc){
		if(own.getMapId() != pc.getMapId())
			return false;
		
		if((_type & BSRTYPE_ONCE) > 0)
			return isDistance(own.getX(), own.getY(), pc.getX(), pc.getY());
		else if((_type & BSRTYPE_LINE) > 0)
			return isLine(own, pc);
		else if((_type & BSRTYPE_FRONT) > 0)
			return isInFront(own, pc);
		else if((_type & BSRTYPE_RECT) > 0){
			int div = _range / 2;
			return isInRectangle(own.getX() - div, own.getY() - div,
					own.getX() + div, own.getY() + div, pc.getX(), pc.getY());
		}else if((_type & BSRTYPE_SCREEN) > 0)
			return own.isInScreen(pc);
		else
			return false;
	}
	
	protected boolean isInRectangle(int left, int top, int right, int bottom, int x, int y){
		return (left <= x && top <= y && right >= x && bottom >= y); 
	}
	
	protected boolean isInFront(CCreature own, CCreature tar){
		if(!GameUtils.isWideAroundDirection(own, tar))
			return false;
		return isDistance(own.getX(), own.getY(), tar.getX(), tar.getY());
	}
	
	protected boolean isLine(CCreature own, CCreature tar){
		return own.glanceCheck(tar.getX(), tar.getY());
	}
	
	protected boolean isDistance(int ox, int oy, int tx, int ty){
		return GameUtils.getDistance(ox, oy, tx, ty) <= _range;
	}
	
	protected int calcDamageForValakas(CCreature attacker, User pc){
		if(pc.hasSkillEffect(CSkillId.IMMUNE_TO_HARM) && GameRandom.nextInt(100) <= RaidLoadManager.MRS_BS_VALA_IMMUNEBLADE){
			SC_OnlyEffect.send(pc, pc.getId(), 15961);
            SC_OnlyEffect.broadcastFast(pc, pc.getId(), 15961);
			pc.removeSkillEffect(CSkillId.IMMUNE_TO_HARM);
		}
		
		return GameUtils.calcDamage(attacker, pc, _dmgMin, _dmgMax, _isMagic, true, true);
	}
	
	protected int calcDamage(CCreature attacker, User pc){
		return GameUtils.calcDamage(attacker, pc, _dmgMin, _dmgMax, _isMagic, true, false);
	}
	
	protected boolean isSkillSet(CNPC own, User pc){
		if(pc == null || pc.isDead() || !isRange(own, pc))
			return false;
		
		if(!CCreatureSkillMod.CanGetDamageHP(pc))
			return false;
		
		if(_isMagic){
			if(GameUtils.isCounterMagic(pc))
				return false;
			
			if(!GameUtils.isMagicSuccess(own, pc, _ratio))
				return false;
		}
		
		return true;
	}
	
	public boolean isAbsoluteBarrier(User pc){
		return pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER);
	}
	
	public boolean setAbsoluteBarrierDestroy(User pc){
		if(GameRandom.nextInt(100) <= RaidLoadManager.MRS_BS_VALA_ABSOLUTEBLADE){
			pc.removeSkillEffect(CSkillId.ABSOLUTE_BARRIER);
			SC_OnlyEffect.send(pc, pc.getId(), 15835);
            SC_OnlyEffect.broadcast(pc, pc.getId(), 15835);
			return true;
		}
		return false;
	}
}

