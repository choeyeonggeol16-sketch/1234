package l1j.server.server.model.world.community;

import java.nio.charset.Charset;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1BoardInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Board;
import l1j.server.server.model.network.core.sc.packet.SC_BoardRead;
import l1j.server.server.model.network.core.sc.packet.SC_EnchantRanking;
import l1j.server.server.model.network.core.sc.packet.SC_EnchantRanking1;
import l1j.server.server.model.network.core.sc.packet.SC_KillRanking;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.event.bugrace.CBugRace;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;

public final class CCommunity {
    private static final Logger LOG = Logger.getLogger(CCommunity.class.getName());
    private static final Charset MS949 = Charset.forName("MS949");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yy/MM/dd", Locale.ROOT);
    private static final int POST_FEE = 500;

    private enum Board {
        FREE(1), NOTICE(2), GM1(3), GM2(4), GM3(5), SUGGESTION(6),
        DRAGON(0), BUG_RACE(0), RANKS(0), ENCHANT(0), CHECKS(0), KILLS(0), DISABLED(0);

        final int id;
        final int lane;

        Board(int id) {
            this.id = id;
            this.lane = id == 0 ? 0 : CacheD.accountOrderKey("$community/", id);
        }

        boolean IsArticleBoard() { return id != 0; }

        boolean IsPaid() { return this == FREE || this == SUGGESTION; }

        static Board Resolve(int npc) {
            return switch (npc) {
                case 4200015 -> NOTICE;
                case 4200020, 42000162 -> GM1;
                case 4200021, 42000163 -> GM2;
                case 71008, 4200099 -> GM3;
                case 500002 -> SUGGESTION;
                case 900006 -> DRAGON;
                case 999999 -> BUG_RACE;
                case 500001 -> RANKS;
                case 4200013 -> ENCHANT;
                case 4200014 -> CHECKS;
                case 42000133 -> KILLS;
                case 45000178, 4747470 -> DISABLED;
                default -> FREE;
            };
        }
    }

    public record ArticleHeader(int id, String name, String date, String title) {
        public ArticleHeader {
            if (name == null) name = "";
            if (date == null) date = "";
            if (title == null) title = "";
        }
    }

    public record Article(ArticleHeader header, String content) {
        public Article {
            if (content == null) content = "";
        }
    }

    /** CIO-owned view and remote access grant for one character session. */
    public static final class BoardSession {
        private final int stamp;
        private long boardIdentity;
        private long version;
        private boolean remote;

        public BoardSession(int stamp) { this.stamp = stamp; }

        public boolean BelongsTo(int stamp) { return this.stamp == stamp; }

        long Select(long identity, boolean remote) {
            this.boardIdentity = identity;
            this.remote = remote;
            return ++version;
        }

        boolean HasRemote(long identity) { return remote && boardIdentity == identity; }

        boolean IsView(long identity, long expected) { return boardIdentity == identity && version == expected; }
    }

    private record Request(L1PcInstance pc, CUserSocket socket, int stamp, L1BoardInstance npc,
                           long identity, Board board, BoardSession view, boolean remote) {
        boolean CurrentSession() {
            return socket.ownsReadyGameSession() && socket.getActiveChar() == pc
                    && pc.getNetConnection() == socket && pc.getSessionStamp() == stamp;
        }

        boolean CanReply() {
            return CurrentSession() && IsPublished(npc, identity) && (remote || pc.canSeeObject(npc));
        }

        long Select() { return view.Select(identity, remote); }

        boolean IsView(long version) { return view.IsView(identity, version); }
    }

    private CCommunity() { }

    public static void RequestBBSOpen(L1PcInstance pc, L1BoardInstance npc) {
        Open(Resolve(pc, npc, false, false));
    }

    /** Used by the existing server-side item and NPC menu actions. */
    public static void RequestBBSOpenRemote(L1PcInstance pc, L1NpcInstance npc) {
        if (!(npc instanceof L1BoardInstance board)) return;
        final int template = board.getNpcId();
        if (template != 4200015 && template != 4200022 && template != 4200013) return;
        Open(Resolve(pc, board, true, false));
    }

    private static void Open(Request request) {
        if (request == null) return;
        if (request.board == Board.KILLS) {
            request.Select();
            SC_KillRanking.sendList(request.pc, request.npc);
        } else {
            List(request, 0);
        }
    }

    public static void RequestBBSList(CUserSocket socket, int objectId, int before) {
        if (before < 0) return;
        final Request request = Resolve(socket, objectId);
        if (request == null) return;
        if (request.board == Board.KILLS) {
            ReadRanking(request, request.Select(), before);
        } else {
            List(request, before);
        }
    }

    private static void List(Request request, int before) {
        final long version = request.Select();
        switch (request.board) {
            case DRAGON -> SC_Board.sendArticles(request.pc, request.npc.getId(), before, List.of());
            case BUG_RACE -> {
                final var race = CBugRace.getInstance();
                switch (race.getBugState()) {
                    case 0 -> SC_Board.sendRace(request.pc, request.npc.getId(), race.GetLaneStates());
                    case 1 -> SC_SystemMessage.send(request.pc, "경기 중에는 보실 수 없습니다.");
                    case 2 -> SC_SystemMessage.send(request.pc, "다음 경기를 준비 중 입니다.");
                    default -> { }
                }
            }
            case RANKS -> SC_Board.sendSpecial(request.pc, request.npc.getId(), SC_Board.RANKS);
            case ENCHANT -> SC_Board.sendSpecial(request.pc, request.npc.getId(), SC_Board.ENCHANT);
            case CHECKS -> SC_Board.sendSpecial(request.pc, request.npc.getId(), SC_Board.CHECKS);
            case KILLS, DISABLED -> { }
            default -> ReadOnLane(request, version, () -> {
                final var headers = BoardStorage.GetArticleList(request.board.id, before);
                return () -> {
                    if (!SC_Board.sendArticles(request.pc, request.npc.getId(), before, headers) && request.CurrentSession())
                        Failure(request.pc);
                };
            });
        }
    }

    public static void RequestBBSRead(CUserSocket socket, int objectId, int id) {
        if (id <= 0) return;
        final Request request = Resolve(socket, objectId);
        if (request == null) return;
        final long version = request.Select();
        switch (request.board) {
            case ENCHANT, CHECKS, KILLS -> ReadRanking(request, version, id);
            case BUG_RACE, DRAGON, RANKS, DISABLED -> { }
            default -> {
                if (!CanReadArticle(request)) {
                    SC_SystemMessage.send(request.pc, "운영자만 열람할 수 있습니다.");
                    return;
                }
                ReadOnLane(request, version, () -> {
                    final Article article = BoardStorage.ReadArticle(request.board.id, id);
                    return () -> {
                        if (!CanReadArticle(request)) return;
                        if (article == null) SC_SystemMessage.send(request.pc, "게시글을 찾을 수 없습니다.");
                        else if (!SC_BoardRead.sendArticle(request.pc, article) && request.CurrentSession())
                            Failure(request.pc);
                    };
                });
            }
        }
    }

    private static void ReadRanking(Request request, long version, int number) {
        ReadOnLane(request, version, () -> switch (request.board) {
            case ENCHANT -> SC_EnchantRanking.prepareRead(request.socket, number);
            case CHECKS -> SC_EnchantRanking1.prepareRead(request.socket, number);
            case KILLS -> SC_KillRanking.prepareRead(request.socket, number);
            default -> throw new IllegalArgumentException("Not a ranking board");
        });
    }

    public static void RequestBBSWrite(CUserSocket socket, int objectId, String subject, String content) {
        final Request request = Resolve(socket, objectId);
        if (request == null) return;
        final L1PcInstance pc = request.pc;
        if (request.board == Board.DISABLED) return;
        if (!request.board.IsArticleBoard()) {
            SC_SystemMessage.send(pc, "현재 사용할 수 없는 게시판입니다.");
            return;
        }
        if (subject == null || subject.length() > 16) {
            SC_SystemMessage.send(pc, "게시판 제목 글자수가 초과하였습니다.");
            return;
        }
        if (pc.getLevel() < Config.BoardLevel && request.npc.getNpcId() != 80006
                && request.board != Board.SUGGESTION) {
            SC_SystemMessage.send(pc, "레벨 " + Config.BoardLevel + " 아니시거나, GM게시판 입니다.");
            return;
        }
        final boolean paid = request.board.IsPaid();
        if (!paid && pc.getAccessLevel() != Config.GMCODE) {
            SC_SystemMessage.send(pc, "해당 게시판은 운영자 전용 게시판 입니다.");
            return;
        }
        final String name = pc.getName();
        final String title = request.board == Board.SUGGESTION ? "-비밀글-" : subject;
        final String date = DATE.format(LocalDate.now(TimeZone.getTimeZone(Config.TIME_ZONE).toZoneId()));
        final String body = content == null ? "" : content;
        if (!ValidPost(name, title, date, body)) {
            SC_SystemMessage.send(pc, "게시글의 길이 또는 문자를 확인해 주세요.");
            return;
        }
        if (pc.isItemTransferBusy() || pc.isTradeResolving() || pc.getTradeID() != 0) {
            SC_SystemMessage.send(pc, "이전 처리가 끝난 뒤 다시 시도해 주세요.");
            return;
        }
        final long version = request.view.version;
        try (var tx = L1InventoryTransaction.beginOrderedResource(pc, request.board.lane)) {
            if (paid && !tx.debit(L1ItemId.ADENA, POST_FEE)) {
                SC_SystemMessage.send(pc, "아데나가 부족합니다.");
                return;
            }
            tx.requireTables(BoardStorage.POSTS, BoardStorage.SEQUENCE);
            tx.sql(con -> BoardStorage.Insert(con, request.board.id, name, date, title, body));
            tx.onFailure(() -> {
                if (request.CanReply()) Failure(pc);
            });
            tx.commitAfterInventoryRelease(() -> {
                if (!request.CanReply()) return;
                if (request.board == Board.SUGGESTION) {
                    SC_SystemMessage.send(pc, "등록 완료 : 글 제목은 운영자도 못보니 참고하세요.");
                } else if (paid) {
                    SC_SystemMessage.send(pc, "게시글 등록이 완료되었습니다.");
                }
                if (request.IsView(version)) List(request, 0);
            });
        } catch (RuntimeException rejected) {
            LOG.log(Level.FINE, "Board write could not be admitted", rejected);
            Failure(pc);
        }
    }

    public static void RequestBBSDelete(CUserSocket socket, int objectId, int id) {
        if (id <= 0) return;
        final Request request = Resolve(socket, objectId);
        if (request == null || !request.board.IsArticleBoard()) return;
        if (!request.pc.isGm()) {
            SC_SystemMessage.send(request.pc, "게시판 글은 삭제 불가능 합니다.");
            return;
        }
        final String author = request.pc.getName();
        final String receipt = GameRandom.receiptId();
        final long version = request.view.version;
        try {
            CacheD.getInstance().submitDbJobOrdered(request.pc.getId(), request.board.lane, () -> {
                final boolean[] deleted = {false};
                try {
                    CTransaction.persistEconomy(receipt, request.pc.getId(), request.board.lane,
                            new CTransaction.Mutation[]{
                                con -> CTransaction.requireTransactionalTables(con, BoardStorage.POSTS),
                                con -> deleted[0] = BoardStorage.Delete(con, request.board.id, id, author)
                            });
                    Reply(request, () -> {
                        if (!deleted[0]) SC_SystemMessage.send(request.pc, "삭제할 수 있는 게시글을 찾을 수 없습니다.");
                        else if (request.IsView(version)) List(request, 0);
                    });
                } catch (SQLException | RuntimeException failure) {
                    LOG.log(Level.WARNING, "Board delete failed", failure);
                    Reply(request, () -> Failure(request.pc));
                }
            });
        } catch (RuntimeException rejected) {
            Failure(request.pc);
        }
    }

    private static boolean ValidPost(String name, String title, String date, String body) {
        if (name == null || name.isEmpty() || name.length() > 255 || name.indexOf(0) >= 0
                || title.indexOf(0) >= 0 || body.indexOf(0) >= 0 || !SC_BoardRead.fits(name, title, date, body)) return false;
        final var encoder = MS949.newEncoder();
        return encoder.canEncode(name) && encoder.canEncode(title) && encoder.canEncode(body);
    }

    private static boolean CanReadArticle(Request request) {
        return request.pc.isGm() || (request.board != Board.SUGGESTION && request.npc.getNpcId() != 9200036);
    }

    @FunctionalInterface
    private interface BoardQuery {
        Runnable Load() throws SQLException;
    }

    private static void ReadOnLane(Request request, long version, BoardQuery query) {
        final var account = request.socket.getAccount();
        final int lane = request.board == Board.CHECKS && account != null
                ? CacheD.accountOrderKey(account.getName()) : request.board.lane;
        try {
            CacheD.getInstance().submitDbJobOrdered(request.pc.getId(), lane, () -> {
                if (!request.CurrentSession()) return;
                try {
                    final Runnable output = query.Load();
                    Reply(request, () -> {
                        if (request.IsView(version)) output.run();
                    });
                } catch (SQLException | RuntimeException failure) {
                    LOG.log(Level.WARNING, "Board query failed", failure);
                    Reply(request, () -> {
                        if (request.IsView(version)) Failure(request.pc);
                    });
                }
            });
        } catch (RuntimeException rejected) {
            Failure(request.pc);
        }
    }

    private static void Reply(Request request, Runnable output) {
        CIOThreadCallback.getInstance().completeSession(request.socket, () -> {
            if (request.CanReply()) output.run();
        }, failure -> {
            if (failure != null) LOG.log(Level.FINE, "Board reply no longer deliverable", failure);
        });
    }

    private static void Failure(L1PcInstance pc) {
        SC_SystemMessage.send(pc, "게시판 처리를 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    }

    private static Request Resolve(CUserSocket socket, int objectId) {
        if (socket == null || !socket.ownsReadyGameSession()) return null;
        return CWorld.getInstance().findObject(objectId) instanceof L1BoardInstance npc
                ? Resolve(socket.getActiveChar(), npc, false, true) : null;
    }

    private static Request Resolve(L1PcInstance pc, L1BoardInstance npc, boolean grant, boolean useGrant) {
        if (pc == null || npc == null) return null;
        final CUserSocket socket = pc.getNetConnection();
        if (socket == null || !socket.ownsReadyGameSession() || socket.getActiveChar() != pc) return null;
        final long identity = CWorld.getInstance().smartIdOf(npc);
        if (!IsPublished(npc, identity)) return null;
        final BoardSession view = pc.GetCommunitySession();
        final boolean remote = grant || (useGrant && view.HasRemote(identity));
        return remote || pc.canSeeObject(npc)
                ? new Request(pc, socket, pc.getSessionStamp(), npc, identity, Board.Resolve(npc.getNpcId()), view, remote)
                : null;
    }

    private static boolean IsPublished(L1BoardInstance npc, long identity) {
        final CWorld world = CWorld.getInstance();
        return identity != 0 && world.findObjectBySmartId(identity) == npc && !npc.isDestroyed()
                && L1WorldMap.getInstance().findMap(npc.getMapId()) == npc.getMap()
                && world.getVisibleObjects(npc.getMapId()).get(npc.getId()) == npc;
    }
}
