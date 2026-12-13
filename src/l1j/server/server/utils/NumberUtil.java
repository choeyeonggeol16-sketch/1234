// 숫자 변환과 계산에 필요한 기능을 제공한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.utils;

import l1j.server.server.shared.GameRandom;

public class NumberUtil {

	public static int randomRound(double number) {
        double floor = Math.floor(number);
        double fraction = number - floor;
        return (int) (fraction > 0 && GameRandom.nextDouble() < fraction ? floor + 1 : floor);
	}
}
