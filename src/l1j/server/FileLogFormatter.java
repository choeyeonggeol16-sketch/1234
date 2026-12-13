// 파일에 기록할 로그의 형식을 정한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server;

import java.util.logging.Formatter;
import java.util.logging.LogRecord;

public class FileLogFormatter extends Formatter {
	private static final String CRLF = "\r\n";

	private static final String a = "\t";

	@Override
	public String format(LogRecord record) {
		StringBuffer output = new StringBuffer();
		output.append(record.getMillis());
		output.append(a);
		output.append(record.getLevel().getName());
		output.append(a);
		output.append(record.getThreadID());
		output.append(a);
		output.append(record.getLoggerName());
		output.append(a);
		output.append(record.getMessage());
		output.append(CRLF);
		return output.toString();
	}
}
