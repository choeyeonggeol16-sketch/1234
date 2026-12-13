// 숫자 목록을 해석하고 아이템과 메시지를 처리한다.
package l1j.server.server.utils;

import java.util.ArrayList;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public class TYUtil
{
  public static ArrayList<Integer> GetIntTokenizeArrayList(String str)
  {
    return SystemUtil.GetIntTokenizeArrayList(str);
  }

  public static int[] GetIntTokenizeIntArray(String str)
  {
    return SystemUtil.GetIntTokenizeIntArray(str);
  }

  public static CItem GetItemInstByID(int itemId)
  {
    return CObjectDB.LoadItem().createItem(itemId);
  }
  public static void SetSystemMessage(User pc, String msg)
  {
    SC_SystemMessage.send(pc, msg);
  }

}
