// 오류 기록을 로그 출력 대상으로 보낸다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server;

import java.io.IOException;
import java.util.logging.FileHandler;

public class ErrorLogHandler extends FileHandler {

	public ErrorLogHandler() throws IOException, SecurityException {

	}
}
