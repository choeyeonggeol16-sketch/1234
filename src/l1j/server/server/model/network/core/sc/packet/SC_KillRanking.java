package l1j.server.server.model.network.core.sc.packet;


import l1j.server.Config;
import l1j.server.server.Opcodes;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;


public final class SC_KillRanking {


	private static final String[] BOARD_TITLES = {
		"   KILL [1위 ~ 10위]",
		"   KILL [11위 ~ 20위]",
		"   KILL [21위 ~ 30위]",
		"   KILL [31위 ~ 40위]",
		"   KILL [41위 ~ 50위]",
		"   KILL [51위 ~ 60위]",
		"   KILL [61위 ~ 70위]",
		"   KILL [71위 ~ 80위]"
	};

    public static Runnable prepareRead(CUserSocket receiver, int number) {
        final Data packet = new Data(null, number);
        return () -> RankingBoardPacket.writeTo(receiver, packet, Data::frameLength, Data::writeImpl);
    }

	private static void loadRankData(int number, String[] names, int[] kills) {
        final int offset = number >= 1 && number <= 8 ? (number - 1) * 10 : 0;
        CUserKillDeathDB.getInstance().fillKillRanking(offset, names, kills);
    }

    public static boolean sendList(User pc, CNPC board) {
        if (pc == null) return false;
        final Data packet = new Data(board);
        return RankingBoardPacket.writeTo(pc.getNetConnection(), packet, Data::frameLength, Data::writeImpl);
    }

    public static final class Data {
private final int _mode;

private final int _boardObjId;

private final int _rankConfig;

private final int _number;

private final String _title;

private final String _date;

private final String _content;

public Data(CNPC board) {
		_mode = 1;
		_boardObjId = board != null ? board.getId() : 0;
		_rankConfig = Config.랭킹순위;
		_number = 0;
		_title = "";
		_date = "";
		_content = "";
	}

public Data(User pc, int number) {
		_mode = 2;
		_boardObjId = 0;
		_rankConfig = 0;
		_number = number;
		_date = RankingBoardPacket.date();

		if (number >= 1 && number <= 8) {
			int startRank = (number - 1) * 10 + 1;
			int endRank = number * 10;
			_title = "KILL [" + startRank + "위-" + endRank + "위]";
		} else {
			_title = "KILL 랭킹";
		}

		String[] names = new String[10];
		int[] kills = new int[10];
		for (int i = 0; i < 10; i++) {
			names[i] = "없음.";
			kills[i] = 0;
		}

		loadRankData(number, names, kills);

		StringBuilder sb = new StringBuilder();
		int startIdx = (number >= 1 && number <= 8) ? (number - 1) * 10 : 1;
		for (int i = 0; i < 10; i++) {
			int rankNum = startIdx + i;
			sb.append(" ").append(rankNum).append("위 ").append(names[i]).append(" \n\r")
			  .append("   Kill : ").append(kills[i]).append("\n\r");
		}
		sb.append("     ");
		_content = sb.toString();
	}

        private void writeImpl(Assemble buffer) {
		if (_mode == 1) { // 게시판 목록 출력
			buffer.writeC(Opcodes.S_BOARD_LIST);
			buffer.writeC(0x00);
			buffer.writeD(_boardObjId);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0x7F);
			buffer.writeH(_rankConfig);
			buffer.writeH(300);
			for (int i = 0; i < 8; ++i) {
				buffer.writeD(i + 1);
				buffer.writeS("");
				buffer.writeS("");
				buffer.writeS(BOARD_TITLES[i]);
			}
		} else if (_mode == 2) { // 게시글 읽기 출력
			buffer.writeC(Opcodes.S_BOARD_READ);
			buffer.writeD(_number);
			buffer.writeS("운영자");
			buffer.writeS(_title);
			buffer.writeS(_date);
			buffer.writeS(_content);
		}
	}

        private int frameLength() {
            if (_mode == 1) {
                int length = 2 + 1 + 1 + 4 + 4 + 2 + 2;
                for (String title : BOARD_TITLES) {
                    length += 4 + 2 + Assemble.GetStringSize(title); // two empty strings
                }
                return length;
            }
            return 2 + 1 + 4 + Assemble.GetStringSize("운영자") + Assemble.GetStringSize(_title)
                    + Assemble.GetStringSize(_date) + Assemble.GetStringSize(_content);
        }
    }
}
