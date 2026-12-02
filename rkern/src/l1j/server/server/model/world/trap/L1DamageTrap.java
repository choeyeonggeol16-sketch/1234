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
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.utils.Dice;

public class L1DamageTrap extends CTrap {
	private final Dice _dice;
	private final int _base;
	private final int _diceCount;

	public L1DamageTrap(CWorldTrapInfo info) {
		super(info);

		_dice = new Dice(info.dice());
		_base = info.base();
		_diceCount = info.diceCount();
	}

	@Override
	public void Activate(L1PcInstance trodFrom, CWorldObject trapObj) {
		sendEffect(trapObj);

		int dmg = _dice.roll(_diceCount) + _base;

		trodFrom.receiveDamage(trodFrom, dmg);
	}
}
