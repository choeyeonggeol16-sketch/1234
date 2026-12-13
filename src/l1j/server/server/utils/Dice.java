// 주사위 횟수와 면 수에 따라 무작위 값을 계산한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.utils;

import l1j.server.server.shared.GameRandom;

public class Dice {
	private final int _faces;

	public Dice(int faces) {
		_faces = faces;
	}

	public int getFaces() {
		return _faces;
	}

	public int roll() {
		return GameRandom.nextInt(_faces) + 1;
	}

	public int roll(int count) {
		int n = 0;
		for(int i = 0; i < count; i++) {
			n += roll();
		}
		return n;
	}
}
