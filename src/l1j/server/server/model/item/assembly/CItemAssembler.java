// 아이템 설명창에 표시할 옵션과 만료 시간을 구성한다.
package l1j.server.server.model.item.assembly;

import java.util.Date;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.utils.ItemPresentOutStream;

public final class CItemAssembler {
    enum TooltipView { FULL, COMPACT, BRIEF, DOLL_ICON }

    @SuppressWarnings("deprecation")
    private static final long LEGACY_TIME_ORIGIN_MS = Date.parse("January 1, 2017 0:00:00");

    private CItemAssembler() {}

    static void writeTooltip(CItem item, int type, User owner, TooltipView view,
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

    private static void appendExpiry(CItem item, ItemPresentOutStream output) {
        final var endTime = item.GetEndTimeValue();
        if (endTime != null && item.isIdentified()) {
            output.writeC(61);
            output.writeD((endTime.epochMillis() - LEGACY_TIME_ORIGIN_MS) / 1_000L * 6L);
        }
    }
}
