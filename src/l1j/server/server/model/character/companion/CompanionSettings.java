package l1j.server.server.model.character.companion;


import l1j.server.server.model.item.CDefinitionScript;


public class CompanionSettings {
	public static int FRIEND_SHIP_MAX_GUAGE = 100000;
	public static double FRIEND_SHIP_BY_EXP;
	public static int FRIEND_SHIP_TO_MARBLE;
	public static int EXP_SCALE;
	public static int COMPANION_MAX_LEVEL;
	public static double HIT_BY_LEVEL;
	public static double HIT_BY_LEVEL_DIFF;
	public static int MINIMUM_HIT;
	public static int MAXIMUM_HIT;
	public static double DMG_BY_LEVEL;
	public static double DMG_BY_LEVEL_DIFF;
	public static double REDUCTION_BY_MR;
	public static double REDUCTION_BY_ELEMENTAL;
	public static double MAGNIFICATION_BY_CRITICAL;
	public static int MINIMUM_DMG;
	public static int MAXIMUM_DMG;
	public static int REGENERATION_TICK_SECONDS;
	public static long COMBO_DURATION_MILLIS;
	public static double MAGNIFICATION_BY_COMBO;
	public static double COMBO_ATTACK_DELAY_REDUCE;
	public static double COMBO_MOVE_DELAY_REDUCE;
	public static int MAX_STAT;
	public static int EXP_SAFETY_ITEMID;
	public static double MAGNIFICATION_BY_PET_TO_PC;
	public static double MAGNIFICATION_BY_PC_TO_PET;
	public static volatile int TRANING_INITIALIZE_HOUR;
	public static int TRANING_EXP_BY_LEVEL;
	public static double TRANING_PERCENT_BY_EXP;
	public static int TRANING_NEED_ITEM_ID;
	public static int TRANING_NEED_ITEM_COUNT;
	public static int TRANING_NEED_FRIEND_SHIP;
	public static int TRANING_MIN_LEVEL;
	public static int EXP_RESTORE_NEED_ADENA;
	public static int OBLIVION_NEED_ADENA;
	public static int STATS_INITIALIZED_ITEM_ID;
	public static int STATS_INITIALIZED_NEED_LEVEL;
	public static int WILD_BLOOD_ITEM_ID;
	public static int ELIXIR_MAX_USE_COUNT;
	public static int ELIXIR_MIN_USE_LEVEL;
	public static int ELIXIR_BY_LEVEL;
	public static int ELIXIR_STR_ITEM_ID;
	public static int ELIXIR_CON_ITEM_ID;
	public static int ELIXIR_INT_ITEM_ID;
	public static int NAME_CHANGED_ITEM_ID;
	public static double EXP_BY_MASTER_EXP;
	public static void do_load(){
		int loaded_EXP_SCALE = EXP_SCALE;
		double loaded_FRIEND_SHIP_BY_EXP = FRIEND_SHIP_BY_EXP;
		int loaded_FRIEND_SHIP_TO_MARBLE = FRIEND_SHIP_TO_MARBLE;
		int loaded_COMPANION_MAX_LEVEL = COMPANION_MAX_LEVEL;
		double loaded_HIT_BY_LEVEL = HIT_BY_LEVEL;
		double loaded_HIT_BY_LEVEL_DIFF = HIT_BY_LEVEL_DIFF;
		int loaded_MINIMUM_HIT = MINIMUM_HIT;
		int loaded_MAXIMUM_HIT = MAXIMUM_HIT;
		double loaded_DMG_BY_LEVEL = DMG_BY_LEVEL;
		double loaded_DMG_BY_LEVEL_DIFF = DMG_BY_LEVEL_DIFF;
		double loaded_REDUCTION_BY_MR = REDUCTION_BY_MR;
		double loaded_REDUCTION_BY_ELEMENTAL = REDUCTION_BY_ELEMENTAL;
		double loaded_MAGNIFICATION_BY_CRITICAL = MAGNIFICATION_BY_CRITICAL;
		int loaded_MINIMUM_DMG = MINIMUM_DMG;
		boolean hasMinimumDmg = false;
		int loaded_MAXIMUM_DMG = MAXIMUM_DMG;
		int loaded_REGENERATION_TICK_SECONDS = REGENERATION_TICK_SECONDS;
		long loaded_COMBO_DURATION_MILLIS = COMBO_DURATION_MILLIS;
		double loaded_MAGNIFICATION_BY_COMBO = MAGNIFICATION_BY_COMBO;
		double loaded_COMBO_ATTACK_DELAY_REDUCE = COMBO_ATTACK_DELAY_REDUCE;
		double loaded_COMBO_MOVE_DELAY_REDUCE = COMBO_MOVE_DELAY_REDUCE;
		int loaded_MAX_STAT = MAX_STAT;
		int loaded_EXP_SAFETY_ITEMID = EXP_SAFETY_ITEMID;
		double loaded_MAGNIFICATION_BY_PET_TO_PC = MAGNIFICATION_BY_PET_TO_PC;
		double loaded_MAGNIFICATION_BY_PC_TO_PET = MAGNIFICATION_BY_PC_TO_PET;
		int loaded_TRANING_INITIALIZE_HOUR = TRANING_INITIALIZE_HOUR;
		int loaded_TRANING_EXP_BY_LEVEL = TRANING_EXP_BY_LEVEL;
		double loaded_TRANING_PERCENT_BY_EXP = TRANING_PERCENT_BY_EXP;
		int loaded_TRANING_NEED_ITEM_ID = TRANING_NEED_ITEM_ID;
		int loaded_TRANING_NEED_ITEM_COUNT = TRANING_NEED_ITEM_COUNT;
		int loaded_TRANING_NEED_FRIEND_SHIP = TRANING_NEED_FRIEND_SHIP;
		int loaded_TRANING_MIN_LEVEL = TRANING_MIN_LEVEL;
		int loaded_EXP_RESTORE_NEED_ADENA = EXP_RESTORE_NEED_ADENA;
		int loaded_OBLIVION_NEED_ADENA = OBLIVION_NEED_ADENA;
		int loaded_STATS_INITIALIZED_ITEM_ID = STATS_INITIALIZED_ITEM_ID;
		int loaded_STATS_INITIALIZED_NEED_LEVEL = STATS_INITIALIZED_NEED_LEVEL;
		int loaded_WILD_BLOOD_ITEM_ID = WILD_BLOOD_ITEM_ID;
		int loaded_ELIXIR_MAX_USE_COUNT = ELIXIR_MAX_USE_COUNT;
		int loaded_ELIXIR_MIN_USE_LEVEL = ELIXIR_MIN_USE_LEVEL;
		int loaded_ELIXIR_BY_LEVEL = ELIXIR_BY_LEVEL;
		int loaded_ELIXIR_STR_ITEM_ID = ELIXIR_STR_ITEM_ID;
		int loaded_ELIXIR_CON_ITEM_ID = ELIXIR_CON_ITEM_ID;
		int loaded_ELIXIR_INT_ITEM_ID = ELIXIR_INT_ITEM_ID;
		int loaded_NAME_CHANGED_ITEM_ID = NAME_CHANGED_ITEM_ID;
		double loaded_EXP_BY_MASTER_EXP = EXP_BY_MASTER_EXP;
		try (var rs = CDefinitionScript.open("companion_settings")) {
			while (rs.next()) {
				switch (rs.getString("section")) {
				case "ExpScale":
					loaded_EXP_SCALE = rs.getInt("val");
					break;
				case "FriendShipByExp":
					loaded_FRIEND_SHIP_BY_EXP = rs.getInt("val") * 0.01;
					break;
				case "FriendShipToMarble":
					loaded_FRIEND_SHIP_TO_MARBLE = rs.getInt("val");
					break;
				case "CompanionMaxLevel":
					loaded_COMPANION_MAX_LEVEL = rs.getInt("val");
					break;
				case "HitByLevel":
					loaded_HIT_BY_LEVEL = rs.getInt("val") * 0.01;
					break;
				case "HitByLevelDiff":
					loaded_HIT_BY_LEVEL_DIFF = rs.getInt("val") * 0.01;
					break;
				case "MinimumHit":
					loaded_MINIMUM_HIT = rs.getInt("val");
					break;
				case "MaximumHit":
					loaded_MAXIMUM_HIT = rs.getInt("val");
					break;
				case "DmgByLevel":
					loaded_DMG_BY_LEVEL = rs.getInt("val") * 0.01;
					break;
				case "DmgByLevelDiff":
					loaded_DMG_BY_LEVEL_DIFF = rs.getInt("val") * 0.01;
					break;
				case "ReductionByMR":
					loaded_REDUCTION_BY_MR = rs.getInt("val") * 0.01;
					break;
				case "ReductionByElemental":
					loaded_REDUCTION_BY_ELEMENTAL = rs.getInt("val") * 0.01;
					break;
				case "MagnificationByCritical":
					loaded_MAGNIFICATION_BY_CRITICAL = rs.getInt("val") * 0.01;
					break;
				case "MinumumDmg": // Earlier custom scripts used this spelling.
					if (!hasMinimumDmg) loaded_MINIMUM_DMG = rs.getInt("val");
					break;
				case "MinimumDmg":
					hasMinimumDmg = true;
					loaded_MINIMUM_DMG = rs.getInt("val");
					break;
				case "MaximumDmg":
					loaded_MAXIMUM_DMG = rs.getInt("val");
					break;
				case "RegenerationTickSeconds":
					loaded_REGENERATION_TICK_SECONDS = rs.getInt("val");
					break;
				case "ComboDuration":
					loaded_COMBO_DURATION_MILLIS = rs.getInt("val") * 1000;
					break;
				case "MagnificationByCombo":
					loaded_MAGNIFICATION_BY_COMBO = rs.getInt("val") * 0.01;
					break;
				case "ComboAttackDelayReduce":
					loaded_COMBO_ATTACK_DELAY_REDUCE = Double.parseDouble(rs.getString("val"));
					break;
				case "ComboMoveDelayReduce":
					loaded_COMBO_MOVE_DELAY_REDUCE = Double.parseDouble(rs.getString("val"));
					break;
				case "MaxStat":
					loaded_MAX_STAT = rs.getInt("val");
					break;
				case "ExpSafetyItemId":
					loaded_EXP_SAFETY_ITEMID = rs.getInt("val");
					break;
				case "MagnificationByPetToPc":
					loaded_MAGNIFICATION_BY_PET_TO_PC = rs.getInt("val") * 0.01;
					break;
				case "MagnificationByPcToPet":
					loaded_MAGNIFICATION_BY_PC_TO_PET = rs.getInt("val") * 0.01;
					break;
				case "TraningInitializeHour":
					loaded_TRANING_INITIALIZE_HOUR = rs.getInt("val");
					break;
				case "TraningExpByLevel":
					loaded_TRANING_EXP_BY_LEVEL = rs.getInt("val");
					break;
				case "TraningPercentByExp":
					loaded_TRANING_PERCENT_BY_EXP = rs.getInt("val") * 0.01;
					break;
				case "TraningNeedItemId":
					loaded_TRANING_NEED_ITEM_ID = rs.getInt("val");
					break;
				case "TraningNeedItemCount":
					loaded_TRANING_NEED_ITEM_COUNT = rs.getInt("val");
					break;
				case "TraningNeedFriendShip":
					loaded_TRANING_NEED_FRIEND_SHIP = rs.getInt("val");
					break;
				case "TraningMinLevel":
					loaded_TRANING_MIN_LEVEL = rs.getInt("val");
					break;
				case "ExpRestoreNeedAdena":
					loaded_EXP_RESTORE_NEED_ADENA = rs.getInt("val");
					break;
				case "OblivionNeedAdena":
					loaded_OBLIVION_NEED_ADENA = rs.getInt("val");
					break;
				case "StatsInitializedItemId":
					loaded_STATS_INITIALIZED_ITEM_ID = rs.getInt("val");
					break;
				case "StatsInitializedNeedLevel":
					loaded_STATS_INITIALIZED_NEED_LEVEL = rs.getInt("val");
					break;
				case "WildBloodItemId":
					loaded_WILD_BLOOD_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirMaxUseCount":
					loaded_ELIXIR_MAX_USE_COUNT = rs.getInt("val");
					break;
				case "ElixirMinUseLevel":
					loaded_ELIXIR_MIN_USE_LEVEL = rs.getInt("val");
					break;
				case "ElixirByLevel":
					loaded_ELIXIR_BY_LEVEL = rs.getInt("val");
					break;
				case "ElixirStrItemId":
					loaded_ELIXIR_STR_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirConItemId":
					loaded_ELIXIR_CON_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirIntItemId":
					loaded_ELIXIR_INT_ITEM_ID = rs.getInt("val");
					break;
				case "NameChangedTicketItemId":
					loaded_NAME_CHANGED_ITEM_ID = rs.getInt("val");
					break;
				case "ExpByMasterExp":
					loaded_EXP_BY_MASTER_EXP = rs.getInt("val") * 0.01;
					break;
				}
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load companion_settings definition", failure);
		}
		if (loaded_MINIMUM_DMG < 0 || loaded_MAXIMUM_DMG < loaded_MINIMUM_DMG) {
			throw new IllegalStateException("Invalid companion damage range " + loaded_MINIMUM_DMG + ".." + loaded_MAXIMUM_DMG);
		}
		EXP_SCALE = loaded_EXP_SCALE;
		FRIEND_SHIP_BY_EXP = loaded_FRIEND_SHIP_BY_EXP;
		FRIEND_SHIP_TO_MARBLE = loaded_FRIEND_SHIP_TO_MARBLE;
		COMPANION_MAX_LEVEL = loaded_COMPANION_MAX_LEVEL;
		HIT_BY_LEVEL = loaded_HIT_BY_LEVEL;
		HIT_BY_LEVEL_DIFF = loaded_HIT_BY_LEVEL_DIFF;
		MINIMUM_HIT = loaded_MINIMUM_HIT;
		MAXIMUM_HIT = loaded_MAXIMUM_HIT;
		DMG_BY_LEVEL = loaded_DMG_BY_LEVEL;
		DMG_BY_LEVEL_DIFF = loaded_DMG_BY_LEVEL_DIFF;
		REDUCTION_BY_MR = loaded_REDUCTION_BY_MR;
		REDUCTION_BY_ELEMENTAL = loaded_REDUCTION_BY_ELEMENTAL;
		MAGNIFICATION_BY_CRITICAL = loaded_MAGNIFICATION_BY_CRITICAL;
		MINIMUM_DMG = loaded_MINIMUM_DMG;
		MAXIMUM_DMG = loaded_MAXIMUM_DMG;
		REGENERATION_TICK_SECONDS = loaded_REGENERATION_TICK_SECONDS;
		COMBO_DURATION_MILLIS = loaded_COMBO_DURATION_MILLIS;
		MAGNIFICATION_BY_COMBO = loaded_MAGNIFICATION_BY_COMBO;
		COMBO_ATTACK_DELAY_REDUCE = loaded_COMBO_ATTACK_DELAY_REDUCE;
		COMBO_MOVE_DELAY_REDUCE = loaded_COMBO_MOVE_DELAY_REDUCE;
		MAX_STAT = loaded_MAX_STAT;
		EXP_SAFETY_ITEMID = loaded_EXP_SAFETY_ITEMID;
		MAGNIFICATION_BY_PET_TO_PC = loaded_MAGNIFICATION_BY_PET_TO_PC;
		MAGNIFICATION_BY_PC_TO_PET = loaded_MAGNIFICATION_BY_PC_TO_PET;
		TRANING_INITIALIZE_HOUR = loaded_TRANING_INITIALIZE_HOUR;
		TRANING_EXP_BY_LEVEL = loaded_TRANING_EXP_BY_LEVEL;
		TRANING_PERCENT_BY_EXP = loaded_TRANING_PERCENT_BY_EXP;
		TRANING_NEED_ITEM_ID = loaded_TRANING_NEED_ITEM_ID;
		TRANING_NEED_ITEM_COUNT = loaded_TRANING_NEED_ITEM_COUNT;
		TRANING_NEED_FRIEND_SHIP = loaded_TRANING_NEED_FRIEND_SHIP;
		TRANING_MIN_LEVEL = loaded_TRANING_MIN_LEVEL;
		EXP_RESTORE_NEED_ADENA = loaded_EXP_RESTORE_NEED_ADENA;
		OBLIVION_NEED_ADENA = loaded_OBLIVION_NEED_ADENA;
		STATS_INITIALIZED_ITEM_ID = loaded_STATS_INITIALIZED_ITEM_ID;
		STATS_INITIALIZED_NEED_LEVEL = loaded_STATS_INITIALIZED_NEED_LEVEL;
		WILD_BLOOD_ITEM_ID = loaded_WILD_BLOOD_ITEM_ID;
		ELIXIR_MAX_USE_COUNT = loaded_ELIXIR_MAX_USE_COUNT;
		ELIXIR_MIN_USE_LEVEL = loaded_ELIXIR_MIN_USE_LEVEL;
		ELIXIR_BY_LEVEL = loaded_ELIXIR_BY_LEVEL;
		ELIXIR_STR_ITEM_ID = loaded_ELIXIR_STR_ITEM_ID;
		ELIXIR_CON_ITEM_ID = loaded_ELIXIR_CON_ITEM_ID;
		ELIXIR_INT_ITEM_ID = loaded_ELIXIR_INT_ITEM_ID;
		NAME_CHANGED_ITEM_ID = loaded_NAME_CHANGED_ITEM_ID;
		EXP_BY_MASTER_EXP = loaded_EXP_BY_MASTER_EXP;
	}
}
