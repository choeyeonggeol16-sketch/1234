// 클라이언트 연결의 진행 단계를 정의한다.
package l1j.server.server.model.network.utill;

public enum CConnectionState {
	CONNECTED,
	AUTHENTICATED,
	IN_GAME,
	OUT_GAME,
	DISCONNECTED;
}
