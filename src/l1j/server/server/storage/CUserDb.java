// 캐릭터의 이름과 식별 정보를 조회하고 갱신한다.
package l1j.server.server.storage;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.network.core.cs.packet.CDB.LoginVitals;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.town.CResidenceSettlement;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.ObjectWrapper;
import l1j.server.server.storage.cached.CAccount;
import l1j.server.server.storage.cached.CTransaction;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.storage.mysql.CSkillAcquireStorage;
import l1j.server.server.templates.CCharName;

public final class CUserDb {
    private static final CUserDb INSTANCE = new CUserDb();
    private static final Logger _log = Logger.getLogger(CUserDb.class.getName());

    final Map<String, CAccount> activeAccounts = new HashMap<>();
    final Int2ObjectOpenHashMap<CUser> activeUsers = new Int2ObjectOpenHashMap<>();
    final Map<String, CUser> characters = new HashMap<>();

    private CUserDb() {}
    public static CUserDb getInstance() { return INSTANCE; }

	private final Object nameLock = new Object();
	private Names names = new Names();
	private volatile long nameRevision;

    public long GetNameRevision() { return nameRevision; }

	private static final class Names {
		final TIntObjectMap<CCharName> ids = new TIntObjectHashMap<>();
		final Long2ObjectOpenHashMap<Object> folded = new Long2ObjectOpenHashMap<>();

		private static long foldedHash(String name) {
			long hash = 0xcbf29ce484222325L ^ name.length();
			for (int i = 0; i < name.length();) {
				final int point = name.codePointAt(i);
				hash = (hash ^ Character.toLowerCase(Character.toUpperCase(point))) * 0x100000001b3L;
				i += Character.charCount(point);
			}
			return hash;
		}

		void add(CCharName value) {
			final long key = foldedHash(value.getName());
			final CCharName byId = ids.get(value.getId());
			if (byId != null) remove(byId);
			ids.put(value.getId(), value);
			final Object previous = folded.get(key);
			if (previous == null) folded.put(key, value);
			else if (previous instanceof CCharName first) {
				final ArrayList<CCharName> group = new ArrayList<>(2);
				group.add(first);
				group.add(value);
				folded.put(key, group);
			} else group(previous).add(value);
		}

		void remove(CCharName value) {
			final long key = foldedHash(value.getName());
			ids.remove(value.getId());
			final Object group = folded.get(key);
			if (group instanceof CCharName) folded.remove(key);
			else {
				final var rows = group(group);
				rows.remove(value);
				if (rows.size() == 1) folded.put(key, rows.getFirst());
				else if (rows.isEmpty()) folded.remove(key);
			}
		}

		CCharName exact(String key) {
			Object value = folded.get(foldedHash(key));
			if (value == null) return null;
			if (value instanceof CCharName name) return name.getName().equals(key) ? name : null;
			CCharName match = null;
			for (CCharName row : group(value)) {
				if (!row.getName().equals(key)) continue;
				if (match != null) return null;
				match = row;
			}
			return match;
		}

		CCharName uniqueIgnoringCase(String key) {
			final Object value = folded.get(foldedHash(key));
			if (value == null) return null;
			if (value instanceof CCharName row) return key.equalsIgnoreCase(row.getName()) ? row : null;
			CCharName match = null;
			for (CCharName row : group(value)) {
				final String name = row.getName();
				if (name.length() != key.length() || String.CASE_INSENSITIVE_ORDER.compare(name, key) != 0) continue;
				if (match != null) return null;
				match = row;
			}
			return match != null && key.equalsIgnoreCase(match.getName()) ? match : null;
		}

		@SuppressWarnings("unchecked")
		private static ArrayList<CCharName> group(Object value) {
			return (ArrayList<CCharName>) value;
		}
	}

	public void registerCreatedCharacter(User pc) {
		publishIdentity(pc.getId(), pc.getName(), pc.getAccountName());
	}

	public void publishIdentity(int id, String name, String accountName) {
		synchronized (nameLock) {
			final CCharName current = names.ids.get(id);
			if (current == null) names.add(new CCharName(id, name, accountName));
			else {
				final String retainedName = current.getName().equals(name) ? current.getName() : name;
				final String retainedAccount = Objects.equals(current.getAccountName(), accountName)
						? current.getAccountName() : accountName;
				if (retainedName != current.getName() || retainedAccount != current.getAccountName()) {
					names.add(new CCharName(id, retainedName, retainedAccount));
				}
			}
			nameRevision++;
		}
	}

    boolean matchesIdentity(int id, String name, String accountName) {
        synchronized (nameLock) {
            final CCharName identity = names.ids.get(id);
            return identity == null || (identity.getName().equals(name)
                    && (identity.getAccountName() == null || identity.getAccountName().equals(accountName)));
        }
    }

    public void RenameCharacter(Connection con, int id, String oldName, String newName) throws SQLException {
        try (var ps = con.prepareStatement(
                "UPDATE characters AS src LEFT JOIN characters AS existing "
                + "ON existing.char_name=? AND existing.objid<>src.objid "
                + "SET src.char_name=? WHERE src.objid=? "
                + "AND BINARY CONVERT(src.char_name USING utf8mb4)=BINARY CONVERT(? USING utf8mb4) "
                + "AND existing.objid IS NULL")) {
            ps.setString(1, newName);
            ps.setString(2, newName);
            ps.setInt(3, id);
            ps.setString(4, oldName);
            if (ps.executeUpdate() != 1) throw new SQLException("Character name changed or is already taken", "23000");
        }
        try (var ps = con.prepareStatement("UPDATE kda SET name=? WHERE objid=?")) {
            ps.setString(1, newName);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
        try (var ps = con.prepareStatement("UPDATE character_buddys SET buddy_name=? WHERE buddy_id=?")) {
            ps.setString(1, newName);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    private record AccountChangeIdentity(String name, int clanId) {}

    private static int GetUsableCharacterSlotCount(ResultSet account) throws SQLException {
        return Math.clamp(account.getInt("charslot"), 0, 8);
    }

    private static boolean CanCreateCharacter(Connection con, String account, int slots) throws SQLException {
        if (slots == 0) return false;
        try (var count = con.prepareStatement(
                "SELECT COUNT(*) FROM characters WHERE account_name=? FOR UPDATE")) {
            count.setString(1, account);
            try (var rows = count.executeQuery()) {
                return rows.next() && rows.getLong(1) < slots;
            }
        }
    }

    public CompletableFuture<Void> ChangeAccount(int id, String currentAccount, String newAccount) {
        if (currentAccount == null || currentAccount.isEmpty() || newAccount == null || newAccount.isEmpty()
                || currentAccount.equals(newAccount)) throw new IllegalArgumentException("Invalid account change");
        final CompletableFuture<Void> completion = new CompletableFuture<>();
        final var changedIdentity = new ObjectWrapper<AccountChangeIdentity>();
        try (var move = CacheD.getInstance().beginOfflineAccountChange(id,
                CacheD.accountOrderKey(currentAccount), CacheD.accountOrderKey(newAccount))) {
            move.onError(completion::completeExceptionally);
            move.stageWarehouseSql(con -> {
                CTransaction.requireTransactionalTables(con, "accounts", "characters");
                final int destinationSlots;
                try (var lock = con.prepareStatement(
                        "SELECT login,charslot FROM accounts WHERE login IN (?,?) ORDER BY login FOR UPDATE")) {
                    lock.setString(1, currentAccount);
                    lock.setString(2, newAccount);
                    try (var rows = lock.executeQuery()) {
                        if (!rows.next()) throw new SQLException("Source or destination account is missing");
                        final String first = rows.getString(1);
                        final int firstSlots = GetUsableCharacterSlotCount(rows);
                        if (!rows.next()) throw new SQLException("Source or destination account is missing");
                        final String second = rows.getString(1);
                        if (!(currentAccount.equals(first) && newAccount.equals(second)
                                || currentAccount.equals(second) && newAccount.equals(first)))
                            throw new SQLException("Account identity changed");
                        destinationSlots = newAccount.equals(first) ? firstSlots : GetUsableCharacterSlotCount(rows);
                    }
                }
                try (var select = con.prepareStatement(
                        "SELECT char_name,ClanID FROM characters WHERE objid=? AND account_name=? AND OnlineStatus=0 FOR UPDATE")) {
                    select.setInt(1, id);
                    select.setString(2, currentAccount);
                    try (var rows = select.executeQuery()) {
                        if (!rows.next()) throw new SQLException("Character is online or its account changed");
                        changedIdentity.value = new AccountChangeIdentity(rows.getString(1), rows.getInt(2));
                    }
                }
                if (!CanCreateCharacter(con, newAccount, destinationSlots))
                    throw new CTransaction.ReceiptRejectedException("Destination account character slot limit");
                try (var update = con.prepareStatement("UPDATE characters SET account_name=? WHERE objid=?")) {
                    update.setString(1, newAccount);
                    update.setInt(2, id);
                    if (update.executeUpdate() != 1) throw new SQLException("Account change did not update the character");
                }
            });
            move.commit(() -> {
                try {
                    final AccountChangeIdentity identity = changedIdentity.value;
                    publishIdentity(id, identity.name(), newAccount);
                    if (identity.clanId() > 0 && ("MJBOT".equals(currentAccount) || "MJBOT".equals(newAccount))) {
                        final var clan = CWorld.getInstance().getClan(identity.clanId());
                        if (clan != null) clan.invalidateRosterDetails();
                    }
                    move.finishOwnerApply(null, failure -> {
                        if (failure == null) completion.complete(null);
                        else completion.completeExceptionally(failure);
                    });
                } catch (RuntimeException failure) {
                    move.finishOwnerApply(failure);
                    completion.completeExceptionally(failure);
                }
            });
        } catch (RuntimeException rejected) {
            completion.completeExceptionally(rejected);
        }
        return completion;
    }

	public boolean isContainNameList(String name) {
		return GetCharName(name) != null;
	}

	public CCharName GetCharNameById(int id) {
		synchronized (nameLock) { return names.ids.get(id); }
	}

	public CCharName GetCharName(String name) {
		if (name == null || name.isEmpty()) return null;
		synchronized (nameLock) { return names.exact(name); }
	}

	public CCharName getUniqueCharNameIgnoringCase(String name) {
		if (name == null || name.isEmpty()) return null;
		synchronized (nameLock) { return names.uniqueIgnoringCase(name); }
	}

	public static void clearOnlineStatus() {
		String sql = "UPDATE characters SET OnlineStatus = 0";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.execute();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "clearOnlineStatus error", e);
		}
	}

    public static void updateOnlineStatus(User pc) {
        if (pc == null) return;
        final int charId = pc.getId();
        CacheD.getInstance().submitDbJobOrdered(charId, () -> {
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(
                         "UPDATE characters SET OnlineStatus = 1, lastLoginTime = NOW() WHERE objid = ?")) {
                ps.setInt(1, charId);
                ps.executeUpdate();
            } catch (SQLException e) {
                _log.log(Level.SEVERE, "updateOnlineStatus error: " + charId, e);
                throw new IllegalStateException("Online status DB save failed: " + charId, e);
            }
        });
    }

    public void loadAllCharName() {
        final String sql = "SELECT objid, char_name, account_name FROM characters";
        final long revision;
        synchronized (nameLock) { revision = nameRevision; }
        final Names loaded = new Names();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            final ObjectOpenHashSet<String> accounts = new ObjectOpenHashSet<>();
            while (rs.next()) {
                int id = rs.getInt("objid");
                String name = rs.getString("char_name");
                if (id <= 0 || name == null || name.isEmpty()
                        || loaded.exact(name) != null || loaded.ids.containsKey(id))
                    throw new SQLException("Invalid or duplicate character name/ID in DB");
                final String account = rs.getString("account_name");
                loaded.add(new CCharName(id, name, account == null ? null : accounts.addOrGet(account)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Character name index load failed", e);
        }
        synchronized (nameLock) {
            if (nameRevision != revision)
                throw new IllegalStateException("Character names changed during reload");
            names = loaded;
            nameRevision++;
        }
        _log.config("캐릭터 이름 및 ID 목록 " + loaded.ids.size() + "건 로드 완료");
    }

	public CCharName[] getCharNameList() {
		synchronized (nameLock) { return names.ids.valueCollection().toArray(CCharName[]::new); }
	}

	public void updateLoc(int castleid, int a, int b, int c, int d, int f) {
		int[] loc = CCastleLocation.getGetBackLoc(castleid);
		String sql = "UPDATE characters SET LocX=?, LocY=?, MapID=? WHERE OnlineStatus=0 AND (MapID=? OR MapID=? OR MapID=? OR MapID=? OR MapID=?)";

		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, loc[0]);
			pstm.setInt(2, loc[1]);
			pstm.setInt(3, loc[2]);
			pstm.setInt(4, a);
			pstm.setInt(5, b);
			pstm.setInt(6, c);
			pstm.setInt(7, d);
			pstm.setInt(8, f);
			pstm.executeUpdate();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "updateLoc error", e);
		}
	}

	public ArrayList<String> CharacterClanCheck(String charName) {
		ArrayList<String> clanIdList = new ArrayList<>();
		String sql = "SELECT clanid FROM characters WHERE account_name = (SELECT account_name FROM characters WHERE char_name = ?)";

		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, charName);

			try (ResultSet rs = pstm.executeQuery()) {
				while (rs.next()) {
					clanIdList.add(rs.getString("clanid"));
				}
			}
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "CharacterClanCheck error", e);
		}

		return clanIdList;
	}

    private static final int ACCOUNT_CHECK_BATCH_SIZE = 64;

    private record AccountCheckRow(String login, String ip) {}

    public void CharacterAccountCheck(User pc, String charName) {
        checkAccounts(pc, charName, true);
    }

    public void CharacterAccountCheck1(User pc, String charName) {
        checkAccounts(pc, charName, false);
    }

    private void checkAccounts(User pc, String charName, boolean sameIp) {
        final String sql = sameIp
                ? "SELECT login FROM accounts WHERE ip=(SELECT ip FROM accounts WHERE login="
                        + "(SELECT account_name FROM characters WHERE char_name=?))"
                : "SELECT login,ip FROM accounts WHERE login=(SELECT account_name FROM characters WHERE char_name=?)";
        final String separator = (sameIp ? "" : "\\aD") + "-------------------------------------------------";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, charName);
            try (ResultSet rows = ps.executeQuery()) {
                SC_SystemMessage.send(pc, separator);
                final ArrayList<AccountCheckRow> batch = new ArrayList<>(ACCOUNT_CHECK_BATCH_SIZE);
                while (rows.next()) {
                    batch.add(new AccountCheckRow(rows.getString("login"), sameIp ? null : rows.getString("ip")));
                    if (batch.size() == ACCOUNT_CHECK_BATCH_SIZE) {
                        sendAccountBatch(pc, con, batch, sameIp);
                        batch.clear();
                    }
                }
                if (!batch.isEmpty()) sendAccountBatch(pc, con, batch, sameIp);
                SC_SystemMessage.send(pc, separator);
            }
        } catch (SQLException failure) {
            _log.log(Level.SEVERE, "Character account lookup failed", failure);
        }
    }

    private void sendAccountBatch(User pc, Connection con, ArrayList<AccountCheckRow> batch,
                                  boolean sameIp) throws SQLException {
        final StringBuilder sql = new StringBuilder(batch.size() * 130);
        for (int i = 0; i < batch.size(); i++) {
            if (i > 0) sql.append(" UNION ALL ");
            sql.append("SELECT ").append(i).append(" AS lookup_order, objid, char_name, level, ")
                    .append("highlevel, clanname, onlinestatus FROM characters WHERE account_name=?");
        }
        sql.append(" ORDER BY lookup_order, char_name, objid");
        try (PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < batch.size(); i++) ps.setString(i + 1, batch.get(i).login());
            try (ResultSet rows = ps.executeQuery()) {
                boolean hasRow = rows.next();
                for (int i = 0; i < batch.size(); i++) {
                    final AccountCheckRow account = batch.get(i);
                    SC_SystemMessage.send(pc, sameIp
                            ? "\\fYAccounts : " + account.login()
                            : "\\aH계정: " + account.login() + ", IP: " + account.ip());
                    while (hasRow && rows.getInt("lookup_order") == i) {
                        final String onlineStatus = rows.getInt("onlinestatus") == 0 ? "" : "(접속중)";
                        SC_SystemMessage.send(pc, "* " + rows.getString("char_name") + " (Lv:"
                                + rows.getInt("level") + ") (HLv:" + rows.getInt("highlevel")
                                + ") (혈맹:" + rows.getString("clanname") + ") "
                                + (sameIp ? "\\fY" : "\\aG") + onlineStatus);
                        hasRow = rows.next();
                    }
                }
            }
        }
    }

    private static final class CUserDbHelper {
        static User MakeInitialState(ResultSet row) throws SQLException {
            final User pc = new User();
            pc.setAccountName(row.getString("account_name"));
            pc.setId(row.getInt("objid"));
            pc.restoreHalphasDivineDeadline(CHalphasDivineReuse.load(row));
            pc.setName(row.getString("char_name"));
            final int classId = row.getInt("Class");
            pc.setClassId(classId);
            pc.setCurrentSprite(classId);
            pc.setType(row.getInt("Type"));
            pc.setLevel(row.getInt("level"));
            pc.setHighLevel(row.getInt("HighLevel"));
            pc.setExp(row.getInt("Exp"));
            return pc;
        }
    }

    public User GetUser(String charName) throws SQLException {
        return GetUser(charName, null);
    }

	public User GetUser(String charName, LoginVitals vitals) throws SQLException {
		if (!CacheD.getInstance().flushCharacter(charName, 30000L)) {
			throw new IllegalStateException("Character CacheD flush incomplete: " + charName);
		}
		User pc = null;
		String sql = "SELECT * FROM characters WHERE char_name = ?";

        CResidenceSettlement.lockPersistence();
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, charName);

			try (ResultSet rs = pstm.executeQuery()) {
				if (!rs.next()) {
					return null;
				}

                pc = CUserDbHelper.MakeInitialState(rs);
				pc.addBaseMaxHp(rs.getShort("MaxHp"));
				int currentHp = rs.getInt("CurHp");
				if (currentHp < 1) {
					currentHp = 1;
				}
				pc.setDead(false);
				pc.setStatus(0);
				pc.addBaseMaxMp(rs.getShort("MaxMp"));
				int currentMp = rs.getInt("CurMp");
				pc.SetOriginalStatStr(rs.getByte("BaseStr"));
				pc.SetStatStr(rs.getByte("Str"));
				pc.SetOriginalStatCon(rs.getByte("BaseCon"));
				pc.SetStatCon(rs.getByte("Con"));
				pc.SetOriginalStatDex(rs.getByte("BaseDex"));
				pc.SetStatDex(rs.getByte("Dex"));
				pc.SetOriginalStatCha(rs.getByte("BaseCha"));
				pc.SetStatCha(rs.getByte("Cha"));
				pc.SetOriginalStatInt(rs.getByte("BaseIntel"));
				pc.SetStatInt(rs.getByte("Intel"));
				pc.SetOriginalStatWis(rs.getByte("BaseWis"));
				pc.SetStatWis(rs.getByte("Wis"));

				int status = rs.getInt("Status");
				pc.setCurrentWeapon(status);
				pc.set_sex(rs.getInt("Sex"));
				int head = rs.getInt("Heading");
				if (head > 7) {
					head = 0;
				}
				pc.setHeading(head);
				pc.setX(rs.getInt("locX"));
				pc.setY(rs.getInt("locY"));
				pc.setMap(rs.getShort("MapID"));
				pc.set_food(rs.getInt("Food"));
				pc.setLawful(rs.getInt("Lawful"));
				pc.setTitle(rs.getString("Title"));
				pc.setClanid(rs.getInt("ClanID"));
				pc.setClanname(rs.getString("Clanname"));
				pc.setClanRank(rs.getInt("ClanRank"));
				pc.setClanMemberNotes(rs.getString("notes"));
				pc.setBonusStats(rs.getInt("BonusStatus"));
				pc.setElixirStats(rs.getInt("ElixirStatus"));
				pc.setElfAttr(rs.getInt("ElfAttr"));
				pc.set_PKcount(rs.getInt("PKcount"));
				pc.setExpRes(rs.getInt("ExpRes"));
				pc.setPartnerId(rs.getInt("PartnerID"));
				pc.setAccessLevel(rs.getShort("AccessLevel"));

				pc.setGm(pc.getAccessLevel() == Config.GMCODE || pc.getAccessLevel() == Config.SUB_GMCODE);

				pc.setOnlineStatus(rs.getInt("OnlineStatus"));
                pc.restoreHomeTown(rs.getInt("HomeTownID"), rs.getInt("Contribution"),
                        CResidenceSettlement.period());
				pc.setBanned(rs.getBoolean("Banned"));
				pc.SetKarma(rs.getInt("Karma"));
				pc.setLastPk(rs.getTimestamp("LastPk"));
				pc.setDeleteTime(rs.getTimestamp("DeleteTime"));
				pc.setReturnStat(rs.getInt("ReturnStat"));
				pc.setSealScrollTime(rs.getInt("sealScrollTime"));
				pc.setSealScrollCount(rs.getInt("sealScrollCount"));
				pc.setAinState(rs.getInt("AinState"));
				pc.setSurvivalGauge(rs.getInt("SurvivalGauge"));
				pc.setMark_count(rs.getInt("Mark_Count"));
				pc.setAge(rs.getInt("Age"));

				pc.setBcol_y(rs.getInt("col_y"));
				pc.setBcol_m(rs.getInt("col_m"));
				pc.setBcol_l(rs.getInt("col_l"));
				pc.setBcol_h(rs.getInt("col_h"));
				pc.setLevel_q(rs.getInt("level_q"));

				pc.setTamTime(rs.getTimestamp("TamEndTime"));
				pc.set_SpecialSize(rs.getInt("SpecialSize"));
				pc.setSlotNumber(rs.getInt("slot_number"));
				pc.setElfAttrInitCount(rs.getInt("elf_attrinit_count"));
				pc.setLastTopBless(rs.getTimestamp("last_topBless"));
                pc.restoreHpMpGrowth(rs.getString("hp_mp_growth"));
                pc.setCurrentHp(currentHp);
                pc.setCurrentMp(currentMp);
                if (vitals != null) vitals.capture(currentHp, currentMp, pc);

				final String baitPurchase = rs.getString("FishingShopBuyTime_1");
				pc.setFishingShopBuyTime_1(baitPurchase == null || baitPurchase.startsWith("0000-00-00")
						? 0 : rs.getTimestamp("FishingShopBuyTime_1").getTime());

			}
		} finally {
            CResidenceSettlement.unlockPersistence();
        }

		if (pc != null) {
			pc.refresh();
			pc.setMoveSpeed(0);
			pc.setBraveSpeed(0);
		}
		return pc;
	}

    public void CreateUser(Connection con, User pc) throws SQLException {
        final String account = pc.getAccountName();
        final int slots;
        try (var lock = con.prepareStatement("SELECT charslot FROM accounts WHERE login=? FOR UPDATE")) {
            lock.setString(1, account);
            try (var rows = lock.executeQuery()) {
                if (!rows.next()) throw new SQLException("Creation account missing");
                slots = GetUsableCharacterSlotCount(rows);
            }
        }
        if (!CanCreateCharacter(con, account, slots))
            throw new CTransaction.ReceiptRejectedException("Character slot limit");
        try (var name = con.prepareStatement("SELECT objid FROM characters WHERE char_name=? FOR UPDATE")) {
            name.setString(1, pc.getName());
            try (var rows = name.executeQuery()) {
                if (rows.next()) throw new SQLException("Character name already exists", "23000");
            }
        }
        String sql = "INSERT INTO characters SET account_name=?, objid=?, char_name=?"
				+ ", level=?, HighLevel=?, Exp=?, MaxHp=?, CurHp=?, MaxMp=?, CurMp=?, Ac=?, Str=?"
				+ ", BaseStr=?, Con=?, BaseCon=?, Dex=?, BaseDex=?, Cha=?, BaseCha=?, Intel=?, BaseIntel=?"
				+ ", Wis=?, BaseWis=?, Status=?, Class=?, Sex=?, Type=?, Heading=?, LocX=?, LocY=?, MapID=?, Food=?"
				+ ", Lawful=?, Title=?, ClanID=?, Clanname=?, ClanRank=?, notes=?, BonusStatus=?, ElixirStatus=?, ElfAttr=?"
				+ ", PKcount=?, ExpRes=?, PartnerID=?, AccessLevel=?, OnlineStatus=?, HomeTownID=?, Contribution=?"
				+ ", Pay=?, Banned=?, Karma=?, LastPk=?, DeleteTime=?, ReturnStat=?, lastLoginTime=now(), AinState=?, SurvivalGauge=?, BirthDay=?"
				+ ", Mark_Count=?, Age=?, col_y=?, col_m=?, col_l=?, col_h=?, level_q=?"
				+ ", TamEndTime=?, SpecialSize=?, FishingShopBuyTime_1=?, slot_number=?, elf_attrinit_count=?, hp_mp_growth=?";

		try (PreparedStatement pstm = con.prepareStatement(sql)) {
			int i = 0;
			pstm.setString(++i, pc.getAccountName());
			pstm.setInt(++i, pc.getId());
			pstm.setString(++i, pc.getName());
			pstm.setInt(++i, pc.getLevel());
			pstm.setInt(++i, pc.getHighLevel());
			pstm.setInt(++i, pc.getExp());
			pstm.setInt(++i, pc.getBaseMaxHp());
			int hp = pc.getCurrentHp();
			if (hp < 1) {
				hp = 1;
			}
			pstm.setInt(++i, hp);
			pstm.setInt(++i, pc.getBaseMaxMp());
			pstm.setInt(++i, pc.getCurrentMp());
			pstm.setInt(++i, pc.getAc());
			pstm.setInt(++i, pc.GetStatStr());
			pstm.setInt(++i, pc.GetOriginalStatStr());
			pstm.setInt(++i, pc.GetStatCon());
			pstm.setInt(++i, pc.GetOriginalStatCon());
			pstm.setInt(++i, pc.GetStatDex());
			pstm.setInt(++i, pc.GetOriginalStatDex());
			pstm.setInt(++i, pc.GetStatCha());
			pstm.setInt(++i, pc.GetOriginalStatCha());
			pstm.setInt(++i, pc.GetStatInt());
			pstm.setInt(++i, pc.GetOriginalStatInt());
			pstm.setInt(++i, pc.GetStatWis());
			pstm.setInt(++i, pc.GetOriginalStatWis());
			pstm.setInt(++i, pc.getCurrentWeapon());
			pstm.setInt(++i, pc.getClassId());
			pstm.setInt(++i, pc.get_sex());
			pstm.setInt(++i, pc.getType());
			pstm.setInt(++i, pc.getHeading());
			pstm.setInt(++i, pc.getX());
			pstm.setInt(++i, pc.getY());
			pstm.setInt(++i, pc.getMapId());
			pstm.setInt(++i, pc.get_food());
			pstm.setInt(++i, pc.getLawful());
			pstm.setString(++i, pc.getTitle());
			pstm.setInt(++i, pc.getClanid());
			pstm.setString(++i, pc.getClanname());
			pstm.setInt(++i, pc.getClanRank());
			pstm.setString(++i, pc.getClanMemberNotes());
			pstm.setInt(++i, pc.getBonusStats());
			pstm.setInt(++i, pc.getElixirStats());
			pstm.setInt(++i, pc.getElfAttr());
			pstm.setInt(++i, pc.get_PKcount());
			pstm.setInt(++i, pc.getExpRes());
			pstm.setInt(++i, pc.getPartnerId());
			pstm.setShort(++i, pc.getAccessLevel());
			pstm.setInt(++i, pc.getOnlineStatus());
			pstm.setInt(++i, pc.getHomeTownId());
			pstm.setInt(++i, pc.getContribution());
			pstm.setInt(++i, 0);
			pstm.setBoolean(++i, pc.isBanned());
			pstm.setInt(++i, pc.GetKarma());
			pstm.setTimestamp(++i, pc.getLastPk());
			pstm.setTimestamp(++i, pc.getDeleteTime());
			pstm.setInt(++i, pc.getReturnStat());
			pstm.setInt(++i, pc.getAinState());
			pstm.setInt(++i, pc.getSurvivalGauge());
			pstm.setInt(++i, pc.getBirthDay());
			pstm.setInt(++i, pc.getMark_count());
			pstm.setInt(++i, pc.getAge());

			pstm.setInt(++i, pc.getBcol_y());
			pstm.setInt(++i, pc.getBcol_m());
			pstm.setInt(++i, pc.getBcol_l());
			pstm.setInt(++i, pc.getBcol_h());
			pstm.setInt(++i, pc.getLevel_q());

			pstm.setTimestamp(++i, pc.getTamTime());
			pstm.setInt(++i, pc.get_SpecialSize());
			pstm.setString(++i, pc.getFishingShopBuyTime_1() == 0 ? null
					: new Timestamp(pc.getFishingShopBuyTime_1()).toString());
			pstm.setInt(++i, pc.getSlotNumber());
			pstm.setInt(++i, pc.getElfAttrInitCount());
            pstm.setString(++i, pc.encodeHpMpGrowth());

			pstm.execute();
			_log.config("created char data: " + pc.getName());
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "createCharacter error for: " + pc.getName(), e);
			throw e;
		}
	}

	public void DeleteChar(String accountName, String charName) throws Exception {
        final int characterId;
        try(Connection con=DatabaseFactory.getInstance().getConnection();PreparedStatement ps=con.prepareStatement(
                "SELECT objid FROM characters WHERE account_name=? AND char_name=?")) {
            ps.setString(1,accountName);ps.setString(2,charName);
            try(ResultSet rows=ps.executeQuery()) {
                if(!rows.next())throw new SQLException("Character missing for deletion");characterId=rows.getInt(1);
            }
        }
        DeleteChar(accountName, charName, characterId, false);
    }

    public boolean DeleteExpiredChar(String accountName, CAccount.CharacterInfo candidate) throws Exception {
        if (!candidate.expired() || candidate.objectId() <= 0 || !CAccount.IsStillExpired(accountName, candidate))
            return false;
        try {
            DeleteChar(accountName, candidate.name(), candidate.objectId(), true);
            return true;
        } catch (CTransaction.ReceiptRejectedException cancelled) {
            return false;
        }
    }

    private void DeleteChar(String accountName, String charName, int characterId, boolean expiredOnly) throws Exception {
        final CacheD cache = CacheD.getInstance();
        if(!cache.beginCharacterDelete(charName,characterId,30000L))
            throw new IllegalStateException("Character delete barrier incomplete: "+charName);
        final CUserKillDeathDB killDeath = CUserKillDeathDB.getLoadedInstance();
        boolean committed=false,uncertain=false;
        boolean killDeathFenced = false;
        try {
            if (killDeath != null) {
                if (!killDeath.beginDelete(characterId))
                    throw new IllegalStateException("Kill/death delete barrier incomplete: " + charName);
                killDeathFenced = true;
            }
            CTransaction.persistEconomy(GameRandom.receiptId(),
                    characterId,CacheD.accountOrderKey(accountName),
                    new CTransaction.Mutation[]{con->{
                CTransaction.requireTransactionalTables(con,
                    "characters","character_items","character_buddys","character_buff",
                    "character_config","character_quests","character_level_gifts","character_skills","passive_user_info",
                    "character_teleport","character_slot_items","board_auction");
                try(PreparedStatement ps=con.prepareStatement("SELECT objid,DeleteTime FROM characters WHERE account_name=? AND char_name=? FOR UPDATE")) {
                    ps.setString(1,accountName);ps.setString(2,charName);
                    try(ResultSet rows=ps.executeQuery()) {
                        if(!rows.next() || rows.getInt(1)!=characterId)throw new SQLException("Character changed during delete");
                        if (expiredOnly && !CAccount.IsExpired(rows.getTimestamp(2), System.currentTimeMillis()))
                            throw new CTransaction.ReceiptRejectedException("Character deletion was cancelled");
                    }
                }
                try(PreparedStatement ps=con.prepareStatement("SELECT house_id FROM board_auction "
                        +"WHERE bidder_id=? OR old_owner_id=? LIMIT 1 FOR UPDATE")) {
                    ps.setInt(1,characterId);ps.setInt(2,characterId);
                    try(ResultSet rows=ps.executeQuery()){if(rows.next())throw new SQLException("Character has an active auction");}
                }
                boolean creditTable;
                try(PreparedStatement ps=con.prepareStatement("SELECT ENGINE FROM information_schema.TABLES "
                        +"WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='character_pending_credits'")) {
                    try(ResultSet rows=ps.executeQuery()) {
                        creditTable=rows.next();
                        if(creditTable && !"InnoDB".equalsIgnoreCase(rows.getString(1)))throw new SQLException("Nontransactional credits");
                    }
                }
                if(creditTable)try(PreparedStatement ps=con.prepareStatement(
                        "SELECT credit_id FROM character_pending_credits WHERE char_id=? LIMIT 1 FOR UPDATE")) {
                    ps.setInt(1,characterId);
                    try(ResultSet rows=ps.executeQuery()){if(rows.next())throw new SQLException("Claim pending credits before deleting character");}
                }
                final boolean monsterBookTable;
                try (PreparedStatement ps = con.prepareStatement("SELECT ENGINE FROM information_schema.TABLES "
                        + "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='mbook_characterinfo'");
                     ResultSet rows = ps.executeQuery()) {
                    monsterBookTable = rows.next();
                    if (monsterBookTable && !"InnoDB".equalsIgnoreCase(rows.getString(1)))
                        throw new SQLException("Nontransactional Monster Book table");
                }
                if (monsterBookTable) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "DELETE FROM mbook_characterinfo WHERE character_id=?")) {
                        ps.setInt(1, characterId);
                        ps.executeUpdate();
                    }
                }
                CSkillAcquireStorage.deleteAll(con, characterId);
                CSkillAcquireStorage.deleteAllPassives(con, characterId);
                CUser.DeleteSlots(con, characterId);
                String[] queries = {
                        "DELETE FROM character_buddys WHERE char_id = ?",
                        "DELETE FROM character_buff WHERE char_obj_id = ?",
                        "DELETE FROM character_config WHERE object_id = ?",
                        "DELETE FROM character_items WHERE char_id = ?",
                        "DELETE FROM character_quests WHERE char_id = ?",
                        "DELETE FROM character_level_gifts WHERE char_id = ?",
                        "DELETE FROM character_teleport WHERE char_id = ?",
                        "DELETE FROM characters WHERE objid = ?"
                    };
                    for (String sql : queries) {
                        try (PreparedStatement ps = con.prepareStatement(sql)) {
                            ps.setInt(1, characterId);
                            ps.executeUpdate();
                        }
                    }

            }});
            committed=true;
        } catch(CTransaction.OutcomeUnknownException failure) {
            uncertain=true;throw failure;
        } finally {
            if (!uncertain) {
                try {
                    if (killDeathFenced) killDeath.finishDelete(characterId, committed);
                } finally {
                    cache.finishCharacterDelete(charName, characterId, committed);
                }
            }
        }
        synchronized (nameLock) {
            CCharName cn = names.ids.get(characterId);
            if (cn != null) names.remove(cn);
            nameRevision++;
        }
    }

    public static void writeKarmaReceipt(Connection con, int characterId, int karma) throws SQLException {
        try (PreparedStatement lock = con.prepareStatement("SELECT Karma FROM characters WHERE objid=? FOR UPDATE")) {
            lock.setInt(1, characterId);
            try (ResultSet row = lock.executeQuery()) {
                if (!row.next()) throw new SQLException("Karma receipt owner missing: " + characterId);
                if (row.getInt(1) == karma) return;
            }
        }
        try (PreparedStatement update = con.prepareStatement("UPDATE characters SET Karma=? WHERE objid=?")) {
            update.setInt(1, karma);
            update.setInt(2, characterId);
            if (update.executeUpdate() != 1) throw new SQLException("Karma receipt update failed: " + characterId);
        }
    }
}
