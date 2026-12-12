package l1j.server.server.model.item.assembly;

import java.util.Date;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.utils.ItemPresentOutStream;

public final class CItem {
    enum TooltipView { FULL, COMPACT, BRIEF, DOLL_ICON }

    @SuppressWarnings("deprecation")
    private static final long LEGACY_TIME_ORIGIN_MS = Date.parse("January 1, 2017 0:00:00");

    private CItem() {}

    static void writeTooltip(L1ItemInstance item, int type, L1PcInstance owner, TooltipView view,
            ItemPresentOutStream out) {
        if (type == 1 || type == 2) {
            EquipmentOptionPresentation.write(item, owner, out, view != TooltipView.FULL && view != TooltipView.DOLL_ICON);
        } else if (type == 0) {
            switch (view) {
                case FULL -> EtcItemPresentation.writeFull(item, owner, out);
                case DOLL_ICON -> EtcItemPresentation.writeDollIcon(item, owner, out);
                case COMPACT -> EtcItemPresentation.writeCompact(item, owner, out);
                case BRIEF -> EtcItemPresentation.writeBrief(item, out);
            }
        }
        appendExpiry(item, out);
    }

    private static void appendExpiry(L1ItemInstance item, ItemPresentOutStream output) {
        final var endTime = item.GetEndTimeValue();
        if (endTime != null && item.isIdentified()) {
            output.writeC(61);
            output.writeD((endTime.epochMillis() - LEGACY_TIME_ORIGIN_MS) / 1_000L * 6L);
        }
    }
}
