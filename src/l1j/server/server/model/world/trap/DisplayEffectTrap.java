// 함정이 발동하면 대상의 화면에 지정된 효과를 표시한다.
package l1j.server.server.model.world.trap;

import java.util.Collection;
import java.util.Objects;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_DisplayEffect;
import l1j.server.server.model.world.CWorldWork;

public class DisplayEffectTrap extends AbstractTrap{
	public static DisplayEffectTrap newInstance(){
		return new DisplayEffectTrap();
	}

	private DisplayEffectTrap(){
	}

	@Override
	public void do_trap(User pc) {
		SC_DisplayEffect.send(pc, get_asset_id());
	}

	@Override
	public void do_traps(User[] pc_array) {
		int asset_id = get_asset_id();
        Objects.requireNonNull(pc_array);

		CSharedBroadcast.sendWrittenArrayBestEffort(pc_array,SC_DisplayEffect.nativeWriter(asset_id));

		if(asset_id == SC_DisplayEffect.QUAKE_DISPLAY){
			CWorldWork.scheduleRequired(new Runnable(){
				@Override
				public void run(){
					CSharedBroadcast.sendWrittenArrayBestEffort(pc_array,SC_DisplayEffect.nativeWriter(asset_id));
				}
			}, 1000L);
		}else{
		}

	}

	@Override
	public void do_traps(Collection<User> pc_collections) {
		do_traps(pc_collections.toArray(new User[pc_collections.size()]));
	}
}
