// 전체 순위를 확인하고 정상의 가호 효과를 적용한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

import java.sql.Timestamp;
import java.util.Calendar;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class TopRankerBlessingItems {
    private static final Logger LOG = Logger.getLogger(TopRankerBlessingItems.class.getName());
    private TopRankerBlessingItems() {}

@SuppressWarnings("deprecation")
static void 정상의가호(User pc, CItem useItem) {
    if (!pc.is_top_ranker()) {
        pc.sendPackets(String.format("현재 전체 랭킹 %d위 이므로 사용할 수 없습니다.", pc.getRankLevel()));
        pc.getInventory().DeleteItemAmount(useItem);
        return;
    }

    Calendar currentDate = CGameTime.getRealTimeCalendar();
    Timestamp lastUsed = pc.getLastTopBless();
        if (lastUsed == null || currentDate.getTimeInMillis() > lastUsed.getTime() + (1000 * 60 * 60 * 1)) {
        CSkillInfo.pumpStartFromOwner(pc, CSkillId.정상의가호, CSkillInfo.TOP_RANKER_BLESSING_SECONDS);
        pc.setLastTopBless(new Timestamp(currentDate.getTimeInMillis()));
        sendBlessingNotices(pc);
    } else {
        long i = (lastUsed.getTime() + (1000 * 60 * 60 * 1)) - currentDate.getTimeInMillis();
        Calendar cal = (Calendar) currentDate.clone();
        cal.setTimeInMillis(cal.getTimeInMillis() + i);
        SC_SystemMessage.send(pc, i / 60000 + "분 동안(" + cal.getTime().getHours() + ":" + cal.getTime().getMinutes() + " 까지)은 사용할 수 없습니다.");
    }
}

static void 정상의가호2(User pc, CItem useItem) {
    final long now = CGameTime.getRealTimeCalendar().getTimeInMillis();
    final Timestamp lastUsed = pc.getLastTopBless();
    final long nextAllowed = lastUsed == null ? Long.MIN_VALUE : lastUsed.getTime() + 3600000L;
    if (now <= nextAllowed) {
        final long remaining = nextAllowed - now;
        final Calendar cal = CGameTime.getRealTimeCalendar();
        cal.setTimeInMillis(nextAllowed);
        SC_SystemMessage.send(pc, remaining / 60000 + "분 동안(" + cal.get(Calendar.HOUR_OF_DAY)
                + ":" + cal.get(Calendar.MINUTE) + " 까지)은 사용할 수 없습니다.");
        return;
    }

    UseDurableConsume(pc, useItem, () -> {
        CSkillInfo.pumpStartFromOwner(pc, CSkillId.정상의가호, CSkillInfo.TOP_RANKER_BLESSING_SECONDS);
        pc.setLastTopBless(new Timestamp(now));
        try {
            pc.save();
        } catch (RuntimeException saveFailure) {
            LOG.log(Level.WARNING,
                    "Committed top-ranker blessing: character save admission failed", saveFailure);
        }
        ItemActionCompletion.finishCommittedConsumable(pc, useItem);
        sendBlessingNotices(pc);
    });
}

private static void sendBlessingNotices(User pc) {
    try {
        SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 12536, CSkillInfo.TOP_RANKER_BLESSING_SECONDS);
        SC_SkillSound.send(pc, pc.getId(), 12536);
    } catch (RuntimeException noticeFailure) {
        LOG.log(Level.WARNING, "Top-ranker blessing: self notice failed", noticeFailure);
    }
    try {
        SC_SkillSound.broadcast(pc, pc.getId(), 12536);
    } catch (RuntimeException noticeFailure) {
        LOG.log(Level.WARNING, "Top-ranker blessing: broadcast sound failed", noticeFailure);
    }
}
}
