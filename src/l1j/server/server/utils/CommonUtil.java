package l1j.server.server.utils;

import java.sql.Timestamp;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_Attack;
import l1j.server.server.shared.GameRandom;

public class CommonUtil {
	/**
	 * 2011.08.05 금액표시
	 * @param number
	 * @return
	 */
	public static String numberFormat(int number) {
		try {
			NumberFormat nf = NumberFormat.getInstance();

			return nf.format(number);
		} catch (Exception e) {
			return Integer.toString(number);
		}
	}

	/**
	 * 2011.08.05 랜덤함수
	 * @param number
	 * @return
	 */
	public static int random(int number) {
		return GameRandom.nextInt(number);
	}

	/**
	 * 2011.08.05 랜덤함수
	 * @param lbound
	 * @param ubound
	 * @return
	 */
	public static int random(int lbound, int ubound) {
		return GameRandom.next(lbound, ubound);
	}

	/**
	 * 2011.08.30 데이터포맷
	 * @param type
	 * @return
	 */
	public static String dateFormat(String type) {
		SimpleDateFormat sdf = new SimpleDateFormat(type, Locale.KOREA);
		return sdf.format(Calendar.getInstance().getTime());
	}

	/**
	 * 2011.08.30 데이터포맷
	 * @param type
	 * @return
	 */
	public static String dateFormat(String type, Timestamp date) {
		SimpleDateFormat sdf = new SimpleDateFormat(type, Locale.KOREA);
		return sdf.format(date.getTime());
	}
	
	private static final SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

	public static String getLocalTime() {
		return formatter.format(new GregorianCalendar().getTime());
	}
	

	/**
	 * 2011.08.31 아이템 종료 시간
	 * @param item
	 * @param minute
	 */
	public static void SetTodayDeleteTime(L1ItemInstance item, int minute) {
		item.SetEndTimeMillis(System.currentTimeMillis() + (60000 * minute));
	}	
	
	/**
	 * 2017.12.02 여관열쇠 마을
	 * @param item
	 * @param townname
	 */
	public static void SetHotelTownName(L1ItemInstance item, String townname) {
		item.setHotel_Town(townname);;
	}

	/**
	 * 2011.08.31 아이템 종료 시간 지정(오늘 남은 시간 계산) - 로또 시스템
	 * @param item
	 */
	public static void SetTodayDeleteTime(L1ItemInstance item) {
		int hour = Integer.parseInt(dateFormat("HH"));
		int minute = Integer.parseInt(dateFormat("mm"));
		int time = 0;

		if (hour <= 22 && minute < 30) {
			time = (23 - hour) * 60 + (60 - minute) - 60;
		} else {
			time = (23 - hour) * 60 + (60 - minute) - 60 + (24 * 60);
		}

		item.SetEndTimeMillis(System.currentTimeMillis() + (60000 * time));
	}	

	/**
	 * 2011.08.31 지정시간까지 남은 시간
	 * @param item
	 */
	public static int getRestTime(int hh) {		
		int hour = Integer.parseInt(dateFormat("HH"));
		int minute = Integer.parseInt(dateFormat("mm"));

		int time = 0;

		time = (hh - hour) * 60 - minute;	

		return time;
	}
	/**
	 * 지정된 최대치 최소치 이상 넘어가지 않도록 설정 하기위함.
	 * @param i   현재 수치
	 * @param min 최소치
	 * @param max 최대치
	 * @return
	 */
	public static int get_current(int i, int min, int max) {
		int current = i;
		if (current <= min) {
			current = min;
		} else if (current >= max) {
			current = max;
		}
		return current;
	} 
	public static int calcheading(int sx, int sy, int nx, int ny) {
		int dx = nx - sx;
		int dy = ny - sy;
		
		if (dx == 0 && dy == 0) {
			return -1; 
		}
		if (dx == 0) {
			return (dy > 0) ? 4 : 0; // 6시(S) : 12시(N)
		}
		if (dy == 0) {
			return (dx > 0) ? 2 : 6; // 3시(E) : 9시(W)
		}	
		// 대각선 처리 (Signum을 이용해 1, 3, 5, 7 방향 확정)
		if (dx > 0) {
			return (dy > 0) ? 3 : 1; // 5시(SE) : 1시(NE)
		} else {
			return (dy > 0) ? 5 : 7; // 7시(SW) : 11시(NW)
		}
	}
	// Pass the hit-time geometry unchanged to both packet writers.
	public static void sendKeyLinkTo(final L1PcInstance pc, final int targetId, final int effect, final boolean isHit,
			final int heading, final int startX, final int startY, final int endX, final int endY) {
		SC_Attack.sendAndBroadcastFast(pc, targetId, effect, isHit, heading, startX, startY, endX, endY);
	}
	
	
}
