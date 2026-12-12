package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

import l1j.server.DatabaseFactory;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public final class SC_TAM_WINDOW extends ProtoPacket {

    private static final Logger LOG = Logger.getLogger(SC_TAM_WINDOW.class.getName());

    public static void sendAsync(final User pc) {
        if (pc == null || pc.getNetConnection() == null) return;
        final CUserSocket socket = pc.getNetConnection();
        final String account = pc.getAccountName();
        if (account == null || account.isEmpty()) return;
        try {
            CacheD.getInstance().submitDbJobOrdered(account, () -> {
                try {
                    if (!socket.isConnected()) return;
                    final SC_TAM_WINDOW packet = create(account);
                    if (!CIOThreadCallback.getInstance().completeSessionReply(socket, () -> {
                        if (socket.isConnected() && socket.getActiveChar() == pc &&
                                account.equals(pc.getAccountName())) pc.sendPackets(packet);
                    })) {
                        LOG.warning("TAM window owner callback failed: " + account);
                    }
                } catch (Throwable e) {
                    LOG.log(Level.WARNING, "TAM window async load failed: " + account, e);
                }
            });
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "TAM window DB submission rejected: " + account, e);
        }
    }


	public static final int SC_SPELL_BUFF_NOTI = 0x006E;
	public static final int SC_ACCOUNT_TAM     = 0x01CD;

	private static final int MODE_BUFF        = 1;
	private static final int MODE_ACCOUNT_TAM = 2;

	private final int _mode;

	private final int _timeSec;
	private final int _buffType;

	private final TamCharacterSnapshot[] _characters;


	private static final class TamCharacterSnapshot {

		final int objId;
		final int level;
		final int clazz;
		final int sex;
		final int tamWait;

		final int remainSec;
		final String name;

		TamCharacterSnapshot(
				int objId,
				int level,
				int clazz,
				int sex,
				String name,
				int remainSec,
				int tamWait) {

			this.objId = objId;
			this.level = level;
			this.clazz = clazz;
			this.sex = sex;

			this.name = name != null ? name : "";

			this.remainSec = remainSec;
			this.tamWait = tamWait;
		}
	}


	// ========================================================================
	// FACTORY
	// ========================================================================

	public static SC_TAM_WINDOW create(String account) {
		return new SC_TAM_WINDOW(loadTamData(account));
	}


	public static SC_TAM_WINDOW createBuff(long timeMillis, int buffType) {
		return new SC_TAM_WINDOW(buffSeconds(timeMillis), buffType);
	}

	private static int buffSeconds(long timeMillis) {
		return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, timeMillis) / 1000L);
	}

	private SC_TAM_WINDOW(TamCharacterSnapshot[] characters) {
		_mode = MODE_ACCOUNT_TAM;

		_timeSec = 0;
		_buffType = 0;

		_characters = characters != null
				? characters
				: new TamCharacterSnapshot[0];
	}


	private SC_TAM_WINDOW(int timeSec, int buffType) {
		_mode = MODE_BUFF;

		_timeSec = Math.max(0, timeSec);
		_buffType = buffType;

		_characters = null;
	}


	// ========================================================================
	// PROTO PACKET
	// ========================================================================

	@Override
	public int msgId() {
		return messageId(_mode);
	}

	private static int messageId(int mode) {
		return mode == MODE_BUFF ? SC_SPELL_BUFF_NOTI : SC_ACCOUNT_TAM;
	}

	@Override
	protected void body(ProtoWriter w) {
		writeFields(w, _mode, _timeSec, _buffType, _characters);
	}

	// ========================================================================
	// 0x006E - SC_SPELL_BUFF_NOTI
	// ========================================================================

	private static void writeBuff(ProtoWriter w, int _timeSec, int _buffType) {

		w.int32(1, 2);
		w.int32(2, 2272);
		w.int32(3, _timeSec);

		w.int32(4, 8);

		switch (_buffType) {
		case 2:
			w.int32(5, 6547);
			w.int32(6, 0);
			w.int32(7, 3);
			w.int32(8, 4178);
			w.int32(9, 4182);
			break;

		case 3:
			w.int32(5, 6546);
			w.int32(6, 0);
			w.int32(7, 3);
			w.int32(8, 4179);
			w.int32(9, 4183);
			break;

		case 1:
		default:
			w.int32(5, 6100);
			w.int32(6, 0);
			w.int32(7, 3);
			w.int32(8, 3913);
			w.int32(9, 4181);
			break;
		}

		w.int32(10, 0);
		w.int32(11, 1);

		w.int32(12, 0);
		w.int32(13, 0);
		w.int32(14, 0);
	}


	// ========================================================================
	// 0x01CD - ACCOUNT TAM
	// ========================================================================

	private static void writeAccountTam(ProtoWriter w, TamCharacterSnapshot[] _characters) {

		for (TamCharacterSnapshot c : _characters) {

			w.msg(1);

			w.int32(1, 0);
			w.int32(2, c.objId);
			w.int32(3, c.remainSec);
			w.int32(4, c.tamWait);

			w.string(5, c.name);

			w.int32(6, c.level);
			w.int32(7, c.clazz);
			w.int32(8, c.sex);

			w.end();
		}

		w.int32(2, 3);
		w.int32(3, 0);
		w.int32(4, 0);
	}


	// ========================================================================
	// DB SNAPSHOT
	// ========================================================================

	private static TamCharacterSnapshot[] loadTamData(String account) {

		if (account == null || account.isEmpty())
			return new TamCharacterSnapshot[0];

		final List<TamCharacterSnapshot> list = new ArrayList<>();
		final long now = System.currentTimeMillis();

		final String sql =
				"SELECT c.objid, c.TamEndTime, c.level, c.char_name, c.Type, c.Sex, "
				+ "(SELECT COUNT(*) FROM tam t WHERE t.objid = c.objid) AS tam_wait "
				+ "FROM characters c WHERE c.account_name=? "
				+ "ORDER BY c.TamEndTime DESC, c.EXP DESC";

		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {

			pstm.setString(1, account);

			try (ResultSet rs = pstm.executeQuery()) {

				while (rs.next()) {

					final int objId = rs.getInt("objid");
					final int level = rs.getInt("level");
					final int clazz = rs.getInt("Type");
					final int sex = rs.getInt("Sex");
					final int tamWait = rs.getInt("tam_wait");

					final String name = rs.getString("char_name");
					final Timestamp endTime = rs.getTimestamp("TamEndTime");

					int remainSec = 0;

					if (endTime != null) {
						final long remain = endTime.getTime() - now;

						if (remain > 0L) {
							final long sec = remain / 1000L;

							remainSec = sec > Integer.MAX_VALUE
									? Integer.MAX_VALUE
									: (int) sec;
						}
					}

					list.add(new TamCharacterSnapshot(
							objId,
							level,
							clazz,
							sex,
							name,
							remainSec,
							tamWait
					));
				}
			}

		} catch (SQLException e) {
            throw new IllegalStateException("TAM window data load failed: " + account, e);
		}

		return list.toArray(new TamCharacterSnapshot[list.size()]);
	}


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, int _mode, int _timeSec, int _buffType, TamCharacterSnapshot[] _characters) {
        if (_mode == MODE_BUFF) {
            writeBuff(w, _timeSec, _buffType);
        } else {
            writeAccountTam(w, _characters);
        }
    }

    public static boolean sendFields(User recipient, int _mode, int _timeSec, int _buffType, TamCharacterSnapshot[] _characters) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _mode, _timeSec, _buffType, _characters);
    }

    public static boolean sendFields(CUserSocket recipient, int _mode, int _timeSec, int _buffType, TamCharacterSnapshot[] _characters) {
        final ProtoWriter writer = Proto.begin(recipient, messageId(_mode), capacityFor(_characters));
        if (writer == null) return false;
        try {
            writeFields(writer, _mode, _timeSec, _buffType, _characters);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _mode, int _timeSec, int _buffType, TamCharacterSnapshot[] _characters) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _mode, _timeSec, _buffType, _characters);
        return writer.finishWithTrailer(messageId(_mode));
    }

    private static boolean sendCtor(CUserSocket protoRecipient, TamCharacterSnapshot[] characters) {
        return sendFields(protoRecipient, MODE_ACCOUNT_TAM, 0, 0,
                characters != null ? characters : new TamCharacterSnapshot[0]);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int timeSec, int buffType) {
        return sendFields(protoRecipient, MODE_BUFF, Math.max(0, timeSec), buffType, null);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, String account) {
        return sendCtor(protoRecipient, loadTamData(account));
    }

    public static boolean sendCreate(User protoRecipient, String account) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), account);
    }

    public static boolean sendCreateBuff(CUserSocket protoRecipient, long timeMillis, int buffType) {
        return sendCtor(protoRecipient, buffSeconds(timeMillis), buffType);
    }

    public static boolean sendCreateBuff(User protoRecipient, long timeMillis, int buffType) {
        return sendCreateBuff(protoRecipient == null ? null : protoRecipient.getNetConnection(), timeMillis, buffType);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, TamCharacterSnapshot[] characters) { return sendCtor(protoRecipient, characters); }

    public static boolean sendConstructed(
            User protoRecipient, TamCharacterSnapshot[] characters) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), characters); }

    public static boolean sendConstructed(CUserSocket protoRecipient, int timeSec, int buffType) { return sendCtor(protoRecipient, timeSec, buffType); }

    public static boolean sendConstructed(
            User protoRecipient, int timeSec, int buffType) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), timeSec, buffType); }


    private static int capacityFor(TamCharacterSnapshot[] characters) {
        long bytes = 128L;
        if (characters != null) for (TamCharacterSnapshot character : characters)
            bytes += 256L + 2L * character.name.length();
        return Proto.capacityBound(bytes);
    }
}
