// 이미 접속한 계정의 로그인 시도를 알린다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.authd;

public class AccountAlreadyLoginException extends Exception {
	private static final long serialVersionUID = 1L;

	public AccountAlreadyLoginException() {
		super();
	}
}
