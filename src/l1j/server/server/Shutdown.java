// 서버 종료를 예약하고 정리 작업을 수행한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server;

import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.announcement.Announcements;

public class Shutdown extends Thread {
	private static Logger _log = Logger.getLogger(Shutdown.class.getName());
	private static Shutdown _instance;
	private static Shutdown _counterInstance = null;
	private static boolean terminating;

	private int secondsShut;

	private volatile int shutdownMode;
	public static final int SIGTERM = 0;
	public static final int GM_SHUTDOWN = 1;
	public static final int GM_RESTART = 2;
	public static final int ABORT = 3;
	private static String[] _modeText = { "SIGTERM", "shuting down", "restarting", "aborting" };

	public Shutdown() {
		secondsShut = -1;
		shutdownMode = SIGTERM;
	}

	public Shutdown(int seconds, boolean restart) {
		if (seconds < 0) {
			seconds = 0;
		}
		secondsShut = seconds;
		if (restart) {
			shutdownMode = GM_RESTART;
		} else {
			shutdownMode = GM_SHUTDOWN;
		}
	}

	public static synchronized Shutdown getInstance() {
		if (_instance == null) {
			_instance = new Shutdown();
		}
		return _instance;
	}

	@Override
	public void run() {
		if (this == _instance) {
			stopCountdown();
			saveData();
		} else {
			countdown();
			final int mode = claimCountdown(this);
			if (mode == ABORT) return;
			_log.warning("GM shutdown countdown is over. " + _modeText[shutdownMode] + " NOW!");
			System.out.println("GM shutdown countdown is over. " + _modeText[shutdownMode] + " NOW!");
			switch (mode) {
			case GM_SHUTDOWN:
				_instance.setMode(GM_SHUTDOWN);
				System.exit(0);
				break;
			case GM_RESTART:
				_instance.setMode(GM_RESTART);
				System.exit(1);
				break;
			}
		}
	}

	private static synchronized void startCountdown(int seconds, boolean restart) {
		if (terminating) return;
		cancelCountdown();
		final Shutdown next = new Shutdown(seconds, restart);
		_counterInstance = next;
		try { next.start(); }
		catch (RuntimeException | Error failure) {
			_counterInstance = null;
			throw failure;
		}
	}

	private static synchronized void cancelCountdown() {
		final Shutdown previous = _counterInstance;
		_counterInstance = null;
		if (previous != null) {
			previous._abort();
			previous.interrupt();
		}
	}

	private static synchronized void stopCountdown() {
		terminating = true;
		cancelCountdown();
	}

	private static synchronized int claimCountdown(Shutdown owner) {
		if (terminating || _counterInstance != owner || owner.getMode() == ABORT) return ABORT;
		_counterInstance = null;
		terminating = true;
		return owner.getMode();
	}

	public void startShutdown(User activeChar, int seconds, boolean restart) {
		Announcements _an = Announcements.getInstance();
		_log.warning("GM: " + activeChar.getId() + " issued shutdown command. " + _modeText[shutdownMode] + " in "
				+ seconds + " seconds!");
		_an.announceToAll("Server is " + _modeText[shutdownMode] + " in " + seconds + " seconds!");

		System.out.println("GM: " + activeChar.getId() + " issued shutdown command. " + _modeText[shutdownMode] + " in "
				+ seconds + " seconds!");
		_an.announceToAll("Server is " + _modeText[shutdownMode] + " in " + seconds + " seconds!");
		startCountdown(seconds, restart);
	}

	public void abort(User activeChar) {
		Announcements _an = Announcements.getInstance();
		_log.warning("GM: " + activeChar.getName() + " issued shutdown ABORT. ");
		_an.announceToAll("Server aborts shutdown and continues normal operation!");

		System.out.println("GM: " + activeChar.getName() + " issued shutdown ABORT. ");
		_an.announceToAll("Server aborts shutdown and continues normal operation!");
		cancelCountdown();
	}

	private void setMode(int mode) {
		shutdownMode = mode;
	}

	int getMode() {
		return shutdownMode;
	}

	private void _abort() {
		shutdownMode = ABORT;
	}

	private void countdown() {
		Announcements _an = Announcements.getInstance();

		try {
			while (secondsShut > 0) {

				switch (secondsShut) {
				case 240:
					_an.announceToAll("The server will shutdown in 4 minutes.");
					break;
				case 180:
					_an.announceToAll("The server will shutdown in 3 minutes.");
					break;
				case 120:
					_an.announceToAll("The server will shutdown in 2 minutes.");
					break;
				case 60:
					_an.announceToAll("The server will shutdown in 1 minute.");
					break;
				case 30:
					_an.announceToAll("The server will shutdown in 30 seconds.");
					break;
				case 10:
					_an.announceToAll("The server will shutdown in 10 seconds.");
					break;
				case 5:
					_an.announceToAll("The server will shutdown in 5 seconds.");
					break;
				case 4:
					_an.announceToAll("The server will shutdown in 4 seconds.");
					break;
				case 3:
					_an.announceToAll("The server will shutdown in 3 seconds.");
					break;
				case 2:
					_an.announceToAll("The server will shutdown in 2 seconds.");
					break;
				case 1:
					_an.announceToAll("The server will shutdown in 1 second.");
					break;
				}

				secondsShut--;

				int delay = 1000;
				Thread.sleep(delay);

				if (shutdownMode == ABORT) {
					break;
				}
			}
		} catch (InterruptedException e) {
		}
	}

	private void saveData() {
		Announcements _an = Announcements.getInstance();
		switch (shutdownMode) {
		case SIGTERM:
			System.err.println("SIGTERM received. Shutting down NOW!");
			break;
		case GM_SHUTDOWN:
			System.err.println("GM shutdown received. Shutting down NOW!");
			break;
		case GM_RESTART:
			System.err.println("GM restart received. Restarting NOW!");
			break;

		}
		_an.announceToAll("Server is is " + _modeText[shutdownMode] + " NOW! bye bye");

        GameServer.getInstance().shutdownFromHook();
	}

	public void startTelnetShutdown(String IP, int seconds, boolean restart) {
		Announcements _an = Announcements.getInstance();
		_log.warning(
				"IP: " + IP + " issued shutdown command. " + _modeText[shutdownMode] + " in " + seconds + " seconds!");
		_an.announceToAll("Server is " + _modeText[shutdownMode] + " in " + seconds + " seconds!");

		System.out.println("IP: " + IP + " issued shutdown command. " + _modeText[shutdownMode] + " in " + seconds + " seconds!");
		_an.announceToAll("Server is " + _modeText[shutdownMode] + " in " + seconds + " seconds!");
		startCountdown(seconds, restart);
	}

	public void Telnetabort(String IP) {
		Announcements _an = Announcements.getInstance();
		_log.warning("IP: " + IP + " issued shutdown ABORT. " + _modeText[shutdownMode] + " has been stopped!");
		_an.announceToAll("Server aborts " + _modeText[shutdownMode] + " and continues normal operation!");

		System.out.println("IP: " + IP + " issued shutdown ABORT. " + _modeText[shutdownMode] + " has been stopped!");
		_an.announceToAll("Server aborts " + _modeText[shutdownMode] + " and continues normal operation!");
		cancelCountdown();
	}
}
