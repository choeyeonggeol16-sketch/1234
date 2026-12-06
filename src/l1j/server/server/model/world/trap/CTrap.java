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
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;


public abstract class CTrap {
	protected final int _id;
	protected final int _gfxId;
	protected final boolean _isDetectionable;

	public CTrap(CWorldTrapInfo info) {
		_id = info.id();
		_gfxId = info.gfxId();
		_isDetectionable = info.detectable();
	}

	public CTrap(int id, int gfxId, boolean detectionable) {
		_id = id;
		_gfxId = gfxId;
		_isDetectionable = detectionable;
	}

	public int getId() {
		return _id;
	}

	public boolean isDetectionable() {
		return _isDetectionable;
	}

	public int getGfxId() {
		return _gfxId;
	}

	protected void sendEffect(CWorldObject trapObj) {
		if (getGfxId() == 0) {
			return;
		}
		long effect = SC_EffectLocation.pack(trapObj.getX(), trapObj.getY(), getGfxId());

		l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(
				CWorld.getInstance().getRecognizePlayer(trapObj),
				SC_EffectLocation.nativeWriter((int) (effect >> 32) & 0xffff,
						(int) (effect >> 16) & 0xffff, (int) effect & 0xffff));
	}

	public abstract void Activate(L1PcInstance trodFrom, CWorldObject trapObj);

	public void OnDetected(L1PcInstance caster, CWorldObject trapObj) {
		if (_isDetectionable) {
			sendEffect(trapObj);
		}
	}

}
