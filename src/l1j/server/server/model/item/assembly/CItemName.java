// 아이템 상태와 수량을 반영해 화면에 표시할 이름을 만든다.
package l1j.server.server.model.item.assembly;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.collection.CollectionObject;
import l1j.server.server.model.item.collection.loader.CollectionLoadManager;
import l1j.server.server.model.item.collection.loader.CollectionSystemLoader;
import l1j.server.server.model.item.pride.PrideInfo;
import l1j.server.server.model.item.pride.PrideLoadManager;
import l1j.server.server.model.world.instance.inn.InnHelper;
import l1j.server.server.templates.CItemConstInfo;

final class CItemName {
    private CItemName() {}

    static String view(CItem item, int count) {
        if (PrideLoadManager.USE_PRIDE_SYSTEM && item.getItemId() == PrideLoadManager.PRIDE_ITEM_ID) {
            PrideInfo pInfo = PrideLoadManager.getInstance().get_pride(item.getId());
            if (pInfo != null)
                return pInfo.get_target_name() + "의 자존심";
        }

        StringBuilder name = new StringBuilder(64);

        if (item.isSpecialEnchantable()) {
            name.append("\\f3");
        }
        appendNumberedName(item, name, count);
        final CItemConstInfo template = item.getItem();
        final int itemType2 = template.getType2();
        final int itemType = template.getType();
        final int itemId = template.getItemId();

        if (itemType2 == 0 && itemType == 2) {
            if (item.isNowLighting()) {
                name.append(" ($10)");
            }
            if ((itemId == 40001 || itemId == 40002 || itemId == 7005) && item.getRemainingTime() <= 0) {
                name.append(" ($11)");
            }
        }

        if (itemId == InnHelper.INN_KEYID) {
            name.append(" (").append(item.getHotel_Town()).append(')');
        }

        if (item.isEquipped()) {
            if (itemType2 == 1) {
                name.append(" ($9)");
            } else if (itemType2 == 2) {
                name.append(" ($117)");
            } else if (itemType2 == 0 && itemType == 11) {
                name.append(" ($117)");
            }
        }

        if (itemType2 == 0 && itemType == 0) {
            final User owner = item._cha;
            if (owner != null && owner.getInventory().getArrowItemId() == item.getItemId()) {
                name.append(" ($117)");
            }
        }

        return name.toString();
    }

    static String numbered(CItem item, int count) {
        StringBuilder name = new StringBuilder(48);
        appendNumberedName(item, name, count);
        return name.toString();
    }

    private static void appendNumberedName(CItem item, StringBuilder name, int count) {
        final CItemConstInfo template = item.getItem();
        final int itemType2 = template.getType2();
        final int itemId = template.getItemId();
        final boolean identified = item.isIdentified();
        if (identified && (itemType2 == 1 || itemType2 == 2)) {
            name.append(CItem.get_attribute_enchant_description(item.getAttrEnchantLevel()));
            final int enchant = item.getEnchantLevel();
            if (enchant >= 0) name.append('+');
            name.append(enchant).append(' ');
        }
        final String unidentifiedName = identified ? null : switch (itemId) {
            case 900075 -> "$25459";
            case 40008, 140008 -> "$27";
            case 40007 -> "$263";
            case 40006 -> "$28";
            case 40015, 140015 -> "$232";
            case 40012 -> "$238";
            case 40011 -> "$235";
            case 40010, 140010 -> "$237";
            default -> null;
        };
        if (unidentifiedName != null) {
            name.append(unidentifiedName);
        } else if (itemId == CollectionLoadManager.CTSYSTEM_LOAD_ID) {
            CollectionObject obj = CollectionSystemLoader.getInstance().get(item.getId());
            if (obj == null)
                name.append(template.getNameId());
            else
                name.append("[").append(obj.name).append("]봉인 구슬");
        } else {
            name.append(template.getNameId());
        }

        if (item.isSpecialEnchantable()) {
            for (int i = 1; i <= 3; ++i) {
                if (item.getSpecialEnchant(i) == 0) {
                    break;
                }
                switch (item.getSpecialEnchant(i)) {
                case CItem.CHAOS_SPIRIT:
                    name.append("[혼돈] ");
                    break;
                case CItem.CORRUPT_SPIRIT:
                    name.append("[타락] ");
                    break;
                case CItem.BALLACAS_SPIRIT:
                    name.append("[발라카스] ");
                    break;
                case CItem.ANTARAS_SPIRIT:
                    name.append("[안타라스] ");
                    break;
                case CItem.LINDBIOR_SPIRIT:
                    name.append("[린드비오르] ");
                    break;
                case CItem.PAPURION_SPIRIT:
                    name.append("[파푸리온] ");
                    break;
                case CItem.DEATHKNIGHT_SPIRIT:
                    name.append("[데스나이트] ");
                    break;
                case CItem.BAPPOMAT_SPIRIT:
                    name.append("[바포메트] ");
                    break;
                case CItem.BALLOG_SPIRIT:
                    name.append("[발록] ");
                    break;
                case CItem.ARES_SPIRIT:
                    name.append("[아레스] ");
                    break;
                }
            }
        }

        if (identified) {
            if (template.getMaxChargeCount() > 0) {
                name.append(" (").append(item.getChargeCount()).append(')');
            }
            if (itemId == 20383) {
                name.append(" (").append(item.getChargeCount()).append(')');
            }
            if (template.getMaxUseTime() > 0 && itemType2 != 0) {
                name.append(" [").append(item.getRemainingTime()).append(']');
            }
        }
        if (count > 1) {
            name.append(" (").append(count).append(')');
        }
    }
}
