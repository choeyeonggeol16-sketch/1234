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
package l1j.server.server.model.npc.action;

import org.w3c.dom.Element;

import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.npc.dialog.CNpcHtml;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public class CNpcTeleportAction extends CNpcXmlAction {
	private final CLocation _loc;
	private final int _heading;
	private final int _price;
	private final boolean _effect;


	public CNpcTeleportAction(Element element) {
		super(element);

		int x = CNpcXmlParser.getIntAttribute(element, "X", -1);
		int y = CNpcXmlParser.getIntAttribute(element, "Y", -1);
		int mapId = CNpcXmlParser.getIntAttribute(element, "Map", -1);
		_loc = new CLocation(x, y, mapId);

		_heading = CNpcXmlParser.getIntAttribute(element, "Heading", 5);

		_price = CNpcXmlParser.getIntAttribute(element, "Price", 0);
		_effect = CNpcXmlParser.getBoolAttribute(element, "Effect", true);
	}

	@Override
	public CNpcHtml execute(String actionName, User pc, CWorldObject obj, byte[] args) {
        if (_price < 0 || _heading < 0 || _heading > 7
                || !_loc.getMap().isInMap(_loc.getX(), _loc.getY())) {
            return CNpcHtml.HTML_CLOSE;
        }
        if (_loc.getMapId() == 2010 && (pc.getLevel() < 45 || pc.getLevel() > 51)) {
            return CNpcHtml.HTML_CLOSE;
        }
        final CItem payment = _price == 0 ? null
                : pc.getInventory().GetFirstItemByClassID(CItemId.ADENA);
        if (_price > 0 && (payment == null || payment.getCount() < _price)) {
            SC_ServerMessage.send(pc, 337, "$4");
            return CNpcHtml.HTML_CLOSE;
        }
        CLocation location = _loc;
        final int mapId = _loc.getMapId();
        if (mapId == 340 || mapId == 350 || mapId == 360 || mapId == 370) {
            location = CLocation.randomLocation(_loc, 1, 10, true);
        }
        if (!location.getMap().isInMap(location.getX(), location.getY())) {
            return CNpcHtml.HTML_CLOSE;
        }
        // Keep the synchronous XML list contract. Validate actual debit result.
        if (_price > 0 && pc.getInventory().DeleteItemAmount(payment, _price) != _price) {
            SC_ServerMessage.send(pc, 337, "$4");
            return CNpcHtml.HTML_CLOSE;
        }
        pc.TeleportToLocation(location.getX(), location.getY(), location.getMapId(), _heading, 169, _effect, false);
        return null;
    }
}
