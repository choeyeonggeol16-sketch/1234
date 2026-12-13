// 마을의 기본 정보와 운영 상태를 관리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

public record CTown(int townId, String name, int leaderId, String leaderName, int taxRate,
                     long fixedTax) {
}
