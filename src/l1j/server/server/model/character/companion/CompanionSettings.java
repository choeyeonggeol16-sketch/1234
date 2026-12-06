package l1j.server.server.model.character.companion;


import l1j.server.DatabaseFactory;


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
	public static int TRANING_INITIALIZE_HOUR;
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
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select section, val from companion_settings");
				var rs = statement.executeQuery()) {
			while (rs.next()) {
				switch (rs.getString("section")) {
				case "ExpScale":
					EXP_SCALE = rs.getInt("val");
					break;
				case "FriendShipByExp":
					FRIEND_SHIP_BY_EXP = rs.getInt("val") * 0.01;
					break;
				case "FriendShipToMarble":
					FRIEND_SHIP_TO_MARBLE = rs.getInt("val");
					break;
				case "CompanionMaxLevel":
					COMPANION_MAX_LEVEL = rs.getInt("val");
					break;
				case "HitByLevel":
					HIT_BY_LEVEL = rs.getInt("val") * 0.01;
					break;
				case "HitByLevelDiff":
					HIT_BY_LEVEL_DIFF = rs.getInt("val") * 0.01;
					break;
				case "MinimumHit":
					MINIMUM_HIT = rs.getInt("val");
					break;
				case "MaximumHit":
					MAXIMUM_HIT = rs.getInt("val");
					break;
				case "DmgByLevel":
					DMG_BY_LEVEL = rs.getInt("val") * 0.01;
					break;
				case "DmgByLevelDiff":
					DMG_BY_LEVEL_DIFF = rs.getInt("val") * 0.01;
					break;
				case "ReductionByMR":
					REDUCTION_BY_MR = rs.getInt("val") * 0.01;
					break;
				case "ReductionByElemental":
					REDUCTION_BY_ELEMENTAL = rs.getInt("val") * 0.01;
					break;
				case "MagnificationByCritical":
					MAGNIFICATION_BY_CRITICAL = rs.getInt("val") * 0.01;
					break;
				case "MinumumDmg":
					MINIMUM_DMG = rs.getInt("val");
					break;
				case "MaximumDmg":
					MAXIMUM_DMG = rs.getInt("val");
					break;
				case "RegenerationTickSeconds":
					REGENERATION_TICK_SECONDS = rs.getInt("val");
					break;
				case "ComboDuration":
					COMBO_DURATION_MILLIS = rs.getInt("val") * 1000;
					break;
				case "MagnificationByCombo":
					MAGNIFICATION_BY_COMBO = rs.getInt("val") * 0.01;
					break;
				case "ComboAttackDelayReduce":
					COMBO_ATTACK_DELAY_REDUCE = Double.parseDouble(rs.getString("val"));
					break;
				case "ComboMoveDelayReduce":
					COMBO_MOVE_DELAY_REDUCE = Double.parseDouble(rs.getString("val"));
					break;
				case "MaxStat":
					MAX_STAT = rs.getInt("val");
					break;
				case "ExpSafetyItemId":
					EXP_SAFETY_ITEMID = rs.getInt("val");
					break;
				case "MagnificationByPetToPc":
					MAGNIFICATION_BY_PET_TO_PC = rs.getInt("val") * 0.01;
					break;
				case "MagnificationByPcToPet":
					MAGNIFICATION_BY_PC_TO_PET = rs.getInt("val") * 0.01;
					break;
				case "TraningInitializeHour":
					TRANING_INITIALIZE_HOUR = rs.getInt("val");
					break;
				case "TraningExpByLevel":
					TRANING_EXP_BY_LEVEL = rs.getInt("val");
					break;
				case "TraningPercentByExp":
					TRANING_PERCENT_BY_EXP = rs.getInt("val") * 0.01;
					break;
				case "TraningNeedItemId":
					TRANING_NEED_ITEM_ID = rs.getInt("val");
					break;
				case "TraningNeedItemCount":
					TRANING_NEED_ITEM_COUNT = rs.getInt("val");
					break;
				case "TraningNeedFriendShip":
					TRANING_NEED_ITEM_ID = rs.getInt("val");
					break;
				case "TraningMinLevel":
					TRANING_MIN_LEVEL = rs.getInt("val");
					break;
				case "ExpRestoreNeedAdena":
					EXP_RESTORE_NEED_ADENA = rs.getInt("val");
					break;
				case "OblivionNeedAdena":
					OBLIVION_NEED_ADENA = rs.getInt("val");
					break;
				case "StatsInitializedItemId":
					STATS_INITIALIZED_ITEM_ID = rs.getInt("val");
					break;
				case "StatsInitializedNeedLevel":
					STATS_INITIALIZED_NEED_LEVEL = rs.getInt("val");
					break;
				case "WildBloodItemId":
					WILD_BLOOD_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirMaxUseCount":
					ELIXIR_MAX_USE_COUNT = rs.getInt("val");
					break;
				case "ElixirMinUseLevel":
					ELIXIR_MIN_USE_LEVEL = rs.getInt("val");
					break;
				case "ElixirByLevel":
					ELIXIR_BY_LEVEL = rs.getInt("val");
					break;
				case "ElixirStrItemId":
					ELIXIR_STR_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirConItemId":
					ELIXIR_CON_ITEM_ID = rs.getInt("val");
					break;
				case "ElixirIntItemId":
					ELIXIR_INT_ITEM_ID = rs.getInt("val");
					break;
				case "NameChangedTicketItemId":
					NAME_CHANGED_ITEM_ID = rs.getInt("val");
					break;
				case "ExpByMasterExp":
					EXP_BY_MASTER_EXP = rs.getInt("val") * 0.01;
					break;
				}
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(CompanionSettings.class, "do_load", failure);
		}
	}
}
