// 시각과 시간 간격을 변환한다.
package l1j.server.server.utils;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.Date;

public class TimeUtil
{
	public static Duration parseDuration(String durationString) {
		int index = 0;
		while ((index < durationString.length()) && Character.isDigit(durationString.charAt(index)))
		{
			index++;
		}

		if ((index == 0) || (index == durationString.length()))
		{
			throw new IllegalArgumentException("Invalid duration format: " + durationString);
		}

		int durationValue;
		String durationUnit;
		try {
			durationValue = Integer.parseInt(durationString.substring(0, index));
			durationUnit = durationString.substring(index).toLowerCase();
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Invalid duration format: " + durationString);
		}

		switch (durationUnit)
		{
			case "sec":
			case "secs":

			{
				return Duration.ofSeconds(durationValue);
			}
			case "min":
			case "mins":
			{
				return Duration.ofMinutes(durationValue);
			}
			case "hour":
			case "hours":
			{
				return Duration.ofHours(durationValue);
			}
			case "day":
			case "days":
			{
				return Duration.ofDays(durationValue);
			}
			case "week":
			case "weeks":
			{
				return Duration.ofDays(durationValue * 7L);
			}
			case "month":
			case "months":
			{
				return Duration.ofDays(durationValue * 30L);
			}
			case "year":
			case "years":
			{
				return Duration.ofDays(durationValue * 365L);
			}
			default:
			{
				throw new IllegalArgumentException("Unrecognized time unit: " + durationUnit);
			}
		}
	}

	public static String formatDuration(long millis)
	{
		if (millis < 1)
		{
			return "0 milliseconds";
		}

		long days = millis / (24 * 60 * 60 * 1000);
		millis %= (24 * 60 * 60 * 1000);

		long hours = millis / (60 * 60 * 1000);
		millis %= (60 * 60 * 1000);

		long minutes = millis / (60 * 1000);
		millis %= (60 * 1000);

		long seconds = millis / 1000;
		millis %= 1000;

		final StringBuilder sb = new StringBuilder();
		if (days > 0)
		{
			sb.append(days).append(" day").append(days > 1 ? "s" : "").append(", ");
		}

		if (hours > 0)
		{
			sb.append(hours).append(" hour").append(hours > 1 ? "s" : "").append(", ");
		}

		if (minutes > 0)
		{
			sb.append(minutes).append(" minute").append(minutes > 1 ? "s" : "").append(", ");
		}

		if (seconds > 0)
		{
			sb.append(seconds).append(" second").append(seconds > 1 ? "s" : "").append(", ");
		}

		if (millis > 0)
		{
			sb.append(millis).append(" millisecond").append(millis > 1 ? "s" : "");
		}

		if ((sb.length() > 2) && (sb.charAt(sb.length() - 2) == ','))
		{
			sb.setLength(sb.length() - 2);
		}

		return sb.toString();
	}

	public static String formatDate(Date date, String format)
	{
		return date == null ? null : DateTimeFormatter.ofPattern(format).format(date.toInstant().atZone(ZoneId.systemDefault()));
	}

	public static String getDateString(Date date)
	{
		return formatDate(date, "dd/MM/yyyy");
	}

	public static String getDateTimeString(Date date)
	{
		return formatDate(date, "dd/MM/yyyy HH:mm:ss");
	}

	public static String getDateString(long millis)
	{
		return getDateString(new Date(millis));
	}

	public static String getDateTimeString(long millis)
	{
		return getDateTimeString(new Date(millis));
	}

	public static Calendar getNextDayTime(int dayOfWeek, int hour, int minute)
	{
		final Calendar calendar = Calendar.getInstance();
		final int today = calendar.get(Calendar.DAY_OF_WEEK);
		int daysUntilNext = ((dayOfWeek - today) + 7) % 7;
		if ((daysUntilNext == 0) && ((calendar.get(Calendar.HOUR_OF_DAY) > hour) || ((calendar.get(Calendar.HOUR_OF_DAY) == hour) && (calendar.get(Calendar.MINUTE) >= minute))))
		{
			daysUntilNext = 7;
		}

		calendar.add(Calendar.DAY_OF_MONTH, daysUntilNext);
		calendar.set(Calendar.HOUR_OF_DAY, hour);
		calendar.set(Calendar.MINUTE, minute);
		calendar.set(Calendar.SECOND, 0);
		calendar.set(Calendar.MILLISECOND, 0);

		return calendar;
	}

	public static Calendar getNextTime(int hour, int minute)
	{
		final Calendar calendar = Calendar.getInstance();
		calendar.set(Calendar.HOUR_OF_DAY, hour);
		calendar.set(Calendar.MINUTE, minute);
		calendar.set(Calendar.SECOND, 0);
		calendar.set(Calendar.MILLISECOND, 0);

		if (calendar.before(Calendar.getInstance()))
		{
			calendar.add(Calendar.DAY_OF_YEAR, 1);
		}

		return calendar;
	}
}
