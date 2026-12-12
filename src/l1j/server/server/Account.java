package l1j.server.server;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.StringTokenizer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.tam.L1Tam;
import l1j.server.server.model.item.Card.CTransformCardDB;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.storage.CacheD;

public class Account {
	/** 계정오브젝트아이디 **/
	private int _id;
	/** 계정명 */
	private String _name;
	/** 접속자 IP주소 */
	private String _ip;
	/** 패스워드(암호화 됨) */
	private volatile String _password;
	/** 최근 접속일 */
	private Timestamp _lastActive;
	/** 최근 접속종료일 */
	public Timestamp _lastlogout;

	/** 엑세스 등급(GM인가?) */
	private int _accessLevel;
	/** 접속자 호스트명 */
	private String _host;
	/** 밴 유무(True == 금지) */
	private int _banned;
	/** 계정 유효 유무(True == 유효) */
	private boolean _isValid = false;
	/** 캐릭터 슬롯(태고의옥쇄) */
	private int _charslot;
	private boolean _is_changed_slot = false;
	/** 창고 비밀번호 */
	private volatile int _GamePassword;
	private volatile boolean gamePasswordChanging;
	/** 케릭비번 */
	private String _CharPassword;
	private byte[] _waitpacket = null;

	public int Shop_open_count;

	/** Buff_PC방 */
	public Timestamp _Buff_PC방;
	public volatile int tam_point;
	public Timestamp _lastQuit;

	private int _tam = 0;
	private int _tamStep = 0;

    private volatile int _blessOfAin;
	
    // Empty accounts allocate no card storage. Counts, not bits: synthesis needs spare copies.
    private int[] transformCards;

    public int getTransformCard(int cardId) {
        final int slot = CTransformCardDB.slot(cardId);
        return slot < 0 || transformCards == null ? 0 : transformCards[slot];
    }

    public int setTransformCard(int cardId, int count) {
        final int slot = CTransformCardDB.slot(cardId);
        if (slot < 0 || count < 0) throw new IllegalArgumentException("Invalid transform card: " + cardId);
        if (transformCards == null) {
            if (count == 0) return 0;
            transformCards = new int[CTransformCardDB.slotCount()];
        }
        transformCards[slot] = count;
        return count;
    }

	// 합성 선택 상태
	public int info_card_a;
	public int info_card_b;
	public int info_card_c;
	public int info_card_d;
	
	// 컬렉션
	public int info_col_y;
	public int info_col_m;
	public int info_col_l;
	public int info_col_h;
	// 컬렉션 메세지
	public int info_colme_y;
	public int info_colme_m;
	public int info_colme_l;
	public int info_colme_h;
	// 수호성
	public int tree_rain;
	public int tree_iceq;
	public int tree_fireq;
	public int tree_ices;
	public int tree_final;
	public int tree_cri;
	public int tree_select;
	public int tree_select2;
	public int tree_select3;
	public int tree_crim1;
	public int tree_crim2;
	public int tree_ecil1;
	public int tree_ecil2;
	public int tree_ecil3;
	// 던전 초기화 일자 (레거시 컬럼명 유지)
	public int hero21;

	// 추가 수호성
	public int tree_select4;
	public int tree_atun1;
	public int tree_atun2;
	public int tree_atun3;
	
	private String _phone;
	private long _btnTimeHome;
	private long _btnTimePc;
	private Timestamp _raidBuff;
	
	/** 메세지 로그용 */
	private static final Logger _log = Logger.getLogger(Account.class.getName());

	public Account() {
	}


	public static String checkIP(String name) {
		String n = null;
		String sql = "SELECT ip FROM accounts WHERE login=? LIMIT 1";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, name);
			try (ResultSet rs = pstm.executeQuery()) {
				if (rs.next()) {
					n = rs.getString("ip");
				}
			}
		} catch (Exception e) {
			_log.log(Level.SEVERE, "checkIP error", e);
		}
		return n;
	}

	public static Account create(final String name, final String rawPassword, final String ip, final String host) {
        if (!CacheD.getInstance().flushAccount(name, 30000L)) {
            throw new IllegalStateException("CacheD account flush timed out before create: " + name);
        }
		Calendar cal = Calendar.getInstance();
		String 오전오후 = (cal.get(Calendar.AM_PM) == 0) ? "오전" : "오후";
		
		String sql = "INSERT INTO accounts SET login=?, password=?, lastactive=?, access_level=?, ip=?, host=?, banned=?, charslot=?, gamepassword=?, last_log_out=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			Account account = new Account();
			account._name = name;
			account._password = rawPassword;
			account._ip = ip;
			account._host = host;
			account._banned = 0;
			account._lastActive = new Timestamp(System.currentTimeMillis());
			account._lastlogout = new Timestamp(System.currentTimeMillis());

			pstm.setString(1, account._name);
			pstm.setString(2, account._password);
			pstm.setTimestamp(3, account._lastActive);
			pstm.setInt(4, 0);
			pstm.setString(5, account._ip);
			pstm.setString(6, account._host);
			pstm.setInt(7, account._banned);
			pstm.setInt(8, Config.Characters_CharSlot);
			pstm.setInt(9, 0);
			pstm.setTimestamp(10, account._lastlogout);
			if (pstm.executeUpdate() != 1) {
                throw new SQLException("Account creation affected no row: " + name);
            }
			
			System.out.println("계정생성:【" + name + "】 / IP:【" + ip + "】 / 시간:【" + 오전오후 + " " + cal.get(Calendar.HOUR) + "시" + cal.get(Calendar.MINUTE) + "분】");
			return account;
		} catch (Exception e) {
            // A rejected or uncertain INSERT must not fall through to a
            // second account lookup as if registration succeeded.
            throw new IllegalStateException("Account create failed: " + name, e);
        }
	}

	public static Account load(final String name) {
        if (!CacheD.getInstance().flushAccount(name, 30000L)) {
            throw new IllegalStateException("CacheD account flush timed out before load: " + name);
        }
		Account account = null;
		String sql = "SELECT a.*, c.card_id AS registered_card_id, c.card_count AS registered_card_count "
                + "FROM accounts a LEFT JOIN account_transform_card c ON c.login=a.login WHERE a.login=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			
			pstm.setString(1, name);
			try (ResultSet rs = pstm.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				account = new Account();
				account._id = rs.getInt("id");
				account._name = rs.getString("login");
				account._password = rs.getString("password");
				account._lastActive = rs.getTimestamp("lastactive");
				account._accessLevel = rs.getInt("access_level");
				account._host = rs.getString("host");
				account._ip = rs.getString("ip");
				account._banned = rs.getInt("banned");
				account._charslot = rs.getInt("charslot");
				account._GamePassword = rs.getInt("gamepassword");
				account._phone = rs.getString("phone");
				account.tam_point = rs.getInt("Tam_Point");
				account._Buff_PC방 = rs.getTimestamp("BUFF_PCROOM_Time");
				account._CharPassword = rs.getString("CharPassword");
				account.Shop_open_count = rs.getInt("Shop_open_count");
				account.setDragonRaid(rs.getTimestamp("raid_buff"));
				account._blessOfAin = rs.getInt("bless_of_ain");
				account._lastlogout = rs.getTimestamp("last_log_out");


				account.info_card_a = rs.getInt("info_card_a");
				account.info_card_b = rs.getInt("info_card_b");
				account.info_card_c = rs.getInt("info_card_c");
				account.info_card_d = rs.getInt("info_card_d");

				account.info_col_y = rs.getInt("info_col_y");
				account.info_col_m = rs.getInt("info_col_m");
				account.info_col_l = rs.getInt("info_col_l");
				account.info_col_h = rs.getInt("info_col_h");
				account.info_colme_y = rs.getInt("info_colme_y");
				account.info_colme_m = rs.getInt("info_colme_m");
				account.info_colme_l = rs.getInt("info_colme_l");
				account.info_colme_h = rs.getInt("info_colme_h");

				account.tree_rain = rs.getInt("tree_rain");
				account.tree_iceq = rs.getInt("tree_iceq");
				account.tree_fireq = rs.getInt("tree_fireq");
				account.tree_ices = rs.getInt("tree_ices");
				account.tree_final = rs.getInt("tree_final");
				account.tree_cri = rs.getInt("tree_cri");
				account.tree_select = rs.getInt("tree_select");
				account.tree_select2 = rs.getInt("tree_select2");
				account.tree_select3 = rs.getInt("tree_select3");
				account.tree_select4 = rs.getInt("tree_select4");
				account.tree_crim1 = rs.getInt("tree_crim1");
				account.tree_crim2 = rs.getInt("tree_crim2");
				account.tree_ecil1 = rs.getInt("tree_ecil1");
				account.tree_ecil2 = rs.getInt("tree_ecil2");
				account.tree_ecil3 = rs.getInt("tree_ecil3");
				account.tree_atun1 = rs.getInt("tree_atun1");
				account.tree_atun2 = rs.getInt("tree_atun2");
				account.tree_atun3 = rs.getInt("tree_atun3");

				account.hero21 = rs.getInt("hero21");


                do {
                    final int cardId = rs.getInt("registered_card_id");
                    if (rs.wasNull()) continue;
                    final int copies = rs.getInt("registered_card_count");
                    if (rs.wasNull() || copies <= 0 || CTransformCardDB.slot(cardId) < 0
                            || account.getTransformCard(cardId) != 0)
                        throw new SQLException("Invalid persisted transform card: " + cardId);
                    account.setTransformCard(cardId, copies);
                } while (rs.next());
                _log.fine("account exists");
			}
		} catch (SQLException e) {
            // Only a successful SELECT with no row means the account is absent.
            // Never interpret a DB outage or a partial row decode as a missing
            // account: auto-registration may otherwise run against stale state.
            throw new IllegalStateException("Account load failed: " + name, e);
		}
		return account;
	}

	private void executeUpdate(String sql, Object... params) {
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			for (int i = 0; i < params.length; i++) {
				pstm.setObject(i + 1, params[i]);
			}
			pstm.setString(params.length + 1, _name);
			pstm.executeUpdate();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "Account executeUpdate error [SQL: " + sql + "]", e);
		}
	}

	public static void updateLastActive(final Account account, String ip) {
		final long now = System.currentTimeMillis();
		CacheD.getInstance().saveLastActive(account.getName(), account.getAccountId(), now, ip);
		account._lastActive = new Timestamp(now);
		account._ip = ip;
	}

	public int countCharacters() {
		int result = 0;
		String sql = "SELECT count(*) as cnt FROM characters WHERE account_name=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, _name);
			try (ResultSet rs = pstm.executeQuery()) {
				if (rs.next()) {
					result = rs.getInt("cnt");
				}
			}
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "countCharacters error", e);
		}
		return result;
	}


	public static void resetShopOpenCount() {
		String sql = "UPDATE accounts SET Shop_open_count=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, 0);
			pstm.executeUpdate();
		} catch (Exception e) {
			_log.log(Level.SEVERE, "resetShopOpenCount error", e);
		}
	}


	public static void ban(final String account, int reason) {
		String sql = "UPDATE accounts SET banned=? WHERE login=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, reason);
			pstm.setString(2, account);
			pstm.execute();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "ban error", e);
		}
	}

	public boolean validatePassword(String accountName, final String rawPassword) {
		_isValid = false;
		if (_password == null || rawPassword == null) return false;
		try {
			_isValid = _password.equals(rawPassword)
					|| checkPassword(accountName, _password, rawPassword);
			return _isValid;
		} catch (Exception e) {
			_log.log(Level.SEVERE, "validatePassword error", e);
		}
		return false;
	}

	public static void updatePhone(final Account account) {
		String sql = "UPDATE accounts SET phone=? WHERE login=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, account.getphone());
			pstm.setString(2, account.getName());
			pstm.execute();
			account._phone = account.getphone();
		} catch (Exception e) {
			_log.log(Level.SEVERE, "accounts updatePhone 에러발생", e);
		}
	}

	public boolean isValid() {
		return _isValid;
	}
	
	public void setValid(boolean is_valid) {
		_isValid = is_valid;
	}

	public boolean isGameMaster() {
		return 0 < _accessLevel;
	}

	public String getName() { return _name; }
	public void setName(String name) { _name = name; }
	public String get_Password() { return _password; }
	public void setPassword(String password) { _password = password; }
	public Timestamp getBuff_PC방() { return _Buff_PC방; }
	public void setBuff_PC방(Timestamp ts) { _Buff_PC방 = ts; }
	public String getCPW() { return _CharPassword; }
	public void setCPW(String s) { _CharPassword = s; }
	public byte[] getwaitpacket() { return _waitpacket; }
	public void setwaitpacket(byte[] s) { _waitpacket = s; }
	public void setIp(String ip) { _ip = ip; }
	public String getIp() { return _ip; }
	public Timestamp getLastActive() { return _lastActive; }
	public void setLastActive(Timestamp ts) { _lastActive = ts; }
	public long getButtonTimeHome() { return _btnTimeHome; }
	public void setButtonTimeHome(long i) { _btnTimeHome = i; }
	public long getButtonTimePc() { return _btnTimePc; }
	public void setButtonTimePc(long i) { _btnTimePc = i; }
	public int getAccessLevel() { return _accessLevel; }
	public void setAccessLevel(int accessLevel) { _accessLevel = accessLevel; }
	public String getHost() { return _host; }
	public void setHost(String host) { _host = host; }
	public int getBannedCode() { return _banned; }
	public void setBannedCode(int banned) { _banned = banned; }
	public int getCharSlot() { return _charslot; }
	public void setCharSlot(int charSlot) { _charslot = charSlot; }
	public void is_changed_slot(boolean is_changed) { _is_changed_slot = is_changed; }
	public boolean is_changed_slot() { return _is_changed_slot; }
	public String getphone() { return _phone; }
	public void setphone(String s) { _phone = s; }

	public void UpdateCharPassword(String pwd) {
		executeUpdate("UPDATE accounts SET CharPassword=? WHERE login=?", pwd);
	}

	public void setCharSlot(CUserSocket client, int i) {
		String sql = "UPDATE accounts SET charslot=? WHERE login = ?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, i);
			pstm.setString(2, client.getAccount().getName());
			pstm.execute();
			client.getAccount()._charslot = i;
		} catch (Exception e) {
			_log.log(Level.SEVERE, "setCharSlot error", e);
		}
	}

	public static boolean checkLoginIP(String ip) {
		int num = 0;
		String sql = "SELECT count(ip) as cnt FROM accounts WHERE ip=? ";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, ip);
			try (ResultSet rs = pstm.executeQuery()) {
				if (rs.next()) {
					num = rs.getInt("cnt");
				}
			}
			return num >= CIOConfig.NETWORK_ADDRESS2ACCOUNT;
		} catch (Exception e) {
			_log.log(Level.SEVERE, "checkLoginIP error", e);
		}
		return false;
	}

	public static boolean checkPassword(String accountName, String stored, String rawPassword) {
		if (stored == null || rawPassword == null) return false;
		if (stored.equals(rawPassword)) return true;
		String sql = "SELECT password(?) as pwd ";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, rawPassword);
			try (ResultSet rs = pstm.executeQuery()) {
				return rs.next() && stored.equals(rs.getString("pwd"));
			}
		} catch (Exception e) {
			_log.log(Level.SEVERE, "checkPassword error", e);
		}
		return false;
	}

	public static boolean checkLoginBanIP(String ip) {
		int num = 0;
		String sql = "SELECT count(ip) as cnt FROM ban_ip WHERE ip=?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setString(1, ip);
			try (ResultSet rs = pstm.executeQuery()) {
				if (rs.next()) {
					num = rs.getInt("cnt");
				}
			}
			return num >= 1;
		} catch (Exception e) {
			_log.log(Level.SEVERE, "checkLoginBanIP error", e);
		}
		return false;
	}

	public void update피씨방() {
		executeUpdate("UPDATE accounts SET BUFF_PCROOM_Time=? WHERE login = ?", _Buff_PC방);
	}

    public boolean requestGamePassword(CUserSocket client, L1PcInstance pc, int expected, int password) {
        final int session = pc.getSessionStamp();
        if (!pc.isItemTransferSession(client, session) || client.getAccount() != this) return false;
        synchronized (this) {
            if (gamePasswordChanging || _GamePassword != expected) return false;
            if (password == expected) return true;
            gamePasswordChanging = true;
        }
        try {
            CacheD.getInstance().submitDbJobOrdered(_name,
                    () -> persistGamePassword(client, pc, session, expected, password));
            return true;
        } catch (RuntimeException failure) {
            gamePasswordChanging = false;
            return false;
        }
    }

    private void persistGamePassword(CUserSocket client, L1PcInstance pc, int session, int expected, int password) {
        boolean committed = false;
        boolean requiresReload = false;
        try {
            if (!pc.isItemTransferSession(client, session) || client.getAccount() != this) return;
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(
                         "UPDATE accounts SET gamepassword=? WHERE login=? AND COALESCE(gamepassword,0)=?")) {
                ps.setInt(1, password);
                ps.setString(2, _name);
                ps.setInt(3, expected);
                // Until the affected-row result arrives the old password cannot be trusted.
                requiresReload = true;
                if (ps.executeUpdate() == 1) {
                    _GamePassword = password;
                    committed = true;
                    requiresReload = false;
                }
            } catch (SQLException | RuntimeException failure) {
                _log.warning("Warehouse password update failed: " + failure.getClass().getSimpleName());
            }
            if (requiresReload && client.getAccount() == this && client.isConnected()) {
                client.close();
            } else if (!committed) {
                CIOThreadCallback.getInstance().completeSession(client, () -> {
                    if (pc.isItemTransferSession(client, session) && client.getAccount() == this)
                        SC_SystemMessage.send(pc, "창고 비밀번호 변경에 실패했습니다.");
                });
            }
        } finally {
            gamePasswordChanging = false;
        }
    }

	// --- 통합 헬퍼로 간소화된 update 메서드들  ---

	public void updatecardpu() { executeUpdate("UPDATE accounts SET info_card_a=?, info_card_b=?, info_card_c=? WHERE login = ?", info_card_a, info_card_b, info_card_c); }

	public void updateTree() { executeUpdate("UPDATE accounts SET tree_rain=?, tree_iceq=?, tree_fireq=?, tree_ices=?, tree_final=?, tree_cri=?, tree_select=?, tree_select2=?, tree_select3=?, tree_crim1=?, tree_crim2=?, tree_ecil1=?, tree_ecil2=?, tree_ecil3=? WHERE login = ?", tree_rain, tree_iceq, tree_fireq, tree_ices, tree_final, tree_cri, tree_select, tree_select2, tree_select3, tree_crim1, tree_crim2, tree_ecil1, tree_ecil2, tree_ecil3); }
	public void updateTree2() { executeUpdate("UPDATE accounts SET tree_select4=?, tree_atun1=?, tree_atun2=?, tree_atun3=? WHERE login = ?", tree_select4, tree_atun1, tree_atun2, tree_atun3); }
	public void updateCollection() { executeUpdate("UPDATE accounts SET info_col_y=?, info_col_m=?, info_col_l=?, info_col_h=?, info_colme_y=?, info_colme_m=?, info_colme_l=?, info_colme_h=? WHERE login = ?", info_col_y, info_col_m, info_col_l, info_col_h, info_colme_y, info_colme_m, info_colme_l, info_colme_h); }

    public void updateHero21(int characterId, int value) {
        final String login = _name;
        CacheD.getInstance().submitDbJobRetryOrdered(characterId, CacheD.accountOrderKey(login), () -> {
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement update = con.prepareStatement("UPDATE accounts SET hero21=? WHERE login=?")) {
                update.setInt(1, value);
                update.setString(2, login);
                update.executeUpdate();
            } catch (SQLException failure) {
                throw new IllegalStateException("Dungeon reset marker save failed: " + login, failure);
            }
        });
        hero21 = value;
    }

    private transient volatile L1Tam _tamHandler;

    public L1Tam getTamHandler() {
        L1Tam handler = _tamHandler;
        if (handler != null) return handler;
        synchronized (this) {
            handler = _tamHandler;
            if (handler == null) {
                handler = new L1Tam(this);
                _tamHandler = handler;
            }
        }
        return handler;
    }

	public void tamUpdate(final Account account) {
		getTamHandler().lessTimeUpdate();
	}

	public void updateTam() {
		getTamHandler().updateTamPoint();
	}
	
	public int getTamActiveCountForTimer() {
		return getTamHandler().getActiveCountForTimer();
	}

	public int getTamActiveCountCached() {
		return getTamHandler().getActiveCountAndRefreshCached();
	}

	public long getTamRemainTimeMsCached() {
		return getTamHandler().getRemainTimeMsCached();
	}
	
	public void invalidateTamCache() {
		L1Tam h = _tamHandler;
		if (h != null) h.invalidateCache();
	}

    // A receipt-backed TAM award spans a DB COMMIT and the CIO owner replay.
    // Suppress snapshot flushes in this interval: the account DB balance may
    // already include the award before its in-memory callback has run.
    private transient boolean tamAwardPending;
    private transient long nextTimedTamRewardNs;
    private transient boolean timedTamRewardArmed;

    /** Account-scoped payout: one admission, one balance change, one deadline. */
    public synchronized boolean AddTimedTamPoint(int amount, long nowNs, long intervalNs) {
        if (amount <= 0 || intervalNs <= 0L || getName() == null) return false;
        if (!timedTamRewardArmed) {
            timedTamRewardArmed = true;
            nextTimedTamRewardNs = nowNs + intervalNs;
            return false;
        }
        if (nowNs - nextTimedTamRewardNs < 0L || tamAwardPending
                || tam_point < 0 || amount > Integer.MAX_VALUE - tam_point) return false;
        final int next = tam_point + amount;
        // A rejection leaves both the balance and due deadline untouched.
        getTamHandler().SaveTimedReward(next);
        tam_point = next;
        nextTimedTamRewardNs = nowNs + intervalNs;
        return true;
    }

    public synchronized boolean tryBeginTamAward() {
        if (tamAwardPending || tam_point < 0 || tam_point > Integer.MAX_VALUE - 100000) return false;
        tamAwardPending = true;
        return true;
    }

    public synchronized void endTamAward() {
        tamAwardPending = false;
    }

    public synchronized boolean isTamAwardPending() {
        return tamAwardPending;
    }

	public int getTamPoint() { return tam_point; }
	public synchronized int setTamPoint(int tampoint) { return tam_point = tampoint; }
	public synchronized int addTamPoint(int tampoint) { return tam_point += tampoint; }
	
	public int getInfo_kir_poly() { return getTransformCard(301); }
	public int setInfo_kir_poly(int kir_poly) { return setTransformCard(301, kir_poly); }
	public int getInfo_drag_poly() { return getTransformCard(207); }
	public int setInfo_drag_poly(int drag_poly) { return setTransformCard(207, drag_poly); }
	
	// 합성
	public int getInfo_card_a() { return info_card_a; }
	public int setInfo_card_a(int card_a) { return info_card_a = card_a; }
	public int getInfo_card_b() { return info_card_b; }
	public int setInfo_card_b(int card_b) { return info_card_b = card_b; }
	public int getInfo_card_c() { return info_card_c; }
	public int setInfo_card_c(int card_c) { return info_card_c = card_c; }
	public int getInfo_card_d() { return info_card_d; }
	public int setInfo_card_d(int card_d) { return info_card_d = card_d; }
	
	// 영웅
	public int getInfo_heaven_poly() { return getTransformCard(1); }
	public int setInfo_heaven_poly(int heaven_poly) { return setTransformCard(1, heaven_poly); }
	public int getInfo_val_poly() { return getTransformCard(19); }
	public int setInfo_val_poly(int val_poly) { return setTransformCard(19, val_poly); }
	public int getInfo_larry_poly() { return getTransformCard(20); }
	public int setInfo_larry_poly(int larry_poly) { return setTransformCard(20, larry_poly); }
	public int getInfo_gunter_poly() { return getTransformCard(21); }
	public int setInfo_gunter_poly(int gunter_poly) { return setTransformCard(21, gunter_poly); }
	public int getInfo_depor_poly() { return getTransformCard(22); }
	public int setInfo_depor_poly(int depor_poly) { return setTransformCard(22, depor_poly); }
	public int getInfo_deathred_poly() { return getTransformCard(23); }
	public int setInfo_deathred_poly(int deathred_poly) { return setTransformCard(23, deathred_poly); }
	public int getInfo_ecil_poly() { return getTransformCard(24); }
	public int setInfo_ecil_poly(int ecil_poly) { return setTransformCard(24, ecil_poly); }
	public int getInfo_assm_poly() { return getTransformCard(11); }
	public int setInfo_assm_poly(int assm_poly) { return setTransformCard(11, assm_poly); }
	public int getInfo_kerep_poly() { return getTransformCard(35); }
	public int setInfo_kerep_poly(int kerep_poly) { return setTransformCard(35, kerep_poly); }
	public int getInfo_jowo_poly() { return getTransformCard(36); }
	public int setInfo_jowo_poly(int jowo_poly) { return setTransformCard(36, jowo_poly); }
	public int getInfo_unik_poly() { return getTransformCard(14); }
	public int setInfo_unik_poly(int unik_poly) { return setTransformCard(14, unik_poly); }
	public int getInfo_unim_poly() { return getTransformCard(17); }
	public int setInfo_unim_poly(int unim_poly) { return setTransformCard(17, unim_poly); }
	public int getInfo_unir_poly() { return getTransformCard(16); }
	public int setInfo_unir_poly(int unir_poly) { return setTransformCard(16, unir_poly); }
	public int getInfo_yozil_poly() { return getTransformCard(28); }
	public int setInfo_yozil_poly(int yozil_poly) { return setTransformCard(28, yozil_poly); }
	public int getInfo_owen_poly() { return getTransformCard(29); }
	public int setInfo_owen_poly(int owen_poly) { return setTransformCard(29, owen_poly); }
	public int getInfo_helv_poly() { return getTransformCard(30); }
	public int setInfo_helv_poly(int helv_poly) { return setTransformCard(30, helv_poly); }
	
	// 신규 추가 영웅 / 전설 / 신화
	public int gethero01() { return getTransformCard(2); } public int sethero01(int h01) { return setTransformCard(2, h01); }
	public int gethero02() { return getTransformCard(3); } public int sethero02(int h02) { return setTransformCard(3, h02); }
	public int gethero03() { return getTransformCard(4); } public int sethero03(int h03) { return setTransformCard(4, h03); }
	public int gethero04() { return getTransformCard(5); } public int sethero04(int h04) { return setTransformCard(5, h04); }
	public int gethero05() { return getTransformCard(8); } public int sethero05(int h05) { return setTransformCard(8, h05); }
	public int gethero06() { return getTransformCard(9); } public int sethero06(int h06) { return setTransformCard(9, h06); }
	public int gethero07() { return getTransformCard(10); } public int sethero07(int h07) { return setTransformCard(10, h07); }
	public int gethero08() { return getTransformCard(12); } public int sethero08(int h08) { return setTransformCard(12, h08); }
	public int gethero09() { return getTransformCard(13); } public int sethero09(int h09) { return setTransformCard(13, h09); }
	public int gethero10() { return getTransformCard(15); } public int sethero10(int h10) { return setTransformCard(15, h10); }
	public int gethero11() { return getTransformCard(18); } public int sethero11(int h11) { return setTransformCard(18, h11); }
	public int gethero12() { return getTransformCard(25); } public int sethero12(int h12) { return setTransformCard(25, h12); }
	public int gethero13() { return getTransformCard(6); } public int sethero13(int h13) { return setTransformCard(6, h13); }
	public int gethero14() { return getTransformCard(7); } public int sethero14(int h14) { return setTransformCard(7, h14); }
	public int gethero15() { return getTransformCard(26); } public int sethero15(int h15) { return setTransformCard(26, h15); }
	public int gethero16() { return getTransformCard(27); } public int sethero16(int h16) { return setTransformCard(27, h16); }
	public int gethero17() { return getTransformCard(31); } public int sethero17(int h17) { return setTransformCard(31, h17); }
	public int gethero18() { return getTransformCard(32); } public int sethero18(int h18) { return setTransformCard(32, h18); }
	public int gethero19() { return getTransformCard(33); } public int sethero19(int h19) { return setTransformCard(33, h19); }
	public int gethero20() { return getTransformCard(34); } public int sethero20(int h20) { return setTransformCard(34, h20); }
	public int gethero21() { return hero21; } public int sethero21(int h21) { return hero21 = h21; }
	
	public int getlegend01() { return getTransformCard(110); }
	public int setlegend01(int l01) { return setTransformCard(110, l01); }
	public int getlegend02() { return getTransformCard(112); } public int setlegend02(int l02) { return setTransformCard(112, l02); }
	public int getlegend03() { return getTransformCard(113); } public int setlegend03(int l03) { return setTransformCard(113, l03); }
	public int getlegend04() { return getTransformCard(114); } public int setlegend04(int l04) { return setTransformCard(114, l04); }
	public int getlegend05() { return getTransformCard(115); } public int setlegend05(int l05) { return setTransformCard(115, l05); }
	public int getlegend06() { return getTransformCard(116); } public int setlegend06(int l06) { return setTransformCard(116, l06); }
	public int getlegend07() { return getTransformCard(117); } public int setlegend07(int l07) { return setTransformCard(117, l07); }
	public int getlegend08() { return getTransformCard(118); } public int setlegend08(int l08) { return setTransformCard(118, l08); }
	public int getlegend09() { return getTransformCard(119); } public int setlegend09(int l09) { return setTransformCard(119, l09); }
	public int getlegend10() { return getTransformCard(120); } public int setlegend10(int l10) { return setTransformCard(120, l10); }
	public int getlegend11() { return getTransformCard(121); } public int setlegend11(int l11) { return setTransformCard(121, l11); }
	public int getlegend12() { return getTransformCard(111); } public int setlegend12(int l12) { return setTransformCard(111, l12); }
	public int getlegend13() { return getTransformCard(122); } public int setlegend13(int l13) { return setTransformCard(122, l13); }
	public int getlegend14() { return getTransformCard(123); } public int setlegend14(int l14) { return setTransformCard(123, l14); }
	public int getlegend15() { return getTransformCard(124); } public int setlegend15(int v) { return setTransformCard(124, v); }
	public int getlegend16() { return getTransformCard(125); } public int setlegend16(int v) { return setTransformCard(125, v); }
	public int getlegend17() { return getTransformCard(126); } public int setlegend17(int v) { return setTransformCard(126, v); }
	public int getlegend18() { return getTransformCard(127); } public int setlegend18(int v) { return setTransformCard(127, v); }
	public int getlegend19() { return getTransformCard(128); } public int setlegend19(int v) { return setTransformCard(128, v); }
	public int getlegend20() { return getTransformCard(129); } public int setlegend20(int v) { return setTransformCard(129, v); }
	public int getlegend21() { return getTransformCard(130); } public int setlegend21(int v) { return setTransformCard(130, v); }
	public int getlegend22() { return getTransformCard(131); } public int setlegend22(int v) { return setTransformCard(131, v); }
	public int getlegend23() { return getTransformCard(132); } public int setlegend23(int v) { return setTransformCard(132, v); }
	public int getlegend24() { return getTransformCard(133); } public int setlegend24(int v) { return setTransformCard(133, v); }
	public int getlegend25() { return getTransformCard(134); } public int setlegend25(int v) { return setTransformCard(134, v); }
	
	public int getmyth01() { return getTransformCard(211); } public int setmyth01(int m1) { return setTransformCard(211, m1); }
	public int getmyth02() { return getTransformCard(212); } public int setmyth02(int m2) { return setTransformCard(212, m2); }
	
	// 추가 수호성
	public int getTree_select4() { return tree_select4; } public int setTree_select4(int i) { return tree_select4 = i; }
	public int getTree_atun1() { return tree_atun1; } public int setTree_atun1(int i) { return tree_atun1 = i; }
	public int getTree_atun2() { return tree_atun2; } public int setTree_atun2(int i) { return tree_atun2 = i; }
	public int getTree_atun3() { return tree_atun3; } public int setTree_atun3(int i) { return tree_atun3 = i; }
	
	// 컬렉션
	public int getInfo_col_y() { return info_col_y; } public int setInfo_col_y(int col_y) { return info_col_y = col_y; }
	public int getInfo_col_m() { return info_col_m; } public int setInfo_col_m(int col_m) { return info_col_m = col_m; }
	public int getInfo_col_l() { return info_col_l; } public int setInfo_col_l(int col_l) { return info_col_l = col_l; }
	public int getInfo_col_h() { return info_col_h; } public int setInfo_col_h(int col_h) { return info_col_h = col_h; }
	
	// 컬렉션 메세지
	public int getInfo_colme_y() { return info_colme_y; } public int setInfo_colme_y(int colme_y) { return info_colme_y = colme_y; }
	public int getInfo_colme_m() { return info_colme_m; } public int setInfo_colme_m(int colme_m) { return info_colme_m = colme_m; }
	public int getInfo_colme_l() { return info_colme_l; } public int setInfo_colme_l(int colme_l) { return info_colme_l = colme_l; }
	public int getInfo_colme_h() { return info_colme_h; } public int setInfo_colme_h(int colme_h) { return info_colme_h = colme_h; }
	
	// 수호성
	public int getTree_rain() { return tree_rain; } public int setTree_rain(int t_rain) { return tree_rain = t_rain; }
	public int getTree_iceq() { return tree_iceq; } public int setTree_iceq(int t_iceq) { return tree_iceq = t_iceq; }
	public int getTree_fireq() { return tree_fireq; } public int setTree_fireq(int t_fireq) { return tree_fireq = t_fireq; }
	public int getTree_ices() { return tree_ices; } public int setTree_ices(int t_ices) { return tree_ices = t_ices; }
	public int getTree_final() { return tree_final; } public int setTree_final(int t_final) { return tree_final = t_final; }
	public int getTree_cri() { return tree_cri; } public int setTree_cri(int t_cri) { return tree_cri = t_cri; }
	public int getTree_select() { return tree_select; } public int setTree_select(int t_select) { return tree_select = t_select; }
	public int getTree_select2() { return tree_select2; } public int setTree_select2(int t_select2) { return tree_select2 = t_select2; }
	public int getTree_select3() { return tree_select3; } public int setTree_select3(int t_select3) { return tree_select3 = t_select3; }
	public int getTree_crim1() { return tree_crim1; } public int setTree_crim1(int t_crim1) { return tree_crim1 = t_crim1; }
	public int getTree_crim2() { return tree_crim2; } public int setTree_crim2(int t_crim2) { return tree_crim2 = t_crim2; }
	public int getTree_ecil1() { return tree_ecil1; } public int setTree_ecil1(int t_ecil1) { return tree_ecil1 = t_ecil1; }
	public int getTree_ecil2() { return tree_ecil2; } public int setTree_ecil2(int t_ecil2) { return tree_ecil2 = t_ecil2; }
	public int getTree_ecil3() { return tree_ecil3; } public int setTree_ecil3(int t_ecil3) { return tree_ecil3 = t_ecil3; }
	
	public int getInfo_class_poly() { return getTransformCard(201); } public int setInfo_class_poly(int class_poly) { return setTransformCard(201, class_poly); }
	public int getInfo_ds_poly() { return getTransformCard(101); } public int setInfo_ds_poly(int ds_poly) { return setTransformCard(101, ds_poly); }
	public int getInfo_dru_poly() { return getTransformCard(102); } public int setInfo_dru_poly(int dru_poly) { return setTransformCard(102, dru_poly); }
	public int getInfo_ga_poly() { return getTransformCard(103); } public int setInfo_ga_poly(int ga_poly) { return setTransformCard(103, ga_poly); }
	public int getInfo_ger_poly() { return getTransformCard(104); } public int setInfo_ger_poly(int ger_poly) { return setTransformCard(104, ger_poly); }
	public int getInfo_dev_poly() { return getTransformCard(105); } public int setInfo_dev_poly(int dev_poly) { return setTransformCard(105, dev_poly); }
	public int getInfo_pen_poly() { return getTransformCard(106); } public int setInfo_pen_poly(int pen_poly) { return setTransformCard(106, pen_poly); }
	public int getInfo_atun_poly() { return getTransformCard(107); } public int setInfo_atun_poly(int atun_poly) { return setTransformCard(107, atun_poly); }
	public int getInfo_moon_poly() { return getTransformCard(108); } public int setInfo_moon_poly(int moon_poly) { return setTransformCard(108, moon_poly); }
	public int getInfo_mar_poly() { return getTransformCard(109); } public int setInfo_mar_poly(int mar_poly) { return setTransformCard(109, mar_poly); }
	public int getInfo_dsn_poly() { return getTransformCard(209); } public int setInfo_dsn_poly(int dsn_poly) { return setTransformCard(209, dsn_poly); }
	public int getInfo_bapo_poly() { return getTransformCard(210); } public int setInfo_bapo_poly(int bapo_poly) { return setTransformCard(210, bapo_poly); }
	public int getInfo_ki_poly() { return getTransformCard(202); } public int setInfo_ki_poly(int ki_poly) { return setTransformCard(202, ki_poly); }
	public int getInfo_el_poly() { return getTransformCard(203); } public int setInfo_el_poly(int el_poly) { return setTransformCard(203, el_poly); }
	public int getInfo_wi_poly() { return getTransformCard(204); } public int setInfo_wi_poly(int wi_poly) { return setTransformCard(204, wi_poly); }
	public int getInfo_da_poly() { return getTransformCard(205); } public int setInfo_da_poly(int da_poly) { return setTransformCard(205, da_poly); }
	public int getInfo_wa_poly() { return getTransformCard(206); } public int setInfo_wa_poly(int wa_poly) { return setTransformCard(206, wa_poly); }
	public int getInfo_il_poly() { return getTransformCard(208); } public int setInfo_il_poly(int il_poly) { return setTransformCard(208, il_poly); }

	public int getGamePassword() { return _GamePassword; }
	public void setGamePassword(int gamePassword) { _GamePassword = gamePassword; }
    public boolean isGamePasswordChanging() { return gamePasswordChanging; }

	public Timestamp getDragonRaid() { return _raidBuff; }
	public void setDragonRaid(Timestamp ts) { _raidBuff = ts; }

	public int getBlessOfAin() { return this._blessOfAin; }
    public synchronized void setBlessOfAin(int i) {
        replaceBlessOfAin(i);
    }

    private void replaceBlessOfAin(long value) {
        final int next = (int) Math.max(0L, Math.min(50000000L, value));
        if (next != _blessOfAin) {
            _blessOfAin = next;
            updateBlessOfAin();
        }
    }

    /** Existing internal units, not a new historical XP-per-percent constant. */
    public synchronized int recoverBlessOfAin(long units, int ceiling) {
        final int limit = Math.max(0, Math.min(50000000, ceiling));
        if (units > 0 && _blessOfAin < limit) {
            final long room = (long) limit - _blessOfAin;
            replaceBlessOfAin(units >= room ? limit : (long) _blessOfAin + units);
        }
        return _blessOfAin;
    }

    public synchronized void addBlessOfAin(int i, L1PcInstance pc) {
        replaceBlessOfAin((long) _blessOfAin + i);
        // One authoritative gauge notification, including the transition to 0.
        SC_REST_EXP_INFO_NOTI.send(pc);

        if (pc == null) return;
		
		if (pc.hasSkillEffect(L1SkillId.EXP_BUFF)) {
			int skillTime = pc.getSkillEffectTimeSec(L1SkillId.EXP_BUFF);
			if (_blessOfAin < 10000) {
				SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.EXP_BUFF + 1, 5087, true); 
			} else {
				SC_InventoryIcon.icoEnd(pc, L1SkillId.EXP_BUFF + 1);
				SC_InventoryIcon.icoNew(pc, L1SkillId.EXP_BUFF, 5087, skillTime, true);
			}
		}
	}

    public synchronized void updateBlessOfAin() {
		if (_blessOfAin < 0) _blessOfAin = 0;
		CacheD.getInstance().saveBlessOfAin(_name, _id, _blessOfAin);
	}


	public Timestamp getLastLogOut() { return _lastlogout; }
	public void setLastLogOut(Timestamp ts) { _lastlogout = ts; }
	
	public void updateLastLogOut() {
		final long now = System.currentTimeMillis();
		CacheD.getInstance().saveLastLogout(_name, _id, now);
		_lastlogout = new Timestamp(now);
	}


	public int getAccountId() { return _id; }
	public void setAccountId(int i) { _id = i; }
	
	public static Integer[] loadAccountAddress(String accountName) {
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("select ip from accounts where login=?")) {
			pstm.setString(1, accountName);
			try (var rs = pstm.executeQuery()) {
				if (rs.next()) {
					final var octets = new StringTokenizer(rs.getString("ip"), ".");
					return new Integer[] {
							Integer.parseInt(octets.nextToken()),
							Integer.parseInt(octets.nextToken()),
							Integer.parseInt(octets.nextToken())
					};
				}
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(Account.class, "loadAccountAddress", failure);
		}
		return null;
	}
}
