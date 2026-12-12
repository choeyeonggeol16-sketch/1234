package l1j.server.server.model.monsterbook;

import java.sql.Timestamp;
import java.util.Calendar;
import java.util.ArrayList;
import java.sql.SQLException;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info.DeckT;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.cached.CTransaction;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.monsterbook.MonsterBookCard;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookTimer;
import l1j.server.server.model.monsterbook.UserMonsterBook;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CRITERIA_UPDATE_NOTI;
import l1j.server.server.shared.PropertyReader;
import l1j.server.server.shared.command.Command;
import l1j.server.server.shared.command.CommandArgs;
import l1j.server.server.shared.command.CommandTree;
import l1j.server.server.utils.L1SpawnUtil;

public class MonsterBookManager implements Command{
    private static MonsterBookManager _instance;
    public static MonsterBookManager getInstance(){
        if(_instance == null)
            _instance = new MonsterBookManager();
        return _instance;
    }
    
    public static int criteriaIdToAchievementId(int criteria_id, int achievement_level){
        int result = (criteria_id - 1) * TrophyTable.LEVEL_COUNT + achievement_level;
        if(criteria_id > 577)
            result += 31;
        return result;
    }
    
    public static int achievementIdToCriteriaId(int achievement_id){
        int temp = achievement_id;
        if(achievement_id >= 1763)
            temp -= 31;
        
        return ((temp - 1) / TrophyTable.LEVEL_COUNT) + 1;
    }
    
    public static int achievementIdToAchievementLevel(int achievement_id){
        int temp = achievement_id;
        if(achievement_id >= 1763){
            temp -= 31;
        }
        return ((temp - 1) % TrophyTable.LEVEL_COUNT) + 1;
    }
    
    public static void loadBqsUpdateCalendar(){
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var statement = connection.prepareStatement("select * from mbook_wq_startup");
                var rs = statement.executeQuery()) {
            if(rs.next()){
                Calendar cal = CGameTime.getRealTimeCalendar();
                final Calendar loaded = (Calendar)cal.clone();
                loaded.setTimeInMillis(rs.getTimestamp("update_info").getTime());
                loaded.set(Calendar.HOUR_OF_DAY, BQS_UPDATE_STDHOUR);
                BQS_UPDATE_CALENDAR = loaded;
                long diff_hours = (cal.getTimeInMillis() - BQS_UPDATE_CALENDAR.getTimeInMillis()) / 3_600_000L;
                if(diff_hours > BQS_UPDATE_HOURS)
                    updateBqsUpdateCalendar();
                cal.clear();
            }else{
                updateBqsUpdateCalendar();
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(MonsterBookManager.class, "loadBqsUpdateCalendar", failure);
        }
    }
    
    // Only the existing calendar worker/GM reset produces a generation.
    // Retain the same candidate across a failed/ambiguous COMMIT: both
    // writes are idempotent upserts, so a retry cannot randomly reroll it.
    private static Calendar pendingWeek;
    private static ArrayList<DeckT> pendingDecks;

    public static synchronized void updateBqsUpdateCalendar(){
        final boolean enabled = BQS_IS_ONUPDATE_BOOKS;
        BQS_IS_ONUPDATE_BOOKS = false;
        try {
            final WeeklyMonsterBookDeckDB db = WeeklyMonsterBookDeckDB.getInstance();
            if (pendingWeek == null) {
                final Calendar candidate = CGameTime.getRealTimeCalendar();
                candidate.set(Calendar.HOUR_OF_DAY, BQS_UPDATE_STDHOUR);
                candidate.set(Calendar.MINUTE, 0);
                candidate.set(Calendar.SECOND, 0);
                final ArrayList<DeckT> decks = db.createDecks();
                pendingDecks = decks;
                pendingWeek = candidate;
            }
            final Calendar next = pendingWeek;
            final ArrayList<DeckT> decks = pendingDecks;
            final Timestamp date = new Timestamp(next.getTimeInMillis());
            try {
                CTransaction.persistEconomy(GameRandom.receiptId(), 0, 0, new CTransaction.Mutation[] {
                    con -> CTransaction.requireTransactionalTables(con, "mbook_wq_startup", "mbook_wq_decks"),
                    con -> {
                        try (var ps = con.prepareStatement("insert into mbook_wq_startup set id=1, update_info=? on duplicate key update update_info=?")) {
                            ps.setTimestamp(1, date);
                            ps.setTimestamp(2, date);
                            ps.executeUpdate();
                        }
                    },
                    con -> WeeklyMonsterBookDeckDB.StoreDecks(con, decks)
                });
            } catch (SQLException failure) {
                DatabaseFactory.logOperationFailure(MonsterBookManager.class, "updateBqsUpdateCalendar", failure);
                throw new IllegalStateException("Weekly monster book generation not confirmed", failure);
            }
            final Calendar previous = BQS_UPDATE_CALENDAR;
            WeeklyMonsterBookDeckDB.PublishWeek(next, decks);
            pendingWeek = null;
            pendingDecks = null;
            // Normal rollover refreshes stale users only. A same-date explicit
            // reset retains the legacy forced-reset behavior.
            db.notifyUpdated(previous != null && Math.abs(previous.getTimeInMillis() - next.getTimeInMillis()) <= 1000L);
        } finally {
            BQS_IS_ONUPDATE_BOOKS = enabled;
        }
    }

    public static void truncateBqsUpdateCalendar(){
        // Replace the date and deck rows atomically instead of a separate
        // autocommitting TRUNCATE followed by two independent writes.
        updateBqsUpdateCalendar();
    }

    public static int BQS_WQ_WIDTH;
    public static int BQS_WQ_HEIGHT;
    public static int BQS_WQ_MINLEVEL;
    public static int BQS_WQ_STD_EXP;
    public static int BQS_UPDATE_STDHOUR;
    public static int BQS_UPDATE_HOURS;
    public static int BQS_UPDATE_TYPE;
    public static volatile Calendar BQS_UPDATE_CALENDAR;
    public static volatile boolean BQS_IS_ONUPDATE_BOOKS;
    private CommandTree _commands;
    private MonsterBookManager(){
        _commands = createCommand();
    }
    
    public void run(){
        loadConfig();
        MonsterBookScript.getInstance();
        MonsterBookRewardDB.getInstance();
        WeeklyMonsterBookInfoDB.getInstance();
        WeeklyMonsterBookRewardDB.getInstance();
        WeeklyMonsterBookDeckDB.getInstance();
        loadBqsUpdateCalendar();
        WeeklyMonsterBookTimer.getInstance().run();
    }
    
    private void loadConfig(){
        PropertyReader reader = null;
        try{	
            reader = new PropertyReader("./config/mj_bookquestsystem.properties");
            BQS_UPDATE_STDHOUR = reader.readInt("UpdateStandardHour", "9");
            BQS_UPDATE_HOURS = reader.readInt("UpdateHours", "24");
            BQS_UPDATE_TYPE = reader.readInt("UpdateType", "11");
            BQS_WQ_WIDTH = reader.readInt("WeekQuest_Width", "3");
            BQS_WQ_HEIGHT = reader.readInt("WeekQuest_Height", "3");
            BQS_WQ_MINLEVEL = reader.readInt("WeekQuest_MinLevel", "56");
            BQS_WQ_STD_EXP = reader.readInt("WeekQuest_StandardExp", "721306");
            BQS_IS_ONUPDATE_BOOKS = reader.readBoolean("IsOnUpdateBooks", "false");
        }catch(Exception e){
            e.printStackTrace();
        }finally{
            if(reader != null){
                reader.dispose();
                reader = null;
            }
        }
    }

    private CommandTree createCommand(){
        return new CommandTree(".북시스템", "몬스터 도감 / 주간 퀘스트 관련 명령어를 실행합니다.", null)
        .add_command(createCriteriaCommand())
        .add_command(createV2Command())
        .add_command(createSpawnCommand())
        .add_command(createCharacterUpdateCommand())
        .add_command(createReloadConfigCommand())
        .add_command(createInitializedCommand());
    }
    
    private CommandTree createCriteriaCommand(){
        return new CommandTree("도감", "몬스터북 관련 명령을 수행합니다.", null)
        .add_command(new CommandTree("리로드", "몬스터 도감 내 각종 데이터를 리로드합니다.", null)
            .add_command(new CommandTree("보상", "", null){
                @Override
                protected void to_handle_command(CommandArgs args) throws Exception{
                    MonsterBookRewardDB.reload();
                    args.notify("mbook_reward_info/mbook_reward_items 테이블을 리로드 하였습니다.");
                }
            })
            .add_command(new CommandTree("도감정보", "", null){
                @Override
                protected void to_handle_command(CommandArgs args) throws Exception{
                    MonsterBookScript.reload();
                    args.notify("mbook_information 테이블을 리로드 하였습니다.");
                }
            })
        )
        .add_command(new CommandTree("케릭터초기화", "보내온 케릭터 이름으로 해당 케릭터의 몬스터 북을 초기화 합니다.", new String[]{"케릭터이름"}){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                String character_name = args.nextString();
                L1PcInstance pc = CWorld.getInstance().getPlayer(character_name);
                L1PcInstance gm = args.getOwner();
                if(pc == null){
                    args.notify("케릭터 이름 %s을(를) 찾을 수 없습니다.");
                    return;					
                }
                CWorldWork.execute(new Runnable(){
                    @Override
                    public void run(){
                        try{
                            UserMonsterBook bqs = pc.GetMonsterBook();
                            if (bqs == null) return;
                            for (int criteriaId : bqs.resetProgress())
                                SC_CRITERIA_UPDATE_NOTI.sendFields(pc, criteriaId, 0L);
                            UserMonsterBookDB.UpdateMonsterBookToDB(bqs, false);
                            pc.sendPackets("운영자에 의해 도감 정보가 초기화되었습니다. 몬스터는 갱신되나, 보상을 위해서는 리스하시기 바랍니다.");
                            gm.sendPackets(String.format("%s의 몬스터북 정보를 초기화 하였습니다.", pc.getName()));
                        }catch(Exception e){
                            e.printStackTrace();
                        }
                    }
                });
            }
        })
        .add_command(new CommandTree("전체초기화", "현재 접속중인 모든 케릭터의 도감을 초기화합니다.", null){
            protected void to_handle_command(CommandArgs args) throws Exception{
                L1PcInstance gm = args.getOwner();
                CWorldWork.execute(new Runnable(){
                    @Override
                    public void run(){
                        BQS_IS_ONUPDATE_BOOKS = false;
                        String message = "운영자에 의해 몬스터 도감 정보가 초기화되었습니다. 몬스터는 갱신되나, 보상을 위해서는 리스하시기 바랍니다.";
                        int amount = 0;
                        try{
                            try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
       SC_SystemMessage.nativeWriter(message),Integer.MIN_VALUE,Integer.MAX_VALUE)) {
for(L1PcInstance pc : CWorld.getInstance().getAllPlayers()){
                                if(pc == null)
                                    continue;
                                
                                UserMonsterBook bqs = pc.GetMonsterBook();
                                if(bqs == null)
                                    continue;
                                
                                ++amount;
                                for (int criteriaId : bqs.resetProgress())
                                    SC_CRITERIA_UPDATE_NOTI.sendFields(pc, criteriaId, 0L);
                                UserMonsterBookDB.UpdateMonsterBookToDB(bqs, false);
                                l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
                            }
}
                            gm.sendPackets(String.format("%d명의 캐릭터 도감정보를 초기화하였습니다.", amount));
                        }catch(Exception e){
                            e.printStackTrace();
                        }finally{
                        //	message.clear();
                            BQS_IS_ONUPDATE_BOOKS = true;
                        }
                    }
                });
            }
        });
    }
    
    private CommandTree createV2Command(){
        return new CommandTree("주퀘", "주간퀘스트 관련 명령을 수행합니다.", null)
        .add_command(new CommandTree("리로드", "주간퀘스트 내 각종 데이터를 리로드합니다.", null)
            .add_command(new CommandTree("보상", "", null){
                @Override
                protected void to_handle_command(CommandArgs args) throws Exception{
                    WeeklyMonsterBookRewardDB.reload();
                    args.notify("mbook_wq_reward_info/mbook_wq_reward_items 테이블을 리로드 하였습니다.");
                }
            })
            .add_command(new CommandTree("주간정보", "", null){
                @Override
                protected void to_handle_command(CommandArgs args) throws Exception{
                    WeeklyMonsterBookInfoDB.reload();
                    args.notify("mbook_information 테이블을 리로드 하였습니다.");
                }
            })
        )
        .add_command(new CommandTree("케릭터초기화", "보내온 케릭터 이름으로 해당 케릭터의 주간퀘스트를 초기화 합니다.", new String[]{"케릭터이름"}){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                String character_name = args.nextString();
                L1PcInstance pc = CWorld.getInstance().getPlayer(character_name);
                L1PcInstance gm = args.getOwner();
                if(pc == null){
                    args.notify("케릭터 이름 %s을(를) 찾을 수 없습니다.");
                    return;					
                }
                final var session = pc.getNetConnection();
                if (session == null || session.getActiveChar() != pc) {
                    args.notify("캐릭터 접속 상태를 확인할 수 없습니다.");
                    return;
                }
                CIOThreadCallback.getInstance().completeSession(session, () -> {
                    final UserMonsterBook bqs = pc.GetMonsterBook();
                    if (bqs == null) {
                        args.notify("캐릭터의 주간퀘스트 정보를 찾을 수 없습니다.");
                        return;
                    }
                    if (!bqs.RefreshWeeklyDecks(pc, true)) {
                        args.notify("캐릭터의 주간퀘스트 초기화에 실패했습니다.");
                        return;
                    }
                    pc.sendPackets("운영자에 의해 주간퀘스트 정보가 초기화되었습니다.");
                    gm.sendPackets(String.format("%s의 몬스터북 정보를 초기화 하였습니다.", pc.getName()));
                }, failure -> {
                    if (failure != null) args.notify("캐릭터의 주간퀘스트 초기화에 실패했습니다.");
                });
            }
        })
        .add_command(new CommandTree("전체초기화", "현재 접속중인 모든 케릭터의 주간퀘스트를 초기화합니다.", null){
            protected void to_handle_command(CommandArgs args) throws Exception{
                L1PcInstance gm = args.getOwner();
                CWorldWork.execute(new Runnable(){
                    @Override
                    public void run(){
                        gm.sendPackets(String.format("%d명의 캐릭터 주간퀘스트를 초기화하였습니다.", WeeklyMonsterBookDeckDB.getInstance().notifyUpdated()));
                    }
                });
            }
        });
    }
    
    private CommandTree createSpawnCommand(){
        return new CommandTree("스폰", "북아이디를 기반으로 몬스터를 소환합니다.", new String[]{"북아이디", "마릿수"}){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                int criteria_id = args.nextInt();
                int count = args.nextInt();
                MonsterBookCard bqsInfo = MonsterBookScript.getInstance().GetCard(criteria_id);
                if(bqsInfo == null){
                    args.notify(String.format("도감번호 %d을(를) 찾을 수 없습니다.", criteria_id));
                    return;
                }
                for(int i=count - 1; i>=0; --i)
                    L1SpawnUtil.spawn(args.getOwner(), bqsInfo.getNpcId(), 0, 0);
                args.notify(String.format("%s(%d:%d)을(를) %d마리 소환했습니다.", bqsInfo.getNpcName(), bqsInfo.getNpcId(), criteria_id, count));
            }
        };
    }
    
    private CommandTree createCharacterUpdateCommand(){
        return new CommandTree("케릭터업데이트", "보내온 북아이디에 해당하는 도감정보를 지정된 케릭터의 도감에서 업데이트 시킵니다.", new String[]{"케릭터이름", "북아이디", "변경시킬 수"}){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                String character_name = args.nextString();
                int criteria_id = args.nextInt();
                int count = args.nextInt();
                L1PcInstance gm = args.getOwner();
                L1PcInstance pc = CWorld.getInstance().getPlayer(character_name);
                if(pc == null){
                    args.notify("케릭터 이름 %s을(를) 찾을 수 없습니다.");
                    return;
                }
                
                MonsterBookCard bqsInfo = MonsterBookScript.getInstance().GetCard(criteria_id);
                if(bqsInfo == null){
                    args.notify(String.format("도감번호 %d을(를) 찾을 수 없습니다.", criteria_id));
                    return;
                }
                
                CWorldWork.execute(new Runnable(){
                    @Override
                    public void run(){
                        UserMonsterBook bqs = pc.GetMonsterBook();
                        if(bqs == null)
                            return;
                        try{
                            for(int i=count - 1; i>=0; --i){
                                bqs.IncrementMonsterCardKillCount(pc, bqsInfo);
                                Thread.sleep(100L);
                            }
                        }catch(Exception e){
                            e.printStackTrace();
                        }finally{
                            if(gm != null)
                                gm.sendPackets(String.format("%s의 도감 %d번을(를) %d만큼 증가 시켰습니다.", character_name, criteria_id, count));
                        }
                    }
                });
            }
        };
    }
    
    private CommandTree createReloadConfigCommand(){
        return new CommandTree("컨피그리로드", "도감 시스템에서 사용하는 컨픽을 리로드합니다.", null){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                loadConfig();
                WeeklyMonsterBookTimer.getInstance().update_listener();
                args.notify("mj_bookquestsystem.properties가 리로드 되었습니다.");
            }
        };
    }
    
    private CommandTree createInitializedCommand(){
        return new CommandTree("시스템초기화", "모든 도감 정보가 초기화됩니다.", null){
            @Override
            protected void to_handle_command(CommandArgs args) throws Exception{
                CWorldWork.execute(() -> resetSystem(args));
            }
        };
    }
    
    private static synchronized void resetSystem(CommandArgs args) {
        final boolean enabled = BQS_IS_ONUPDATE_BOOKS;
        BQS_IS_ONUPDATE_BOOKS = false;
        try {
            SC_PacketBox.broadcastGreen("시스템 갱신으로 인해 도감 시스템이 잠시 중단됩니다.");
            MonsterBookScript.reload();
            MonsterBookRewardDB.reload();
            WeeklyMonsterBookInfoDB.reload();
            WeeklyMonsterBookRewardDB.reload();
            UserMonsterBookDB.deleteCharactersBps(CWorld.getInstance().getAllPlayers());
        } catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(MonsterBookManager.class, "resetSystem", failure);
            if (UserMonsterBookDB.resetFenced()) {
                args.notify("도감 초기화의 DB 결과를 확인할 수 없어 도감 저장과 보상을 중지했습니다.");
            } else {
                BQS_IS_ONUPDATE_BOOKS = enabled;
                args.notify("도감 초기화가 완료되지 않았습니다. 저장과 보상 처리 상태를 확인해 주세요.");
            }
            return;
        }
        try {
            truncateBqsUpdateCalendar();
            WeeklyMonsterBookTimer.getInstance().update_listener();
        } catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(MonsterBookManager.class, "resetSystemWeeklyCalendar", failure);
            args.notify("도감 기록을 초기화했습니다. 주간 덱 갱신은 완료되지 않았습니다.");
        } finally {
            BQS_IS_ONUPDATE_BOOKS = enabled;
        }
        SC_PacketBox.broadcastGreen("도감 정보가 초기화되었습니다. 도감을 다시 불러오려면 재접속해 주세요.");
    }

    @Override
    public void execute(CommandArgs args) {
        _commands.execute(args, new StringBuilder(256).append(_commands.to_operation()));
    }
}