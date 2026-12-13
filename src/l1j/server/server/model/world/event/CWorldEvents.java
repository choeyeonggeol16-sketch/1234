// 서버 시작 시 경주와 선박 운항, 예약 공지 등 월드 일정을 등록한다.
package l1j.server.server.model.world.event;

import l1j.server.Config;
import l1j.server.server.Controller.잊섬Controller;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMaker;
import l1j.server.server.model.rank.CPledgeRanking;
import l1j.server.server.model.shop.NpcShopManager;
import l1j.server.server.model.world.announcement.CAnnounceTimer;
import l1j.server.server.model.world.announcement.CReservationAnnounceTimer;
import l1j.server.server.model.world.event.bugrace.CBugRace;
import l1j.server.server.model.world.instance.dungeon.tower.bosscontroller.CReservationNPCSpawnTimer;
import l1j.server.server.model.world.residence.CWorldAgitTimer;
import l1j.server.server.model.world.town.CResidenceSettlement;
import l1j.server.server.model.world.transport.CShipController;

public final class CWorldEvents {
    private CWorldEvents() {}

    public static void Load() {
        final var manager = CEventManager.getInstance();
        final CBugRace race = CBugRace.getInstance();
        if (manager.GetEvent(race.GetEventId()) != race) manager.Reload(race);
        CShipController.Start();
        CPledgeRanking.getInstance().start();
        CReservationAnnounceTimer.Reload();
        CReservationNPCSpawnTimer.Start();
        CBossNpcMaker.start();
        if (Config.Use_Show_Announcecycle) CAnnounceTimer.getInstance().reload();
        CEventMatchMgr.Init();
        잊섬Controller.Init();
        if (Config.AUTO_GM_SHOP) NpcShopManager.getInstance().start();
        manager.Reload(new CEvent("residence-clock", CEvent.Type.ET_MAINTENANCE, false) {
            @Override protected long Init(long now) {
                CWorldAgitTimer.start();
                CResidenceSettlement.getInstance().start(CGameTime.getInstance());
                return DONE;
            }

            @Override protected long DoTickAction(long now) { return DONE; }

            @Override protected void Stop() {
                CWorldAgitTimer.stop();
                CResidenceSettlement.getInstance().stop();
            }
        });
    }
}
