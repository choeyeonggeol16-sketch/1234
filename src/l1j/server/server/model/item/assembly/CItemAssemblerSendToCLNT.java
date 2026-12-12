package l1j.server.server.model.item.assembly;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.assembly.CItem.TooltipView;
import l1j.server.server.utils.ItemPresentOutStream;

public final class CItemAssemblerSendToCLNT {
    private static final Logger LOG = Logger.getLogger(CItemAssemblerSendToCLNT.class.getName());
    private static final int MAX_LEGACY_TOOLTIP = 255;
    private static final byte[] EMPTY = new byte[0];

    private CItemAssemblerSendToCLNT() {}

    public static void initialize() {
        EtcItemPresentation.initialize();
    }

    public static String AssembleViewName(L1ItemInstance item, int count) {
        return CItemName.view(item, count);
    }

    public static String AssembleNumberedName(L1ItemInstance item, int count) {
        return CItemName.numbered(item, count);
    }

    public static byte[] AssembleItemInfo(L1ItemInstance item) {
        try (ItemPresentOutStream out = borrowItemInfo(item, item._cha, TooltipView.FULL, false)) {
            return out == null ? EMPTY : out.getBytes();
        }
    }

    /** Summon-icon tooltip: render the full item, using text option 39 for doll proc descriptions. */
    public static byte[] AssembleDollIcon(L1ItemInstance item) {
        try (ItemPresentOutStream out = borrowItemInfo(item, item._cha, TooltipView.DOLL_ICON, false)) {
            return out == null ? EMPTY : out.getBytes();
        }
    }

    public static byte[] AssembleBriefItemInfo(L1ItemInstance item) {
        try (ItemPresentOutStream out = borrowItemInfo(item, item._cha, TooltipView.BRIEF, false)) {
            return out == null ? EMPTY : out.getBytes();
        }
    }

    public static byte[] assembleInventoryStatus(L1ItemInstance item) {
        try (ItemPresentOutStream out = BorrowInventoryStatus(item)) {
            return out == null ? null : out.getBytes();
        }
    }

    public static ItemPresentOutStream BorrowInventoryStatus(L1ItemInstance item) {
        final TooltipView view = item.getItem().getType2() == 0 && EtcItemPresentation.hasBrief(item.getItemId())
                ? TooltipView.BRIEF : TooltipView.FULL;
        return borrowItemInfo(item, item._cha, view, false);
    }

    public static byte[] AssembleItemForPc(L1ItemInstance item, L1PcInstance pc) {
        try (ItemPresentOutStream out = borrowItemInfo(item, pc, TooltipView.COMPACT, false)) {
            return out == null ? EMPTY : out.getBytes();
        }
    }

    /** Legacy packets carry the tooltip length in a single unsigned byte. */
    public static byte[] AssembleLegacyStatus(L1ItemInstance item, L1PcInstance pc) {
        try (ItemPresentOutStream out = BorrowLegacyStatus(item, pc)) {
            return out == null ? null : out.getBytes();
        }
    }

    public static ItemPresentOutStream BorrowLegacyStatus(L1ItemInstance item, L1PcInstance pc) {
        if (item == null || !item.isIdentified()) return null;
        return borrowBounded(item, item._cha != null ? item._cha : pc);
    }

    /** Shop entries are public template previews, including unidentified dummy instances. */
    public static byte[] AssembleShopStatus(L1ItemInstance preview) {
        try (ItemPresentOutStream out = borrowBounded(preview, preview._cha)) {
            return out == null ? EMPTY : out.getBytes();
        }
    }

    private static ItemPresentOutStream borrowBounded(L1ItemInstance item, L1PcInstance owner) {
        final ItemPresentOutStream full = borrowItemInfo(item, owner, TooltipView.FULL, true);
        if (full == null) return null;
        if (full.fitToBudget(MAX_LEGACY_TOOLTIP)) return full;
        full.close();
        final ItemPresentOutStream compact = borrowItemInfo(item, owner, TooltipView.COMPACT, true);
        if (compact == null) return null;
        if (compact.fitToBudget(MAX_LEGACY_TOOLTIP)) return compact;
        compact.close();
        LOG.log(Level.WARNING, "Item tooltip exceeds legacy packet budget: {0}", item.getItemId());
        return null;
    }

    private static ItemPresentOutStream borrowItemInfo(L1ItemInstance item, L1PcInstance owner,
            TooltipView view, boolean legacy) {
        final int type = item.getItem().getType2();
        final ItemPresentOutStream out = legacy ? ItemPresentOutStream.borrowLegacy() : ItemPresentOutStream.borrow();
        boolean complete = false;
        try {
            CItem.writeTooltip(item, type, owner, view, out);
            complete = true;
            return out;
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Item tooltip assembly failed for " + item.getItemId(), failure);
            return null;
        } finally {
            if (!complete) out.close();
        }
    }
}
