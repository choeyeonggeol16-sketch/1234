// 숫자와 날짜의 형식을 변환하고 난수를 생성한다.
package l1j.server.server.utils;

import java.sql.Timestamp;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_Attack;
import l1j.server.server.shared.GameRandom;

public class CommonUtil {
	public static String numberFormat(int number) {
		try {
			NumberFormat nf = NumberFormat.getInstance();

			return nf.format(number);
		} catch (Exception e) {
			return Integer.toString(number);
		}
	}

	public static int random(int number) {
		return GameRandom.nextInt(number);
	}

	public static int random(int lbound, int ubound) {
		return GameRandom.next(lbound, ubound);
	}

	public static String dateFormat(String type) {
		SimpleDateFormat sdf = new SimpleDateFormat(type, Locale.KOREA);
		return sdf.format(Calendar.getInstance().getTime());
	}

	public static String dateFormat(String type, Timestamp date) {
		SimpleDateFormat sdf = new SimpleDateFormat(type, Locale.KOREA);
		return sdf.format(date.getTime());
	}

	private static final SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

	public static String getLocalTime() {
		return formatter.format(new GregorianCalendar().getTime());
	}

	public static void SetTodayDeleteTime(CItem item, int minute) {
		item.SetEndTimeMillis(System.currentTimeMillis() + (60000 * minute));
	}

	public static void SetHotelTownName(CItem item, String townname) {
		item.setHotel_Town(townname);;
	}

	public static void SetTodayDeleteTime(CItem item) {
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

	public static int getRestTime(int hh) {
		int hour = Integer.parseInt(dateFormat("HH"));
		int minute = Integer.parseInt(dateFormat("mm"));

		int time = 0;

		time = (hh - hour) * 60 - minute;

		return time;
	}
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
			return (dy > 0) ? 4 : 0;
		}
		if (dy == 0) {
			return (dx > 0) ? 2 : 6;
		}
		if (dx > 0) {
			return (dy > 0) ? 3 : 1;
		} else {
			return (dy > 0) ? 5 : 7;
		}
	}
	public static void sendKeyLinkTo(final User pc, final int targetId, final int effect, final boolean isHit,
			final int heading, final int startX, final int startY, final int endX, final int endY) {
		SC_Attack.sendAndBroadcastFast(pc, targetId, effect, isHit, heading, startX, startY, endX, endY);
	}

}
