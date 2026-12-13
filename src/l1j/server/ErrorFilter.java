// 오류 로그로 남길 기록을 선별한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server;

import java.util.logging.Filter;
import java.util.logging.LogRecord;

public class ErrorFilter implements Filter {
	public ErrorFilter() {
	}

	public boolean isLoggable(LogRecord record) {
		return record.getThrown() != null;
	}

}
