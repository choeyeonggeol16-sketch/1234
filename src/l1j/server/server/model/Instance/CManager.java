// 관리자 명령을 실행할 때 사용할 운영자 캐릭터를 제공한다.
package l1j.server.server.model.Instance;

import l1j.server.Config;
import l1j.server.server.IdFactory;

@SuppressWarnings("serial")
public class CManager extends User{
	private static CManager _instance;
	public static CManager getInstance(){
		if(_instance == null)
			_instance = new CManager();
		return _instance;
	}

	private CManager(){
		setId(IdFactory.getInstance().nextId());
	}

	@Override
	public short getAccessLevel(){
		return (short) Config.\u0047\u004D\u0043\u004F\u0044\u0045;
	}

	@Override
	public String getName(){
		return "매니저";
	}

	@Override
	public void sendPackets(String s){
		System.out.println(s);
	}
}
