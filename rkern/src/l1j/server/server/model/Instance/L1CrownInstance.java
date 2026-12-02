package l1j.server.server.model.Instance;


import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.siege.CCastle;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.templates.L1Npc;

public class L1CrownInstance extends L1NpcInstance {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;
	public L1CrownInstance(L1Npc template) {
		super(template);
	}

	@Override
	public synchronized void onAction(L1PcInstance player) {
		if(_destroyed)
			return;
		try{
			L1Clan clan = player.getClan();
			if(clan == null || clan.getCurrentWar() == null){
				return;
			}
			
//			}

		
			if(player.getClanid() == 0 || !player.isCrown())
				return;
			if (player.getCurrentSpriteId() != 0 && player.getCurrentSpriteId() != 1) {
				SC_SystemMessage.send(player, "변신을 해제 하셔야 면류관 획득이 가능합니다.");
			
				return;
			} 
			
			clan = CWorld.getInstance().getClan(player.getClanid());
			if(clan == null || clan.getLeaderId() != player.getId())
				return;
			else if(clan.getCastleId() != 0){
				SC_ServerMessage.send(player, 474);	// 이미 성을 보유
				return;
			}
			if(!checkRange(player))
				return;

			// 크라운의 좌표로부터 castle_id를 취득
			int castle_id = L1CastleLocation.getCastleId(getX(), getY(), getMapId());
			if (!(clan.getCurrentWar() instanceof CCastle siege)
					|| siege.getCastleId() != castle_id) {
				SC_SystemMessage.send(player, "선포되어 있지 않습니다.");
				return;
			}
			
			if (!CCastleSiegeManager.getInstance().requestCapture(siege, clan, this)) {
				SC_SystemMessage.send(player, "성 점령을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
			}
		}catch(Exception e){
			e.printStackTrace();
		}
	}

	@Override
	public void deleteMe() {
		_destroyed = true;
        final var inventory = getInventoryIfPresent();
        if (inventory != null) inventory.clearItems();
		allTargetClear();
		_master = null;
		CWorld.getInstance().removeVisibleObject(this);
		CWorld.getInstance().removeObject(this);
		try {
		try (var sharedRemove = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
		        SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
		for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(this)) {
			if (pc == null) {
				continue;
			}

			pc.removeKnownObject(this);

			l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedRemove, pc);
		}
		}
		} finally {
			removeAllKnownObjects();
		}
	}

	private boolean checkRange(L1PcInstance pc) {
		return getMap() == pc.getMap()
				&& (getX() - 1 <= pc.getX() && pc.getX() <= getX() + 1 && getY() - 1 <= pc.getY()
				&& pc.getY() <= getY() + 1);
	}
}
