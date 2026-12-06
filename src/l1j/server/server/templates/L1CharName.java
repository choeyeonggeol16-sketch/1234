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

package l1j.server.server.templates;

public final class L1CharName {
	private final int id;
	private final String name;
	private final String accountName;

	public L1CharName(int id, String name) {
		this(id, name, null);
	}

	public L1CharName(int id, String name, String accountName) {
		this.id = id;
		this.name = name;
		this.accountName = accountName;
	}

	public int getId() { return id; }

	public String getName() { return name; }
	public String getAccountName() { return accountName; }
}
