package l1j.server.server;

import java.util.Collection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.world.instance.CInstanceEvents;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.instance.raid.RaidSpace;
import l1j.server.server.shared.observer.CopyMapObservable;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.storage.CCharacterSaveService;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightLoader;
import l1j.server.server.model.item.pride.PrideLoadManager;
import l1j.server.Server;
import l1j.server.server.model.world.instance.dungeon.tower.DominanceDataLoader;
import l1j.server.server.task.COwnedWork;
import l1j.server.server.model.CClanBlessing;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMaker;
import l1j.server.server.model.world.event.bugrace.CBugRace;
import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.auth.captcha.loader.CaptchaLoadManager;
import l1j.server.server.datatables.AlchemyProbability;
import l1j.server.server.datatables.AlchemyProbabilityBox;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.npc.ai.CNPCAIManager;
import l1j.server.server.model.npc.ai.CSuperPointManager;
import l1j.server.server.model.world.residence.AuctionBoardTable;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.datatables.ClanBuffTable;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.CraftProbability;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.item.drop.DropItemTable;
import l1j.server.server.datatables.FurnitureSpawnTable;
import l1j.server.server.model.world.residence.HouseTable;
import l1j.server.server.datatables.IncreaseEinhasadMap;
import l1j.server.server.datatables.IpTable;
import l1j.server.server.datatables.KeyTable;
import l1j.server.server.datatables.LightSpawnTable;
import l1j.server.server.datatables.MapUserTeleportTable;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.npc.spawn.group.MobGroupTable;
import l1j.server.server.datatables.MobSkillTable;
import l1j.server.server.datatables.MonsterParalyzeDelay;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.datatables.NpcActionTable;
import l1j.server.server.model.shop.NpcCashShopSpawnTable;
import l1j.server.server.model.npc.chat.NpcChatTable;
import l1j.server.server.datatables.NpcMarkTable;
import l1j.server.server.datatables.NpcSpawnTable;
import l1j.server.server.model.character.transform.CTransformDB;
import l1j.server.server.datatables.RaceTable;
import l1j.server.server.datatables.ReportTable;
import l1j.server.server.datatables.ResolventTable;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.datatables.CNpcMakerDB;
import l1j.server.server.datatables.UBSpawnTable;
import l1j.server.server.datatables.UserProtectMonsterTable;
import l1j.server.server.datatables.WeaponAddDamage;
import l1j.server.server.model.Attendance.AttendanceLoadManager;
import l1j.server.server.model.monsterbook.MonsterBookManager;
import l1j.server.server.model.Dungeon;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.world.residence.L1HouseLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.TileOccupancy.TileOccupancyNpc;
import l1j.server.server.model.character.action.listener.ActionListenerLinkageLoader;
import l1j.server.server.model.character.action.listener.ActionListenerLoader;
import l1j.server.server.model.character.animation.CSpriteLevelBoundary;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.character.combat.arena.loader.CombatLoadManager;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.character.combat.statistics.KdaLoadManager;
import l1j.server.server.model.character.companion.CompanionLoader;
import l1j.server.server.model.character.effect.action.loader.EffectModelLoader;
import l1j.server.server.model.character.fishing.CFishingDB;
import l1j.server.server.model.character.scheduler.CInventoryExpiry;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.item.L1TreasureBox;
import l1j.server.server.model.item.collection.loader.CollectionLoadManager;
import l1j.server.server.model.inventory.EquipmentEnchantOptions;
import l1j.server.server.model.item.EquipmentBlessing;
import l1j.server.server.model.item.assembly.CItemAssemblerSendToCLNT;
import l1j.server.server.model.item.cooking.CookingRegistry;
import l1j.server.server.model.item.doll.DollRegistry;
import l1j.server.server.model.item.doll.DollPotentialEffects;
import l1j.server.server.model.item.effects.ItemEffectBootstrap;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.item.function.L1HealingPotion;
import l1j.server.server.model.character.combat.attack.CChaoticWeaponDamage;
import l1j.server.server.model.item.proc.CItemTriggerSkill;
import l1j.server.server.model.network.core.cs.packet.NpcQuestScriptActions;
import l1j.server.server.model.item.teleport.designated.DesignatedTeleportLoader;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.rank.loader.RankLoadManager;
import l1j.server.server.model.rank.loader.RankUserLoader;
import l1j.server.server.model.shop.dynamic.DynamicShopStorage;
import l1j.server.server.model.world.trap.CWorldTrapDB;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeLoadManager;
import l1j.server.server.model.world.instance.inn.loader.InnHelperLoader;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.logd.CLogD;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftLoader;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ALCHEMY_DESIGN_ACK;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CRAFT_LIST_ALL_ACK;
import l1j.server.server.storage.CacheD;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.event.CWorldEvents;
import l1j.server.server.utils.GameUtils;
import l1j.server.server.model.world.announcement.Announcements;

public class GameServer {
	private static GameServer _instance;

	private GameServer() {
	}

	public static GameServer getInstance() {
		if (_instance == null) {
			synchronized (GameServer.class) {
				if (_instance == null)
					_instance = new GameServer();
			}
		}
		return _instance;
	}

	public void initialize() throws Exception {
		loadGameData();
		System.gc();
		Runtime.getRuntime().addShutdownHook(Shutdown.getInstance());
		startRuntimeServices();
	}

	private void loadGameData() throws Exception {
        l1j.server.server.model.item.Card.CTransformCardDB.slotCount();
		EquipmentEnchantOptions.loadDefinitions();
		CEnchantOptionDB.reload();
		EquipmentBlessing.initialize();
		ItemEffectBootstrap.loadAll();
		CookingRegistry.initialize();
		DollRegistry.initialize();
		DollPotentialEffects.initialize();
		CItemAssemblerSendToCLNT.initialize();
		
		CPacketFilter.getInstance().load();
		// 나누기
		AlchemyProbabilityBox.getInstance().shuffleList();

		IdFactory.getInstance();
		BuilderCmdHandler.LoadBuilderCmdHandler();
		L1WorldMap.getInstance();
		CSpriteTimingTable.getInstance().load();

		CFishingDB.ReloadExperience();
		GameUtils.load();
		
		CraftProbability.getInstance();
		CraftLoader.load();
		SC_CRAFT_LIST_ALL_ACK.buildCaches();
		SC_CRAFT_LIST_ALL_ACK.buildNpcCaches();
		AlchemyProbability.getInstance();
		SC_ALCHEMY_DESIGN_ACK.load(); 
		AlchemyProbabilityBox.getInstance();	
		
		
		CUserDb.getInstance().loadAllCharName();
		CSpriteLevelBoundary.reload();
		// 온라인 상태 리셋트
		CUserDb.clearOnlineStatus();
		// Loaders can read time and register listeners before callbacks start.
		CGameTime.prepare();
		
		KeyTable.initBossKey();


		/** 로그파일저장 **/
		CLogD.getInstance();

		AuctionBoardTable.getInstance();

//		L1HauntedHouse hauntedHouse = L1HauntedHouse.getInstance();
//
//		L1Racing race = L1Racing.getInstance();

		CObjectDB.LoadNPC();
		NpcChatTable.getInstance();

		if (!CObjectDB.LoadNPC().isInitialized()) {
			throw new Exception("Could not initialize the npc table");
		}
        // Resolve NPC identities before publishing a spawn. Optional definitions
        // must not disable the original special actions or start unverified routes.
        try {
            CNPCAIManager.LoadNPCAI();
        } catch (RuntimeException invalid) {
            java.util.logging.Logger.getLogger(GameServer.class.getName()).log(
                    java.util.logging.Level.WARNING, "NPC 행동 정의를 읽지 못해 기존 동작을 유지합니다.", invalid);
        }
        try {
            CSuperPointManager.Load();
        } catch (RuntimeException invalid) {
            java.util.logging.Logger.getLogger(GameServer.class.getName()).log(
                    java.util.logging.Level.WARNING, "NPC 순찰 경로를 읽지 못해 기존 설정을 유지합니다.", invalid);
        }
        MobSkillTable.getInstance();
		l1j.server.server.model.world.instance.dungeon.gludio.GludioInstanceDungeon.getInstance().initialize();

		// 패키지상점
		NpcCashShopSpawnTable.getInstance();
		NpcCashShopSpawnTable.getInstance().Start();
        CItemTriggerSkill.initialize();
        CChaoticWeaponDamage.initialize();
		CNpcMakerDB.getInstance();
		MobGroupTable.getInstance();
		CSkillDB.getInstance();
		CTransformDB.getInstance();
		CObjectDB.LoadItem().initRace();
		CObjectDB.LoadNPCDropData();
		DropItemTable.getInstance();
		ShopTable.getInstance();
		NPCTalkDataTable.getInstance();
		CWorld.getInstance();
		CWorldTrapDB.getInstance();
		Dungeon.getInstance();
		NpcSpawnTable.getInstance();
		IpTable.getInstance();
		MapsTable.getInstance();
		UBSpawnTable.getInstance();
		ClanTable.getInstance();
		ClanBuffTable.getInstance();
		ClanTable.getInstance().createTutorialClan();
		
		L1CastleLocation.setCastleTaxRate(); 
		CSetting.loadRestartPoints();
		CDoorDB.getInstance().Reload();
		NpcActionTable.load();
        NpcQuestScriptActions.initialize();
		BuilderCmdConfig.load();
		CSetting.loadGetBack();
		L1TreasureBox.load();
		L1HealingPotion.load();
		DominanceDataLoader.Initialize();
		RaceTable.getInstance();
		ResolventTable.getInstance();
		FurnitureSpawnTable.getInstance();
		LightSpawnTable.getInstance();
		Announcements.getInstance();
		WeaponAddDamage.getInstance();
		CObjectDB.LoadSetItem();
		CObjectDB.PostLoad();
		MapUserTeleportTable.getInstance();



		ReportTable.getInstance(); // 신고 테이블
		
		RankLoadManager.getInstance().load();

		KdaLoadManager.getInstance().load();


		NpcMarkTable.getInstance();

		/** 레이드 **/
		RaidLoadManager.getInstance().load();
		EffectModelLoader.initialize();

		CopyMapObservable.getInstance();
		InnHelperLoader.getInstance();

		if (Config.USE_ATTENDANCE_SYSTEM) {
			AttendanceLoadManager.getInstance().load();
		}

		MonsterBookManager.getInstance().run();

		ActionListenerLoader.getInstance();
		ActionListenerLinkageLoader.getInstance();

		CombatLoadManager.getInstance().load();
		CaptchaLoadManager.getInstance().load();

		DesignatedTeleportLoader.getInstance();

		DungeonTimeLoadManager.load();
		IncreaseEinhasadMap.getInstance();
		UserProtectMonsterTable.getInstance();

		PrideLoadManager.getInstance();
		
		MonsterParalyzeDelay.getInstance();

		CompanionLoader.getInstance();
		DogFightLoader.getInstance();
		
		CCastleSiegeManager.getInstance().start();

		CollectionLoadManager.getInstance().load();
		
		HouseTable.getInstance();       // 캐시 로드
		L1HouseLocation.rebuildCaches();
		
	}

	private void startRuntimeServices() {
		CIOThreadCallback.getInstance();
		CNPCServer.getInstance().start();
		System.out.println("엔피시 서버 연결이 완료되었습니다.");

        CClanBlessing.getInstance().start();
        CInventoryExpiry.getInstance().start();
        CWorldEvents.Load();
		CEventManager.getInstance().Init();
		CGameTime.start();
	}

    public void disconnectAllCharacters() {
        // Two phases: request close for every remaining session, then await all
        // completed PC logouts. This does NOT invoke pc.logout concurrently
        // with an in-progress packet or a previously submitted logout job.
        final L1PcInstance[] pcs = CWorld.getInstance().getAllPlayers()
                .toArray(new L1PcInstance[0]);
        final CUserSocket[] clients = new CUserSocket[pcs.length];
        long teardownDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        for (int i = 0; i < pcs.length; i++) {
            final L1PcInstance pc = pcs[i];
            if (pc == null || pc.isNoPlayerck2()) continue;
            final CUserSocket client = pc.getNetConnection();
            clients[i] = client;
            if (client != null) client.close();
        }
        for (int i = 0; i < pcs.length; i++) {
            final L1PcInstance pc = pcs[i];
            if (pc == null || pc.isNoPlayerck2()) continue;
            final CUserSocket client = clients[i];
            // Physical input has stopped. An offline merchant may still be a
            // participant in another actor's admitted receipt.
            if (awaitShutdownReceipt(pc))
                teardownDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            if (client != null) {
                while (!client.isLogoutComplete()) {
                    if (System.nanoTime() - teardownDeadline >= 0L) {
                        if (!awaitShutdownReceipt(pc))
                            throw new IllegalStateException("CIO logout drain incomplete after 30s; PC=" + pc.getId());
                        teardownDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                    }
                    java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
                    if (Thread.interrupted()) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("CIO logout drain interrupted");
                    }
                }
            }
            // Private-shop/auto-clan connections intentionally skip ordinary
            // disconnect logout; a complete server shutdown must still close
            // them after all packet owners have been released.
            if (!pc.isLogoutStarted()) pc.logout();
            while (!pc.isLogoutComplete()) {
                if (System.nanoTime() - teardownDeadline >= 0L)
                    throw new IllegalStateException("PC logout teardown incomplete after 30s; PC=" + pc.getId());
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
                if (Thread.interrupted()) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("PC logout teardown interrupted");
                }
            }
        }
    }

    private static boolean awaitShutdownReceipt(L1PcInstance pc) {
        final CacheD cache = CacheD.getInstance();
        final int id = pc.getId();
        boolean waited = false;
        long nextReport = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        try {
            while (true) {
                if (cache.hasPendingOwnerApply(id) && !cache.isOwnerPersistenceBlocked(id)) {
                    CountDownLatch retired = new CountDownLatch(1);
                    if (cache.deferLogoutForOwnerApply(id, retired::countDown)) {
                        waited = true;
                        while (!retired.await(30, TimeUnit.SECONDS))
                            System.err.println("[CacheD] Waiting for character receipt before logout: " + id);
                    }
                }
                if (!pc.hasItemTransferContinuation()
                        && (!pc.isItemTransferBusy() || cache.isOwnerPersistenceBlocked(id))) return waited;
                waited = true;
                if (System.nanoTime() - nextReport >= 0L) {
                    System.err.println("[CacheD] Waiting for character inventory callback before logout: " + id);
                    nextReport = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                }
                TimeUnit.MILLISECONDS.sleep(10);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while draining character receipt: " + id, e);
        }
    }

	/**
	 * 온라인중의 플레이어에 대해서 kick , 캐릭터 정보의 보존을 한다.
	 */
    public static void disconnectChar(L1PcInstance pc) {
        tryDisconnectChar(pc);
    }

    public static boolean tryDisconnectChar(L1PcInstance pc) {
        final int stamp = pc.getSessionStamp();
        final CUserSocket client = pc.getNetConnection();
        if (client != null) return client.tryKickAndLogout(pc, stamp);

        final var opening = pc.privateStoreState();
        final CWorld world = CWorld.getInstance();
        if (pc.isLogoutStarted()) return false;
        if (!opening.open()) {
            pc.logout();
            return true;
        }
        if (world.findObject(pc.getId()) != pc) return false;

        // The detached merchant still owns its world inventory. Claim the same
        // gate as settlement before disposing the exact opening observed above.
        final var inventory = pc.getInventory();
        if (!inventory.tryBeginEquipmentChange()) return false;
        try {
            if (pc.privateStoreState() != opening || pc.getSessionStamp() != stamp
                    || pc.getNetConnection() != null || pc.isLogoutStarted()
                    || CWorld.getInstance() != world || world.findObject(pc.getId()) != pc
                    || pc.hasItemTransferContinuation()
                    || CacheD.getInstance().hasPendingOwnerApply(pc.getId())
                    || CacheD.getInstance().isOwnerPersistenceBlocked(pc.getId())) return false;
            try {
                if (!pc.closePrivateStore(opening.generation())) return false;
            } catch (RejectedExecutionException busy) {
                return false;
            }
            pc.logout();
            return true;
        } finally {
            inventory.endEquipmentChange();
        }
    }

	public static void disconnectChar(String name) {
		L1PcInstance pc = CWorld.getInstance().getPlayer(name);

		if (pc != null) {
			disconnectChar(pc);
		}
	}

	private class ServerShutdownThread extends Thread {
		private final int _secondsCount;

		public ServerShutdownThread(int secondsCount) {
			_secondsCount = secondsCount;
		}

		@Override
		public void run() {
			CWorld world = CWorld.getInstance();
			try {
				int secondsCount = _secondsCount;
				world.broadcastServerMessage("잠시 후, 서버를 종료 합니다.");
				world.broadcastServerMessage("안전한 장소에서 로그아웃 해 주세요");
				while (0 < secondsCount) {
					if (secondsCount <= 30) {
						System.out.println("게임이 " + secondsCount + "초 후에 종료 됩니다. 게임을 중단해 주세요.");
						world.broadcastServerMessage("게임이 " + secondsCount + "초 후에 종료 됩니다. 게임을 중단해 주세요.");
					} else {
						if (secondsCount % 60 == 0) {
							System.out.println("게임이 " + secondsCount / 60 + "분 후에 종료 됩니다.");
							world.broadcastServerMessage("게임이 " + secondsCount / 60 + "분 후에 종료 됩니다.");
						}
					}
					Thread.sleep(1000);
					secondsCount--;
				}
				shutdown();
			} catch (InterruptedException e) {
				world.broadcastServerMessage("서버 종료가 중단되었습니다. 서버는 정상 가동중입니다.");
				return;
			}
		}
	}

	private ServerShutdownThread _shutdownThread = null;

	public synchronized void shutdownWithCountdown(int secondsCount) {
		if (_shutdownThread != null) {
			return;
		}
		_shutdownThread = new ServerShutdownThread(secondsCount);
		_shutdownThread.start();
		Collection<L1PcInstance> pcList = CWorld.getInstance().getAllPlayers();
		for (L1PcInstance pc : pcList) {
			if (pc == null || pc.isNoPlayerck2())
				continue;
			pc.서버다운중 = true;
		}
	}

    private final Object resourceShutdownLock = new Object();
    private boolean resourcesShutdown;
    private int resourceShutdownStatus;

    public void shutdown() {
        if (CIOThreadCallback.currentShardIndex() >= 0 || COwnedWork.onServiceWorker()
                || CInstanceEvents.isEventThread()) {
            shutdownWithCountdown(0);
            return;
        }
        final int status = shutdownResources();
        System.exit(status);
    }

    /** The JVM hook must return instead of calling System.exit recursively. */
    public void shutdownFromHook() {
        shutdownResources();
    }

    private int shutdownResources() {
        synchronized (resourceShutdownLock) {
            if (!resourcesShutdown) {
                resourceShutdownStatus = shutdownResourcesOnce();
                resourcesShutdown = true;
            }
            return resourceShutdownStatus;
        }
    }

    private int shutdownResourcesOnce() {
	    Throwable fatal = null;
	    try {
	        Server.stopNewConnections();
	        CEventManager.getInstance().Stop();
	        PlaySupportWindow.stopIndependent();
	        DogFightLoader.getInstance().stopTimers();
	        CBossNpcMaker.stop();
	        CClanBlessing.getInstance().stop();
	        AppCenterService.stop();
	        L1CompanionInstance.do_store_companions();

            // The native transport is joined while CIO shard owners are still
            // alive. Never save or dispose a character while its RECV handler
            // can be executing on one of those owners.
            Server.stopLoginServer();
            CInstantZoneManager.stopAccepting();
            disconnectAllCharacters();
            CGameTime.stop();
            // Let accepted off-owner work finish before removing the world, its
            // owner threads, or the database that those callbacks may still use.
            RaidSpace.release();
            CopyMapObservable.getInstance().disposes();
            CInstanceEvents.stop();
            while (!CInstanceEvents.awaitTermination(30L, TimeUnit.SECONDS)) {
                System.err.println("[Instance] Waiting for running events to finish");
            }
            CInstantZoneManager.closePrepared();
            CServerTimer.stopOwnerSignals();
            CSessionLifecycle.stopAccepting();
            CCharacterSaveService.stopAccepting();
            CInstanceWork.stopAccepting();
            CWorldWork.stopAccepting();
            while (!CSessionLifecycle.awaitDrained(30L, TimeUnit.SECONDS)) {
                System.err.println("[Session] Waiting for accepted session transitions");
            }
            while (!CCharacterSaveService.awaitDrained(30L, TimeUnit.SECONDS)) {
                System.err.println("[CharacterSave] Waiting for accepted snapshots");
            }
            while (!CInstanceWork.awaitDrained(30L, TimeUnit.SECONDS)) {
                System.err.println("[Instance] Waiting for accepted instance work");
            }
            while (!CWorldWork.awaitDrained(30L, TimeUnit.SECONDS)) {
                System.err.println("[World] Waiting for accepted world work");
            }
	        RaidLoadManager.getInstance().release();

	        DynamicShopStorage.clearProcess();

	        CollectionLoadManager.getInstance().release();


	        KdaLoadManager.getInstance().release();

	        CPacketFilter.getInstance().release();


	        CInventoryExpiry.getInstance().stop();


            final CBugRace bugRace = CBugRace.getInstance();
            while (!bugRace.awaitPersistence(30_000L)) {
                System.err.println("[BugRace] Waiting for pending results to save");
            }

	        CPacketFilter.getInstance().release();

	        RankUserLoader.getInstance().release();

	        // Release delayed effect casts before closing their NPC owners.
	        EffectModelLoader.release();
	        CNPCServer npcServer = CNPCServer.getInstance();
	        npcServer.shutdown();
	        if (!npcServer.awaitTermination(30L, java.util.concurrent.TimeUnit.SECONDS))
	            throw new IllegalStateException("NPC owner termination exceeded 30 seconds");
	        Server.printShutdownStatus("엔피시 서버가 종료되었습니다.");

            final CacheD cache = CacheD.getInstance();
            // Already committed receipts can still need their game owner.
            // Keep SQL admission open until those CIO callbacks have returned.
            while (!cache.drainBeforeOwnerShutdown(30_000L)) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("CacheD owner drain interrupted");
                }
                System.err.println("[CacheD] 저장 대기: accounts=" + cache.pendingAccounts()
                        + ", characters=" + cache.pendingCharacters() + ", items=" + cache.pendingItems()
                        + ", dbJobs=" + cache.pendingDbJobs());
                Throwable failure = cache.lastFailure();
                if (failure != null) failure.printStackTrace();
            }

            CCastleSiegeManager.getInstance().dispose();
            ClanTable.checkpointActiveBlessings(CWorld.getInstance(), cache);

            final CIOThreadCallback cio = CIOThreadCallback.getInstance();
            cio.shutdown();
            if (!cio.awaitTermination(30L, TimeUnit.SECONDS))
                throw new IllegalStateException("CIO game shard termination exceeded 30 seconds");
            TileOccupancyNpc.getInstance().destroy();
            TileOccupancy.getInstance().destroy();

            // An owner may have queued follow-up writes after acknowledging
            // replay. Its callback has now finished, so seal and drain CacheD.
            final CUserKillDeathDB killDeathDB = CUserKillDeathDB.getLoadedInstance();
            while (killDeathDB != null && !killDeathDB.flushPending(30_000L)) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("K/D persistence drain interrupted");
                }
                System.err.println("[CacheD] Waiting for pending K/D saves");
            }
            while (!cache.shutdown(30_000L)) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("CacheD final shutdown interrupted");
                }
            }

	       Server.printShutdownStatus("게임서버가 종료되었습니다.");
	        DatabaseFactory.getInstance().shutdown();

	    } catch (Throwable t) {
	        fatal = t;
            if (t instanceof InterruptedException) Thread.currentThread().interrupt();
	        t.printStackTrace();
	    } finally {
	        CLogD.getInstance().shutdown();
	        if (fatal != null) {
	            System.err.println("=== 셧다운 중 치명 오류 — 5초 후 종료 (로그 확인용) ===");
	            try {
	                Thread.sleep(5000);
	            } catch (InterruptedException ignore) {
	                Thread.currentThread().interrupt();
	            }
	        }
	    }
        return fatal != null ? 1 : 0;
	}


	public synchronized void abortShutdown() {
		if (_shutdownThread == null) {
			return;
		}

		_shutdownThread.interrupt();
		_shutdownThread = null;
	}
}
