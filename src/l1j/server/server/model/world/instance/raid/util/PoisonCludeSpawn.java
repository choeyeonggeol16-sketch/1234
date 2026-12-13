// 대상 주변의 마름모꼴 범위에 레이드 독구름을 배치한다.
package l1j.server.server.model.world.instance.raid.util;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.templates.CNPCClassConst;

public class PoisonCludeSpawn implements Runnable{
	private static String _exceptionMessage 			= "[" + PoisonCludeSpawn.class.getName() + "] data not found posionId : %d";
	private static final int		POISON_MATRIX_SIZE 	= 5;
	private static final int[][] 	POISON_MATRIX		= new int[][]{
		{0,0,1,0,0},
		{0,1,1,1,0},
		{1,1,1,1,1},
		{0,1,1,1,0},
		{0,0,1,0,0},
	};

	private CCreature 	_cha;
	private int				_pid;
	private int				_duration;
	private int				_x;
	private int				_y;
	public PoisonCludeSpawn(CCreature cha, int x, int y, int poisonId, int duration){
		_cha 		= cha;
		_pid		= poisonId;
		_duration	= duration;
		_x			= x;
		_y			= y;
	}

	@Override
	public void run(){
		try{
			CNPCClassConst poison = CObjectDB.GetNPC(_pid);
			if(poison == null)
				throw new NullPointerException(String.format(_exceptionMessage, _pid));

			int					mid		= _cha.getMapId();
			int					cx		= 0;
			int					cy		= 0;
			CRaidPoison npc 	= null;

			cx 	= _x - (POISON_MATRIX_SIZE / 2);
			cy	= _y - (POISON_MATRIX_SIZE / 2);
			for(int row = 0; row < POISON_MATRIX_SIZE; row++){
				for(int col = 0; col < POISON_MATRIX_SIZE; col++){
					if(POISON_MATRIX[row][col] == 0)
						continue;

					npc = new CRaidPoison(poison);
					npc.setId(IdFactory.getInstance().nextId());
					npc.setCurrentSprite(poison.get_gfxid());
					npc.setX(cx + row);
					npc.setY(cy + col);
					npc.setHomeX(cx + row);
					npc.setHomeY(cy + col);
					npc.setHeading(0);
					npc.setMap((short)mid);
					CWorld.getInstance().storeAndEnterWorld(npc);
					npc.startTimedDelete(_duration);
					if(_cha instanceof CMonster)
						npc.setOwner((CMonster)_cha);
				}
			}
		}catch(Exception e){
			e.printStackTrace();
		}
	}
}
