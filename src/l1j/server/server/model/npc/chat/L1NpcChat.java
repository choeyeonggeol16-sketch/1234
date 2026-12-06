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

package l1j.server.server.model.npc.chat;

/** Shared, immutable definition of an NPC dialogue sequence. */
public record L1NpcChat(int npcId, int timing, int startDelayMs,
        String line1, String line2, String line3, String line4, String line5,
        int intervalMs, boolean shout, boolean worldChat, boolean repeat, int repeatIntervalMs, int gameTime) {

    public String line(int index) {
        return switch (index) {
            case 0 -> line1;
            case 1 -> line2;
            case 2 -> line3;
            case 3 -> line4;
            case 4 -> line5;
            default -> null;
        };
    }

    public boolean hasTextFrom(int index) {
        for (int i = index; i < 5; i++) {
            String text = line(i);
            if (text != null && !text.isEmpty()) return true;
        }
        return false;
    }
}
