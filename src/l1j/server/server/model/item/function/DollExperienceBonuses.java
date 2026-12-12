package l1j.server.server.model.item.function;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.Exp.ExpBonusState;

import static l1j.server.server.model.item.function.DollTickBonuses.calcHpTick;
import static l1j.server.server.model.item.function.DollTickBonuses.calcMpTick;
import l1j.server.server.model.item.function.ItemBonusPrimitiveMaps.IntDoubleMap;
/** Doll EXP bonus and lifecycle bookkeeping, without per-use temporary containers. */
final class DollExperienceBonuses {
    private DollExperienceBonuses() {}
    private static final IntDoubleMap DOLL_ADD = new IntDoubleMap(64);
    static {
// ========== DOLL_ADD ==========
	    // +0.10 group
	    putAll(DOLL_ADD, 0.10,
	            CMagicDoll.DOLLTYPE_SNOWMAN_A,
	            CMagicDoll.DOLLTYPE_SNOWMAN_B,
	            CMagicDoll.DOLLTYPE_SNOWMAN_C,
	            CMagicDoll.DOLLTYPE_자이언트,
	            CMagicDoll.DOLL_mummy,
	            CMagicDoll.DOLLTYPE_축자이언트,
	            CMagicDoll.DOLLTYPE_축머미);

	    DOLL_ADD.put(CMagicDoll.jindeathknight, 0.07);
	    putAll(DOLL_ADD, 0.20,
	            CMagicDoll.DOLLTYPE_DEATHNIGHT,
	            CMagicDoll.DOLLTYPE_축데스);

	    putAll(DOLL_ADD, 0.03,
	            CMagicDoll.DOLLTYPE_인어,
	            CMagicDoll.DOLLTYPE_COBO);

	    DOLL_ADD.put(CMagicDoll.ruler1, 0.30);
	    DOLL_ADD.put(CMagicDoll.ruler5, 0.15);
	    putAll(DOLL_ADD, 0.10, CMagicDoll.ruler2, CMagicDoll.ruler6);
	    putAll(DOLL_ADD, 0.05, CMagicDoll.ruler3, CMagicDoll.ruler7);
	    putAll(DOLL_ADD, 0.02, CMagicDoll.ruler4, CMagicDoll.ruler8);

	    DOLL_ADD.put(CMagicDoll.Antaras, 0.25);

        
    }
static void putAll(IntDoubleMap map, double v, int... keys) {
		for (int k : keys) map.put(k, v);
	}
    public static void onDollSpawned(User pc, CMagicDoll doll) {
        if (pc == null || doll == null) return;
		ExpBonusState st = pc.expBonusState();
        // 중복 적용 방지
        if (doll._dollHpTickDelta != 0 || doll._dollMpTickDelta != 0 || doll._expBonusDeltaExp != 0) return;

		double add = calcDollAdd(doll);
		if (add != 0.0) {
			st.addDollDelta(add);
			doll._expBonusDeltaExp = add;
		}
        final int hp = calcHpTick(doll);
        final int mp = calcMpTick(doll);

        if (hp > 0) {
            pc.addDollHpRegenTick(hp);
            doll._dollHpTickDelta = hp;
        }
        if (mp > 0) {
            pc.addDollMpRegenTick(mp);
            doll._dollMpTickDelta = mp;
        }
    }

    public static void onDollRemoved(User pc, CMagicDoll doll) {
        if (pc == null || doll == null) return;
        
    	ExpBonusState st = pc.expBonusState();
    	
        final int hpPrev = doll._dollHpTickDelta;
        final int mpPrev = doll._dollMpTickDelta;
        double prev = doll._expBonusDeltaExp;
		if (prev != 0.0) {
			st.addDollDelta(-prev);
			doll._expBonusDeltaExp = 0.0;
		}
		
        if (hpPrev != 0) {
            pc.addDollHpRegenTick(-hpPrev);
            doll._dollHpTickDelta = 0;
        }
        if (mpPrev != 0) {
            pc.addDollMpRegenTick(-mpPrev);
            doll._dollMpTickDelta = 0;
        }
    }

    static double calcDollAdd(CMagicDoll doll) {
 		return DOLL_ADD.getOrZero(doll.getDollType());
 	}
}
