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
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public class CDamageTrap extends CTrap {
	private final CTrapDice _dice;

	public CDamageTrap(CWorldTrapInfo info) {
		super(info);
		_dice = new CTrapDice(info);
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		trodFrom.receiveDamage(trodFrom, _dice.rollEffect(this, trapObj));
	}
}
