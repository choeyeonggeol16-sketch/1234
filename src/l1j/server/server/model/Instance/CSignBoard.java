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

package l1j.server.server.model.Instance;

import l1j.server.server.templates.CNPCClassConst;

public class CSignBoard extends CNPC {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	public CSignBoard(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
	}

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null || this == null)
			return;
		if (l1j.server.server.model.network.core.sc.packet.SC_SignboardPack.send(perceivedFrom, this)) {
			perceivedFrom.addKnownObject(this);
		}
	}
}
