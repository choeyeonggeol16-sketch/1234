package l1j.server.server.model.world.event.bugrace;

import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;


import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.datatables.RaceTable;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.MessengerInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.shop.CBuySell;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.PropertyReader;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.templates.L1RaceTicket;
import l1j.server.server.templates.L1Racer;
import l1j.server.server.templates.L1ShopItem;

public final class CBugRace extends CEvent {
    private static final Logger LOG = Logger.getLogger(CBugRace.class.getName());
    private static final long RETRY_MS = 1_000L;
    private static final int LANES = 5;
    private static final int ODDS_SEED_PER_LANE = 20;
    private static final int[] SHOP_NPCS = {70035, 70041, 70042};
    private static final int MAX_TOTAL_TICKETS = Integer.MAX_VALUE / 500;
    private static final int[][] COURSE = {
            {45, 4, 5, 6}, {42, 6, 5, 7}, {39, 8, 5, 8}, {36, 10, 5, 9}, {33, 12, 5, 10}
    };

    private final BugRacePersistence persistence = new BugRacePersistence();
    private final AtomicBoolean tickInFlight = new AtomicBoolean();
    private volatile boolean clockRegistered;
    private volatile long nextRunAtMs;
    private volatile long countdownAt = DONE;
    private volatile long winnerAt = DONE;
    private volatile int clockEpoch;
    private int saleState = 2;
    private int countdown;
    private long saleClosesAt;
    private String winnerMessage;
    private int finishMask;
    private int pendingSales;
    private int reservedTickets;
    private volatile RunBug[] activeRunners = new RunBug[LANES];

    @Override
    protected synchronized long Init(long now) {
        clockRegistered = true;
        ++clockEpoch;
        _bugRaceState = saleState;
        for (RunBug runner : activeRunners) {
            if (runner != null && !runner.finished) {
                final long delay = runner.due == DONE ? 1L : Math.max(1L, runner.due - now);
                runner.scheduleNext(delay);
            }
        }
        nextRunAtMs = Math.max(nextRunAtMs, now);
        return Math.min(nextRunAtMs, Math.min(countdownAt, winnerAt));
    }

    @Override
    protected synchronized void Deactivate() {
        if (!clockRegistered) return;
        clockRegistered = false;
        ++clockEpoch;
        saleState = _bugRaceState;
        _bugRaceState = 2;
        for (RunBug runner : activeRunners) if (runner != null) runner.cancel();
    }

    @Override
    protected synchronized void Stop() {
        Deactivate();
        activeRunners = new RunBug[LANES];
        countdownAt = DONE;
        winnerAt = DONE;
        winnerMessage = null;
        clearRacers();
    }

    @Override
    protected long DoTickAction(long now) {
        persistence.trySubmit(_executeStatus != EXECUTE_STATUS_PROGRESS || _complete);
        long due = Math.min(nextRunAtMs, Math.min(countdownAt, winnerAt));
        final RunBug[] runners = activeRunners;
        for (RunBug runner : runners) {
            if (runner == null) continue;
            due = Math.min(due, runner.retryDeadline(now));
        }
        if (due > now) return due;
        if (!tickInFlight.compareAndSet(false, true)) return now + RETRY_MS;
        final int epoch = clockEpoch;
        if (!CInstanceWork.tryExecute(() -> {
            try {
                TimerCalled(epoch);
            } finally {
                tickInFlight.set(false);
            }
        })) {
            tickInFlight.set(false);
        }
        return now + RETRY_MS;
    }

    private record RaceSettings(int speed, double minRate, double[] maxRates,
            boolean autoTumble, int tumbleProbability) {}
    private static volatile RaceSettings settings =
            new RaceSettings(250, 1.2, new double[]{10, 9, 8, 7, 6}, true, 100);

    public static void load_config() {
        PropertyReader reader = null;
        try {
            reader = new PropertyReader("./config/bug_race.properties");
            final int speed = reader.readInt("BugBasicSpeed", "250");
            final double minRate = reader.readDouble("BugMinRate", "1.2");
            final double[] maxRates = reader.readDoubleArray("BugMaxRates", "10,9,8,7,6", "\\,");
            final boolean autoTumble = reader.readBoolean("IsAutoTumble", "true");
            final int probability = reader.readInt("MaxTumbleProbability", "100");
            if (speed < 5 || !Double.isFinite(minRate) || minRate < 0 || minRate >= 10
                    || maxRates.length != LANES || probability < 1)
                throw new IllegalArgumentException("Invalid BugRace settings");
            for (double maxRate : maxRates) {
                if (!Double.isFinite(maxRate) || maxRate < 1 || maxRate > 10)
                    throw new IllegalArgumentException("Invalid BugRace maximum odds");
            }
            settings = new RaceSettings(speed, minRate, maxRates, autoTumble, probability);
        } catch (Exception failure) {
            LOG.log(Level.WARNING, "Could not load BugRace settings", failure);
        } finally {
            if (reader != null) reader.dispose();
        }
    }

    private static final long RACE_INTERVAL = 60_000L;

	public static final int EXECUTE_STATUS_NONE = 0;
	public static final int EXECUTE_STATUS_PREPARE = 1;
	public static final int EXECUTE_STATUS_READY = 2;
	public static final int EXECUTE_STATUS_STANDBY = 3;
	public static final int EXECUTE_STATUS_PROGRESS = 4;
	public static final int EXECUTE_STATUS_FINALIZE = 5;

	private int _executeStatus = EXECUTE_STATUS_NONE;

	long _nextRaceTime = System.currentTimeMillis() + 60 * 1000;
	private volatile int _bugRaceState = 2;

	public int _ticketSellRemainTime;
	public int _raceWatingTime;
	public int _currentBroadcastRacer;

	L1NpcInstance[] _npc = new L1NpcInstance[3];
	MessengerInstance _box_npc;

	public int[] _ticketCount = new int[5];
	private final DecimalFormat _df = new DecimalFormat("#.#", DecimalFormatSymbols.getInstance(Locale.ROOT));

	int _ranking;
	boolean _complete;

	List<L1ShopItem> _purchasingList = new CopyOnWriteArrayList<L1ShopItem>();
	private final L1NpcInstance[] _littleBugBear = new L1NpcInstance[5];

	int Lucky = 0;

	/** 버경 추가 **/

	/*
	 * 동적 버경 티켓 ID는 _race.size()로 만들면 안 된다.
	 * 임시 패키지 티켓을 정리한 뒤 size가 줄어들면 ID가 재사용될 수 있기 때문.
	 * 별도 증가 시퀀스로만 발급한다.
	 */
	private static final int TICKET_ID_BASE = 8000000;
	private int _nextTicketId = TICKET_ID_BASE + 1;

	/*
	 * packCount > 1 티켓은 상점 표시/구매 변환용 임시 SKU다.
	 * 실제 지급은 converter_itemid(기본 티켓) 기준이므로
	 * 경기 종료 후 템플릿을 제거해도 과거 기본 티켓 환전에는 영향이 없다.
	 */
	private final ArrayList<Integer> _temporaryTicketIds = new ArrayList<Integer>(16);
	private int Start_X[] = { 33522, 33520, 33518, 33516, 33514 };
	private int Start_Y[] = { 32861, 32863, 32865, 32867, 32869 };

	private static final ArrayList<BugStruct> _bugs;
	static{

		//TODO 버경
		_bugs = new ArrayList<BugStruct>(32);
		_bugs.add(new BugStruct(1, 3478, "배크두"));
		_bugs.add(new BugStruct(2, 3479, "투투"));
		_bugs.add(new BugStruct(3, 3480, "버기"));
		_bugs.add(new BugStruct(4, 3481, "얼루"));
		_bugs.add(new BugStruct(5, 3497, "제프리"));
		_bugs.add(new BugStruct(6, 3498, "카이"));
		_bugs.add(new BugStruct(7, 3499, "아돌프"));
		_bugs.add(new BugStruct(8, 3500, "오버풋"));
		_bugs.add(new BugStruct(9, 3501, "럼프스"));
		_bugs.add(new BugStruct(10, 3502, "부카"));
		_bugs.add(new BugStruct(11, 3503, "그룩"));
		_bugs.add(new BugStruct(12, 3504, "쿤드라"));
		_bugs.add(new BugStruct(13, 3505, "쿠마토"));
		_bugs.add(new BugStruct(14, 3506, "두렉"));
		_bugs.add(new BugStruct(15, 3507, "그로돈"));
		_bugs.add(new BugStruct(16, 3508, "퀘니버"));
		_bugs.add(new BugStruct(17, 3509, "플루토"));
		_bugs.add(new BugStruct(18, 3510, "두리바"));
		_bugs.add(new BugStruct(19, 3511, "버루얼"));
		_bugs.add(new BugStruct(20, 3512, "일레자"));
	}

	private final int[] _time = new int[LANES];


	public int[] _ticket = { 0, 0, 0, 0, 0 };

	private final ConcurrentHashMap<Integer, BugTicketInfo> m_tickets = new ConcurrentHashMap<Integer, BugTicketInfo>(32);

	// 승률 초기화
	private final double[] _winRate = { 0, 0, 0, 0, 0 };
	private final double[] _winViewRate = { 0, 0, 0, 0, 0 };
	// 상태 초기화
	private final String[] _bugCondition = { "매우좋음", "좋음", "나쁨", "매우나쁨", "보통" };
	// 배율 초기화
	public double _ration[] = { 0, 0, 0, 0, 0 };

	private final boolean[] _is_downs = new boolean[LANES];

	int _round;

    private static final class Holder {
        private static final CBugRace INSTANCE = new CBugRace();
    }

    public static CBugRace getInstance() { return Holder.INSTANCE; }

    private CBugRace() {
        super("bug-race", Type.ET_MATCH, true);
		load_config();
		_round = 0;
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select max(round) as r_nd from bug_history");
				var rs = statement.executeQuery()) {
			if(rs.next())
				_round = rs.getInt("r_nd");
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(CBugRace.class, "load", failure);
		}
	}

	public static class BugTicketInfo{
		public int racerId;
		public int itemId;
		public int packCount;
		public int converter_itemid;
	}

	public BugTicketInfo find_ticket_info(int itemid){
		return m_tickets.get(itemid);
	}

    private synchronized void TimerCalled(int epoch) {
        if (!clockRegistered || epoch != clockEpoch) return;
        final long now = System.currentTimeMillis();
        for (RunBug runner : activeRunners) if (runner != null) runner.retryIfRejected(now);
        publishTimedMessages(now);
        if (now < nextRunAtMs) return;
        long nextDelay = RETRY_MS;
        try {
            switch (_executeStatus) {
                case EXECUTE_STATUS_NONE:
                    if (persistence.canStartRace() && now >= _nextRaceTime) {
                        InitializeRace();
                        _nextRaceTime = now + RACE_INTERVAL;
                        ChangeRaceStatus(EXECUTE_STATUS_PREPARE);
                    }
                    break;
                case EXECUTE_STATUS_PREPARE:
                    startSellTicket();
                    ChangeRaceStatus(EXECUTE_STATUS_READY);
                    break;
                case EXECUTE_STATUS_READY:
                    final long remaining = checkTicketSellTime();
                    if (remaining > 0L) nextDelay = remaining;
                    else ChangeRaceStatus(EXECUTE_STATUS_STANDBY);
                    break;
                case EXECUTE_STATUS_STANDBY:
                    if (checkWatingTime()) {
                        startBugRace();
                        ChangeRaceStatus(EXECUTE_STATUS_PROGRESS);
                    }
                    break;
                case EXECUTE_STATUS_PROGRESS:
                    if (broadcastBettingRate() && _complete) ChangeRaceStatus(EXECUTE_STATUS_FINALIZE);
                    break;
                case EXECUTE_STATUS_FINALIZE:
                    wrapUpRace();
                    ChangeRaceStatus(EXECUTE_STATUS_NONE);
                    break;
                default:
                    ChangeRaceStatus(EXECUTE_STATUS_NONE);
                    break;
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.SEVERE, "BugRace tick failed", failure);
        } finally {
            nextRunAtMs = System.currentTimeMillis() + nextDelay;
        }
    }

    private void ChangeRaceStatus(int status) { _executeStatus = status; }

    private void InitializeRace() {
        clearRacers();
        try {
            _ranking = 0;
            finishMask = 0;
            _complete = false;
            Lucky = GameRandom.nextInt(50);
            Arrays.fill(_is_downs, false);
            initNpc();
            initShopNpc();
            sleepTime();
            loadDog();
            initWinRate();
            doorAction(false);
            ++_round;
        } catch (RuntimeException failure) {
            try { clearRacers(); }
            catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
        notifyRace(() -> broadcastNpc("소지중인 레이스표를 판매하시길 바랍니다."));
    }

    /** Reserve quantities already expanded by the shop order, before the receipt writes. */
    public synchronized Sale ReserveSale(int[] sku, int[] quantities) {
        if (!clockRegistered || _bugRaceState != 0 || System.currentTimeMillis() >= saleClosesAt
                || sku.length == 0 || sku.length != quantities.length)
            return null;
        final int[] lanes = new int[LANES];
        final int available = MAX_TOTAL_TICKETS - getTotalTicketCount() - reservedTickets;
        int total = 0;
        for (int i = 0; i < sku.length; i++) {
            final BugTicketInfo ticket = m_tickets.get(sku[i]);
            final int count = quantities[i];
            if (ticket == null || _ticket[ticket.racerId] != ticket.converter_itemid
                    || count <= 0 || count > available - total) return null;
            lanes[ticket.racerId] += count;
            total += count;
        }
        reservedTickets += total;
        pendingSales++;
        return new Sale(lanes, total);
    }

    public final class Sale {
        private final int[] lanes;
        private final int total;
        private boolean finished;

        private Sale(int[] lanes, int total) {
            this.lanes = lanes;
            this.total = total;
        }

        public void Complete(boolean committed) {
            synchronized (CBugRace.this) {
                if (finished) return;
                finished = true;
                reservedTickets -= total;
                pendingSales--;
                if (committed) {
                    for (int i = 0; i < LANES; i++) _ticketCount[i] += lanes[i];
                    SettingRate();
                }
            }
        }
    }

	private void initTicketCount() {
		for (int row = 0; row < 5; row++) {
			this._ticketCount[row] = ODDS_SEED_PER_LANE;
			_ration[row] = 5.0D;
		}
		SettingRate();
	}

	// 생성된 Npc객체를 이니셜라이즈 한다.
	private void initNpc() {
		/*
		 * 기존에는 map 4의 모든 visible object를 훑었다.
		 * CWorld에 이미 npcId -> L1NpcInstance 인덱스가 있으므로 바로 조회한다.
		 */
		_npc[0] = CWorld.getInstance().findNpc(70041);
		_npc[1] = CWorld.getInstance().findNpc(70035);
		_npc[2] = CWorld.getInstance().findNpc(70042);

		final L1NpcInstance boxNpc =
				CWorld.getInstance().findNpc(50000063);

		if (boxNpc instanceof MessengerInstance) {
			_box_npc = (MessengerInstance) boxNpc;
			_box_npc.set_is_ghost(true);
		} else {
			_box_npc = null;
		}
	}

    private void initShopNpc() { publishShops(List.of()); }

	private void sleepTime() {
		for (int i = 0; i < 5; i++) {
			int bugState = GameRandom.nextInt(5);
			int addValue = 0;

			switch (bugState) {
			case 0:
				_bugCondition[i] = "매우좋음";
				addValue = -2;
				break;
			case 1:
				_bugCondition[i] = "좋음";
				addValue = -1;
				break;
			case 2:
				_bugCondition[i] = "나쁨";
				addValue = 1;
				break;
			case 3:
				_bugCondition[i] = "매우나쁨";
				addValue = 2;
				break;
			default:
				_bugCondition[i] = "보통";
				addValue = 0;
				break;
			}
			_time[i] = settings.speed() + addValue;
		}
	}

	// 승률처리
	private void initWinRate() {
		double presentation_rate = GameRandom.next_double(20, 30);
		for (int i = 0; i < 5; i++) {
			_winRate[i] = Double.parseDouble(_df.format(GameRandom.next_double(20.1, 21)));
			 _winViewRate[i] = Double.parseDouble(_df.format(presentation_rate));
		}
	}

    public synchronized boolean down_bug(int objectId) {
        if (!clockRegistered) return false;
        for (int lane = 0; lane < LANES; lane++) {
            final var racer = _littleBugBear[lane];
            if (racer != null && racer.getId() == objectId) {
                _is_downs[lane] = true;
                return true;
            }
        }
        return false;
    }

	public synchronized void setSpeed(int i, int speed){
		_time[i] = speed;
	}

	public synchronized int getSpeed(int i){
		return _time[i];
	}

    private void loadDog() {
        GameRandom.shuffle(_bugs);
        final CWorld world = CWorld.getInstance();
        for (int lane = 0; lane < LANES; lane++) {
            final BugStruct definition = _bugs.get(lane);
            final L1Npc template = new L1Npc();
            template.set_family(0);
            template.set_agrofamily(0);
            template.set_picupitem(false);
            final L1NpcInstance racer = new L1NpcInstance(template);
            _littleBugBear[lane] = racer;
            racer.setCurrentSprite(definition.gfx);
            if (racer.getCurrentSprite() == null)
                throw new IllegalStateException("Missing sprite timing for race lane " + lane);
            racer.setNameId(String.format("#%d%s", definition.id, definition.name));
            racer.setName(definition.name);
            racer.set_num(definition.id);
            racer.setX(Start_X[lane]);
            racer.setY(Start_Y[lane]);
            racer.setMap((short) 4);
            racer.setHeading(6);
            racer.setId(IdFactory.getInstance().nextId());
            world.storeAndEnterWorld(racer);
            if (world.findObject(racer.getId()) != racer)
                throw new IllegalStateException("Could not publish race lane " + lane);
            for (L1PcInstance member : world.getVisiblePlayerFast(racer)) {
                if (member != null && member.canSeeObject(racer)) {
                    notifyRace(() -> member.inSight(racer));
                }
            }
        }
    }

    private void clearRacers() {
        RuntimeException failure = null;
        for (int lane = 0; lane < LANES; lane++) {
            final L1NpcInstance racer = _littleBugBear[lane];
            if (racer == null) continue;
            try {
                racer.deleteMe();
                _littleBugBear[lane] = null;
            } catch (RuntimeException cleanup) {
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        if (failure != null) throw failure;
    }

    private static void notifyRace(Runnable notice) {
        try { notice.run(); }
        catch (RuntimeException failure) { LOG.log(Level.WARNING, "BugRace notification failed", failure); }
    }

	private void broadcastNpc(String msg) {
		for (int i = 0; i < _npc.length; ++i) {
			if (_npc[i] != null) {
				SC_NpcChatPacket.broadcastNpcFast(_npc[i], _npc[i], msg, 2);
			}
		}
	}

	private void broadcastBox(String msg){
		if(_box_npc != null){
			_box_npc.set_current_message(String.format("\\fS%s", msg));
			_box_npc.broadcast_message();
		}
	}

	private void 우승자멘트(String msg) {
		for (int i = 0; i < _npc.length; ++i) {
			if (_npc[i] != null) {
				SC_NpcChatPacket.broadcastNpcFast(_npc[i], _npc[i], msg, 2);
			}
		}
	}

	private void doorAction(boolean open) {
		final CWorld world = CWorld.getInstance();
		for (CDoor door : CDoorDB.getInstance().GetSpriteDoors(1487)) {
			if (door.getClusterMapId() != 4 || door.getMapId() != 4 || !door.equalsCurrentSprite(1487)
					|| world.findObject(door.getId()) != door) continue;

			if (open) {
				if (door.getOpenStatus() == ActionCodes.ACTION_Close) {
					door.Open();
				}
			} else if (door.getOpenStatus() == ActionCodes.ACTION_Open) {
				door.Close();
			}
		}
	}

	private void startSellTicket() {
		LoadNpcShopList();
		// 토탈 판매 장수 초기화
		initTicketCount();
		notifyRace(() -> broadcastNpc("레이스표 판매가 시작되었습니다."));
		this.setBugState(0);
		_ticketSellRemainTime = 60 * 3;
        saleClosesAt = System.currentTimeMillis() + 181_000L;
	}

	private long checkTicketSellTime() {
        final long remaining = saleClosesAt - System.currentTimeMillis();
        if (remaining <= 0) _ticketSellRemainTime = 0;
		if (_ticketSellRemainTime == 3 * 60) {
			_ticketSellRemainTime -= 60;
			broadcastNpc("버경 시작 3분전!!");
			broadcastBox("판매 마감 : 3 분 전");
			return Math.min(remaining, 60_000L);
		} else if (_ticketSellRemainTime == 2 * 60) {
			_ticketSellRemainTime -= 60;
			broadcastNpc("버경 시작 2분전!!");
			//broadcastBox("\\aY판매 마감 : 2 분 전");
			broadcastBox("판매 마감 : 2 분 전");
			return Math.min(remaining, 60_000L);
		} else if (_ticketSellRemainTime == 1 * 60) {
			_ticketSellRemainTime -= 60;
			broadcastNpc("버경 시작 1분전!!");
			broadcastBox("판매 마감 : 1 분 전");//색상이 표기가 안됨
			countdown = 30;
            countdownAt = System.currentTimeMillis() + 35_000L;

			return Math.min(remaining, 60_000L);
		} else if (_ticketSellRemainTime == 1 * 30) {//밑으로 읽질않음
			_ticketSellRemainTime = 0;
			return 30 * 1000;
		}
        if (_bugRaceState == 0) {
            setBugState(1);
            countdownAt = DONE;
            notifyRace(() -> broadcastBox("판매가 종료 되었습니다."));
        }
        if (pendingSales != 0) return RETRY_MS;
        initShopNpc();
        notifyRace(() -> broadcastNpc("출발 준비!"));
		SettingRate();
		_raceWatingTime = 5;
		return 0;
	}

    private void publishTimedMessages(long now) {
        if (now >= winnerAt) {
            final String message = winnerMessage;
            winnerMessage = null;
            winnerAt = DONE;
            if (message != null) notifyRace(() -> 우승자멘트(message));
        }
        if (now >= countdownAt) {
            final int remaining = countdown--;
            countdownAt = remaining > 1 ? now + 1_000L : DONE;
            if (remaining == 30) notifyRace(() -> broadcastNpc("30초 후 레이스표 판매가 마감됩니다."));
            notifyRace(() -> broadcastBox(String.format("판매 마감 : %d 초 전", remaining)));
        }
    }

	private boolean checkWatingTime() {
		setBugState(1);
		if (_raceWatingTime > 0) {
			broadcastNpc(_raceWatingTime + "초");
			--_raceWatingTime;

			return false;
		}

		return true;
	}

	private void startBugRace() {

		broadcastNpc("시작");
		doorAction(true);

		StartGame();

		_currentBroadcastRacer = 0;
	}

	private boolean broadcastBettingRate() {
		if (_currentBroadcastRacer == 5) {
			return true;
		}

		if (_currentBroadcastRacer == 0) {
			broadcastNpc("배팅 배율을 발표하겠습니다.");
		}

		broadcastNpc(_littleBugBear[_currentBroadcastRacer].getNameId() + ": " + _ration[_currentBroadcastRacer] + " ");

		++_currentBroadcastRacer;

		return false;
	}

    private void SettingRate() {
        final RaceSettings current = settings;
		double total = getTotalTicketCount();
		ArrayList<RationInfo> temporary_ration = new ArrayList<RationInfo>(5);
		for (int row = 0; row < 5; row++) {
			double cnt = _ticketCount[row];
			RationInfo rInfo = new RationInfo();
			rInfo.idx = row;
			rInfo.ration = _ration[row];
			if(cnt <= 0){
                if (rInfo.ration <= current.minRate())
                    rInfo.ration = current.minRate() + GameRandom.next_double() * (10 - current.minRate());
			}else{
				rInfo.ration = total / cnt;
			}
			if(rInfo.ration <= current.minRate())
				rInfo.ration = current.minRate() + GameRandom.next_double();
			temporary_ration.add(rInfo);
		}
		Collections.sort(temporary_ration);
		for(int i=0; i<5; ++i){
			double need_range = current.maxRates()[i] - 1D;
			double range = current.maxRates()[i];
			RationInfo rInfo = temporary_ration.get(i);
			if(rInfo.ration >= range){
				double d = GameRandom.next_double();
				rInfo.ration = need_range + d;
			}
			_ration[rInfo.idx] = Double.parseDouble(_df.format(rInfo.ration));
		}
	}

	static class RationInfo implements Comparable<RationInfo>{
		int idx;
		double ration;
		@Override
		public int compareTo(RationInfo o) {
			double d = o.ration - ration;
			return d > 0 ? 1 : d < 0 ? -1 : 0;
		}
	}

    public record LaneState(String name, String condition, double winRate,
            double shownWinRate, double odds, int moveSpeed) {}

    public synchronized LaneState[] GetLaneStates() {
        final double total = getTotalTicketCount();
        final var state = new LaneState[LANES];
        for (int i = 0; i < LANES; i++) {
            final var racer = _littleBugBear[i];
            state[i] = new LaneState(racer == null ? null : racer.getName(), _bugCondition[i],
                    _winRate[i], _winViewRate[i], _ticketCount[i] > 0 ? total / _ticketCount[i] : 0,
                    _time[i]);
        }
        return state;
    }

    private void recordRacerResult(int lane, boolean winner) {
        final int racerId = _littleBugBear[lane].get_num();
        final L1Racer racer = RaceTable.getInstance().getTemplate(racerId);
        if (racer == null) return;
        if (winner) racer.setWinCount(racer.getWinCount() + 1);
        else racer.setLoseCount(racer.getLoseCount() + 1);
        persistence.saveRacer(racerId, racer.getWinCount(), racer.getLoseCount(), false);
    }

    public synchronized void SaveAllRacer(L1Racer racer, int num) {
        if (racer == null) return;
        final L1Racer loaded = RaceTable.getInstance().getTemplate(num);
        if (loaded == null) return;
        loaded.setWinCount(Math.max(loaded.getWinCount(), racer.getWinCount()));
        loaded.setLoseCount(Math.max(loaded.getLoseCount(), racer.getLoseCount()));
        persistence.saveRacer(num, loaded.getWinCount(), loaded.getLoseCount());
    }

    public boolean awaitPersistence(long timeoutMillis) throws InterruptedException {
        return persistence.awaitDrained(timeoutMillis);
    }

	private void SetWinRaceTicketPrice(int id, double rate) {
		L1ShopItem newItem = new L1ShopItem(id, (int) (500 * rate), 1);// 승리표 판매 리스트 레이스표 매입
		_purchasingList.add(newItem);
        notifyRace(this::initShopNpc);
	}

	private void SetLoseRaceTicketPrice(int id, double rate) {
		L1ShopItem newItem = new L1ShopItem(id, 0, 1);// 승리표 판매 리스트 // 레이스표 매입
		_purchasingList.add(newItem);
        notifyRace(this::initShopNpc);
	}

    private int next_ticket_id() {
        while (_nextTicketId < 120_000_000 && CObjectDB.GetItem(_nextTicketId) != null) ++_nextTicketId;
        if (_nextTicketId >= 120_000_000) throw new IllegalStateException("BugRace ticket ID range was exhausted");
        return _nextTicketId++;
    }

	private synchronized BugTicketInfo create_ticket(int racer_id, int pack_count, int converter_itemid, String color_code){
		BugTicketInfo tInfo = new BugTicketInfo();
		tInfo.itemId = next_ticket_id();
		tInfo.racerId = racer_id;
		tInfo.packCount = pack_count;
		tInfo.converter_itemid = converter_itemid == -1 ? tInfo.itemId : converter_itemid;

		if(pack_count > 1) {
			SaveRace(tInfo.itemId,
					String.format("%s%d-%d %s X %d",
							color_code,
							_round,
							_littleBugBear[racer_id].get_num(),
							_littleBugBear[racer_id].getName(),
							pack_count));

			/*
			 * 패키지 티켓은 실제 지급용 기본 티켓이 아니라
			 * 구매 시 수량 변환을 위한 임시 상점 SKU.
			 */
			_temporaryTicketIds.add(tInfo.itemId);

		} else {
			SaveRace(tInfo.itemId,
					String.format("%s%d-%d %s",
							color_code,
							_round,
							_littleBugBear[racer_id].get_num(),
							_littleBugBear[racer_id].getName()));
		}

		m_tickets.put(tInfo.itemId, tInfo);
		return tInfo;
	}

	private L1ShopItem create_ticket_shop_item(BugTicketInfo tInfo){
		return new L1ShopItem(tInfo.itemId, 500 * tInfo.packCount, tInfo.packCount);
	}

	private synchronized void cleanupTemporaryTicketTemplates() {
		if (_temporaryTicketIds.isEmpty()) {
			return;
		}

		for (int i = 0; i < _temporaryTicketIds.size(); i++) {
			final Integer itemId = _temporaryTicketIds.get(i);

			if (itemId == null) {
				continue;
			}

            removeTicket(itemId);
		}

		_temporaryTicketIds.clear();
	}

    private void removeTicket(int itemId) {
        m_tickets.remove(itemId);
        CObjectDB.RemoveRaceTicket(itemId);
    }

    public synchronized boolean TumbleLane(int lane) {
        if (lane < 0 || lane >= LANES || !clockRegistered || _littleBugBear[lane] == null) return false;
        _is_downs[lane] = true;
        return true;
    }

    private void LoadNpcShopList() {
        final int[] issued = new int[LANES];
        final List<L1ShopItem> offers = new ArrayList<>(20);
        try {
            for (int i = 0; i < LANES; i++) {
                final BugTicketInfo ticket = create_ticket(i, 1, -1, "");
                issued[i] = ticket.itemId;
                offers.add(create_ticket_shop_item(ticket));
            }
            final int[] amounts = {20_000, 50_000, 100_000};
            final String[] colors = {"\\aS", "\\aJ", "\\aG"};
            for (int pack = 0; pack < amounts.length; pack++) {
                for (int i = 0; i < LANES; i++) {
                    final BugTicketInfo ticket = create_ticket(i, amounts[pack], issued[i], colors[pack]);
                    offers.add(create_ticket_shop_item(ticket));
                }
            }
            System.arraycopy(issued, 0, _ticket, 0, LANES);
            publishShops(offers);
        } catch (RuntimeException failure) {
            for (int id : issued) if (id != 0) removeTicket(id);
            cleanupTemporaryTicketTemplates();
            throw failure;
        }
    }

    private void publishShops(List<L1ShopItem> offers) {
        for (int npcId : SHOP_NPCS) {
            ShopTable.getInstance().addShop(npcId, new CBuySell(npcId, offers, _purchasingList));
        }
    }

	private void SaveRace(int i, String j) {
		L1RaceTicket etcItem = new L1RaceTicket();
		etcItem.setType2(0);
		etcItem.setItemId(i);
		etcItem.setName(j);
		etcItem.setNameId(j);
		etcItem.setType(12);
		etcItem.setType1(12);
		etcItem.setMaterial(5);
		etcItem.setWeight(0);
		etcItem.set_price(1000);
		etcItem.setGfxId(143);//143
		etcItem.setGroundGfxId(151);
		etcItem.setMinLevel(0);
		etcItem.setMaxLevel(0);
		etcItem.setBless(1);
		etcItem.setTradable(false);
		etcItem.setDmgSmall(0);
		etcItem.setDmgLarge(0);
		etcItem.set_stackable(true);
        CObjectDB.RegisterRaceTicket(etcItem);
	}

    private boolean needsBuyback(int lane) {
        // The initial count only seeds the odds. The sale barrier settles all
        // receipts before racing, including uncertain commits as issued tickets.
        return pendingSales != 0 || _ticketCount[lane] != ODDS_SEED_PER_LANE;
    }

    private void GoalIn(int lane, int round) {
        final int bit = 1 << lane;
        if (round != _round || _executeStatus != EXECUTE_STATUS_PROGRESS || (finishMask & bit) != 0) return;
        finishMask |= bit;
        final boolean winner = ++_ranking == 1;
        final L1NpcInstance racer = _littleBugBear[lane];
        if (winner) {
            final String winnerName = racer.getName();
            if (needsBuyback(lane)) SetWinRaceTicketPrice(_ticket[lane], _ration[lane]);
            persistence.saveHistory(new BugRacePersistence.History(round, lane, winnerName,
                    getTotalTicketCount(), _ticketCount[lane], _ration[lane],
                    getTotalTicketCount() * 500, (int) (_ration[lane] * _ticketCount[lane])));
            winnerMessage = String.format("제 %d회 우승자는 '%s' 입니다.", round, racer.getNameId());
            winnerAt = System.currentTimeMillis() + 700L;
        } else if (needsBuyback(lane)) {
            SetLoseRaceTicketPrice(_ticket[lane], _ration[lane]);
        }
        recordRacerResult(lane, winner);
        _complete = _ranking == LANES;
    }

    private void wrapUpRace() {
        clearRacers();
        activeRunners = new RunBug[LANES];
        cleanupTemporaryTicketTemplates();
        for (int lane = 0; lane < LANES; lane++) {
            if (needsBuyback(lane)) m_tickets.remove(_ticket[lane]);
            else removeTicket(_ticket[lane]);
        }
        setBugState(2);
        notifyRace(() -> broadcastNpc("다음 버그베어경기를 준비중입니다."));
    }

	private void StartGame() {
        final RunBug[] runners = new RunBug[5];
		for (int i = 0; i < runners.length; ++i) {
            runners[i] = new RunBug(i);
		}
        // Publish before first scheduling: even an initial rejection now has
        // an existing clock callback which will retry the same runner.
        activeRunners = runners;
        for (int i = 0; i < runners.length; i++) {
            runners[i].scheduleNext(100L);
        }
	}

    private final class RunBug {
        private final int round = _round;
        private final int _bugId;
        private int _status;
        private int _remainRacingCount;
        private volatile boolean finished;
        private volatile long due = DONE;
        private volatile CServerTimer timer;

        RunBug(int lane) {
            _bugId = lane;
            _remainRacingCount = COURSE[lane][0];
        }

        private void scheduleNext(long delayMs) {
            if (!clockRegistered || finished || round != _round) return;
            final int epoch = clockEpoch;
            final long delay = Math.max(1L, delayMs);
            due = System.currentTimeMillis() + delay;
            timer = CInstanceWork.schedule(() -> run(epoch), delay);
            if (timer == null) due = Math.max(due, System.currentTimeMillis() + RETRY_MS);
        }

        private long retryDeadline(long now) {
            if (finished) return DONE;
            final CServerTimer pending = timer;
            if (pending != null && !pending.isCancelled()) return Math.max(now + RETRY_MS, due);
            return due;
        }

        private void retryIfRejected(long now) {
            if (retryDeadline(now) <= now) scheduleNext(1L);
        }

        private void cancel() {
            if (timer != null) timer.cancel();
            timer = null;
        }

        private boolean forcedTumble() {
            final boolean pending = _is_downs[_bugId];
            _is_downs[_bugId] = false;
            return pending;
        }

        private static final int[] HEADING = {6, 7, 0, 1, 2};

        private void move() {
            final L1NpcInstance racer = _littleBugBear[_bugId];
            final int x = racer.getX(), y = racer.getY();
            racer.setDirectionMove(HEADING[_status]);
            if (racer.getX() != x || racer.getY() != y) --_remainRacingCount;
            scheduleNext(_time[_bugId]);
        }

        private boolean autoTumble(L1NpcInstance racer) {
            if (_status == 4 && racer.getX() >= 33522) return false;
            final RaceSettings current = settings;
            final int threshold = _status == 0 ? 1 : 2;
            return current.autoTumble() && GameRandom.nextInt(current.tumbleProbability()) < threshold
                    && GameRandom.nextInt(100) > (int) _winRate[_bugId];
        }

        private void run(int epoch) {
            synchronized (CBugRace.this) {
                if (!clockRegistered || round != _round || epoch != clockEpoch || finished
                        || activeRunners[_bugId] != this) return;
                timer = null;
                due = DONE;
                try {
                    final L1NpcInstance racer = _littleBugBear[_bugId];
                    if (_status < 4 && _remainRacingCount == 0) {
                        ++_status;
                        if (_status < 4) _remainRacingCount = COURSE[_bugId][_status];
                        scheduleNext(1L);
                    } else if (_status == 4 && racer.getX() == 33527) {
                        GoalIn(_bugId, round);
                        finished = true;
                    } else if (forcedTumble() || autoTumble(racer)) {
                        SC_AttackPacket.broadcast(racer, racer.getId(), 30);
                        scheduleNext(2_000L - (int) _winRate[_bugId] * 5L);
                    } else {
                        move();
                    }
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "BugRace lane " + _bugId + " failed", failure);
                    if (!finished) scheduleNext(RETRY_MS);
                }
            }
        }
    }

	public synchronized int getTotalTicketCount() {
		int total = 0;
		for (int row = 0; row < 5; row++) {
			total += this._ticketCount[row];
		}
		return total;
	}

	public int getBugState() {
		return this._bugRaceState;
	}

	private void setBugState(int state) {
		this._bugRaceState = state;
	}

	static class BugStruct{
		public BugStruct(int id, int gfx, String name){
			this.id = id;
			this.gfx = gfx;
			this.name = name;
		}
		public int id;
		public int gfx;
		public String name;
	}
}
