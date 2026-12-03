package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.community.CCommunity.ArticleHeader;
import l1j.server.server.model.world.event.bugrace.CBugRace.LaneState;

/** Encodes the classic board list and special board layouts. */
public final class SC_Board {
    public static final int RANKS = 3;
    public static final int ENCHANT = 4;
    public static final int CHECKS = 5;
    private static final Logger LOG = Logger.getLogger(SC_Board.class.getName());

    private record BugRaceNode(String name, String condition, String winRate) { }

    private final int _mode;
    private final int _boardObjId;
    private final int _number;
    private final List<ArticleHeader> _posts;
    private final List<BugRaceNode> _bugRaceNodes;

    private SC_Board(int mode, int boardObjId, int number, List<ArticleHeader> posts, List<BugRaceNode> race) {
        _mode = mode;
        _boardObjId = boardObjId;
        _number = number;
        _posts = posts;
        _bugRaceNodes = race;
    }

    public static boolean sendArticles(L1PcInstance pc, int objectId, int before, List<ArticleHeader> posts) {
        return new SC_Board(1, objectId, before, posts, List.of()).send(pc.getNetConnection());
    }

    public static boolean sendRace(L1PcInstance pc, int objectId, LaneState[] lanes) {
        final var rows = new ArrayList<BugRaceNode>(lanes.length);
        for (var lane : lanes)
            rows.add(new BugRaceNode(lane.name(), lane.condition(), Double.toString(lane.winRate()) + "%"));
        return new SC_Board(2, objectId, 0, List.of(), rows).send(pc.getNetConnection());
    }

    public static boolean sendSpecial(L1PcInstance pc, int objectId, int mode) {
        return new SC_Board(mode, objectId, 0, List.of(), List.of()).send(pc.getNetConnection());
    }

	private void writeImpl(Assemble buffer) {
		switch (_mode) {
		case 1: { // 일반 게시판 패킷 구조
			buffer.writeC(Opcodes.S_BOARD_LIST);
			buffer.writeC(0);
			buffer.writeD(_boardObjId);
			if (_number == 0) {
				buffer.writeD(0x7FFFFFFF);
			} else {
				buffer.writeD(_number);
			}
			buffer.writeC(_posts.size());
			if (_number == 0) {
				buffer.writeC(0);
				buffer.writeH(300);
			}
			for (ArticleHeader post : _posts) {
				buffer.writeD(post.id());
				buffer.writeS(post.name());
				buffer.writeS(post.date());
				buffer.writeS(post.title());
			}
			break;
		}
		case 2: { // 버경 게시판
			buffer.writeC(Opcodes.S_HYPERTEXT);
			buffer.writeD(_boardObjId);
			buffer.writeS("maeno4");
			buffer.writeC(0);
			buffer.writeH(15);
			for (BugRaceNode node : _bugRaceNodes) {
				buffer.writeS(node.name);
				buffer.writeS(node.condition);
				buffer.writeS(node.winRate);
			}
			break;
		}
		case 3: { // 전체 랭킹
			buffer.writeC(Opcodes.S_BOARD_LIST);
			buffer.writeC(0);
			buffer.writeD(_boardObjId);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0x7F);
			buffer.writeH(9);
			buffer.writeH(300);

			String[] titles = {
				"--------- 전      사", "--------- 군      주", "--------- 기      사",
				"--------- 요      정", "--------- 법      사", "--------- 다      엘",
				"--------- 용 기 사", "--------- 환 술 사"
			};

			for (int i = 0; i < 8; ++i) {
				buffer.writeD(i + 1);
				buffer.writeS("");
				buffer.writeS("");
				buffer.writeS(titles[i]);
			}
			break;
		}
		case 4: { // 인챈트 랭킹
			buffer.writeC(Opcodes.S_BOARD_LIST);
			buffer.writeC(0);
			buffer.writeD(_boardObjId);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0x7F);
			buffer.writeH(2);
			buffer.writeH(300);

			buffer.writeD(1); buffer.writeS("정보 조회"); buffer.writeS(""); buffer.writeS("무기 인챈트 랭킹");
			buffer.writeD(2); buffer.writeS("정보 조회"); buffer.writeS(""); buffer.writeS("방어구 인챈트 랭킹");
			for (int i = 2; i < 8; ++i) {
				buffer.writeD(0); buffer.writeS(""); buffer.writeS(""); buffer.writeS("");
			}
			break;
		}
		case 5: { // 수표 감시
			buffer.writeC(Opcodes.S_BOARD_LIST);
			buffer.writeC(0);
			buffer.writeD(_boardObjId);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0xFF);
			buffer.writeC(0x7F);
			buffer.writeH(2);
			buffer.writeH(300);

			buffer.writeD(1); buffer.writeS("수표감시"); buffer.writeS(""); buffer.writeS("1. 인벤 수표 조회");
			buffer.writeD(2); buffer.writeS("수표감시"); buffer.writeS(""); buffer.writeS("2. 창고 수표 조회");
			for (int i = 2; i < 8; ++i) {
				buffer.writeD(0); buffer.writeS(""); buffer.writeS(""); buffer.writeS("");
			}
			break;
		}
		}
	}

	private static final Charset MS949 = Charset.forName("MS949");

	private static long bytesOf(String value) {
		return value == null ? 1 : 2L * value.length() + 1;
	}

	private boolean send(CUserSocket client) {
		if (client == null || !client.isConnected()) return false;
		final CUserSocket conn = client;
		if (conn == null || !conn.isClientConnected()) return false;
		final long capacity = frameLength();
		if (capacity <= CIOConfig.HEADER_SIZE
				|| capacity > CIOConfig.MAX_WIRE_PACKET_SIZE) return false;
		final CIOFrame frame = conn.beginDirectFrame((int) capacity);
		if (frame == null) return false;
		boolean committed = false;
		try {
			writeImpl(frame.buffer());
			committed = conn.commitDirectFrame(frame);
			return committed;
		} catch (Assemble.RegisteredCapacityExceededException e) {
			LOG.warning("SC_Board capacity calculation overflow mode=" + _mode
					+ " requested=" + capacity);
			return false;
		} finally {
			if (!committed) conn.abortDirectFrame(frame);
		}
	}

	private long frameLength() {
		long length;
		switch (_mode) {
		case 1:
			length = 1 + 1 + 4 + 4 + 1 + (_number == 0 ? 3 : 0);
			final long prefix = length + CIOConfig.HEADER_SIZE;
			for (ArticleHeader p : _posts)
				length += 4 + bytesOf(p.name()) + bytesOf(p.date()) + bytesOf(p.title());
			if (length + CIOConfig.HEADER_SIZE <= CIOConfig.MAX_WIRE_PACKET_SIZE)
				return length + CIOConfig.HEADER_SIZE;
			length = prefix;
			for (ArticleHeader p : _posts)
				length += 7L + p.name().getBytes(MS949).length + p.date().getBytes(MS949).length
						+ p.title().getBytes(MS949).length;
			return length;
		case 2:
			length = 1 + 4 + bytesOf("maeno4") + 1 + 2;
			for (BugRaceNode n : _bugRaceNodes)
				length += bytesOf(n.name) + bytesOf(n.condition) + bytesOf(n.winRate);
			return CIOConfig.HEADER_SIZE + length;
		case 3: {
			String[] titles = {
				"--------- 전      사", "--------- 군      주", "--------- 기      사",
				"--------- 요      정", "--------- 법      사", "--------- 다      엘",
				"--------- 용 기 사", "--------- 환 술 사"
			};
			length = 1 + 1 + 4 + 4 + 2 + 2;
			for (String title : titles) length += 4 + bytesOf("") + bytesOf("") + bytesOf(title);
			return CIOConfig.HEADER_SIZE + length;
		}
		case 4:
			length = 1 + 1 + 4 + 4 + 2 + 2;
			length += 4 + bytesOf("정보 조회") + bytesOf("") + bytesOf("무기 인챈트 랭킹");
			length += 4 + bytesOf("정보 조회") + bytesOf("") + bytesOf("방어구 인챈트 랭킹");
			return CIOConfig.HEADER_SIZE + length + 6L * (4 + 3);
		case 5:
			length = 1 + 1 + 4 + 4 + 2 + 2;
			length += 4 + bytesOf("수표감시") + bytesOf("") + bytesOf("1. 인벤 수표 조회");
			length += 4 + bytesOf("수표감시") + bytesOf("") + bytesOf("2. 창고 수표 조회");
			return CIOConfig.HEADER_SIZE + length + 6L * (4 + 3);
		default:
			return 0;
		}
	}

}
