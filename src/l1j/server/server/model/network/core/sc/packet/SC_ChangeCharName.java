// 캐릭터 이름 변경 결과를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.BadNamesList;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CS_CharSelect;
import l1j.server.server.model.network.core.cs.packet.CS_CommonClick;
import l1j.server.server.model.world.instance.raid.RaidSpace;
import l1j.server.server.shared.observer.CopyMapObservable;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.utils.CommonUtil;

public final class SC_ChangeCharName {

	private static final Logger _log = Logger.getLogger(SC_ChangeCharName.class.getName());

	private SC_ChangeCharName() { }

	public static boolean sendStart(User pc) {
		return pc != null && send(pc.getNetConnection(), 2, false);
	}

	public static boolean sendResult(CUserSocket client, boolean success) {
		return send(client, 1, success);
	}

	private static boolean send(CUserSocket client, int mode, boolean success) {
		if (client == null || !client.isConnected()) return false;
		final CUserSocket conn = client;
		if (conn == null || !conn.isClientConnected()) return false;
		final CIOFrame frame = conn.beginDirectFrame(8);
		if (frame == null) return false;
		boolean committed = false;
		try {
			final Assemble buffer = frame.buffer();
			buffer.writeC(Opcodes.S_VOICE_CHAT);
			if (mode == 1) {
				buffer.writeC(0x1E);
				buffer.writeH(success ? 0x02 : 0x06);
				buffer.writeH(0x00);
			} else {
				buffer.writeC(0x1D);
				buffer.writeD(0x00);
			}
			committed = conn.commitDirectFrame(frame);
			return committed;
		} finally {
			if (!committed) conn.abortDirectFrame(frame);
		}
	}

    public static void requestChange(User pc, String sourceName, String destinationName) {
        final CUserSocket client = pc.getNetConnection();
        if (client == null) return;
        final Runnable failed = () -> {
            if (client.getActiveChar() == pc && pc.getNetConnection() == client) {
                sendResult(client, false);
                if (client.getAccount() != null) CS_CommonClick.sendCharAmountAndPacks(client);
            }
        };
        if (!pc.getName().equals(sourceName) || !isValidNewName(destinationName)) {
            failed.run();
            return;
        }
        if (!pc.getInventory().HaveItemByClassId(408991, 1)) {
            client.close();
            return;
        }
        try {
            final boolean accepted = CDB.RequestRenameCharacter(pc, destinationName, () -> {
                pc.setChangechaname(false);
                _log.info(() -> String.format("[%s][%s] %s에서 %s로 캐릭명 변경.",
                        CommonUtil.getLocalTime(), client.getIp(), sourceName, destinationName));
                try {
                    CopyMapObservable.getInstance().resetPosition(pc);
                    RaidSpace.getInstance().getBackPc(pc);
                } catch (RuntimeException failure) {
                    _log.log(Level.WARNING, "Post-rename game cleanup failed: " + destinationName, failure);
                }
                try { sendResult(client, true); }
                finally { CS_CharSelect.requestRestartAfter(pc, 0); }
            }, failed);
            if (!accepted) failed.run();
        } catch (RuntimeException rejected) {
            _log.log(Level.WARNING, "Character rename was not accepted: " + sourceName, rejected);
            failed.run();
        }
    }

	private static boolean isValidNewName(String name) {
		if (name == null || name.isEmpty()) {
			return false;
		}

		try {
			byte[] buff = name.getBytes("MS949");
			if (buff.length <= 0) {
				return false;
			}
		} catch (Exception e) {
			return false;
		}

		if (CUserDb.getInstance().isContainNameList(name)
				|| BadNamesList.getInstance().isBadName(name)) {
			return false;
		}

		for (int i = 0; i < name.length(); i++) {
			char ch = name.charAt(i);

			if ((ch >= 'ㄱ' && ch <= 'ㅣ') || ch == 'ㅤ') {
				return false;
			}

			if (ch == '씹' || ch == '좃' || ch == '좆') {
				return false;
			}

			if (!Character.isLetterOrDigit(ch)) {
				return false;
			}
		}

		for (int i = 0; i < name.length(); i++) {
			char ch = name.charAt(i);
			if ((ch >= 'A' && ch <= 'z') || (ch >= '0' && ch <= '9')
					|| (ch >= 44032 && ch <= 55203)) return true;
		}
		return false;
	}

}
