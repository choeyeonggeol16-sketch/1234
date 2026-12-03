package l1j.server.server.model.world.instance.dungeon.time.loader;

import java.util.Calendar;

import l1j.server.Config;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.world.instance.dungeon.time.updator.DungeonTimeUpdator;

public final class DungeonTimeLoadManager {
	private DungeonTimeLoadManager() {}

	public static void load() {
		Calendar now = CGameTime.getRealTimeCalendar();
		int hour = Config.DungeonResetHour, minute = Config.DungeonResetMinute;
		if (hour >= 0 && hour < 24 && minute >= 0 && minute < 60) {
			long seconds = Math.floorDiv(now.getTimeInMillis(), 1000L);
			now.setTimeInMillis(DungeonTimeUpdator.resetBoundary(seconds, hour, minute) * 1000L);
			DungeonTimeProgressLoader.resetAll(now);
		}
		DungeonTimeInformationLoader.getInstance();
		DungeonTimeUpdator.getInstance().run();
		DungeonTimePotionLoader.getInstance();
	}
}
