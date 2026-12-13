// 사용을 마친 입출력 자원을 닫는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.utils;

import java.io.Closeable;
import java.io.IOException;

public class StreamUtil {

	public static void close(Closeable... closeables) {
		for (Closeable c : closeables) {
			try {
				if (c != null) {
					c.close();
				}
			} catch (IOException e) {
				e.printStackTrace();
			}
		}
	}
}
