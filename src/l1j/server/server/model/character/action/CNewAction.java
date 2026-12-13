// 캐릭터 행동의 시작과 반복 실행, 종료 및 타이머 규칙을 정의한다.
package l1j.server.server.model.character.action;

public abstract class CNewAction {

    protected final CCreatureController controller;

    protected CNewAction(CCreatureController controller) {
        this.controller = controller;
    }

    public abstract boolean OnStart();

    public abstract boolean OnTick(long nowMs);

    public void OnEnd(boolean bFinishedWell) {
    }

    protected final void AddTimer(int nTick) {
        controller.AddTimer(nTick);
    }
}
