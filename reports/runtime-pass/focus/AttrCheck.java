// 속성 강화 표시와 공백을 원래 값과 대조한다.
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.TimeZone;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.item.collection.CollectionItem;
import l1j.server.server.model.network.core.sc.packet.SC_DropItem;
import l1j.server.server.templates.CArmor;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CWeapon;

public final class AttrCheck {
    private static final int[] IDS = {
        6115, 6116, 6117, 14361, 14365, 6118, 6119, 6120, 14362, 14366,
        6121, 6122, 6123, 14363, 14367, 6124, 6125, 6126, 14364, 14368
    };
    private static final int[] ITEMS = { 41051, 20383, 40006, 40007, 40008, 46091,
            40009, 45464, 140006, 140008, 40312, 80500, 40001 };
    private static final long TIME = 1704067200000L;
    private static MessageDigest digest;
    private static int checks;

    private static void expect(String wanted, String got) {
        if (!Objects.equals(wanted, got))
            throw new AssertionError("case " + checks + " expected [" + wanted + "] got [" + got + "]");
        int length = got == null ? -1 : got.length();
        for (int shift = 0; shift < 32; shift += 8) digest.update((byte) (length >>> shift));
        if (got != null) digest.update(got.getBytes(StandardCharsets.UTF_8));
        ++checks;
    }

    private static String attribute(int level) {
        return level > 0 && level <= IDS.length ? "$" + IDS[level - 1] : "";
    }

    private static CItemConstInfo template(int type) {
        CItemConstInfo result = switch (type) {
            case 1 -> new CWeapon();
            case 2 -> new CArmor();
            default -> new CEtcItem();
        };
        result.setType2(type);
        result.setNameId("$468 검");
        return result;
    }

    private static void collection(int type, CItemConstInfo info, int level, int enchant, int count) {
        CollectionItem original = new CollectionItem();
        original.attr = level;
        original.enchant = enchant;
        original.item = info;
        original.count = count;
        String prefix = type == 1 ? attribute(level) : "";
        if (type == 1 || type == 2) prefix += (enchant >= 0 ? "+" : "") + enchant + " ";
        String suffix = count > 1 ? " (" + count : "";
        expect(prefix + info.getNameId() + suffix, original.toString());
    }

    private static String suffix(int id, boolean seen, int count, boolean active) {
        if (count > 1) return " (" + count + ")";
        return switch (id) {
            case 20383 -> seen ? " [27]" : "";
            case 40006, 40007, 40008, 46091, 40009, 45464, 140006, 140008 -> seen ? " (27)" : "";
            case 40312 -> active ? " [01-01 00:00]" : "";
            case 80500 -> active ? " [" + TIME + "]" : "";
            case 40001 -> active ? " ($10)" : "";
            default -> "";
        };
    }

    public static void main(String[] args) throws Throwable {
        Locale.setDefault(Locale.ROOT);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        digest = MessageDigest.getInstance("SHA-256");
        var parse = MethodHandles.privateLookupIn(SC_DropItem.class, MethodHandles.lookup())
                .findStatic(SC_DropItem.class, "parseItemName", MethodType.methodType(String.class, CItem.class));
        var attrField = CItem.class.getDeclaredField("_attrenchantLevel");
        attrField.setAccessible(true);
        int collection = 0;
        for (int type : new int[]{1, 2, 0, 3}) {
            var info = template(type);
            for (int n = -3; n <= 22; ++n) {
                int level = n == -3 ? Integer.MIN_VALUE : n == 22 ? Integer.MAX_VALUE : n;
                for (int enchant : new int[]{-8, 0, 9, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                    for (int count : new int[]{1, 31}) {
                        collection(type, info, level, enchant, count);
                        ++collection;
                        for (int id : ITEMS) {
                            info.setItemId(id);
                            var item = new CItem(info, count);
                            item.setEnchantLevel(enchant);
                            if (level >= 0 && level <= 20) item.setAttrEnchantLevel(level);
                            else attrField.setInt(item, level);
                            item.setChargeCount(27);
                            for (boolean seen : new boolean[]{false, true}) {
                                item.setIdentified(seen);
                                String prefix = "";
                                if (seen && (type == 1 || type == 2)) {
                                    String attr = attribute(level);
                                    prefix = attr.isEmpty() ? " " : attr;
                                    if (enchant != 0) prefix += (enchant > 0 ? "+" : "") + enchant + " ";
                                }
                                for (boolean active : new boolean[]{false, true}) {
                                    item.setNowLighting(active);
                                    if (active) item.SetEndTimeMillis(TIME);
                                    else item.setEndTime(null);
                                    String expected = prefix + info.getNameId() + suffix(id, seen, count, active);
                                    expect(expected, (String) parse.invokeExact(item));
                                }
                            }
                        }
                    }
                }
            }
        }
        System.out.println("PASS collection=" + collection + " drop=" + (checks - collection)
                + " total=" + checks + " SHA256=" + HexFormat.of().formatHex(digest.digest()));
    }
}
