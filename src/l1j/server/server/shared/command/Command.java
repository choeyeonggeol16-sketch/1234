// 실행할 명령의 공통 형식을 정의한다.
package l1j.server.server.shared.command;

public interface Command {
	public void execute(CommandArgs args);
}
