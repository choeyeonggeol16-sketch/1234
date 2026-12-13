// 캐릭터 생성 시 초기 능력치를 검증한다.
package l1j.server.server.utils;

import l1j.server.server.model.Instance.User;

public class CheckInitStat{

	private CheckInitStat(){
	}

	public static boolean CheckPcStat(User pc){
        return pc != null && CheckBaseStats(pc, pc.GetOriginalStatStr(), pc.GetOriginalStatDex(),
                pc.GetOriginalStatCon(), pc.GetOriginalStatInt(), pc.GetOriginalStatWis(),
                pc.GetOriginalStatCha());
    }

    public static boolean CheckBaseStats(User pc, int str, int dex, int con, int intel, int wis, int cha) {
        if (pc.isGm()) return true;
		int basestr = 0;
		int basedex = 0;
		int basecon = 0;
		int baseint = 0;
		int basewis = 0;
		int basecha = 0;
		switch(pc.getType()){
			case 0:
				basestr = 13;
				basedex = 9;
				basecon = 11;
				basewis = 11;
				basecha = 13;
				baseint = 9;
				break;
			case 1:
				basestr = 16;
				basedex = 12;
				basecon = 16;
				basewis = 9;
				basecha = 10;
				baseint = 8;
				break;
			case 2:
				basestr = 10;
				basedex = 12;
				basecon = 12;
				basewis = 12;
				basecha = 9;
				baseint = 12;
				break;
			case 3:
				basestr = 8;
				basedex = 7;
				basecon = 12;
				basewis = 14;
				basecha = 8;
				baseint = 14;
				break;
			case 4:
				basestr = 15;
				basedex = 12;
				basecon = 12;
				basewis = 10;
				basecha = 8;
				baseint = 11;
				break;
			case 5:
				basestr = 13;
				basedex = 11;
				basecon = 14;
				basewis = 10;
				basecha = 8;
				baseint = 10;
				break;
			case 6:
				basestr = 9;
				basedex = 10;
				basecon = 12;
				basewis = 14;
				basecha = 8;
				baseint = 12;
				break;
			case 7:
				basestr = 16;
				basedex = 13;
				basecon = 16;
				basewis = 7;
				basecha = 9;
				baseint = 10;
				break;
		}

		if(str < basestr || dex < basedex || con < basecon || cha < basecha || intel < baseint || wis < basewis){
			return false;
		}
		return true;
	}

}
