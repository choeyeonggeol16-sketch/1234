// 펫 경주에서 함정을 밟은 참가자에게 무작위 변신 등의 효과를 적용한다.
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CRacing;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CBuffUtil;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.network.core.sc.packet.SC_GameList;
import l1j.server.server.model.network.core.sc.packet.SC_GameRanking;
import l1j.server.server.model.network.core.sc.packet.SC_GameRap;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.Dice;

public class CPetRaceTrap extends CTrap {
    private static final int[] TRANSFORM_GFX = {
        4038, 1540, 929, 934, 979, 3134, 3211, 3918,
        938, 2145, 1022, 4133, 3199, 1052, 3107, 3132,
        3178, 3184, 3156, 945, 1649, 55, 2541, 1642,
        4168, 29, 3188, 3918, 1245, 2001, 1590
    };
	private final Dice _dice;
	private final int _base;
	private final int _diceCount;
	private final String _type;
	private final int _delay;
	private final int _time;
	private final int _damage;

	public void ListUpdate(){
		User[] players = CRacing.getInstance().toArray(0);
		for (int i = 0; i < players.length; i++) SC_GameList.send(players[i].getNetConnection(), i, players);
	}

	private boolean refreshList(User pc, int previous, int checkpoint) {
		if (!CRacing.getInstance().advanceCheckpoint(pc, previous, checkpoint)) return false;
		ListUpdate();
		return true;
	}

	public CPetRaceTrap(CWorldTrapInfo info) {
		super(info);

		_dice = new Dice(info.dice());
		_base = info.base();
		_diceCount = info.diceCount();
		_type = info.poisonType();
		_delay = info.poisonDelay();
		_time = info.poisonTime();
		_damage = info.poisonDamage();
	}

	@Override
	public void Activate(User c, CWorldObject trapObj) {
		sendEffect(trapObj);

		if(_type.equals("a")){
			CRacing racing = CRacing.getInstance();
			if(refreshList(c, racing.일반, racing.순위01)){
			}else if(refreshList(c, racing.순위10, racing.순위11)){
			}else if(refreshList(c, racing.순위20, racing.순위21)){
			}else if(refreshList(c, racing.순위30, racing.순위31)){
			}
		}else if(_type.equals("b")){
			CRacing racing = CRacing.getInstance();
			if(refreshList(c, racing.순위01, racing.순위02)){
			}else if(refreshList(c, racing.순위11, racing.순위12)){
			}else if(refreshList(c, racing.순위21, racing.순위22)){
			}else if(refreshList(c, racing.순위31, racing.순위32)){
			}
		}else if(_type.equals("c")){
			CRacing racing = CRacing.getInstance();
			if(refreshList(c, racing.순위02, racing.순위03)){
			}else if(refreshList(c, racing.순위12, racing.순위13)){
			}else if(refreshList(c, racing.순위22, racing.순위23)){
			}else if(refreshList(c, racing.순위32, racing.순위33)){
			}
		}else if(_type.equals("f")) {
			CRacing racing = CRacing.getInstance();
			if(refreshList(c, racing.순위03, racing.순위10)){
				SC_GameRap.send(c, 2);
			}else if(refreshList(c, racing.순위13, racing.순위20)){
				SC_GameRap.send(c, 3);
			}else if(refreshList(c, racing.순위23, racing.순위30)){
				SC_GameRap.send(c, 4);
			}else if(refreshList(c, racing.순위33, racing.순위99)){
				if(racing.size(racing.순위99) == 1){
					SC_SystemMessage.send(c, "1등 하셨습니다.");
					SC_GameRanking.send(c, c.getName());
				}else{
					SC_SystemMessage.send(c, racing.size(racing.순위99) + " 등 하셨습니다.");
				}
				c.getInventory().CreateOrAddItem(41308, 1);

				if(GameRandom.isWinning(100, 33))
				{
					CItem item = c.getInventory().CreateOrAddItem(3000024, 1);
					if (item != null) SC_ServerMessage.send(c, 403, item.getNumberedName(1));
				}

				racing.endGame();
			}
		}else if (_type.equals("g") || _type.equals("h")) {
			c.Transform(TRANSFORM_GFX[GameRandom.nextInt(TRANSFORM_GFX.length)], 30, TransformType.NPC, false);
		}else if (_type.equals("i")) {
			int time = 15;

			CBuffUtil.haste(c, time * 1000);
			CBuffUtil.brave(c, time * 1000);
		}else if (_type.equals("j")) {
			int time = 150;

			CBuffUtil.haste(c, time * 1000);
			CBuffUtil.brave(c, time * 1000);
		}
	}

	public Dice get_dice() {
		return _dice;
	}

	public int get_base() {
		return _base;
	}

	public int get_diceCount() {
		return _diceCount;
	}

	public int get_delay() {
		return _delay;
	}

	public int get_time() {
		return _time;
	}

	public int get_damage() {
		return _damage;
	}
}
