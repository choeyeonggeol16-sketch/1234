/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */

package l1j.server.server.datatables;

import java.util.ArrayList;
import java.util.logging.Logger;

public class NoShopAndWare {
    private static final class Holder {
        static final NoShopAndWare INSTANCE = new NoShopAndWare();
    }
    private final ItemRestrictionTable restrictions =
            new ItemRestrictionTable("noshopandware", "상점·창고 금지", Logger.getLogger(NoShopAndWare.class.getName()));

    private NoShopAndWare() {}
    public static NoShopAndWare getInstance() { return Holder.INSTANCE; }
    public void storeId(int itemId) { restrictions.storeId(itemId); }
    public void deleteId(int itemId) { restrictions.deleteId(itemId); }
    public void reload() { restrictions.reload(); }
    public ArrayList<Integer> getIdList() {
        final int[] ids = restrictions.getIdList();
        final ArrayList<Integer> result = new ArrayList<>(ids.length);
        for (int id : ids) result.add(id);
        return result;
    }
    public boolean isNoShopAndWare(int itemId) { return restrictions.contains(itemId); }
}
