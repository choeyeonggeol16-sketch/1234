package l1j.server.server.utils;

import l1j.server.server.datatables.CObjectDB;
import java.util.ArrayList;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;

import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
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

  public static L1ItemInstance GetItemInstByID(int itemId)
  {
    return CObjectDB.LoadItem().createItem(itemId);
  }
  public static void SetSystemMessage(L1PcInstance pc, String msg)
  {
    SC_SystemMessage.send(pc, msg);
  }
  
}
