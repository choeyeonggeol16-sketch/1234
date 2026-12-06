package l1j.server.server.logd;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import l1j.server.server.datatables.MapsTable;
import l1j.server.server.logd.CLogRecord.Chat;
import l1j.server.server.logd.CLogRecord.DirectedChat;
import l1j.server.server.logd.CLogRecord.DogFightTicket;
import l1j.server.server.logd.CLogRecord.Pvp;
import l1j.server.server.logd.CLogRecord.FileKey;
import l1j.server.server.logd.CLogRecord.ItemAction;
import l1j.server.server.logd.CLogRecord.ItemOutcome;
import l1j.server.server.logd.CLogRecord.ItemRecord;
import l1j.server.server.logd.CLogRecord.Kind;
import l1j.server.server.logd.CLogRecord.Level;
import l1j.server.server.logd.CLogRecord.Line;
import l1j.server.server.logd.CLogRecord.Shop;
import l1j.server.server.logd.CLogRecord.Text;
import l1j.server.server.logd.CLogRecord.Trade;

final class CLogFormatter {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);

    private CLogFormatter() {}

    static Line WriteLog(CLogRecord record, ZoneId zone) {
        final ZonedDateTime time = Instant.ofEpochMilli(record.timestamp()).atZone(zone);
        final Kind kind = record.kind();
        final String text;
        if (kind == Kind.CONSOLE) {
            text = ((Text) record).text();
        } else {
            final StringBuilder out = new StringBuilder(128);
            if (kind == Kind.SHOP) out.append('[');
            TIME.formatTo(time, out);
            switch (record) {
                case Text value -> appendSingleLine(out.append('\t'), value.text());
                case Chat value -> appendChat(out, value);
                case DirectedChat value -> appendDirectedChat(out, value);
                case Shop value -> appendShop(out, value);
                case DogFightTicket value -> appendDogFightTicket(out, value);
                case Pvp value -> appendPvp(out, value);
                case Level value -> {
                    appendCharacter(out.append('\t'), value.account(), value.character());
                    out.append("\tLevelUp ").append(value.level());
                }
                case ItemOutcome value -> appendOutcome(out, value);
                case Trade value -> appendTrade(out, value);
                case ItemAction value -> appendAction(out, value);
            }
            text = out.append("\r\n").toString();
        }
        return new Line(new FileKey(time.toLocalDate(), kind.filename), kind.view, text);
    }

    private static void appendChat(StringBuilder out, Chat value) {
        out.append(switch (value.kind()) {
            case CLAN_CHANNEL -> "\t혈맹\t[";
            case GLOBAL -> "\t전체\t[";
            case PARTY -> "\t파티\t[";
            default -> throw new IllegalStateException("Unexpected chat kind " + value.kind());
        });
        appendSingleLine(out, value.character());
        appendSingleLine(out.append("]\t"), value.message());
    }

    private static void appendDirectedChat(StringBuilder out, DirectedChat value) {
        if (value.kind() == Kind.CLAN) {
            appendSingleLine(out.append("\t혈맹("), value.first());
            out.append(")\t[");
        } else {
            appendSingleLine(out.append("\t귓말\t["), value.first());
            out.append("] -> [");
        }
        appendSingleLine(out, value.second());
        appendSingleLine(out.append("]\t"), value.message());
    }

    private static void appendShop(StringBuilder out, Shop value) {
        appendSingleLine(out.append("] 엔피씨 : "), value.npc());
        appendSingleLine(out.append(", 캐릭명 : "), value.character());
        appendSingleLine(out.append(", 아이템 : "), value.item());
        out.append(", 갯수 : ").append(value.count()).append(", 가격 : ").append(value.price());
    }

    private static void appendDogFightTicket(StringBuilder out, DogFightTicket value) {
        out.append("\t투견:").append(value.selling() ? "판매" : "구매");
        out.append("\t캐릭터ID:").append(value.characterId());
        appendSingleLine(out.append("\t캐릭명:"), value.character());
        out.append("\t티켓ID:").append(value.itemId());
        appendSingleLine(out.append("\t티켓:"), value.itemName());
        out.append("\t수량:").append(value.count());
        out.append("\t기준단가:").append(value.ticketPrice());
        out.append("\t총액:").append(value.totalPrice());
    }

    private static void appendPvp(StringBuilder out, Pvp value) {
        out.append("\t공격자ID=").append(value.killerId());
        appendSingleLine(out.append("\t공격자="), value.killer());
        out.append("\tKill=").append(value.killCount()).append("\t피해자ID=").append(value.victimId());
        appendSingleLine(out.append("\t피해자="), value.victim());
        out.append("\tDeath=").append(value.deathCount());
    }

    private static void appendOutcome(StringBuilder out, ItemOutcome value) {
        if (value.kind() == Kind.WAREHOUSE) {
            appendSingleLine(out.append("\t창고:"), value.result());
            appendCharacter(out.append('\t'), value.account(), value.character());
        } else {
            appendCharacter(out.append('\t'), value.account(), value.character());
            appendSingleLine(out.append('\t'), value.result());
        }
        appendItem(out.append('\t'), value);
    }

    private static void appendTrade(StringBuilder out, Trade value) {
        appendSingleLine(out.append('\t'), value.result());
        appendCharacter(out.append('\t'), value.fromAccount(), value.fromName());
        appendItem(out.append('\t'), value);
        appendCharacter(out.append('\t'), value.toAccount(), value.toName());
    }

    private static void appendAction(StringBuilder out, ItemAction value) {
        appendSingleLine(out.append('\t'), value.action());
        appendCharacter(out.append('\t'), value.account(), value.character());
        appendItem(out.append('\t'), value);
        appendMap(out.append("\t["), value.mapId());
        out.append(']');
    }

    private static void appendCharacter(StringBuilder out, String account, String character) {
        appendSingleLine(out, account);
        appendSingleLine(out.append(":["), character);
        out.append(']');
    }

    private static void appendItem(StringBuilder out, ItemRecord value) {
        out.append('[').append(value.objectId()).append(']');
        final int enchant = value.enchant();
        if (enchant > 0) out.append('+');
        if (enchant != 0) out.append(enchant);
        appendSingleLine(out, value.itemName());
        if (value.stackable()) out.append('(').append(value.count()).append(')');
    }

    private static void appendMap(StringBuilder out, short id) {
        try {
            final String name = MapsTable.getInstance().getMapName(id);
            if (name != null) {
                appendSingleLine(out, name);
                return;
            }
        } catch (RuntimeException unavailable) {
            // Map data can be unavailable during startup or shutdown.
        }
        out.append(id);
    }

    private static void appendSingleLine(StringBuilder out, String value) {
        if (value == null) {
            out.append("null");
            return;
        }
        final int carriage = value.indexOf('\r');
        final int newline = value.indexOf('\n');
        if (carriage < 0 && newline < 0) {
            out.append(value);
            return;
        }
        final int first = carriage < 0 ? newline : newline < 0 ? carriage : Math.min(carriage, newline);
        int start = 0;
        for (int i = first; i < value.length(); i++) {
            final char ch = value.charAt(i);
            if (ch == '\r' || ch == '\n') {
                out.append(value, start, i).append('\\').append(ch == '\r' ? 'r' : 'n');
                start = i + 1;
            }
        }
        out.append(value, start, value.length());
    }
}
