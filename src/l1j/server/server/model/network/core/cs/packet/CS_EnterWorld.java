package l1j.server.server.model.network.core.cs.packet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.Account;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMaker;
import l1j.server.server.authd.CAccountContainer;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.model.network.core.cs.packet.CDB.LoginVitals;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.character.skill.acquire.CSkillAcquisition;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;
import l1j.server.server.model.monsterbook.UserMonsterBookDB;
import l1j.server.server.model.monsterbook.UserMonsterBook;
import l1j.server.server.model.DungeonRandom;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1ExcludingList;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.character.experience.amplifier.ExpAmplifierLoader;
import l1j.server.server.model.character.login.skill.BuffRestoreRegistry;
import l1j.server.server.model.character.login.skill.BuffRestoreRegistryInit;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.character.skill.passive.PassiveLoader;
import l1j.server.server.model.item.Card.L1CardCollection;
import l1j.server.server.model.item.cooking.CookingRegistry;
import l1j.server.server.model.item.tam.TamFruitUseService;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI2;
import l1j.server.server.model.network.core.sc.packet.SC_AddSkill;
import l1j.server.server.model.network.core.sc.packet.SC_BookMarkLoad;
import l1j.server.server.model.network.core.sc.packet.SC_CharPass;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_CharacterConfig;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ClanAttention;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Karma;
import l1j.server.server.model.network.core.sc.packet.SC_LoginResult;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ReturnedStat;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SlotOpen;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_UnityIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Unknown1;
import l1j.server.server.model.network.core.sc.packet.SC_Weather;
import l1j.server.server.model.network.core.sc.packet.SC_Weight;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.utill.CConnectionState;
import l1j.server.server.model.rank.loader.RankUserLoader;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeProgressLoader;
import l1j.server.server.model.world.instance.dungeon.time.progress.DungeonTimeProgress;
import l1j.server.server.model.world.instance.raid.RaidSpace;
import l1j.server.server.model.world.siege.CCastle;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.logd.CLogD;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.ItemInfo;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.SC_ADD_INVENTORY_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_BONUS_GROUP_INFO;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_BONUS_INFO_EXTEND;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_USER_DATA_EXTEND;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MAP_ID;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SLOT_CHANGE;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.shared.EPcStatus;
import l1j.server.server.shared.observer.CopyMapObservable;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.BookmarkSlot;
import l1j.server.server.templates.CItemBookmark;
import l1j.server.server.utils.CheckInitStat;
import l1j.server.swing.chocco;
public final class CS_EnterWorld {

	static class BuffInfo {
		public int skillId;
		public int remainTime;
		public int polyId;
	}

	private static Logger _log = Logger.getLogger(CS_EnterWorld.class.getName());

	private CS_EnterWorld() {
	}

	
    public static void handle(CUserSocket client, String charName) {
        if (client == null || charName == null || charName.isEmpty() || client.isLoginDbLoadPending()) {
			return;
		}

		try {
			if (Config.CHAR_PASSWORD
					&& client.getAccount().getCPW() != null
					&& client.getConnectionState() == CConnectionState.AUTHENTICATED) {

				client.setLastSelectedCharName(charName);
				SC_CharPass.send(client, SC_CharPass._비번입력창);
				return;
			}
		} catch (Exception e) {
			// 기존 readImpl()과 동일하게 인증 보조 분기 예외는 삼킨다.
		}

		doEnterWorld(charName, client);
	}

	private static void print_message(CUserSocket clnt, String message, boolean is_kick) throws Exception {
		System.out.println("─────────────────────────────────");
		System.out.println(message);
		System.out.println("─────────────────────────────────");
		if (is_kick) {
			clnt.kick();
		}
	}
	
	
    private static final class EnterData {
        final LoginVitals vitals = new LoginVitals();
        L1PcInstance pc;
        ArrayList<L1ItemInstance> items;
        boolean supplementaryItems;
        SC_ATTENDANCE_USER_DATA_EXTEND.LoginSnapshot attendance;
        int[] skills;
        int[] acquiredSkills;
        List<BuffInfo> buffs;
        List<L1ExcludingList.Entry> excludes;
        boolean unreadMail;
        int[] slotItems;
        int[] passiveIds;
        List<DungeonTimeProgress<?>> dungeonProgress;
        long[] nBuffRows;
        long tamSnapshot;
        int[] questSteps;
        int[] levelGiftLevels;
        UserMonsterBook bqs;
        ArrayList<BookmarkSlot> bookmarks;
        ArrayList<BookmarkSlot> templateOrbBookmarks;
        SC_CharacterConfig.Snapshot characterConfig;
        boolean blocked;
    }

    public static void doEnterWorld(String charName, CUserSocket client) {
        if (client == null || charName == null || charName.isEmpty()
                || !client.isConnected() || client.getAccount() == null
                || client.getConnectionState() != CConnectionState.AUTHENTICATED
                || client.getActiveChar() != null || client.isLoginDbLoadPending()
                || client.isPrivateStoreRetirementPending()) return;
        final Account sessionAccount = client.getAccount();
        final CWorld expectedWorld = CWorld.getInstance();
        final L1PcInstance previousShop = expectedWorld.getPlayer(charName);
        if (previousShop != null && previousShop.isPrivateShop()) {
            retirePrivateStoreForLogin(charName, client, sessionAccount, expectedWorld, previousShop);
            return;
        }
        final l1j.server.server.templates.L1CharName known = CUserDb.getInstance().GetCharName(charName);
        final int charId = known == null ? 0 : known.getId();
        final int accountKey = CacheD.accountOrderKey(sessionAccount.getName());
        final int specialKey = CacheD.accountOrderKey("special:" + (known == null ? charName : known.getName()));
        final CUserSocket.LoginDbLoad request = client.tryBeginLoginDbLoad(CConnectionState.AUTHENTICATED, sessionAccount);
        if (request == null) return;
        try {
            CacheD.getInstance().submitWarehouseLoginJob(charId, accountKey, specialKey, () -> {
                if (!client.isCurrentLoginDbLoad(request)) {
                    client.finishLoginDbLoad(request);
                    return;
                }
                final EnterData data;
                final Throwable failure;
                EnterData prepared = null;
                Throwable caught = null;
                try {
                    prepared = loadEnterData(charName, sessionAccount);
                } catch (Throwable e) {
                    caught = e;
                }
                data = prepared;
                failure = caught;
                try {
                    CIOThreadCallback.getInstance().completeSession(client,
                            () -> {
                                if (!client.isCurrentLoginDbLoad(request)) return;
                                if (expectedWorld != CWorld.getInstance())
                                    throw new IllegalStateException("World replaced during login DB load");
                                completeEnterWorld(charName, client, sessionAccount, data, failure);
                            }, terminal -> finishEnterLoad(client, request, charName, data, terminal));
                } catch (RuntimeException rejected) {
                    finishEnterLoad(client, request, charName, data, rejected);
                }
            });
        } catch (RuntimeException e) {
            try {
                if (client.isCurrentLoginDbLoad(request)) {
                    _log.log(Level.SEVERE, "Enter DB request rejected: " + charName, e);
                    client.kick();
                }
            } finally {
                client.finishLoginDbLoad(request);
            }
        }
    }

    private static void finishEnterLoad(CUserSocket client, CUserSocket.LoginDbLoad request,
            String charName, EnterData data, Throwable failure) {
        try {
            discardEnterData(data);
            if (failure != null && client.isCurrentLoginDbLoad(request)) {
                _log.log(Level.WARNING, "Enter owner completion failed: " + charName, failure);
                client.close();
            }
        } finally {
            client.finishLoginDbLoad(request);
        }
    }

    private static boolean currentPrivateStoreLogin(CUserSocket client, Account account) {
        return client.isConnected() && client.getAccount() == account && client.getActiveChar() == null
                && client.getConnectionState() == CConnectionState.AUTHENTICATED
                && CAccountContainer.getInstance().getClientByAccount(account.getName()) == client;
    }

    private static boolean canRetirePrivateStore(CWorld world, L1PcInstance shop, Account account) {
        if (world != CWorld.getInstance() || world.findObject(shop.getId()) != shop
                || !shop.isPrivateShop() || shop.isLogoutStarted()
                || !account.getName().equals(shop.getAccountName())
                || CacheD.getInstance().hasPendingOwnerApply(shop.getId())) return false;
        final CUserSocket old = shop.getNetConnection();
        return old == null || (!old.isConnected() && old.isLogoutComplete());
    }

    /** Retire the old owner before loading the detached login snapshot.
     * Existing instant worker runs logout; the CIO does not wait for JDBC.
     */
    private static void retirePrivateStoreForLogin(String charName, CUserSocket client, Account account,
            CWorld world, L1PcInstance shop) {
        if (!currentPrivateStoreLogin(client, account)) return;
        if (!canRetirePrivateStore(world, shop, account) || shop.isItemTransferBusy()) {
            client.close();
            return;
        }
        if (!client.tryBeginPrivateStoreRetirement()) return;
        try {
            CSessionLifecycle.retireCharacter(() -> {
                boolean retired = false;
                try {
                    if (currentPrivateStoreLogin(client, account)
                            && canRetirePrivateStore(world, shop, account)
                            && shop.getInventory().tryBeginEquipmentChange()) {
                        try {
                            if (currentPrivateStoreLogin(client, account)
                                    && canRetirePrivateStore(world, shop, account)
                                    && User.RemovePrivateStoreList(shop)) {
                                shop.logout();
                                retired = shop.isLogoutComplete() && world.findObject(shop.getId()) == null;
                            }
                        } finally {
                            shop.getInventory().endEquipmentChange();
                        }
                    }
                } catch (RuntimeException failure) {
                    _log.log(Level.WARNING, "Private store retirement failed: " + charName, failure);
                }
                final boolean ready = retired;
                CIOThreadCallback.getInstance().completeSession(client, () -> {
                    client.endPrivateStoreRetirement();
                    if (!currentPrivateStoreLogin(client, account)) return;
                    if (ready && world == CWorld.getInstance()) doEnterWorld(charName, client);
                    else client.close();
                }, failure -> {
                    if (failure != null) {
                        client.endPrivateStoreRetirement();
                        if (currentPrivateStoreLogin(client, account)) client.close();
                    }
                });
            });
        } catch (RuntimeException rejected) {
            client.endPrivateStoreRetirement();
            if (currentPrivateStoreLogin(client, account)) client.close();
        }
    }

    private static EnterData loadEnterData(String charName, Account sessionAccount) throws Exception {
        EnterData data = new EnterData();
        data.pc = CDB.RequestLoadCharacter(charName, data.vitals);
        if (data.pc == null || data.pc.getAccountName() == null || !data.pc.getAccountName().equals(sessionAccount.getName())) return data;
        data.items = CDB.RequestLoadItemSnapshot(data.pc.getId());
        // Bookmark metadata belongs to these detached item images. Its SQL
        // must finish before the CIO installs the inventory/world state.
        ArrayList<L1ItemInstance> savedOrbs = null;
        for (L1ItemInstance item : data.items) {
            if (item.getItemId() == 700023) {
                if (savedOrbs == null) savedOrbs = new ArrayList<>();
                savedOrbs.add(item);
            } else if (item.getItemId() == 700024 && data.templateOrbBookmarks == null) {
                data.templateOrbBookmarks = BookmarkSlot.LoadItemSlots(null, 700024);
            }
        }
        if (savedOrbs != null) CItemBookmark.loadSavedOrbSlots(savedOrbs);
        data.supplementaryItems = hasSupplementaryItems(data.pc.getAccountName());
        if (Config.USE_ATTENDANCE_SYSTEM && data.pc.getLevel() >= 50)
            data.attendance = SC_ATTENDANCE_USER_DATA_EXTEND.readLoginSnapshot(data.pc.getAccountName());
        readLoginSkillsAndInbox(data);
        data.slotItems = CUser.LoadSlots(data.pc.getId());
        data.blocked = BuilderCmdHandler.isCharacterBlock(charName);
        data.dungeonProgress = DungeonTimeProgressLoader.readSnapshot(data.pc.getId(), data.pc.getAccountName());
        data.nBuffRows = readNBuffSnapshot(data.pc.getId(), sessionAccount.getAccountId());
        data.tamSnapshot = TamFruitUseService.readLoginSnapshot(data.pc.getAccountName());
        data.questSteps = CQuestSystem.readSnapshot(data.pc.getId());
        data.levelGiftLevels = L1PcInstance.readLevelGiftSnapshot(data.pc.getId());
        data.bqs = UserMonsterBookDB.readSnapshot(data.pc.getId());
        data.bqs.realloc_decks(data.pc);
        UserMonsterBookDB.UpdateMonsterBookToDB(data.bqs, false);
        data.bookmarks = BookmarkSlot.LoadSnapshot(data.pc.getId());
        if (Config.CHARACTER_CONFIG_IN_SERVER_SIDE)
            data.characterConfig = SC_CharacterConfig.load(data.pc.getId());
        PassiveLoader.getInstance();
        ExpAmplifierLoader.getInstance();
        RankUserLoader.getInstance();
        DungeonRandom.getInstance();
        return data;
    }

    private static void readLoginSkillsAndInbox(EnterData data) throws SQLException {
        // Keep the skill and buff snapshot together on the ordered login job.
        final int charId = data.pc.getId();
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            data.acquiredSkills = CSkillAcquireStorage.load(con, charId);
            data.buffs = loadBuff(con, charId);
            restoreConvertedSkills(con, data);
            data.skills = CSkillAcquisition.skillListPacket(data.acquiredSkills);
            data.unreadMail = hasUnreadMail(con, charId);
            data.excludes = readExcludeList(con, charId);
            data.passiveIds = CSkillAcquireStorage.loadPassives(con, charId);
        }
    }

    private static void restoreConvertedSkills(Connection con, EnterData data) throws SQLException {
        final int classType = data.pc.getType();
        final int charId = data.pc.getId();
        boolean reload = false;
        for (BuffInfo buff : data.buffs) {
            // The legacy skillbook transaction persisted a permanent 0/0 row as its entitlement.
            if (buff.remainTime != 0 || buff.polyId != 0) continue;
            final int normalId = L1SkillId.normalSkillForRemovedPassive(buff.skillId);
            if (normalId == 0 || L1SkillId.restoredActiveSkillClass(normalId) != classType
                    || Arrays.binarySearch(data.acquiredSkills, normalId) >= 0) continue;
            final var skill = CSkillDB.getInstance().getTemplate(normalId);
            if (skill == null) throw new SQLException("Missing restored skill definition: " + normalId);
            CSkillAcquireStorage.restoreConvertedSkill(con, charId, buff.skillId, classType, skill);
            reload = true;
        }
        if (reload) data.acquiredSkills = CSkillAcquireStorage.load(con, charId);
    }

    private static void discardEnterData(EnterData data) {
        if (data != null) data.items = null;
    }

    private static void completeEnterWorld(String charName, CUserSocket client, Account account,
                                           EnterData data, Throwable failure) {
        try {
            if (!client.isConnected() || client.getAccount() != account
                    || client.getActiveChar() != null
                    || client.getConnectionState() != CConnectionState.AUTHENTICATED) return;
            if (failure != null) throw new IllegalStateException("Enter DB load failed", failure);
            if (data == null) return;
            L1PcInstance pc = validateEnterWorld(charName, client, data.pc, data.blocked);
            if (pc == null) return;
            pc.getQuest().applySnapshot(data.questSteps);
            pc.applyLevelGiftSnapshot(data.levelGiftLevels);
            applyEnterLocation(pc);
            // A detached login SELECT may predate a committed offline oust.
            pc.RestoreAcquiredSkills(data.acquiredSkills);
            // Validate before world publication, under the same short pledge
            // monitor as offline receipt admission. A stale image must reload.
            final L1Clan loginClan = CWorld.getInstance().getClan(pc.getClanid());
            if (pc.getClanid() != 0) {
                if (loginClan == null)
                    throw new IllegalStateException("Stale pledge login image");
                synchronized (loginClan) {
                    if (CWorld.getInstance().getClan(pc.getClanid()) != loginClan
                            || loginClan.IsDismissed()
                            || loginClan.GetDbMember(pc.getId()) == null
                            || CacheD.getInstance().hasPendingOwnerApply(pc.getId()))
                        throw new IllegalStateException("Pledge membership changed during login");
                    registerToWorld(pc, client, data.items);
                }
            } else {
                if (CacheD.getInstance().hasPendingOwnerApply(pc.getId()))
                    throw new IllegalStateException("Character receipt pending during login");
                registerToWorld(pc, client, data.items);
            }
            sendEnterData(pc, client, data);
            postEnterProcess(pc, client, data);
            finalizeEnter(pc, client);
            data.vitals.restore(pc);
            // Map, self object and all login initialization packets precede ground sprites.
            pc.resumeGroundSight();
            client.publishGameSessionReady(pc);
            // Repair level rewards after crash/relog, only after world/inventory
            // restoration and the session's CacheD owner lane are ready.
            pc.settleOutstandingLevelGifts();
        } catch (Exception e) {
            _log.log(Level.SEVERE, "doEnterWorld 실패: " + charName, e);
            try { client.kick(); } catch (Throwable ignore) {}
        }
    }

    private static L1PcInstance validateEnterWorld(String charName, CUserSocket client, L1PcInstance pc, boolean blocked) throws Exception {
        if (blocked) {
            _log.info(String.format("압류 캐릭 접속 시도: %s", charName));
            SC_LoginResult.send(client, 52);
            return null;
        }

        if (pc == null) {
            print_message(client, String.format("캐릭터를 찾을 수 없습니다.(월드 접속) : %s(%s)", charName, client.getIp()), true);
            return null;
        }

        // 계정 로드 + 세션 정합
        Account account = client.getAccount();
        if (account == null || client.getAccount() == null || !pc.getAccountName().equals(client.getAccount().getName())) {
            _log.warning(String.format("계정 정합 실패: char=%s", charName));
            client.close();
            return null;
        }

        // 이미 활성 캐릭 보유한 클라 (중복 진입)
        if (client.getActiveChar() != null) {
            _log.info(String.format("중복 진입 차단: %s", client.getIp()));
            client.close();
            return null;
        }

        // 로그인 컨트롤러 정합
        CUserSocket sessionClient = CAccountContainer.getInstance().getClientByAccount(client.getAccountName());
        if (sessionClient != client) {
            _log.warning(String.format("세션 불일치 차단: %s", client.getIp()));
            client.close();
            return null;
        }

        // 월드 내 중복 캐릭 
        L1PcInstance other = CWorld.getInstance().getPlayer(charName);
        if (other != null) {
            boolean exceptionCase = !other.isPrivateShop() && other.isAutoClanjoin();
            if (!exceptionCase) {
                client.close();
                return null;
            }
        }
        // 소유 계정 일치
        if (!client.getAccountName().equals(pc.getAccountName())) {
            _log.warning(String.format("타계정 캐릭 접속 시도: char=%s", charName));
            client.close();
            return null;
        }
        // --- 치트/비정상 상태 체크 ---
        if (cheatChecks(pc, client)) {
            return null;   // 내부에서 kick/ban 처리됨
        }
        return pc;
    }
    private static boolean cheatChecks(L1PcInstance pc, CUserSocket client) {
        // 렙다운
        if (!pc.isGm() && Config.LEVEL_DOWN_RANGE != 0
                && pc.getHighLevel() - pc.getLevel() >= Config.LEVEL_DOWN_RANGE) {
            _log.info(String.format("렙다운 초과: %s 계정=%s", pc.getName(), client.getAccountName()));
            client.close();
            return true;
        }
        // 방어구 버그
        if (pc.getAc() < -Config.ACLEVEL) {
            banLoginAccountAsync(pc.getAccountName(), SC_LoginResult.BANNED_REASON_HACK);
            client.close();
            _log.info("방어구버그 압류: " + pc.getName());
            return true;
        }
        // 레벨 버그
        if (pc.getLevel() > pc.getHighLevel()) {
            client.close();
            _log.info("레벨버그 추방: " + pc.getName());
            return true;
        }
        // 컨피그 레벨 캡
        if (pc.getLevel() >= Config.LIMITLEVEL && !pc.isGm()) {
            banLoginAccountAsync(pc.getAccountName(), SC_LoginResult.BANNED_REASON_HACK);
            client.close();
            _log.info("레벨캡 초과 압류: " + pc.getName());
            return true;
        }
        // 스탯 버그 (레벨별 상한)
        if (!pc.isGm()) {
            final int cap = (pc.getLevel() >= 90 || pc.getHighLevel() >= 90) ? 50 : 45;
            if (pc.GetStatCon() > cap || pc.GetStatStr() > cap
                    || pc.GetStatDex() > cap || pc.GetStatCha() > cap
                    || pc.GetStatInt() > cap || pc.GetStatWis() > cap) {
                스텟초기화(pc);
                 client.close();
                _log.info("스탯버그 초기화: " + pc.getName());
                return true;
            }
        }
        // 삭제 요청 캐릭
        if (pc.getType() < 0 || pc.getType() > 7) {
            client.close();
            _log.info("삭제요청 캐릭 접속 추방: " + pc.getName());
            return true;
        }
        return false;
    }
    
    private static void applyEnterLocation(L1PcInstance pc) {
        if (pc.is무인상점()) {
            pc.removeSkillEffect(L1SkillId.램페이지);
            pc.removeSkillEffect(L1SkillId.SHAPE_CHANGE);
            pc.set무인상점(false);
        }
        if (pc.getLevel() == 1) {
            pc.setExp(ExpTable.getExpByLevel(Config.Start_Char_Level));
        }
        final int mapId = pc.getMapId();
        final CSetting settings = CSetting.getRestartSettings();
        long point = settings.GetRestartPointForMap(mapId);
        if (point == CSetting.NO_RESTART_POINT) {
            if (CSetting.IsKeepPositionMap(mapId)) return;
            point = settings.GetEscapePoint(pc);
        }
        pc.setX(settings.GetRestartX(point));
        pc.setY(settings.GetRestartY(point));
        pc.setMap((short) settings.GetRestartMap(point));
    }
    
    private static void registerToWorld(L1PcInstance pc, CUserSocket client, List<L1ItemInstance> loadedItems) {
        final CacheD cache = CacheD.getInstance();
        final long epoch = cache.registerLoadedCharacterSession(pc.getAccountName(), pc.getName(), pc.getId(), loadedItems);
        pc.setCacheDSessionEpoch(epoch);
        try {
            pc.set_instance_status(EPcStatus.WORLD);
            pc.setOnlineStatus(1);
            pc.create_captcha();
            CUserDb.updateOnlineStatus(pc);
            CWorld.getInstance().storeObject(pc);
            pc.setNetConnection(client);
            client.setActiveChar(pc);
            client.setConnectionState(CConnectionState.IN_GAME);
            SC_Unknown1.send(pc);
        } finally {
            if (client.getActiveChar() != pc) cache.requestCharacterItemOwnerRelease(pc.getId(), epoch);
        }
    }
    
    private static void sendEnterData(L1PcInstance pc, CUserSocket client, EnterData data) {
        if (data.characterConfig != null) SC_CharacterConfig.send(pc, data.characterConfig);
        CDB.RestoreCharacterSlots(pc, data.slotItems);
        CUserKillDeathDB.getInstance().install(pc, false);
        PassiveLoader.getInstance().applyLoaded(pc, data.passiveIds);
        DungeonTimeProgressLoader.applySnapshot(pc, data.dungeonProgress);
        UserMonsterBookDB.applySnapshot(pc, data.bqs);
        sendSkillPacket(pc, data.skills);
        CopyMapObservable.getInstance().resetPosition(pc);
        BookmarkSlot.ApplySnapshot(pc, data.bookmarks);
        SC_BookMarkLoad.send(pc);
        SC_OwnCharAttrDef.send(pc);
        SC_Weight.send(pc);
        SC_ActionUI2.send(pc, SC_ActionUI2.Elixir, pc.getElixirStats());
        CopyMapObservable.getInstance().resetPosition(pc);
        RaidSpace.getInstance().getBackPc(pc);
       
        // --- 성 전쟁 중 겟백 ---
        applyCastleGetBack(pc);

        L1Map l1map = pc.getMap();
        if (l1map == null || !l1map.isInMap(pc.getX(), pc.getY())) {
            CopyMapObservable.getInstance().resetAlwaysPositon(pc);
        }

        SC_OwnCharStatus.send(pc);
        SC_MAP_ID.sendCreate(pc, pc.getMap().getBaseMapId(), pc.getMap().isUnderwater());
        ExpAmplifierLoader.getInstance().set(pc);
        SC_Weather.send(pc, CWorld.getInstance().getWeather());
        pc.sendClanMarks();
        SC_SPMR.send(pc);
        SC_Karma.send(pc);
        if (!SC_WorldPutObject.put(pc.getNetConnection(), pc)) {
            throw new IllegalStateException("Login character world packet not accepted: " + pc.getName());
        }
        CWorld.getInstance().addVisibleObject(pc);
        pc.startObjectAutoUpdate();
        clampHpMp(pc);
        final List<L1ItemInstance> loadedEquipment = CDB.RestoreInventory(pc, data.items);
        data.items = null;
        sendItemPacketChunked(pc);
        // Publish unlocked slots before the first restored equipment frame.
        SC_SlotOpen.sendCurrent(pc);
        pc.RestoreEquippedItems(loadedEquipment);
        RankUserLoader.getInstance().onUser(pc);

        SC_PacketBox.send(pc, SC_PacketBox.INIT_DODGE, 0x0000);
        SC_PacketBox.send(pc, SC_PacketBox.DODGE, 0);
        pc.setCryOfSurvivalTime();
        SC_PacketBox.send(pc, SC_PacketBox.LOGIN_UNKNOWN3);
        SC_PacketBox.send(pc, SC_PacketBox.EMERALD_ICON, 0);
        SC_PacketBox.send(pc, SC_PacketBox.EMERALD_ICON, 1);
        
        safetyzone(pc);

        List<BuffInfo> buffList = data.buffs;
        processBuff(pc, buffList);
        final var wornTriggers = pc.getEquipment().getItemTriggerSkills();
        if (wornTriggers != null && wornTriggers.divineItemObjectId() != 0) {
            pc.refreshHalphasDivineIcon();
        }


        // 기억의 구슬 목록 전송
        for (L1ItemInstance item : pc.getInventory().GetItemListByClassID(700024)) {
            SC_PacketBox.send(pc, SC_PacketBox.BOOKMARK, item.getItemId(),
                    "$13719", data.templateOrbBookmarks);
        }

        if (pc.getAccount().getphone() != null && pc.getAccount().getphone().length() >= 11) {
            보안버프(pc);
        }

        SC_ReturnedStat.sendPc(pc, SC_ReturnedStat.UI4);
        SC_ReturnedStat.sendPc(pc, SC_ReturnedStat.UI5);
        pc.sendVisualEffectAtLogin();
        pc.refreshLight();
        SC_SPMR.send(pc);
        SC_ReturnedStat.sendPc(pc, SC_ReturnedStat.LOGIN);

        if (pc.isPassive(PassiveID.FOU_SLAYER_BRAVE.toInt())) {
            pc.포우브레이브(true);
        }

        // 존재 정합 최종 확인
        if (CWorld.getInstance().getPlayer(pc.getName()) == null) {
            SC_SystemMessage.send(pc, "존재버그 강제종료! 재접속하세요");
            client.kick();
            return;
        }
        if (pc.getCurrentHp() > 0) {
            pc.setDead(false);
            pc.setStatus(0);
        } else {
            pc.setDead(true);
            pc.setStatus(ActionCodes.ACTION_Die);
        }

        // 미분배 스탯 안내
        if (pc.getReturnStat() == 0 && pc.getLevel() >= 51 && pc.getLevel() - 50 > pc.getBonusStats()
                && pc.GetStatAmount() < 150) {
            SC_MessageYN.send(pc, 479, Integer.toString((pc.getLevel() - 50) - pc.getBonusStats()));
        }
        // 귀환 스탯 리셋 대기
        if (pc.getReturnStat() != 0) {
            if (pc.getWeapon() != null) {
                pc.UnequipItem(pc.getWeapon());
            }
            for (L1ItemInstance armor : pc.getInventory().GetEquippedItems()) {
                pc.UnequipItem(armor);
            }
            // The reset window opens once, after login restores buffs and equipment.
        }

        SC_PacketBox.send(pc, SC_PacketBox.인벤저장);
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.퀘스트3, false);
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.퀘스트4, false);

        // One-time canonical scene reconciliation at login. The owner-local
        // spatial replica can lag canonical NPC/signboard publication; known
        // objects are not retransmitted, and failed sends remain retryable.
        for (CWorldObject visible : CWorld.getInstance().getVisibleObjects(pc)) {
            if (visible != null) {
                pc.reconcileSight(visible);
            }
        }
    }
    
    private static void clampHpMp(L1PcInstance pc) {
        int maxHp = pc.getMaxHp(); int maxMp = pc.getMaxMp();
        if (pc.getCurrentHp() > maxHp) pc.setCurrentHp(maxHp);
        if (pc.getCurrentMp() > maxMp) pc.setCurrentMp(maxMp);
    }
    
    private static void postEnterProcess(L1PcInstance pc, CUserSocket client, EnterData data) {
    	
        if (data.excludes != null)
            if (data.excludes != null) data.excludes.forEach(pc::AddBlockList);

        SummonAllPending(pc);
        CCastleSiegeManager.getInstance().viewNowCastleWarState(pc);

        L1Clan clan = CWorld.getInstance().getClan(pc.getClanid());
        if (clan != null) {
            clan.updateClanMemberOnline(pc);
        }
        if (pc.getClanid() != 0) {
            if (clan != null) {
                final L1Clan.Blessing blessing = clan.getBlessing();
                if (blessing.number() != 0 && blessing.time() > 0) {
                    L1SkillUse.cast(pc, 504 + blessing.number(), pc.getId(), pc.getX(),
                            pc.getY(), null, blessing.time(), L1SkillUse.TYPE_LOGIN);
                }
                SC_ActionUI.send(pc, clan.getClanName(), pc.getClanRank());
                SC_PacketBox.send(pc, SC_PacketBox.PLEDGE_EMBLEM_STATUS, pc.getClan().getEmblemStatus());
                final List<String> gaze = clan.getGazeList();
                if (!gaze.isEmpty()) {
                    SC_ClanAttention.sendList(pc, gaze.size(), gaze);
                }
                if (pc.getClanid() == clan.getClanId()
                        && pc.getClanname().toLowerCase().equals(clan.getClanName().toLowerCase())) {
                    try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
       SC_ServerMessage.nativeWriter(843,pc.getName()),Integer.MIN_VALUE,Integer.MAX_VALUE)) {
for (L1PcInstance member : clan.getOnlineClanMember()) {
                        if (member.getId() != pc.getId()) {
                            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,member);
                        }
                    }
}
                    War war = clan.getCurrentWar();
                    if (war != null) {
                        war.notifyEnemies(pc);
                        if (war instanceof CCastle) {
                            CCastle cw = (CCastle) war;
                            if (cw.IsUnderSiege()) cw.onLordBuff(pc);
                        }
                    }
                } else {
                    pc.setClanid(0); pc.setClanname(""); pc.setClanRank(0);
                    pc.save();
                }
            } else {
                pc.setClanid(0); pc.setClanname(""); pc.setClanRank(0);
                pc.save();
            }
        }

        applyNBuffSnapshot(pc, data.nBuffRows);

        if (pc.getPartnerId() != 0) {
            L1PcInstance partner = (L1PcInstance) CWorld.getInstance().findObject(pc.getPartnerId());
            if (partner != null && partner.getPartnerId() != 0
                    && pc.getPartnerId() == partner.getId() && partner.getPartnerId() == pc.getId()) {
                SC_ServerMessage.send(pc, 548);
                SC_ServerMessage.send(partner, 549);
            }
        }
        TamFruitUseService.applyLoginSnapshot(pc, data.tamSnapshot);
        pc.setSkillEffect(L1SkillId.SetBuff, 30 * 1000);

        pc.restoreBapoLevel();
        
        if (pc.getLevel() <= Config.Start_Char_Boho) {
            SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.Start_BUFF, 3804, true);
        } else {
            SC_InventoryIcon.icoEnd(pc, L1SkillId.Start_BUFF);
        }

        applyEinhasad(pc);
        applyDragonRaidBuff(pc, System.currentTimeMillis());

        pc.RenewStat();
        SC_Weight.send(pc);

        // 운영 GUI 
        final String name = pc.getName();
        SwingUtilities.invokeLater(() -> {
            try {
                chocco.count += 1;
                chocco.label2.setText(" " + chocco.count);
                chocco.userlist.add(name);
            } catch (Throwable ignore) {}
        });


        // The login UI packets above can rebuild the equipment window. Set
        // its unlocked slots before replaying the final equipped-item frames.
        SC_SlotOpen.sendCurrent(pc);
        pc.getInventory().sendEquipmentWindow();

        // 이벤트 맵 만료 아이템 정리
        if (pc.getInventory().HaveItemAmount(810006)) pc.getInventory().DeleteItemInInventory(810006);
        if (pc.getInventory().HaveItemAmount(810007)) pc.getInventory().DeleteItemInInventory(810007);

        if (pc.getHeading() < 0 || pc.getHeading() > 7) pc.setHeading(0);

        SC_ReturnedStat.sendSlot(pc, SC_ReturnedStat.RING_RUNE_SLOT, SC_ReturnedStat.SUBTYPE_RUNE, 1);

        // 이벤트 사냥터 시간 체크


        applyPcBangBuff(pc);
        
        if (pc.PC방_버프) {
            SC_ActionUI.send(pc, SC_ActionUI.PCBANG_SET, true);
        } else {
            SC_ActionUI.send(pc, SC_ActionUI.PCBANG_SET, false);
        }

        if (data.unreadMail) {
            SC_SkillSound.send(pc, pc.getId(), 1091);
            SC_ServerMessage.send(pc, 428);
        }
        pc.LoadCheckStatus();
        // 보스몬스터 이벤트 알람
        CBossNpcMaker.sendBossEventSnapshot(pc);
        SC_SLOT_CHANGE.sendCreate(pc, SC_SLOT_CHANGE.SLOT_CHANGE, pc);

        applySealScroll(pc);
        if (pc.getReturnStat() != 0) applyReturnStatReset(pc, true);

        applyLevelBuff(pc);

        notifySupplementaryWarehouse(pc, data.supplementaryItems);
        pc.onWorldMove(pc.getMapId(), pc.getX(), pc.getY());
        
        if (Config.USE_ATTENDANCE_SYSTEM && pc.getLevel() >= 50) {
			SC_ATTENDANCE_BONUS_INFO_EXTEND.send(pc);
			SC_ATTENDANCE_BONUS_GROUP_INFO.send(pc);
			SC_ATTENDANCE_USER_DATA_EXTEND.applyLoginSnapshot(pc, data.attendance);
			SC_ATTENDANCE_USER_DATA_EXTEND.send(pc);
        }
        CLogD.getInstance().addConnection("접속 캐릭=" + client.getActiveChar().getName() + "	계정=" + client.getAccountName() + "	IP=" + client.getHostname());
        
        L1CardCollection.Join(pc);
    }

    private static void finalizeEnter(L1PcInstance pc, CUserSocket client) {
        if (!CheckInitStat.CheckPcStat(pc)) {
            SC_ReturnedStat.sendPc(pc, SC_ReturnedStat.START);
        }
    }
    
    private static void applyCastleGetBack(L1PcInstance pc) {
        int castle_id = L1CastleLocation.getCastleIdByArea(pc);
        if (pc.getMapId() == 66) {
            castle_id = 6;
        }
        if (0 < castle_id) {
            if (CCastleSiegeManager.getInstance().isNowWar(castle_id)) {
                L1Clan clan = CWorld.getInstance().getClan(pc.getClanid());
                if (clan != null && clan.getCastleId() != castle_id) {
                    int[] loc = L1CastleLocation.getGetBackLoc(castle_id);
                    pc.setX(loc[0]);
                    pc.setY(loc[1]);
                    pc.setMap((short) loc[2]);
                } else if (pc.getMapId() == 4) {
                    int[] loc = L1CastleLocation.getGetBackLoc(castle_id);
                    pc.setX(loc[0]);
                    pc.setY(loc[1]);
                    pc.setMap((short) loc[2]);
                }
            }
        }
    }

    private static void applyEinhasad(L1PcInstance pc) {
        if (pc.getLevel() <= 5) return;

        // Only time after the last logout is offline recovery. Using the old
        // login time also counted the online interval already handled by the
        // character timer. Keep existing internal-unit increment/cap policies.
        final java.sql.Timestamp loggedOut = pc.getAccount().getLastLogOut();
        final long elapsed = loggedOut == null ? 0L
                : Math.max(0L, System.currentTimeMillis() - loggedOut.getTime());
        int einhasad = pc.getAccount().recoverBlessOfAin(elapsed / (15 * 60 * 1000L), 50000000);

        if (pc.getZoneType() == 1) {
            pc.startEinhasadTimer();
        }
        if (einhasad > 10000) {
        	SC_REST_EXP_INFO_NOTI.send(pc);
        }
    }

    private static void applyDragonRaidBuff(L1PcInstance pc, long sysTime) {
        if (pc.getNetConnection() == null || pc.getNetConnection().getAccount() == null) return;
        if (pc.getNetConnection().getAccount().getDragonRaid() == null) return;

        if (sysTime <= pc.getNetConnection().getAccount().getDragonRaid().getTime()) {
            long bloodTime = pc.getNetConnection().getAccount().getDragonRaid().getTime() - sysTime;
            pc.removeSkillEffect(L1SkillId.DRAGONRAID_BUFF);
            pc.setSkillEffect(L1SkillId.DRAGONRAID_BUFF, (int) bloodTime);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGONRAID_BUFF, (int) bloodTime / 1000);
        }
    }

    private static void applyPcBangBuff(L1PcInstance pc) {
        if (pc.getAccount().getBuff_PC방() != null) {
            final long nowMs = System.currentTimeMillis();
            if (nowMs <= pc.getAccount().getBuff_PC방().getTime()) {
                long remain = pc.getAccount().getBuff_PC방().getTime() - nowMs;

                long sec = remain / 1000L;
                if (sec < 0) sec = 0;

                long d = sec / 86400L; sec %= 86400L;
                long h = sec / 3600L;  sec %= 3600L;
                long m = sec / 60L;    sec %= 60L;

                StringBuilder sb = new StringBuilder(128);
                sb.append("PC방 정량 잔여시간: ");
                if (d > 0) sb.append(d).append("일 ").append(h).append("시간 ").append(m).append("분 ").append(sec).append("초 남았습니다.");
                else if (h > 0) sb.append(h).append("시간 ").append(m).append("분 ").append(sec).append("초 남았습니다.");
                else if (m > 0) sb.append(m).append("분 ").append(sec).append("초 남았습니다.");
                else sb.append(sec).append("초 남았습니다.");

                SC_SystemMessage.send(pc, sb.toString());
                pc.setPC방_버프(true);
                SC_PacketBox.send(pc, SC_PacketBox.PC방버프, 1);
                return;
            }
        }
        pc.setPC방_버프(false);
    }


    private static void applySealScroll(L1PcInstance pc) {
        if (pc.getSealScrollTime() <= 0) return;

        int currentTime = (int) (System.currentTimeMillis() / 1000);
        if (pc.getSealScrollTime() < currentTime) {
            pc.getInventory().CreateOrAddItem(50021, pc.getSealScrollCount());
            pc.setSealScrollTime(0);
            pc.setSealScrollCount(0);
            pc.save();
            SC_ChatPacket.sendDirect(pc, pc, "봉인해제 주문서가 지급되었습니다.", 1);
        } else {
            int remainMin = (pc.getSealScrollTime() - currentTime) / 60 + 1;
            int remainHour = remainMin / 60;
            remainMin -= remainHour * 60;
            int remainDay = remainHour / 24;
            remainHour -= remainDay * 24;
            SC_ChatPacket.sendDirect(pc, pc, String.format("봉인해제주문서 지급까지 %d일 %d시간 %d분 남았습니다.", remainDay, remainHour, remainMin), 1);
        }
    }

    private static void applyLevelBuff(L1PcInstance pc) {
        if (pc.getLevel() > 1 && pc.getLevel() <= Config.Lineage_Buff) {
            SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.HUNTER_BLESS3, 4126, true);
        } else {
            SC_InventoryIcon.icoEnd(pc, L1SkillId.HUNTER_BLESS3);
        }
    }

    private static void notifySupplementaryWarehouse(L1PcInstance pc, boolean hasItems) {
        if (hasItems) {
            SC_SystemMessage.send(pc, "부가 아이템 창고 : 수령하지 않은 아이템이 있습니다. 부가 아이템 창고 확인.");
            SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "부가 아이템 창고 : 수령하지 않은 아이템이 있습니다.\\aA 부가 아이템 창고 확인.");
        }
    }
    
    private static void banLoginAccountAsync(String account, int reason) {
        final String name = account;
        CacheD.getInstance().submitDbJobOrdered(CacheD.accountOrderKey(name), () -> Account.ban(name, reason));
    }

    private static boolean hasSupplementaryItems(String accountName) throws SQLException {
        try (Connection con = DatabaseFactory.getInstance().getConnection();
                PreparedStatement query = con.prepareStatement(
                        "SELECT 1 FROM character_supplementary_service WHERE account_name=? LIMIT 1")) {
            query.setString(1, accountName);
            try (ResultSet rows = query.executeQuery()) { return rows.next(); }
        }
    }

	private static void safetyzone(L1PcInstance pc) {
		if (pc.getZoneType() == 0) {
			if (pc.getSafetyZone() == true) {
				SC_ActionUI.send(pc, SC_ActionUI.SAFETYZONE, false);
				pc.setSafetyZone(false);
			}
		} else {
			if (pc.getSafetyZone() == false) {
				SC_ActionUI.send(pc, SC_ActionUI.SAFETYZONE, true);
				pc.setSafetyZone(true);
			}
		}
	}

    private static boolean hasUnreadMail(Connection con, int characterId) throws SQLException {
        final String sql = "SELECT 1 FROM letter WHERE receiver_id=? AND isCheck=0 LIMIT 1";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, characterId);
            try (ResultSet rows = ps.executeQuery()) {
                return rows.next();
            }
        }
    }

	private static void sendSkillPacket(L1PcInstance pc, int[] skillList) {
		SC_AddSkill.send(pc, skillList[0], skillList[1], skillList[2], skillList[3], skillList[4],
				skillList[5], skillList[6], skillList[7], skillList[8], skillList[9], skillList[10], skillList[11],
				skillList[12], skillList[13], skillList[14], skillList[15], skillList[16], skillList[17], skillList[18],
				skillList[19], skillList[20], skillList[21], skillList[22], skillList[23], skillList[24], skillList[25],
				skillList[26], skillList[27], skillList[28], skillList[29], pc.getElfAttr());
	}

	private static void 보안버프(L1PcInstance pc) {
		pc.addAc(-1);
		SC_PacketBox.send(pc, pc, SC_PacketBox.ICON_SECURITY_SERVICES);
		SC_OwnCharStatus.send(pc);
	}

    private static void SummonAllPending(L1PcInstance pc) {
        final CWorld world = CWorld.getInstance();
        final CUserSocket session = pc.getNetConnection();
        final int stamp = pc.getSessionStamp();
        for (long sid : world.GetAllSummonedNpc(pc.getId())) {
            if (!pc.isItemTransferSession(session, stamp) || world.findObject(pc.getId()) != pc) return;
            if (!(world.findObjectBySmartId(sid) instanceof L1SummonInstance summon)) continue;
            try {
                if (!summon.SummonPendingSummonOrPet(pc, session, stamp, sid)) continue;
                if (!pc.isItemTransferSession(session, stamp) || world.findObject(pc.getId()) != pc) return;
                if (!IsCurrentSummon(world, sid, summon, pc)) continue;
                pc.sendPetCtrlMenu(summon, true);
                for (L1PcInstance visiblePc : world.getVisiblePlayer(summon)) {
                    if (!pc.isItemTransferSession(session, stamp) || !IsCurrentSummon(world, sid, summon, pc)) break;
                    SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(visiblePc, summon, visiblePc);
                }
            } catch (RuntimeException failure) {
                _log.log(Level.WARNING, "Summon login recovery failed for " + summon.getId(), failure);
            }
        }
    }

    private static boolean IsCurrentSummon(CWorld world, long sid, L1SummonInstance summon, L1PcInstance pc) {
        return !summon.isDead() && !summon.isDestroyed() && !summon.isDeathProcessing()
                && summon.getCurrentHp() > 0 && summon.getMaster() == pc
                && world.findObjectBySmartId(sid) == summon && world.findObject(pc.getId()) == pc;
    }

	private static List<BuffInfo> loadBuff(Connection con, int charId) throws SQLException {
		List<BuffInfo> buffList = new ArrayList<>();
		String sql = "SELECT skill_id, remaining_time, poly_id FROM character_buff WHERE char_obj_id = ? AND skill_id <> 24447";

		try (PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, charId);
			try (ResultSet rs = pstm.executeQuery()) {
				while (rs.next()) {
					BuffInfo buffInfo = new BuffInfo();
					buffInfo.skillId = rs.getInt("skill_id");
					buffInfo.remainTime = rs.getInt("remaining_time");
					buffInfo.polyId = rs.getInt("poly_id");
					buffList.add(buffInfo);
				}
			}
		}

		return buffList;
	}

	private static void 스텟초기화(L1PcInstance pc) {
		try {
			L1SkillUse.cast(pc, L1SkillId.CANCELLATION, pc.getId(), pc.getX(), pc.getY(), null, 0,
					L1SkillUse.TYPE_LOGIN);
			

			if (pc.getWeapon() != null) {
				pc.UnequipItem(pc.getWeapon());
			}

			SC_CharVisualUpdate.sendPacked(pc, SC_CharVisualUpdate.pack(pc));
			SC_OwnCharStatus2.send(pc);

			for (L1ItemInstance armor : pc.getInventory().GetEquippedItems()) {
				for (int type = 0; type <= 12; type++) {
					if (armor != null) {
						pc.UnequipItem(armor);
					}
				}
			}
			pc.setReturnStat(pc.getExp());
			pc.save();
		} catch (Exception e) {
			System.out.println("스텟초기화 명령어 에러");
			e.printStackTrace();
		}
	}

	private static void processBuff(L1PcInstance pc, List<BuffInfo> buffList) {
	    int[] icon = new int[39];
	    BuffInfo shape = null;
	    BuffInfo ring = null;
	    int normalBlessingSeconds = 0;
	    int togoSeconds = 0;
	    int soupSkill = 0;
	    int soupSeconds = 0;

	    BuffRestoreRegistryInit.init();
	    for (BuffInfo buffInfo : buffList) {

	        final int skillid = buffInfo.skillId;
	        if (skillid == L1SkillId.할파스의신의 || skillid == L1SkillId.할파스의신의PVP) continue;
	        int remaining_time = buffInfo.remainTime;
	        if (skillid == L1SkillId.TOGO_BUFF) {
	            togoSeconds = Math.max(togoSeconds, remaining_time);
	            continue;
	        }
	        // Only one dessert can be active. Never let a stale soup row fall
	        // through to a generic cast and install a second or permanent bonus.
	        switch (skillid) {
	        case L1SkillId.COOKING_1_7_N, L1SkillId.COOKING_1_7_S,
	             L1SkillId.COOKING_1_15_N, L1SkillId.COOKING_1_15_S,
	             L1SkillId.COOKING_1_23_N, L1SkillId.COOKING_1_23_S:
	            var soup = CookingRegistry.bySkillId(skillid);
	            if (soup != null && soup.getGroup() == CookingRegistry.Group.DESSERT) {
	                int seconds = Math.min(remaining_time, soup.getDurationSec());
	                if (seconds > soupSeconds) {
	                    soupSkill = skillid;
	                    soupSeconds = seconds;
	                }
	            }
	            continue;
	        }
	        if (skillid == L1SkillId.정상의가호 || skillid == L1SkillId.TOP_RANKER) {
	            // 40005 was saved for the old item timer, but refers to an NPC
	            // attack in the spell catalog. Resolve only this saved-player alias.
	            normalBlessingSeconds = Math.max(normalBlessingSeconds, remaining_time);
	            continue;
	        }
	        // Zero is a legitimate persisted permanent buff. Negative values are not:
	        // a stale -1 or an overflowing millisecond conversion must not resurrect
	        // an invalid row as a permanent status on this character.
	        if (skillid <= 0 || remaining_time < 0 || L1SkillId.isRemovedPassiveConversion(skillid)
	                || L1SkillId.isRetiredPlayerActiveSkill(skillid)) continue;
	        if (skillid == L1SkillId.BLOW_ATTACK && !pc.getEquipment().hasAppliedArmor(7)) continue;
	        if (remaining_time == 0 && L1SkillId.restoredActiveSkillClass(skillid) >= 0) continue;
	        if (skillid == L1SkillId.SHAPE_CHANGE) {
	            shape = buffInfo;
	            continue;
	        }
	        if (skillid == L1SkillId.POLY_RING_MASTER) {
	            ring = buffInfo;
	            continue;
	        }
	        if (remaining_time > Integer.MAX_VALUE / 1000) {
	            remaining_time = Integer.MAX_VALUE / 1000;
	        }

	        // =====================================================
	        // 요리 / 스프 / 특수 요리
	        // =====================================================
	        if (CookingRegistry.containsSkill(skillid) || skillid == 1541) {
	            if (CookingRegistry.restoreLogin(pc, skillid, remaining_time)) {
	                pc.setSkillEffect(skillid, remaining_time * 1000);
	                continue;
	            }
	        }
	        // =====================================================
	        // 일반 버프
	        // =====================================================
	        if (skillid == L1SkillId.SetBuff) {
	            remaining_time = 30;
	        }

	        BuffRestoreRegistry.find(skillid).restore(pc, skillid, buffInfo.polyId, remaining_time, icon);
	        pc.setSkillEffect(skillid, remaining_time * 1000);
	    }
	    if (togoSeconds > 0) CSkillInfo.pumpStartFromOwner(pc, L1SkillId.TOGO_BUFF, togoSeconds);
	    if (soupSeconds > 0 && pc.getDessertId() == 0
	            && CookingRegistry.restoreLogin(pc, soupSkill, soupSeconds)) {
	        pc.setSkillEffect(soupSkill, soupSeconds * 1000);
	    }
	    if (normalBlessingSeconds > 0 && !pc.hasSkillEffect(L1SkillId.정상의가호)) {
	        BuffRestoreRegistry.find(L1SkillId.정상의가호).restore(pc, L1SkillId.정상의가호, 0,
	                Math.min(normalBlessingSeconds, CSkillInfo.TOP_RANKER_BLESSING_SECONDS), icon);
	    }

	    // The transform callback owns both effects. Restore the ring variant once,
	    // even if the database returns the plain transform row after the ring row.
	    if (ring != null)
	        BuffRestoreRegistry.find(ring.skillId).restore(pc, ring.skillId, ring.polyId, ring.remainTime, icon);
	    if (shape != null && !pc.hasSkillEffect(L1SkillId.POLY_RING_MASTER))
	        BuffRestoreRegistry.find(shape.skillId).restore(pc, shape.skillId, shape.polyId, shape.remainTime, icon);

	    SC_UnityIcon.send(pc, icon);
	}


    private static List<L1ExcludingList.Entry> readExcludeList(Connection con, int charId) throws SQLException {
        final ArrayList<L1ExcludingList.Entry> rows = new ArrayList<>();
        try (PreparedStatement pstm = con.prepareStatement(
                     "SELECT type, exclude_id, exclude_name FROM character_exclude WHERE char_id = ?")) {
            pstm.setInt(1, charId);
            try (ResultSet rs = pstm.executeQuery()) {
                while (rs.next()) rows.add(new L1ExcludingList.Entry(rs.getInt("type"),
                        rs.getInt("exclude_id"), rs.getString("exclude_name")));
            }
        }
        return rows;
    }

    private static long[] readNBuffSnapshot(int charId, int accountId) throws SQLException {
        final boolean byAccount = Config.ACCOUNT_N_BUFF;
        final String sql = byAccount
                ? "SELECT skill_id, char_id, expiration_time FROM character_tams WHERE skill_id BETWEEN ? AND ? AND account_id=?"
                : "SELECT skill_id, char_id, expiration_time FROM character_tams WHERE skill_id BETWEEN ? AND ? AND char_id=?";
        long[] values = new long[8];
        int count = 0;
        final long now = System.currentTimeMillis();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, 4075);
            ps.setInt(2, 4095);
            ps.setInt(3, byAccount ? accountId : charId);
            try (ResultSet rs = ps.executeQuery()) {
                PreparedStatement delete = null;
                try {
                    while (rs.next()) {
                        Timestamp expiry = rs.getTimestamp("expiration_time");
                        if (expiry == null) continue;
                        int skillId = rs.getInt("skill_id");
                        long expiresAt = expiry.getTime();
                        if (expiresAt <= now) {
                            if (delete == null) delete = con.prepareStatement(
                                    "DELETE FROM character_tams WHERE char_id=? AND skill_id=?");
                            delete.setInt(1, rs.getInt("char_id"));
                            delete.setInt(2, skillId);
                            delete.addBatch();
                        } else {
                            if (count == values.length) {
                                long[] bigger = new long[values.length << 1];
                                System.arraycopy(values, 0, bigger, 0, count);
                                values = bigger;
                            }
                            values[count++] = skillId;
                            values[count++] = expiresAt;
                        }
                    }
                    if (delete != null) delete.executeBatch();
                } finally {
                    if (delete != null) delete.close();
                }
            }
        }
        if (count == values.length) return values;
        long[] result = new long[count];
        System.arraycopy(values, 0, result, 0, count);
        return result;
    }

    private static void applyNBuffSnapshot(L1PcInstance pc, long[] rows) {
        if (rows == null) return;
        final long now = System.currentTimeMillis();
        for (int i = 0; i + 1 < rows.length; i += 2) {
            int skillId = (int) rows[i];
            if (pc.hasSkillEffect(skillId)) continue;
            long remaining = (rows[i + 1] - now) / 1000L;
            if (remaining <= 0L) continue;
            int seconds = (int) Math.min(remaining, Integer.MAX_VALUE / 1000L);
            L1SkillUse.cast(pc, skillId, pc.getId(), pc.getX(), pc.getY(), null, seconds, 1);
        }
    }

public static void loadNBuff(L1PcInstance pc) {
		boolean isAccountBuff = Config.ACCOUNT_N_BUFF;
		String sql = isAccountBuff ?
				"SELECT * FROM character_tams WHERE skill_id BETWEEN ? AND ? AND account_id=?" :
					"SELECT * FROM character_tams WHERE skill_id BETWEEN ? AND ? AND char_id=?";

		long now = System.currentTimeMillis();

		try (Connection con = DatabaseFactory.getInstance().getConnection();
				PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, 4075);
			pstm.setInt(2, 4095);
			pstm.setInt(3, isAccountBuff ? pc.getAccount().getAccountId() : pc.getId());

			try (ResultSet rs = pstm.executeQuery()) {
				PreparedStatement delPs = null;  
				try {
					while (rs.next()) {
						int skillId = rs.getInt("skill_id");
						int rowCharId = rs.getInt("char_id");
						Timestamp expirationTime = rs.getTimestamp("expiration_time");

						if (expirationTime == null) {
							continue;
						}
						if (expirationTime.getTime() <= now) {
							if (delPs == null) {
								delPs = con.prepareStatement("DELETE FROM character_tams WHERE char_id=? AND skill_id=?");
							}
							delPs.setInt(1, rowCharId);
							delPs.setInt(2, skillId);
							delPs.addBatch();
							continue;
						}
						if (pc.hasSkillEffect(skillId)) {
							continue;
						}
						// Preserve a positive skill lifetime even for persisted 30-day N-shop buffs.
                        // The current skill API takes int milliseconds internally.
                        long remainingSeconds = (expirationTime.getTime() - now) / 1000L;
                        if (remainingSeconds <= 0L) continue;
                        int time = (int) Math.min(remainingSeconds, Integer.MAX_VALUE / 1000L);
                        L1SkillUse.cast(pc, skillId, pc.getId(), pc.getX(), pc.getY(), null, time, 1);
					}
					if (delPs != null) {
						delPs.executeBatch();  
					}
				} finally {
					if (delPs != null) delPs.close();
				}
			}
		} catch (Exception e) {
			_log.log(Level.SEVERE, "loadNBuff error [PC: " + pc.getName() + "]", e);
		}
	}

	private static final int INVENTORY_NOTI_CHUNK = 40;
	private static final int INVENTORY_NOTI_MAX_BYTES = 16 * 1024;

	private static void sendItemPacketChunked(L1PcInstance pc) {
	    if (pc == null) return;

	    final List<L1ItemInstance> items = pc.getInventory().getItemSnapshot();
	    final int total = items.size();
	    if (total <= 0) return;

	    final boolean ON_START = true;

	    final byte[][] encoded = new byte[total][];
	    for (int i = 0; i < total; i++) {
	        L1ItemInstance item = items.get(i);
	        if (item == null || item.getItem() == null) continue;
	        try {
	            encoded[i] = ItemInfo.encodeItemBody(item);
	        } catch (Throwable t) {
	            _log.log(Level.WARNING, "[INV] ItemInfo encode failed: pc=" + pc.getName()
	                + " objId=" + safeObjId(item) + " itemId=" + safeItemId(item) + " name=" + safeName(item), t);
	        }
	    }

	    int sentTotal = 0;
	    int chunkNo = 0;
	    int cntInChunk = 0;
	    int bytesInChunk = 0;
	    L1ItemInstance lastItem = null;

	    int chunkStart = 0;

	    for (int i = 0; i < total; i++) {
	        L1ItemInstance item = items.get(i);
	        final byte[] body = encoded[i];
	        if (body == null) continue;

	        final int addBytes = ItemInfo.encodedWireSize(body);

	        // 단일 아이템이 청크 한도 초과 → 독립 전송
	        if (addBytes >= INVENTORY_NOTI_MAX_BYTES) {
	            if (cntInChunk > 0) {
	                flushInvChunk(pc, encoded, chunkStart, i, ++chunkNo, cntInChunk, bytesInChunk, sentTotal, total, lastItem);
	                sentTotal += cntInChunk;
	                chunkStart = i;
	                cntInChunk = 0;
	                bytesInChunk = 0;
	                lastItem = null;
	            }

	            try {
	                SC_ADD_INVENTORY_NOTI.sendEncodedItem(pc, body, ON_START, pc.getId());
	            } catch (Throwable t) {
	                _log.log(Level.SEVERE, "[INV] SINGLE send failed: pc=" + pc.getName()
	                    + " addBytes=" + addBytes
	                    + " objId=" + safeObjId(item)
	                    + " itemId=" + safeItemId(item)
	                    + " cnt=" + safeCount(item)
	                    + " ench=" + safeEnchant(item)
	                    + " attr=" + safeAttr(item)
	                    + " bless=" + safeBless(item)
	                    + " name=" + safeName(item), t);
	                return;
	            }
	            sentTotal += 1;
	            chunkStart = i + 1;
	            continue;
	        }

	        // 청크 한도 도달 → flush 후 새 청크
	        if (cntInChunk > 0 && (cntInChunk >= INVENTORY_NOTI_CHUNK || (bytesInChunk + addBytes) >= INVENTORY_NOTI_MAX_BYTES)) {
	            flushInvChunk(pc, encoded, chunkStart, i, ++chunkNo, cntInChunk, bytesInChunk, sentTotal, total, lastItem);
	            sentTotal += cntInChunk;
	            chunkStart = i;
	            cntInChunk = 0;
	            bytesInChunk = 0;
	            lastItem = null;
	        }

	        // The encoded snapshot already owns this entry; no per-chunk list node.
	        cntInChunk++;
	        bytesInChunk += addBytes;
	        lastItem = item;
	    }

	    if (cntInChunk > 0) {
	        flushInvChunk(pc, encoded, chunkStart, total, ++chunkNo, cntInChunk, bytesInChunk, sentTotal, total, lastItem);
	        sentTotal += cntInChunk;
	    }
	}

	private static void flushInvChunk(L1PcInstance pc,
	        byte[][] encoded, int from, int to,
	        int chunkNo,
	        int cntInChunk,
	        int bytesInChunk,
	        int sentBefore,
	        int total,
	        L1ItemInstance lastItem) {
	    try {
            SC_ADD_INVENTORY_NOTI.sendEncoded(pc, encoded, from, to, true, pc.getId());
	    } catch (Throwable t) {
	        _log.log(Level.SEVERE, "[INV] send failed on chunk#" + chunkNo
	                + " pc=" + (pc != null ? pc.getName() : "null") + "(" + (pc != null ? pc.getId() : 0) + ")"
	                + " cnt=" + cntInChunk
	                + " bytes=" + bytesInChunk
	                + " progress=" + sentBefore + "/" + total
	                + " last=" + (lastItem != null
	                ? ("objId=" + safeObjId(lastItem)
	                + " itemId=" + safeItemId(lastItem)
	                + " cnt=" + safeCount(lastItem)
	                + " ench=" + safeEnchant(lastItem)
	                + " attr=" + safeAttr(lastItem)
	                + " bless=" + safeBless(lastItem)
	                + " name=" + safeName(lastItem))
	                        : "null")
	                , t);
	        throw t;
	    }
	}

	private static void applyReturnStatReset(L1PcInstance pc, boolean doSave) {
		try {
			
			L1SkillUse.cast(pc, L1SkillId.CANCELLATION, pc.getId(), pc.getX(), pc.getY(), null, 0, L1SkillUse.TYPE_LOGIN);

			if (pc.getWeapon() != null) {
				pc.UnequipItem(pc.getWeapon());
			}
			for (L1ItemInstance armor : pc.getInventory().GetEquippedItems()) {
				if (armor != null && armor.isEquipped()) {
					pc.UnequipItem(armor);
				}
			}
			SC_ReturnedStat.sendPc(pc, SC_ReturnedStat.START);

			if (doSave) {
				try { pc.save(); } catch (Exception e) { System.out.println("스텟초기화에러"); }
			}
		} catch (Throwable t) {
			System.out.println("[ReturnStatReset] fail char=" + pc.getName());
			t.printStackTrace();
		}
	}



	private static int safeObjId(L1ItemInstance it) { try { return it != null ? it.getId() : 0; } catch (Throwable t) { return 0; } }
	private static int safeItemId(L1ItemInstance it) { try { return it != null ? it.getItemId() : 0; } catch (Throwable t) { return 0; } }
	private static int safeCount(L1ItemInstance it) { try { return it != null ? it.getCount() : 0; } catch (Throwable t) { return 0; } }
	private static int safeEnchant(L1ItemInstance it) { try { return it != null ? it.getEnchantLevel() : 0; } catch (Throwable t) { return 0; } }
	private static int safeAttr(L1ItemInstance it) { try { return it != null ? it.getAttrEnchantLevel() : 0; } catch (Throwable t) { return 0; } }
	private static int safeBless(L1ItemInstance it) { try { return it != null ? it.getBless() : 0; } catch (Throwable t) { return 0; } }
	private static String safeName(L1ItemInstance it) { try { return it != null ? String.valueOf(it.getName()) : "null"; } catch (Throwable t) { return "err"; } }
}
