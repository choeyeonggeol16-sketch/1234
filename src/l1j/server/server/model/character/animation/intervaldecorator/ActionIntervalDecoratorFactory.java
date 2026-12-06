package l1j.server.server.model.character.animation.intervaldecorator;

import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.character.combat.arena.dogfight.instance.DogFightInstance;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.character.skill.passive.PassiveID;

public class ActionIntervalDecoratorFactory {
	
	private static final Logger _log = Logger.getLogger(ActionIntervalDecoratorFactory.class.getName());
	
	public static final double HASTE_WALK_RETERADATION = 1.33D;
	public static final double BRAVE_WALK_RETERADATION = 1.33D;
	public static final double THIRD_WALK_RETERADATION = 1.1D;  //9프로
	
	public static final double HASTE_WALK_ACCELERATION = 1D / HASTE_WALK_RETERADATION;
	public static final double BRAVE_WALK_ACCELERATION = 1D / BRAVE_WALK_RETERADATION;
	public static final double THIRD_WALK_ACCELERATION = 1D / THIRD_WALK_RETERADATION;
	
	public static final double HASTE_RETARDATION = 1.33D;
	public static final double BRAVE_RETARDATION = 1.33D;
	public static final double THIRD_RETARDATION = 1.1D;
	public static final double ELF_RETARDATION = 1.12D;   
	
	public static final double ELF_ACCELERATION = 1D / ELF_RETARDATION;
	public static final double HASTE_ACCELERATION = 1D / HASTE_RETARDATION;
	public static final double BRAVE_ACCELERATION = 1D / BRAVE_RETARDATION;
	public static final double THIRD_ACCELERATION = 1D / THIRD_RETARDATION;

	private static final double FOCUS_WAVE_STAGE_1_ACCELERATION = 1D / 1.12D;
	private static final double FOCUS_WAVE_STAGE_2_ACCELERATION = 1D / (1.12D * 1.22D);
	private static final double FOCUS_WAVE_STAGE_3_ACCELERATION = 1D / (1.12D * 1.32D);
	
	
	
	public static final ActionIntervalDecorator<L1PcInstance> PC_WALK_DECORATOR = new ActionIntervalDecorator<L1PcInstance>(){
		@Override
		public double decoration(L1PcInstance owner, double interval) {
			if(owner.isHaste()) {
				interval *= HASTE_WALK_ACCELERATION;
			}
			else if(owner.hasSkillEffect(L1SkillId.SLOW)) {
				interval *= HASTE_WALK_RETERADATION;
			}
			// 2단가속, 블러드러스트, 허리케인, 댄싱, 와퍼, 홀리, 
			if(owner.isBrave() || owner.isBlood_lust() || owner.isElfBraveMagicShort() || owner.isElfBraveMagicLong() || 
					owner.isElfBrave() || owner.isFastMovable() || owner.isFruit() || owner.getFocusWaveLevel() != 0) {
				interval *= BRAVE_WALK_ACCELERATION;
			}
			if(owner.isDragonPearl()) {
				interval *= THIRD_WALK_ACCELERATION;
			}
			if(Config.USE_ACTION_TIME_LOGGING){
			    final double d = interval;
			    _log.fine(() -> String.format("이동속도 : %.2fms", d));
			}
			
			return interval;
		}
	};
	
	public static final ActionIntervalDecorator<L1PcInstance> PC_ATT_DECORATOR =
			(owner, interval) -> decoratePcAction(owner, interval, true);
	public static final ActionIntervalDecorator<L1PcInstance> PC_NON_ATTACK_DECORATOR =
			(owner, interval) -> decoratePcAction(owner, interval, false);

	private static double decoratePcAction(L1PcInstance owner, double interval, boolean weaponAttack) {
		if (owner.isHaste()) {
			interval *= HASTE_ACCELERATION;
		} else if (owner.hasSkillEffect(L1SkillId.SLOW)) {
			interval *= HASTE_RETARDATION;
		}
		final int focusLevel = owner.getFocusWaveLevel();
		if (weaponAttack) {
			switch (focusLevel) {
			case 1 -> interval *= FOCUS_WAVE_STAGE_1_ACCELERATION;
			case 2 -> interval *= FOCUS_WAVE_STAGE_2_ACCELERATION;
			case 3 -> interval *= FOCUS_WAVE_STAGE_3_ACCELERATION;
			default -> { }
			}
		} else if (focusLevel != 0) {
			// Spell, damage and other animations retain their existing Focus multiplier.
			interval *= THIRD_ACCELERATION;
		}
		if (weaponAttack && owner.isFruit() && owner.isPassive(PassiveID.DARK_HORSE.toInt())
				&& SkillUseHelper.weaponTypeIs(owner.getWeapon(), 17)) {
			interval *= THIRD_ACCELERATION;
		}
		if (owner.isBrave() || owner.isBlood_lust() || owner.isElfBraveMagicShort() || owner.isElfBraveMagicLong()) {
			interval *= BRAVE_ACCELERATION;
		}
		if (owner.isElfBrave()) {
			interval *= ELF_ACCELERATION;
		}
		if (owner.isDragonPearl()) {
			interval *= THIRD_ACCELERATION;
		}
		if (owner.hasSkillEffect(L1SkillId.WIND_SHACKLE)) {
			interval *= HASTE_WALK_RETERADATION;
		}
		if (Config.USE_ACTION_TIME_LOGGING) {
			final double duration = interval;
			_log.fine(() -> String.format("공격속도 : %.2fms", duration));
		}
		return interval;
	}
	
	public static final ActionIntervalDecorator<L1Character> CHA_WALK_DECORATOR = new ActionIntervalDecorator<L1Character>(){
		@Override
		public double decoration(L1Character owner, double interval) {
			if(owner instanceof L1CompanionInstance){
				interval -= (interval * ((L1CompanionInstance) owner).get_movedelay_reduce() * 0.01);
			}else if(owner instanceof DogFightInstance){
				interval -= (interval * ((DogFightInstance) owner).get_movedelay_reduce() * 0.01);
			}else{
				if(owner.isHaste()) {
					interval *= HASTE_WALK_ACCELERATION;
				}
				else if(owner.hasSkillEffect(L1SkillId.SLOW)) {
					interval *= HASTE_WALK_RETERADATION;
				}
				if(owner.getBraveSpeed() == 1) {
					interval *= BRAVE_WALK_ACCELERATION;
				}
				if(owner.hasSkillEffect(L1SkillId.WIND_SHACKLE)) {
					interval *= HASTE_WALK_RETERADATION;
				}
			}
			return interval;
		}
	};
	
	public static final ActionIntervalDecorator<L1Character> CHA_ATT_DECORATOR = new ActionIntervalDecorator<L1Character>(){
		@Override
		public double decoration(L1Character owner, double interval) {
			if(owner instanceof L1CompanionInstance){
				interval -= (interval * ((L1CompanionInstance) owner).get_attackdelay_reduce() * 0.01);
			}else if(owner instanceof DogFightInstance){
				interval -= (interval * ((DogFightInstance) owner).get_attackdelay_reduce() * 0.01);
			}else{
				if(owner.isHaste()) {
					interval *= HASTE_WALK_ACCELERATION;
				}
				else if(owner.hasSkillEffect(L1SkillId.SLOW)) {
					interval *= HASTE_WALK_RETERADATION;
				}
				if(owner.getBraveSpeed() == 1) {
					interval *= BRAVE_WALK_ACCELERATION;
				}
				if(owner.hasSkillEffect(L1SkillId.WIND_SHACKLE)) {
					interval *= HASTE_WALK_RETERADATION;
				}
			}
			return interval;	
		}
	};
	
	public static final ActionIntervalDecorator<L1Character> NULL_DECORATOR = new ActionIntervalDecorator<L1Character>(){
		@Override
		public double decoration(L1Character owner, double interval) {
			return interval;	
		}
	};
}
