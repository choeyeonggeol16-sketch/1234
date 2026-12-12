package l1j.server.server.model.character.post;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.model.L1ExcludingList;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1Clan.ClanMember;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_LetterList;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CTransaction;

public final class PostUtil {
    private static final Logger LOG = Logger.getLogger(PostUtil.class.getName());
    private static final int[] NO_RECIPIENT_LANES = new int[0];

    private PostUtil() {}

    public static void SendList(L1PcInstance pc, int type, int count) {
        if (pc == null || type < 0 || type > 2 || count <= 0) return;
        final CUserSocket session = pc.getNetConnection();
        final int stamp = pc.getSessionStamp();
        if (!current(pc, session, stamp)) return;
        final int limit = type == 0 ? 50 : type == 1 ? 80 : 10;
        final CPostInfoForUser mailbox = pc.GetPostInfo();
        requestList(pc, session, stamp, mailbox, type, Math.min(limit, count), limit, true);
    }

    private static void requestList(L1PcInstance pc, CUserSocket session, int stamp,
            CPostInfoForUser mailbox, int type, int count, int limit, boolean retry) {
        final int receiver = pc.getId();
        try {
            CacheD.getInstance().submitDbJobOrdered(mailboxOrderKey(receiver), () -> {
                if (!current(pc, session, stamp)) return;
                final long revision = mailbox.Revision();
                final CPostInfoForUser.Page cached = mailbox.Find(type, revision, System.nanoTime());
                final CPostInfoForUser.Page page;
                try {
                    if (cached != null) {
                        page = cached;
                    } else {
                        page = new CPostInfoForUser.Page(revision, System.nanoTime(), loadHeaders(receiver, type, limit));
                        if (!current(pc, session, stamp)) return;
                        mailbox.Stage(type, page);
                    }
                } catch (SQLException | RuntimeException failure) {
                    LOG.log(Level.WARNING, "Mail header query failed", failure);
                    SendFailure(pc, session, stamp);
                    return;
                }
                ReplyOnOwner(pc, session, stamp, () -> {
                    if (mailbox.CanReply(type, page)) {
                        SC_LetterList.sendList(pc, type, page.First(count));
                    } else if (retry) {
                        requestList(pc, session, stamp, mailbox, type, count, limit, false);
                    } else {
                        SC_SystemMessage.send(pc, "편지함이 갱신되었습니다. 목록을 다시 열어 주세요.");
                    }
                });
            });
        } catch (RuntimeException rejected) {
            SendFailure(pc, session, stamp);
        }
    }

    static List<CPost.Header> loadHeaders(int receiver, int type, int limit) throws SQLException {
        try (Connection con = DatabaseFactory.getInstance().getConnection();
                PreparedStatement ps = con.prepareStatement("SELECT item_object_id,isCheck,date,sender,subject "
                        + "FROM letter WHERE receiver_id=? AND template_id=? ORDER BY date,item_object_id LIMIT ?")) {
            ps.setInt(1, receiver);
            ps.setInt(2, type);
            ps.setInt(3, limit);
            try (ResultSet rows = ps.executeQuery()) {
                final var headers = new ArrayList<CPost.Header>();
                while (rows.next()) {
                    final Timestamp date = rows.getTimestamp(3);
                    headers.add(new CPost.Header(rows.getInt(1), rows.getInt(2),
                            date != null ? (int) (date.getTime() / 1_000L) : 0, rows.getString(4), rows.getString(5)));
                }
                return List.copyOf(headers);
            }
        }
    }

    private static void ReplyOnOwner(L1PcInstance pc, CUserSocket session, int stamp, Runnable reply) {
        CIOThreadCallback.getInstance().completeSession(session, () -> {
            if (current(pc, session, stamp)) reply.run();
        }, failure -> {
            if (failure != null) SendFailure(pc, session, stamp);
        });
    }

    private static void SendFailure(L1PcInstance pc, CUserSocket session, int stamp) {
        if (session == null) return;
        CIOThreadCallback.getInstance().completeSessionReply(session, () -> {
            if (current(pc, session, stamp)) SC_SystemMessage.send(pc, "편지 처리를 완료하지 못했습니다. 다시 시도해 주세요.");
        });
    }

    private static L1PcInstance onlineRecipient(int receiverId) {
        return CWorld.getInstance().findObject(receiverId) instanceof L1PcInstance pc ? pc : null;
    }

    private static void Invalidate(int receiverId) {
        final L1PcInstance target = onlineRecipient(receiverId);
        if (target != null) target.InvalidatePostInfo();
    }

    /** Resolve once at request admission, including offline characters. The ordered
     * transaction also checks this name against the same ID under a row lock. */
    public static int resolveRecipientId(String name) {
        final var recipient = CUserDb.getInstance().getUniqueCharNameIgnoringCase(name);
        return recipient == null ? 0 : recipient.getId();
    }

    /** Common lane only for multi-recipient atomic deliveries. */
    public static final int MAIL_ORDER_KEY = CacheD.accountOrderKey("$letter-global");

    /** This FIFO remains attached to the same character across name changes. */
    public static int mailboxOrderKey(int receiverId) {
        if (receiverId <= 0) throw new IllegalArgumentException("Missing mail receiver");
        return CacheD.accountOrderKey("$letter-mailbox/", receiverId);
    }

    private static boolean eligibleSender(L1PcInstance sender) {
        if (sender==null || sender.isItemTransferBusy() || sender.isTradeResolving()
                || sender.getTradeID()!=0) return false;
        long now=System.currentTimeMillis()/1000L;
        if (!sender.isGm() && sender.GetPostInfo().GetSendDelay()+1>now) {
            SC_SystemMessage.send(sender,(sender.GetPostInfo().GetSendDelay()+1-now)+"초 후에 보낼 수 있습니다.");
            return false;
        }
        if (sender.getLevel()<Config.To_ChatLevel) {
            SC_SystemMessage.send(sender,"레벨 "+Config.To_ChatLevel+" 이하는 편지를 보낼 수 없습니다.");
            return false;
        }
        return true;
    }

    private static boolean blocked(L1PcInstance sender,int receiverId) {
        L1PcInstance target=onlineRecipient(receiverId);
        if (target==null) return false;
        if (target.IsInBlockList(L1ExcludingList.LETTER, sender.getId(), sender.getName())) {
            SC_SystemMessage.send(sender,target.getName()+"가 당신을 차단하여 편지를 보낼 수 없습니다.");
            return true;
        }
        return false;
    }

    public static void WritePrivateMail(L1PcInstance sender,String receiver,
            String subject,String content,int paper) {
        if (receiver==null || receiver.isEmpty() || subject==null || content==null
                || !eligibleSender(sender)) return;
        final int receiverId = resolveRecipientId(receiver);
        if (receiverId <= 0) {
            SC_SystemMessage.send(sender, "편지를 받을 캐릭터를 찾을 수 없습니다.");
            return;
        }
        if (blocked(sender, receiverId)) return;
        List<CPost> letters=List.of(new CPost(IdFactory.getInstance().nextId(),paper,
                System.currentTimeMillis(),sender.getName(),receiver,receiverId,0,subject,content));
        sendBatch(sender, letters, 50, mailboxOrderKey(receiverId), 0);
    }

    public static void WriteBloodPledgeMail(L1PcInstance sender,String receiverName,
            String subject,String content,int paper) {
        if (receiverName==null || subject==null || content==null || !eligibleSender(sender)) return;
        L1Clan clan=CWorld.getInstance().findClan(receiverName);
        if (clan == null || clan.getClanMemberList() == null
                || (!sender.isGm() && sender.getClanid() != clan.getClanId())) return;
        List<CPost> letters=new ArrayList<>();
        final var ids = new gnu.trove.set.hash.TIntHashSet();
        long date=System.currentTimeMillis();
        for (ClanMember member : clan.getClanMemberList()) {
            if (member==null || member.memberId==sender.getId() || !ids.add(member.memberId)) continue;
            final String name = member.name;
            if (member.memberId <= 0 || name == null || name.isEmpty() || blocked(sender,member.memberId)) return;
            letters.add(new CPost(IdFactory.getInstance().nextId(),paper,date,sender.getName(),
                    name,member.memberId,1,subject,content));
        }
        if (!letters.isEmpty()) sendBatch(sender, letters, 1_000, MAIL_ORDER_KEY, clan.getClanId());
    }

    /** The global batch has to reserve each recipient's FIFO as one transaction.
     * Sorting/deduplicating keys avoids repeated ownership entries in CacheD.
     */
    private static int[] recipientLanes(List<CPost> letters, int primaryKey, int senderId) {
        int[] keys = new int[letters.size()];
        int length = 0;
        for (int i = 0, size = letters.size(); i < size; i++) {
            int key = PostUtil.mailboxOrderKey(letters.get(i).receiverId());
            if (key != primaryKey && key != senderId) keys[length++] = key;
        }
        Arrays.sort(keys, 0, length);
        int unique = 0;
        for (int i = 0; i < length; i++) {
            if (unique == 0 || keys[i] != keys[unique - 1])
                keys[unique++] = keys[i];
        }
        return unique == keys.length ? keys : Arrays.copyOf(keys, unique);
    }

    private static void sendBatch(L1PcInstance sender, List<CPost> letters, int price, int mailKey, int clanId) {
        // A clan batch reserves every recipient lane before its single receipt
        // so list/read/save/delete cannot overtake its committed INSERTs.
        final int[] recipients = mailKey == PostUtil.MAIL_ORDER_KEY
                ? recipientLanes(letters,mailKey,sender.getId()) : null;
        // The fee and every recipient insert share ONE receipt and connection.
        // No live inventory, post delay or success notification changes here.
        try (L1InventoryTransaction tx=L1InventoryTransaction.beginOrderedResource(sender,mailKey,
                recipients == null ? NO_RECIPIENT_LANES : recipients)) {
            if (!tx.debit(L1ItemId.ADENA,price)) {
                SC_ServerMessage.send(sender,189,"");
                return;
            }
            tx.requireTables("letter","characters");
            final List<CPost> prepared = List.copyOf(letters);
            final boolean gm = sender.isGm();
            final int senderId = sender.getId();
            tx.sql(con -> {
                if (clanId != 0 && !gm && sender.getClanid() != clanId)
                    throw new SQLException("Sender no longer belongs to this clan", "45000");
                insertLetters(con, prepared, senderId, clanId);
            });
            tx.onDurableCommit(() -> {
                for (CPost post : prepared) Invalidate(post.receiverId());
            });
            tx.onTerminalFailure(() -> {
                if (tx.isUncertainFailure()) for (CPost post : prepared) Invalidate(post.receiverId());
            });
            tx.onFailure(() -> SC_SystemMessage.send(sender,
                    "편지 전송을 완료하지 못했습니다. 편지함과 잔액을 확인해 주세요."));
            tx.commit(() -> {
                sender.GetPostInfo().SetSendDelay(System.currentTimeMillis()/1000L+5);
                for (CPost letter : prepared) notifyWritten(letter);
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING,"Mail admission failed",failure);
            SC_SystemMessage.send(sender,"이전 처리가 끝난 뒤 다시 시도해 주세요.");
        }
    }

    private static void notifyWritten(CPost letter) {
        final L1PcInstance target=onlineRecipient(letter.receiverId());
        if (target==null) return;
        final CUserSocket session=target.getNetConnection();
        final int stamp=target.getSessionStamp();
        CIOThreadCallback.getInstance().completeWarehouseMove(target,stamp,()->{
            if (target.getNetConnection()!=session || session==null || !session.isConnected()
                    || session.getActiveChar()!=target) return;
            SC_LetterList.sendWritten(target,letter.type()==0 ? 80 : 81,letter.id(),
                    SC_LetterList.TYPE_RECEIVE,letter.sender(),letter.subject());
        },failure->{if(failure!=null)LOG.log(Level.FINE,"Mail recipient notification expired",failure);});
    }

    private static boolean current(L1PcInstance pc,CUserSocket client,int stamp) {
        return client!=null && client.ownsReadyGameSession() && pc.getNetConnection()==client
                && client.getActiveChar()==pc && pc.getSessionStamp()==stamp;
    }

    /** Owner-qualified idempotent metadata operations, on an existing DB worker.
     * This does not change game state; only prepared packets cross back to SEND.
     */
    private static void submitMailSql(L1PcInstance pc,CTransaction.Mutation action,
            Runnable afterCommit) {
        final CUserSocket session=pc.getNetConnection();
        final int stamp=pc.getSessionStamp();
        final int owner=pc.getId();
        final int receiver = owner;
        final int mailboxKey = mailboxOrderKey(receiver);
        final String receipt=GameRandom.receiptId();
        try {
            CacheD.getInstance().submitDbJobOrdered(mailboxKey,()->{
                try {
                    CTransaction.persistWarehouseMove(receipt,owner,mailboxKey,
                            new CTransaction.Mutation[]{PostUtil::assertTransactional,action});
                    Invalidate(receiver);
                    ReplyOnOwner(pc, session, stamp, afterCommit);
                } catch (SQLException failure) {
                    Invalidate(receiver);
                    LOG.log(Level.WARNING, "Mail metadata transaction failed", failure);
                    SendFailure(pc, session, stamp);
                }
            });
        } catch(RuntimeException busy) {
            SC_SystemMessage.send(pc,"편지 처리가 지연되고 있습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    public static void Delete(L1PcInstance pc,int type,int count,int singleId,Object object) {
        if (count<=0 || count>=1000) return;
        final int[] ids;
        if (count==1) ids=new int[]{singleId};
        else if (object instanceof int[] && ((int[])object).length==count) ids=((int[])object).clone();
        else return;
        HashSet<Integer> unique=new HashSet<>();
        for(int id:ids) if(id<=0 || !unique.add(id)) return;
        final boolean[] deleted=new boolean[ids.length];
        final int receiver=pc.getId();
        submitMailSql(pc,con->{
            PostUtil.lockRecipient(con,receiver);
            try(PreparedStatement ps=con.prepareStatement("DELETE FROM letter "
                    +"WHERE item_object_id=? AND receiver_id=? AND template_id=?")) {
                for(int i=0;i<ids.length;i++) {
                    ps.setInt(1,ids[i]);ps.setInt(2,receiver);ps.setInt(3,type-48);
                    deleted[i]=ps.executeUpdate()==1;
                }
            }
        },()->{for(int i=0;i<ids.length;i++)SC_LetterList.sendState(pc,type,ids[i],deleted[i]);});
    }

    public static void Read(L1PcInstance pc,int type,int id) {
        if(id<=0) return;
        final int receiver=pc.getId();
        final String[] body = new String[1];
        final boolean[] found = new boolean[1];
        submitMailSql(pc,con->{
            found[0] = false;
            body[0] = null;
            PostUtil.lockRecipient(con,receiver);
            try(PreparedStatement ps=con.prepareStatement("SELECT content FROM letter "
                    +"WHERE item_object_id=? AND receiver_id=? AND template_id=? FOR UPDATE")) {
                ps.setInt(1,id);ps.setInt(2,receiver);ps.setInt(3,type-16);
                try(ResultSet rows=ps.executeQuery()) {
                    if (!rows.next()) return;
                    found[0] = true;
                    body[0] = rows.getString(1);
                }
            }
            try(PreparedStatement ps=con.prepareStatement("UPDATE letter SET isCheck=1 "
                    +"WHERE item_object_id=? AND receiver_id=? AND template_id=?")) {
                ps.setInt(1,id);ps.setInt(2,receiver);ps.setInt(3,type-16);
                if(ps.executeUpdate()>1)throw new SQLException("Duplicate mail identity");
            }
        }, () -> {
            if (found[0]) SC_LetterList.sendRead(pc, type, id, body[0]);
        });
    }

    public static void Save(L1PcInstance pc,int id) {
        if(id<=0) return;
        final int receiver=pc.getId();
        final boolean[] kept={false};
        submitMailSql(pc,con->{
            kept[0] = false;
            PostUtil.lockRecipient(con,receiver);
            try(PreparedStatement ps=con.prepareStatement("SELECT template_id FROM letter "
                    +"WHERE item_object_id=? AND receiver_id=? FOR UPDATE")) {
                ps.setInt(1,id);ps.setInt(2,receiver);
                try(ResultSet rows=ps.executeQuery()) {
                    if(!rows.next())return;
                    if(rows.getInt(1)==2){kept[0]=true;return;}
                }
            }
            if(PostUtil.count(con,receiver,2)>=10)return;
            try(PreparedStatement ps=con.prepareStatement("UPDATE letter SET template_id=2 "
                    +"WHERE item_object_id=? AND receiver_id=?")) {
                ps.setInt(1,id);ps.setInt(2,receiver);
                kept[0]=ps.executeUpdate()==1;
            }
        },()->SC_LetterList.sendState(pc,64,id,kept[0]));
    }
    /** Lock the recipient character, not just existing mail rows: empty mailboxes
     * must also serialize count+insert across concurrent writers.
     */
    private static final String LOCK_RECIPIENT = "SELECT char_name,ClanID FROM characters WHERE objid=? FOR UPDATE";
    private static final String COUNT_MAIL = "SELECT COUNT(*) FROM letter WHERE receiver_id=? AND template_id=?";

    private static void lockRecipient(Connection con, int receiver) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(LOCK_RECIPIENT)) {
            lockRecipient(ps, receiver, null, 0);
        }
    }

    private static void lockRecipient(PreparedStatement ps, int id, String expectedName, int clanId) throws SQLException {
        ps.setInt(1, id);
        try (ResultSet rows = ps.executeQuery()) {
            if (id <= 0 || !rows.next() || (expectedName != null && !expectedName.equalsIgnoreCase(rows.getString(1)))
                    || (clanId != 0 && rows.getInt(2) != clanId))
                throw new SQLException("Mail recipient is unavailable or changed", "45000");
        }
    }

    private static int count(Connection con, int receiver, int type) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(COUNT_MAIL)) {
            return count(ps, receiver, type);
        }
    }

    private static int count(PreparedStatement ps, int receiver, int type) throws SQLException {
        ps.setInt(1, receiver);
        ps.setInt(2, type);
        try (ResultSet rows = ps.executeQuery()) {
            if (!rows.next()) throw new SQLException("Missing mailbox count");
            return rows.getInt(1);
        }
    }

    static void insertLetters(Connection con, List<CPost> letters, int senderId) throws SQLException {
        insertLetters(con, letters, senderId, 0);
    }

    private static void insertLetters(Connection con, List<CPost> letters, int senderId, int clanId) throws SQLException {
        if (letters == null || letters.isEmpty()) throw new SQLException("Empty mail batch");
        final List<CPost> ordered;
        if (letters.size() == 1) {
            ordered = letters;
        } else {
            ordered = new ArrayList<>(letters);
            ordered.sort(java.util.Comparator.comparingInt(CPost::receiverId));
        }
        try (PreparedStatement recipient = con.prepareStatement(LOCK_RECIPIENT);
             PreparedStatement count = con.prepareStatement(COUNT_MAIL);
             PreparedStatement exclusion = senderId == 0 ? null : con.prepareStatement(
                     "SELECT exclude_id, exclude_name FROM character_exclude WHERE char_id=? AND type=? "
                     + "AND exclude_id IN (0,?)");
             PreparedStatement insert = con.prepareStatement("INSERT INTO letter "
                     + "(item_object_id,code,sender,receiver,date,template_id,subject,content,isCheck,sender_id,receiver_id) "
                     + "VALUES (?,?,?,?,?,?,?,?,0,?,?)")) {
            int previous = 0;
            for (CPost letter : ordered) {
                final int recipientId = letter.receiverId();
                if (recipientId == previous) throw new SQLException("Duplicate mail recipient");
                previous = recipientId;
                lockRecipient(recipient, recipientId, letter.receiver(), clanId);
                if (exclusion != null && isPersistentlyBlocked(exclusion, recipientId, senderId, letter.sender()))
                    throw new SQLException("Mail recipient blocks the sender", "45000");
                int limit = letter.type() == 0 ? 40 : letter.type() == 1 ? 80 : 10;
                if (count(count, recipientId, letter.type()) >= limit)
                    throw new SQLException("Mailbox is full", "45000");
                insert(insert, letter, senderId);
            }
        }
    }

    private static boolean isPersistentlyBlocked(PreparedStatement ps, int recipient, int senderId,
            String sender) throws SQLException {
        ps.setInt(1, recipient);
        ps.setInt(2, L1ExcludingList.LETTER);
        ps.setInt(3, senderId);
        try (ResultSet rows = ps.executeQuery()) {
            while (rows.next()) {
                if (rows.getInt(1) == senderId || sender.equalsIgnoreCase(rows.getString(2))) return true;
            }
            return false;
        }
    }

    private static void insert(PreparedStatement ps, CPost letter, int senderId) throws SQLException {
        ps.setInt(1, letter.id());
        ps.setInt(2, letter.code());
        ps.setString(3, letter.sender());
        ps.setString(4, letter.receiver());
        ps.setTimestamp(5, new Timestamp(letter.sentAtMillis()));
        ps.setInt(6, letter.type());
        ps.setString(7, letter.subject());
        ps.setString(8, letter.content());
        if (senderId == 0) ps.setNull(9, java.sql.Types.INTEGER);
        else ps.setInt(9, senderId);
        ps.setInt(10, letter.receiverId());
        if (ps.executeUpdate() != 1) throw new SQLException("Mail INSERT did not write exactly one row");
    }

    public static void assertTransactional(Connection con) throws SQLException {
        CTransaction.requireTransactionalTables(con, "letter", "characters");
    }

    private static void enqueue(CPost letter, L1PcInstance owner, Runnable afterCommit) {
        final String receipt=GameRandom.receiptId();
        final int mailboxKey=mailboxOrderKey(letter.receiverId());
        final CUserSocket session=owner==null ? null : owner.getNetConnection();
        final int stamp=owner==null ? 0 : owner.getSessionStamp();
        CacheD.getInstance().submitDbJobOrdered(mailboxKey, () -> {
            try {
                CTransaction.persistWarehouseMove(receipt,mailboxKey,0,
                        new CTransaction.Mutation[]{PostUtil::assertTransactional,
                            con -> insertLetters(con, List.of(letter), 0)});
                Invalidate(letter.receiverId());
                if (afterCommit!=null && owner!=null) {
                    CIOThreadCallback.getInstance().completeWarehouseMove(owner,stamp,()->{
                        if (owner.getNetConnection()==session && session!=null && session.isConnected()
                                && session.getActiveChar()==owner) afterCommit.run();
                    }, failure -> {
                        if (failure!=null) LOG.log(Level.WARNING,"Committed mail notification rejected",failure);
                    });
                }
            } catch (SQLException failure) {
                Invalidate(letter.receiverId());
                throw new IllegalStateException("Mail transaction failed",failure);
            }
        });
    }

    public static void SendSystemPost(int code, Timestamp date, String sender, String receiver,
            int type, String subject, String content, L1PcInstance owner, Runnable afterCommit) {
        SendSystemPost(code, date, sender, receiver, resolveRecipientId(receiver), type, subject, content, owner, afterCommit);
    }

    public static void SendSystemPost(int code, Timestamp date, String sender, String receiver, int receiverId,
            int type, String subject, String content, L1PcInstance owner, Runnable afterCommit) {
        enqueue(new CPost(IdFactory.getInstance().nextId(), code, date.getTime(), sender, receiver,
                receiverId, type, subject, content), owner, afterCommit);
    }

    /** Physical character letter: SQL stays inside the item command's receipt.
     * If metadata is already absent, the item may still be retired. A row
     * belonging to another receiver is never erased by this item.
     */
    public static void deleteOwnedItemLetter(Connection con, int id, int receiver) throws SQLException {
        if (id <= 0 || receiver <= 0)
            throw new SQLException("Invalid linked letter receiver");
        lockRecipient(con, receiver);
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM letter WHERE item_object_id=? AND receiver_id=?")) {
            ps.setInt(1, id);
            ps.setInt(2, receiver);
            int changed = ps.executeUpdate();
            if (changed == 1) {
                // The caller still owns the mailbox FIFO through commit. A
                // rollback only evicts headers, and never publishes new rows.
                Invalidate(receiver);
                return;
            }
            if (changed > 1) throw new SQLException("Duplicate letter identity: " + id);
        }
        // Zero matched rows is either an already-deleted letter or an owner
        // mismatch. Reject the mismatch; otherwise the character item could
        // disappear while another player's mail survives.
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT receiver_id FROM letter WHERE item_object_id=? FOR UPDATE")) {
            ps.setInt(1, id);
            try (ResultSet rows = ps.executeQuery()) {
                if (rows.next())
                    throw new SQLException("Linked letter receiver changed: " + id);
            }
        }
    }

    /** Legacy ID-only cleanup: resolve the receiver asynchronously, then
     * submit the deletion under its actual mailbox FIFO rather than the
     * unrelated global lane. Packet handlers use recipient-bound SQL instead.
     */
    public static void DeleteLinkedPost(int id) {
        if (id <= 0) return;
        CacheD.getInstance().submitDbJobRetryOrdered(0, () -> {
            final int receiver;
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(
                         "SELECT receiver_id FROM letter WHERE item_object_id=?")) {
                ps.setInt(1, id);
                try (ResultSet rows = ps.executeQuery()) {
                    if (!rows.next()) return;
                    receiver = rows.getInt(1);
                    if (receiver <= 0) return; // Never discard quarantined mail.
                }
            } catch (SQLException failure) {
                throw new IllegalStateException("Mail cleanup receiver lookup failed", failure);
            }
            final int mailboxKey = mailboxOrderKey(receiver);
            final String receipt = GameRandom.receiptId();
            CacheD.getInstance().submitDbJobRetryOrdered(mailboxKey, () -> {
                try {
                    CTransaction.persistWarehouseMove(receipt, mailboxKey, 0,
                            new CTransaction.Mutation[]{PostUtil::assertTransactional,
                                    con -> {
                                        try (PreparedStatement ps = con.prepareStatement(
                                                "DELETE FROM letter WHERE item_object_id=? AND receiver_id=? "
                                                + "AND NOT EXISTS (SELECT 1 FROM character_items WHERE id=?)")) {
                                            ps.setInt(1, id);
                                            ps.setInt(2, receiver);
                                            ps.setInt(3, id);
                                            ps.executeUpdate();
                                        }
                                    }});
                    Invalidate(receiver);
                } catch (SQLException failure) {
                    throw new IllegalStateException("Mail cleanup failed", failure);
                }
            });
        });
    }

}
