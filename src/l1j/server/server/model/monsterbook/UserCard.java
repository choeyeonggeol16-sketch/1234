package l1j.server.server.model.monsterbook;

import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoReader;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

/**
 * 캐릭터 도감 진행도 — 도메인 + DB 저장 코덱
 * 저장 스키마 (UserMonsterBook blob field 2 서브메시지):
 *  [1]=current_achievement_level uint32, [2]=progress CriteriaProgress 서브메시지
 */
public class UserCard {
    private static final int LEVEL_PRESENT = 1;
    private static final int PROGRESS_PRESENT = 2;
    private static final int CRITERIA_PRESENT = 4;
    private static final int QUANTITY_PRESENT = 8;

    public static UserCard newInstance(MonsterBookCard bqsInfo){
        UserCard progress = new UserCard();
        progress.set_current_ahcievement_level(0);
        progress.setProgress(bqsInfo.getCriteriaId(), 0L);
        return progress;
    }

    public static UserCard newInstance(){
        return new UserCard();
    }

    private long quantity;
    private int criteriaId;
    private int achievementLevel;
    private byte presence;

    private UserCard(){}

    // ── DB 저장 코덱 (UserMonsterBook blob field 2) ──
    public void saveBody(ProtoWriter w){
        if (has_current_ahcievement_level())
            w.uint32(1, achievementLevel);
        if (has_progress()) {
            w.msg(2);
            saveProgressBody(w);
            w.end();
        }
    }

    public void saveProgressBody(ProtoWriter w) {
        if ((presence & CRITERIA_PRESENT) != 0) w.uint32(1, criteriaId);
        if ((presence & QUANTITY_PRESENT) != 0) w.uint64(2, quantity);
    }

    /** DB blob → 도메인. 구로 저장된 기존 캐릭터 데이터도 그대로 읽힘 */
    public static UserCard loadFrom(ProtoReader r){
        UserCard p = new UserCard();
        while(!r.isAtEnd()){
            int tag = r.tag();
            switch(tag){
            case (1 << 3) | 0:
                p.set_current_ahcievement_level(r.varint32());
                break;
            case (2 << 3) | 2:
                p.loadProgress(r.subReader());
                break;
            default:
                r.skip(tag & 7);
            }
        }
        return p;
    }

    private void loadProgress(ProtoReader r) {
        // Each occurrence replaces the entire previous submessage, including presence.
        presence = (byte) ((presence | PROGRESS_PRESENT) & ~(CRITERIA_PRESENT | QUANTITY_PRESENT));
        criteriaId = 0;
        quantity = 0L;
        while (!r.isAtEnd()) {
            int tag = r.tag();
            switch (tag) {
            case (1 << 3) | 0:
                criteriaId = r.varint32();
                presence |= CRITERIA_PRESENT;
                break;
            case (2 << 3) | 0:
                quantity = r.varint64();
                presence |= QUANTITY_PRESENT;
                break;
            default:
                r.skip(tag & 7);
            }
        }
    }

    public int get_criteria_id(){
        requireProgress();
        return criteriaId;
    }

    public boolean onUpdateIsComplete(MonsterBookCard bqsInfo){
        if (bqsInfo == null || !has_progress() || !TrophyTable.hasLevel(achievementLevel)) return false;
        final long achievementQuantity = bqsInfo.getTrophyTable().GetKillCount(achievementLevel);
        if (quantity >= achievementQuantity) return false;
        presence |= QUANTITY_PRESENT;
        return ++quantity == achievementQuantity;
    }

    public long getCurrentQuantity(){
        requireProgress();
        return quantity;
    }

    private void requireProgress() {
        if (!has_progress()) throw new NullPointerException("criteria progress is absent");
    }

    public void increase_current_achievement_level(){
        ++achievementLevel;
    }

    public int get_current_ahcievement_level(){
        return achievementLevel;
    }
    public void set_current_ahcievement_level(int current_ahcievement_level){
        presence |= LEVEL_PRESENT;
        achievementLevel = current_ahcievement_level;
    }
    public boolean has_current_ahcievement_level(){
        return (presence & LEVEL_PRESENT) != 0;
    }
    public void setProgress(int criteriaId, long quantity) {
        this.criteriaId = criteriaId;
        this.quantity = quantity;
        presence |= PROGRESS_PRESENT | CRITERIA_PRESENT | QUANTITY_PRESENT;
    }
    public boolean has_progress(){
        return (presence & PROGRESS_PRESENT) != 0;
    }

    public void dispose(){
        criteriaId = 0;
        quantity = 0L;
        presence = 0;
    }
}
