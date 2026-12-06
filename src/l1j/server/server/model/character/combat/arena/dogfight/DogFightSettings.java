package l1j.server.server.model.character.combat.arena.dogfight;

import java.util.ArrayList;

import l1j.server.server.utils.GameUtils;
import l1j.server.DatabaseFactory;


public class DogFightSettings {
	public static int CASTER_NPC_ID;
	public static int MESSENGER_NPC_ID;
	public static String REMAIN_MESSAGE;
	public static String START_MESSAGE;
	public static int TICKET_PRICE;
	public static int TICKET_ITEM_ID;
	public static String DIVIDEND_START_MESSAGE;
	public static String DIVIDEND_MESSAGE;
	public static String WINNER_MESSAGE;
	public static String TICKET_NAME;
	public static int DEFAULT_TICKET_COUNT;
	public static int NEXT_MATCH_READY_SECONDS;
	public static boolean IS_ON_RUN;
	public static ArrayList<Integer> IS_ON_GAMES;
	public static int ON_SKILL_PERCENT;
	public static String NEXT_GAME_MESSAGE;
	public static String MESSAGE_BY_MINUTE;
	public static double EXCHANGE_RATE;
	public static double LIMIT_DIVIDEND;
	
	public static String MESSENGER_MESSAGE_BY_MINUTE;
	public static String MESSENGER_REMAIN_MESSAGE;
	public static int MESSENGER_REMAIN_MESSAGE_SECONDS;
	public static String MESSENGER_SELL_CLOSING_MESSAGE;
	
	public static int FAKE_HIT;
	public static int FAKE_DAMAGE;
	public static int FAKE_SKILL_RATE;
	
	public static void do_load(){
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select section, val from dogfight_settings");
				var rs = statement.executeQuery()) {
			while (rs.next()) {
				switch (rs.getString("section")) {
				case "CasterNpcId":
					CASTER_NPC_ID = rs.getInt("val");
					break;
				case "MessengerNpcId":
					MESSENGER_NPC_ID = rs.getInt("val");
					break;
				case "RemainMessage":
					REMAIN_MESSAGE = rs.getString("val");
					break;
				case "StartMessage":
					START_MESSAGE = rs.getString("val");
					break;
				case "TicketPrice":
					TICKET_PRICE = rs.getInt("val");
					break;
				case "TicketItemId":
					TICKET_ITEM_ID = rs.getInt("val");
					break;
				case "DividendStartMessage":
					DIVIDEND_START_MESSAGE = rs.getString("val");
					break;
				case "DividendMessage":
					DIVIDEND_MESSAGE = rs.getString("val");
					break;
				case "WinnerMessage":
					WINNER_MESSAGE = rs.getString("val");
					break;
				case "TicketName":
					TICKET_NAME = rs.getString("val");
					break;
				case "DefaultTicketCount":
					DEFAULT_TICKET_COUNT = rs.getInt("val");
					break;
				case "NextMatchReadySeconds":
					NEXT_MATCH_READY_SECONDS = rs.getInt("val");
					break;
				case "IsOnRun":
					IS_ON_RUN = Boolean.parseBoolean(rs.getString("val"));
					break;
				case "IsOnGames":
					IS_ON_GAMES = GameUtils.parseToIntArray(rs.getString("val"), "\\,");
					break;
				case "OnKillPercent":
					ON_SKILL_PERCENT = rs.getInt("val");
					break;
				case "NextGameMessage":
					NEXT_GAME_MESSAGE = rs.getString("val");
					break;
				case "MessageByMinute":
					MESSAGE_BY_MINUTE = rs.getString("val");
					break;
				case "ExchangeRate":
					EXCHANGE_RATE = rs.getInt("val") * 0.01;
					break;
				case "LimitDividend":
					LIMIT_DIVIDEND = Double.parseDouble(rs.getString("val"));
					break;
				case "MessengerMessageByMinute":
					MESSENGER_MESSAGE_BY_MINUTE = rs.getString("val");
					break;
				case "MessengerRemainMessage":
					MESSENGER_REMAIN_MESSAGE = rs.getString("val");
					break;
				case "MessengerRemainMessageSeconds":
					MESSENGER_REMAIN_MESSAGE_SECONDS = rs.getInt("val");
					break;
				case "MessengerSellClosingMessage":
					MESSENGER_SELL_CLOSING_MESSAGE = rs.getString("val");
					break;
				case "Fake_Hit":
					FAKE_HIT = rs.getInt("val");
					break;
				case "Fake_Damage":
					FAKE_DAMAGE = rs.getInt("val");
					break;
				case "Fake_Skill_Rate":
					FAKE_SKILL_RATE = rs.getInt("val");
					break;

				}
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(DogFightSettings.class, "do_load", failure);
		}
	}
}
