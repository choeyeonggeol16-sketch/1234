package l1j.server.server.model.Instance;

import l1j.server.server.shared.GameRandom;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.character.animation.CSpriteTiming;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.npc.ai.AstarProvider;
import l1j.server.server.model.npc.ai.action.CMoveAction;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import l1j.server.server.model.item.doll.DollPotentialEffects;
import l1j.server.server.model.item.doll.CDoll;
import l1j.server.server.model.item.function.ItemBonusHooks;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.shared.L1Type;
import l1j.server.server.templates.L1Npc;

public final class L1DollInstance extends CWorldObject implements CIOThreadCallback.WheelTask {
	private static final long serialVersionUID = 1L;

	// TODO 1단계 마법인형
	public static final int DOLLTYPE_STONEGOLEM = 1; // 돌골렘 
	public static final int DOLLTYPE_WAREWOLF = 2; // 늑대인간
	public static final int DOLLTYPE_BUGBEAR = 3; // 버그베어
	public static final int DOLLTYPE_CRUSTACEA = 4; // 크러스트 시안 
	public static final int DOLLTYPE_SNOWMAN = 5; // 에티
	public static final int DOLLTYPE_MOKAK = 6; // 목각

	// TODO 2단계 마법인형
	public static final int DOLLTYPE_SUCCUBUS = 7; // 서큐버스
	public static final int DOLLTYPE_ELDER = 8; // 장로
	public static final int DOLLTYPE_COCA = 9; // 코카
	public static final int DOLLTYPE_SNOWMAN_NEW = 10; // 눈사람
	public static final int DOLLTYPE_SNOWMAN_A = 11; // 눈사람(A)
	public static final int DOLLTYPE_SNOWMAN_B = 12; // 눈사람(B)
	public static final int DOLLTYPE_SNOWMAN_C = 13; // 눈사람(C)
	public static final int DOLLTYPE_인어 = 14; // 인어
	public static final int DOLLTYPE_LAVAGOLREM = 15; // 라바 골렘

	// TODO 3단계 마법인형
	public static final int DOLLTYPE_자이언트 = 16; // 자이언트
	public static final int DOLLTYPE_흑장로 = 17; // 흑장로
	public static final int DOLLTYPE_SUCCUBUSQUEEN = 18; // 서큐버스 퀸
	public static final int DOLLTYPE_DRAKE = 19;// 드레이크
	public static final int DOLLTYPE_킹버그베어 = 20; // 킹 버그베어
	public static final int DOLLTYPE_DIAMONDGOLREM = 21; // 다이아몬드 골렘

	// TODO 4단계 마법인형
	public static final int DOLLTYPE_LICH = 22; // 리치
	public static final int DOLLTYPE_사이클롭스 = 23; // 사이클롭스
	public static final int DOLLTYPE_NIGHTBALD = 24; // 나이트발드
	public static final int DOLLTYPE_SIER = 25; // 시어
	public static final int DOLL_Iris = 26; // 아이리스
	public static final int DOLL_vampire = 27; // 뱀파이어
	public static final int DOLL_mummy = 28; // 머미로드

	// TODO 5단계 마법인형
	public static final int DOLLTYPE_DEMON = 29; // 데몬
	public static final int DOLLTYPE_DEATHNIGHT = 30; // 데스나이트
	public static final int DOLL_barranca = 31; // 바란카
	public static final int DOLL_corruption = 32; // 타락
	public static final int DOLL_Baphomet = 33; // 바포메트
	public static final int DOLL_icequeen = 34; // 얼음여왕
	public static final int DOLL_Kouts = 35; // 커츠

	// TODO 기타 마법인형
	public static final int DOLLTYPE_SEADANCER = 36; // 시댄서
	public static final int DOLLTYPE_SKELETON = 37; // 스파토이
	public static final int DOLLTYPE_SCARECROW = 38; // 허수아비
	public static final int DOLLTYPE_ETHYNE = 39; // 에틴
	public static final int DOLLTYPE_PIXIE_BLAG = 40; // 블레그
	public static final int DOLLTYPE_PIXIE_LESDAG = 41; // 레더그
	public static final int DOLLTYPE_PIXIE_ELREGEU = 42; // 엘레그
	public static final int DOLLTYPE_PIXIE_GREG = 43; // 그레그
	public static final int DOLLTYPE_HATCHLING = 44; // 해츨링

	// TODO 이벤트 마법인형
	public static final int DOLLTYPE_PSY_CHAMPION = 45; // 싸이
	public static final int DOLLTYPE_PSY_BIRD = 46; // 싸이
	public static final int DOLLTYPE_PSY_GANGNAM_STYLE = 47; // 싸이
	public static final int DOLLTYPE_GREMLIN = 48; // 그렘린
	public static final int DOLLTYPE_COBO = 49; // 다이노스
	public static final int 수련자마법인형 = 50; // 스파토이 수련자
	public static final int ruler1 = 51; // 지배자의 현신 (1등급)
	public static final int ruler2 = 52; // 지배자의 현신 (2등급)
	public static final int ruler3 = 53; // 지배자의 현신 (3등급)
	public static final int ruler4 = 54; // 지배자의 현신 (4등급)
	public static final int ruler5 = 55; // 지배자의 현신 (1등급) 1일
	public static final int ruler6 = 56; // 지배자의 현신 (2등급) 1일 
	public static final int ruler7 = 57; // 지배자의 현신 (3등급) 1일
	public static final int ruler8 = 58; // 지배자의 현신 (4등급) 1일
	public static final int Antaras = 59; // 마법인형: 안타라스
	public static final int Papou = 60; // 마법인형: 파푸리온
	public static final int Lynd = 61; // 마법인형: 린드비오르
	public static final int Valakas = 62; // 마법인형: 발라카스
	public static final int jindeathknight = 63; // 마법인형: 진 데스나이트
	public static final int pnix = 85;
	public static final int brich = 86;
	public static final int behe = 87; 
	public static final int au = 88;
	public static final int hal = 89;
	public static final int desel = 90;
	public static final int lanta = 91;
	public static final int lpap = 92;
	public static final int llynd = 93;
	public static final int lvala = 94;

	/////
	public static final int DOLLTYPE_축서큐퀸 = 64;
	public static final int DOLLTYPE_축흑장로 = 65;
	public static final int DOLLTYPE_축자이언트 = 66;
	public static final int DOLLTYPE_축드레이크 = 67;
	public static final int DOLLTYPE_축킹버그 = 68;
	public static final int DOLLTYPE_축다이아골렘 = 69;
	public static final int DOLLTYPE_축사이클롭스 = 70;
	public static final int DOLLTYPE_축리치 = 71;
	public static final int DOLLTYPE_축나발 = 72;
	public static final int DOLLTYPE_축시어 = 73;
	public static final int DOLLTYPE_축아이리스 = 74;
	public static final int DOLLTYPE_축뱀파 = 75;
	public static final int DOLLTYPE_축머미 = 76;
	public static final int DOLLTYPE_축데몬 = 77;
	public static final int DOLLTYPE_축데스 = 78;
	public static final int DOLLTYPE_축바란카 = 79;
	public static final int DOLLTYPE_축타락 = 80;
	public static final int DOLLTYPE_축바포 = 81;
	public static final int DOLLTYPE_축얼녀 = 82;
	public static final int DOLLTYPE_축커츠 = 83;
	public static final int DOLLTYPE_기르타스 = 95;
	// TODO 그외 설정
	public static final int DOLL_TIME = 1800000;
    private static final AtomicIntegerFieldUpdater<L1DollInstance> TIMER =
            AtomicIntegerFieldUpdater.newUpdater(L1DollInstance.class, "timerState");
    private static final int IDLE = 0, WHEEL = 1, OWNER = 2;
    private static final long NO_GOAL = Long.MIN_VALUE;

    final DollActivationInfo activation;
    private final L1Npc npcTemplate;
    private final L1PcInstance master;
    private final int sessionStamp;
    private final int level;
    private volatile int heading;
    private int moveSpeed;
    private int braveSpeed;
    private volatile int timerState;
    private long goal = NO_GOAL;
    private int anchorX, anchorY;

    public transient double _expBonusDeltaExp = 0.0;
    public int _dollHpTickDelta = 0;
    public int _dollMpTickDelta = 0;

    L1DollInstance(L1Npc template, L1PcInstance master, int itemlevel, CDoll def, int itemObjId, int bless) {
        npcTemplate = java.util.Objects.requireNonNull(template);
        this.master = java.util.Objects.requireNonNull(master);
        sessionStamp = master.getSessionStamp();
        final int base = template.get_level();
        final int span = Math.max(0, template.get_randomlevel() - base);
        level = base + (span == 0 ? 0 : GameRandom.nextInt(span + 1));
        setId(IdFactory.getInstance().nextId());
        activation = new DollActivationInfo(def, itemObjId, itemlevel, DOLL_TIME);
        setDollBless(bless);
        setMap(master.getMap());
        int nx = master.getX() + GameRandom.nextInt(5) - 2;
        int ny = master.getY() + GameRandom.nextInt(5) - 2;
        if (!getMap().isInMap(nx, ny) || !getMap().isPassable(nx, ny)) {
            nx = master.getX();
            ny = master.getY();
        }
        setX(nx);
        setY(ny);
        setHeading(GameRandom.nextInt(8));
        NpcSpeedData.install_doll(this);
    }

    void activateDoll() {
        CWorld.getInstance().storeAndEnterWorld(this);
        for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(this)) {
            if (!pc.knownsObject(this)) onPerceive(pc);
        }
        master.addDoll(this);
        handleDollOption(1);
        ItemBonusHooks.onDollSpawned(master, this);
    }

    void startDollFollow() { arm(1000L); }

    // The single reusable wheel task belongs to the owning PC's existing
    // controller. No CNPCServer registration, new worker, or separate queue.
    void arm(long delay) {
        if (!isActive() || !TIMER.compareAndSet(this, IDLE, WHEEL)) return;
        if (!CIOThreadCallback.getInstance().scheduleCharacterEffectTick(master, this,
                Math.max(1L, Math.min(delay, activation.remainingMillis())))) {
            TIMER.compareAndSet(this, WHEEL, IDLE);
        }
    }

    void repairTimer() { arm(1L); }

    public boolean hasCurrentOwner(L1PcInstance pc) {
        return pc == master && pc.getSessionStamp() == sessionStamp
                && pc.getCreatureController().actor() == pc && !pc.isLogoutStarted();
    }

    @Override public boolean isCancelled() { return !isActive(); }

    @Override public void run() {
        if (!isActive() || !TIMER.compareAndSet(this, WHEEL, OWNER)) return;
        if (!CIOThreadCallback.getInstance().postCharacterEffectOnOwner(master, this)) {
            if (TIMER.compareAndSet(this, OWNER, IDLE)) arm(100L);
        }
    }

    @Override public void runOnController(L1PcInstance pc) {
        if (!TIMER.compareAndSet(this, OWNER, IDLE) || !isActive()) return;
        if (!hasCurrentOwner(pc)) {
            deleteDoll(true);
            return;
        }
        long delay = 500L;
        try {
            delay = CDollHandler.followOnOwner(this);
        } finally {
            if (isActive()) arm(Math.max(100L, delay));
        }
    }

    // Retain the L1 two-tile follow goal, 40-tile catch-up and existing
    // static route provider. This projection does not reserve NPC tiles.
    long followStep() {
        if (!isActive()) return 500L;
        final L1Map map = getMap();
        final int distance = getTileLineDistance(master);
        if (distance >= 40) {
            relocate(master.getX(), master.getY(), map, getHeading());
            return 300L;
        }
        if (distance <= 2) {
            clearGoal();
            return 500L;
        }
        final var collision = l1j.server.server.model.ai.core.WorldCollisionHash.getInstance();
        if (goal != NO_GOAL) {
            final int gx = (int) (goal >> 32), gy = (int) goal;
            if (Math.max(Math.abs(anchorX - master.getX()), Math.abs(anchorY - master.getY())) > 2
                    || Math.max(Math.abs(gx - master.getX()), Math.abs(gy - master.getY())) > 3
                    || !map.isPassable(gx, gy)
                    || ((gx != getX() || gy != getY()) && collision.testStep(getMapId(), gx, gy, getId()) != 0)) {
                clearGoal();
            }
        }
        if (goal == NO_GOAL) {
            goal = CMoveAction.GetFollowPosition(this, master);
            anchorX = master.getX();
            anchorY = master.getY();
        }
        if (goal == NO_GOAL) return 140L + (getId() & 31);
        final int gx = (int) (goal >> 32), gy = (int) goal;
        final PathFinder finder = AstarProvider.get();
        final PathFinder.Node step = finder.searchTail(this, gx, gy, getMapId(), true);
        if (step == null) {
            clearGoal();
            return 180L + (getId() & 31);
        }
        final int oldX = getX(), oldY = getY();
        final int nx = step.x, ny = step.y;
        if (Math.max(Math.abs(nx - oldX), Math.abs(ny - oldY)) != 1
                || !map.isInMap(nx, ny)) {
            clearGoal();
            return 180L + (getId() & 31);
        }
        final int dir = finder.calcheading(oldX, oldY, nx, ny);
        if (!activation.beginProjectionUpdate()) return 300L;
        try {
            if (!isActive() || getMap() != map || getX() != oldX || getY() != oldY) return 300L;
            setHeading(dir);
            final CWorld world = CWorld.getInstance();
            if (!world.moveVisibleObject(this, nx, ny, map)) {
                clearGoal();
                return 180L + (getId() & 31);
            }
            // CWorld has released its structural locks. Retirement may
            // suppress this send, but cannot remove the projection mid-send.
            if (isActive() && isPublishedIn(map) && world.findObject(getId()) == this)
                CSharedBroadcast.sendMove(this, getId(), oldX, oldY, dir);
        } finally {
            finishProjectionUpdate();
        }
        final CSpriteTiming timing = CSpriteTimingTable.getInstance().get(npcTemplate.get_gfxid());
        return Math.max(100L, (long) timing.getDollWalkInterval(moveSpeed, braveSpeed));
    }

    private void clearGoal() {
        if (goal != NO_GOAL) {
            goal = NO_GOAL;
            AstarProvider.get().invalidate(this, getMapId());
        }
    }

    /** Same wire identity, new spatial position; called on the PC owner. */
    public boolean relocate(int x, int y, L1Map destination, int direction) {
        if (destination == null || !destination.isInMap(x, y)
                || !activation.beginProjectionUpdate()) return false;
        try {
            if (!isActive()) return false;
            final CWorld world = CWorld.getInstance();
            final var viewers = world.borrowVisiblePlayerFast(this, Config.PC_RECOGNIZE_RANGE);
            try {
                if (!isActive()) return false;
                clearGoal();
                if (!world.relocateVisibleObject(this, x, y, destination)) return false;
                setHeading(direction);
                // Always retire the old sight after a successful relocation,
                // even if a concurrent despawn has requested removal.
                for (L1PcInstance viewer : viewers) viewer.outOfSight(this);
                if (!isActive() || !isPublishedIn(destination)
                        || world.findObject(getId()) != this) return true;
                master.reconcileSight(this);
                final var newViewers = world.borrowVisiblePlayerFast(this, Config.PC_RECOGNIZE_RANGE);
                try {
                    for (L1PcInstance viewer : newViewers) {
                        if (!isActive()) break;
                        viewer.reconcileSight(this);
                    }
                } finally {
                    world.releaseVisiblePlayerFast(newViewers);
                }
                return true;
            } finally {
                world.releaseVisiblePlayerFast(viewers);
            }
        } finally {
            finishProjectionUpdate();
        }
    }

    public L1PcInstance getMaster() { return master; }
    public int getNpcId() { return npcTemplate.get_npcId(); }
    public int getCurrentSpriteId() {
        return CSpriteTimingTable.getInstance().get(npcTemplate.get_gfxid()).getSpriteId();
    }
    public int getStatus() { return 0; }
    public int getHeading() { return heading; }
    public void setHeading(int value) { heading = value & 7; }
    public int getMoveSpeed() { return moveSpeed; }
    public void setMoveSpeed(int value) { moveSpeed = value; }
    public void setBraveSpeed(int value) { braveSpeed = value; }
    public int getLevel() { return level; }
    public String getNameId() { return npcTemplate.get_nameid(); }
    public String getTitle() { return ""; }
    public int getLongLocationReverse() { return (getY() << 16) | (getX() & 0xffff); }

	/**
	 * 인형의 모든 스탯/잠재력 옵션을 통합 관리 (f가 1이면 추가, -1이면 삭제)
	 */
	void handleDollOption(int f) {
		L1PcInstance pc = master;
		if (pc == null) return;

        if (f > 0) {
            final int potential = Config.잠재력활성화 ? getDollLevel() : 0;
            if (potential != 0) {
                DollPotentialEffects.apply(pc, potential, f);
                activation.appliedPotential = potential;
            }
            activation.appliedOptions = activation.template.applyDirect(pc, f, activation.appliedOptions);
            activation.directOptionsApplied = true;
        } else {
            try {
                final int potential = activation.appliedPotential;
                activation.appliedPotential = 0;
                if (potential != 0) DollPotentialEffects.apply(pc, potential, f);
            } finally {
                if (activation.directOptionsApplied) {
                    activation.directOptionsApplied = false;
                    activation.appliedOptions = activation.template.applyDirect(pc, f, activation.appliedOptions);
                }
            }
        }

		updateClientPackets(pc);
	}

	private void updateClientPackets(L1PcInstance pc) {
		SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		SC_OwnCharAttrDef.send(pc);
		SC_SPMR.send(pc);
		SC_OwnCharStatus.send(pc);
		SC_OwnCharStatus2.send(pc);
		SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
		SC_REST_EXP_INFO_NOTI.send(pc);
	}
	
	public boolean isDeleted() {
		return activation.isRetired();
	}

	public boolean isActive() {
		return activation.isActive();
	}

	public void deleteDoll(boolean flag) {
		CDollHandler.despawn(this);
	}

	public void deleteMe() {
		CDollHandler.despawn(this);
	}

    // Only the lifecycle cleanup owner or the final publisher can
    // claim physical removal. Logical stat cleanup remains synchronous.
    void removeWorldProjection() {
        if (activation.claimProjectionRemoval()) removeWorldProjectionNow();
    }

    private void finishProjectionUpdate() {
        if (activation.finishProjectionUpdate()) removeWorldProjectionNow();
    }

    private void removeWorldProjectionNow() {
        final CWorld world = CWorld.getInstance();
        final var viewers = world.borrowVisiblePlayerFast(this, Config.PC_RECOGNIZE_RANGE);
        try {
            world.leaveAndRemoveObject(this);
            for (L1PcInstance viewer : viewers) viewer.outOfSight(this);
            master.outOfSight(this);
        } finally {
            world.releaseVisiblePlayerFast(viewers);
        }
    }

	@Override
	public void onPerceive(L1PcInstance perceivedFrom) {
		if (perceivedFrom == null) return;
		if (isDeleted()) return;
		
		if (SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(perceivedFrom, this)) {
			perceivedFrom.addKnownObject(this);
		}
	}

	private int _dollBless;

	public int getDollBless() {
		return _dollBless;
	}

	public void setDollBless(int i) {
		_dollBless = i;
	}

	public CDoll getDollTemplate() {
		return activation.template;
	}

	public int getDollType() {
		return activation.template.getDollType();
	}

	public int getItemObjId() {
		return activation.itemObjectId;
	}

	public int getDollLevel() {
		return activation.itemLevel;
	}

	private int _invGfx;

	public int getInvGfx() {
		return _invGfx;
	}

	public void setInvGfx(int i) {
		_invGfx = i;
	}

	@Override
	public int getL1Type() { return L1Type.L1TYPE_OBJECT | L1Type.L1TYPE_DOLL; }
}
