// 서버 접속 인원이 가득 찬 상태를 알린다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.authd;

public class GameServerFullException extends Exception {
	private static final long serialVersionUID = 1L;

	public GameServerFullException() {
		super();
	}
}
