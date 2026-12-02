package l1j.server.server.model.item.assembly;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.utils.ItemPresentOutStream;

public final class CItemAssemblerSendToCLNT {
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
        try (ItemPresentOutStream out = borrowItemInfo(item, item._cha, false)) {
            return out.getBytes();
        }
    }

    public static byte[] AssembleBriefItemInfo(L1ItemInstance item) {
        try (ItemPresentOutStream out = item.getItem().getType2() == 0
                ? borrowBriefItemInfo(item) : borrowItemInfo(item, item._cha, true)) {
            return out.getBytes();
        }
    }

    public static byte[] assembleInventoryStatus(L1ItemInstance item) {
        try (ItemPresentOutStream out = BorrowInventoryStatus(item)) {
            return out.getBytes();
        }
    }

    public static ItemPresentOutStream BorrowInventoryStatus(L1ItemInstance item) {
        if (item.getItem().getType2() == 0 && EtcItemPresentation.hasBrief(item.getItemId())) {
            return borrowBriefItemInfo(item);
        }
        return borrowItemInfo(item, item._cha, false);
    }

    public static byte[] AssembleItemForPc(L1ItemInstance item, L1PcInstance pc) {
        try (ItemPresentOutStream out = borrowItemInfo(item, pc, true)) {
            return out.getBytes();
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
        final ItemPresentOutStream full = borrowItemInfo(item, item._cha != null ? item._cha : pc, false);
        if (full.size() <= 255) return full;
        full.close();
        if (pc == null) return null;
        final ItemPresentOutStream compact = borrowItemInfo(item, pc, true);
        if (compact.size() <= 255) return compact;
        compact.close();
        return null;
    }

    private static ItemPresentOutStream borrowItemInfo(L1ItemInstance item, L1PcInstance owner, boolean compact) {
        final ItemPresentOutStream out = ItemPresentOutStream.borrow();
        try {
            CItem.AssembleItemInfoImpl(item, owner, compact, out);
            return out;
        } catch (RuntimeException | Error failure) {
            out.close();
            throw failure;
        }
    }

    private static ItemPresentOutStream borrowBriefItemInfo(L1ItemInstance item) {
        final ItemPresentOutStream out = ItemPresentOutStream.borrow();
        try {
            CItem.AssembleBriefItemInfoImpl(item, out);
            return out;
        } catch (RuntimeException | Error failure) {
            out.close();
            throw failure;
        }
    }
}
