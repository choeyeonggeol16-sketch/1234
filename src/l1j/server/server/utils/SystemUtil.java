// 메모리 사용량을 조회하고 숫자 목록과 요일을 변환한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.utils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.StringTokenizer;

public class SystemUtil {
	public static long getUsedMemoryMB() {
		return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576;
	}

	static private Date	date = new Date(0);
	static private String[] weekDay = {"일", "월", "화", "수", "목", "금", "토"};
	public static int[] GetIntTokenizeIntArray(String str)
	{
		ArrayList<Integer> list = GetIntTokenizeArrayList(str);
		int[] returnValue = new int[list.size()];
		for (int i = 0; i < list.size(); i++) returnValue[i] = ((Integer)list.get(i)).intValue();
		return returnValue;
	}
	public static ArrayList<Integer> GetIntTokenizeArrayList(String str)
	{
		String temp2 = "";
		StringTokenizer values = new StringTokenizer(str, " ");
		while (values.hasMoreElements()) { temp2 = temp2 + values.nextToken();
		}
		StringTokenizer List = new StringTokenizer(temp2, ",");
		ArrayList<Integer> list = new ArrayList<Integer>();
		while (List.hasMoreElements()) {
			String value = List.nextToken();
			list.add(new Integer(value));
		}
		return list;
	}
	static public String getYoil(long time) {
		date.setTime(time);
		Calendar c = Calendar.getInstance();
		c.setTime(date);
		return weekDay[ c.get(Calendar.DAY_OF_WEEK)-1 ];
	}
}
