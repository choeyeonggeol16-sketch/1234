package l1j.server.server.logd;

import java.time.LocalDate;

/** Captures only the immutable fields each kind of event needs. */
sealed interface CLogRecord {
    Kind kind();
    long timestamp();

    enum View { NONE, SHOP, CLAN, GLOBAL, PARTY, WHISPER, ENCHANT, TRADE, WAREHOUSE, PICKUP, HISTORY }

    enum Kind {
        SHOP(true, "NPC상점.txt", View.SHOP),
        DOGFIGHT(true, "투견.txt", View.SHOP),
        DOGFIGHT_RESULT(true, "투견.txt", View.HISTORY),
        BUG_RACE(true, "경주.txt", View.HISTORY),
        REPORT(true, "신고.txt", View.HISTORY),
        PVP(true, "킬데스.txt", View.HISTORY),
        UB_SCORE(true, "무한대전.txt", View.HISTORY),
        CLAN(false, "채팅.txt", View.CLAN),
        CLAN_CHANNEL(false, "채팅.txt", View.CLAN),
        GLOBAL(false, "채팅.txt", View.GLOBAL),
        PARTY(false, "채팅.txt", View.PARTY),
        WHISPER(false, "채팅.txt", View.WHISPER),
        COMMAND(true, "명령어.txt", View.NONE),
        CONNECTION(true, "로그인.txt", View.NONE),
        ERROR(false, "에러로그.txt", View.NONE),
        ENCHANT(true, "인챈트.txt", View.ENCHANT),
        TRADE(true, "교환,시장.txt", View.TRADE),
        CHECK_TRADE(true, "수표거래.txt", View.TRADE),
        WAREHOUSE(true, "창고.txt", View.WAREHOUSE),
        ITEM(true, "아이템로그.txt", View.NONE),
        PICKUP(true, "아이템로그.txt", View.PICKUP),
        LEVEL(true, "레벨업.txt", View.NONE),
        CONSOLE(false, "CMD.txt", View.NONE);

        final boolean audit;
        final String filename;
        final View view;

        Kind(boolean audit, String filename, View view) {
            this.audit = audit;
            this.filename = filename;
            this.view = view;
        }
    }

    record Text(Kind kind, String text, long timestamp) implements CLogRecord {}

    record Chat(Kind kind, String character, String message, long timestamp) implements CLogRecord {}

    // Clan name/character for clan chat, sender/recipient for whisper.
    record DirectedChat(Kind kind, String first, String second, String message, long timestamp)
            implements CLogRecord {}

    record Shop(String npc, String character, String item, int count, long price, long timestamp)
            implements CLogRecord {
        @Override public Kind kind() { return Kind.SHOP; }
    }

    record DogFightTicket(boolean selling, int characterId, String character, int itemId,
            String itemName, int count, int ticketPrice, int totalPrice, long timestamp)
            implements CLogRecord {
        @Override public Kind kind() { return Kind.DOGFIGHT; }
    }

    record Pvp(int killerId, String killer, int killCount, int victimId, String victim,
            int deathCount, long timestamp) implements CLogRecord {
        @Override public Kind kind() { return Kind.PVP; }
    }

    record Level(String account, String character, int level, long timestamp) implements CLogRecord {
        @Override public Kind kind() { return Kind.LEVEL; }
    }

    sealed interface ItemRecord extends CLogRecord {
        int objectId();
        int enchant();
        String itemName();
        boolean stackable();
        int count();
    }

    record ItemOutcome(Kind kind, String result, String account, String character,
            int objectId, int enchant, String itemName, boolean stackable, int count, long timestamp)
            implements ItemRecord {}

    record Trade(Kind kind, String result, String fromAccount, String fromName,
            int objectId, int enchant, String itemName, boolean stackable, int count,
            String toAccount, String toName, long timestamp)
            implements ItemRecord {}

    record ItemAction(Kind kind, String action, String account, String character,
            int objectId, int enchant, String itemName, boolean stackable, int count, short mapId,
            long timestamp) implements ItemRecord {}

    record FileKey(LocalDate date, String name) {}
    record Line(FileKey file, View view, String text) {}
}
