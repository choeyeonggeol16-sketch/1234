/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */

package l1j.server.server.model.network.core.cs.packet;

import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.Account;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_CharAmount;
import l1j.server.server.model.network.core.sc.packet.SC_CharPacks;
import l1j.server.server.model.network.core.sc.packet.SC_CharPass;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_Unknown2;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.utill.CConnectionState;
import l1j.server.server.model.rank.business.RankBusiness;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CAccount;
import l1j.server.server.storage.cached.CAccount.CharacterInfo;

public class CS_CommonClick {
	
    private static final Logger LOG = Logger.getLogger(CS_CommonClick.class.getName());
    private static final String C_COMMON_CLICK = "[C] C_CommonClick";

    private static boolean canSendCharacterList(CUserSocket client, Account account) {
        return client.isConnected() && client.getAccount() == account
                && client.getActiveChar() == null
                && client.getConnectionState() == CConnectionState.AUTHENTICATED;
    }

    public CS_CommonClick(CUserSocket client) {
        if (client == null) return;
        final Account account = client.getAccount();
        if (account == null || !canSendCharacterList(client, account)) return;
        final CUserSocket.LoginDbLoad request = client.tryBeginLoginDbLoad(CConnectionState.AUTHENTICATED, account);
        if (request == null) return;
        try {
            CacheD.getInstance().submitDbJobOrdered(account.getName(),
                    () -> LoadCharacterPacket(client, account, request));
        } catch (RuntimeException failure) {
            finishCommonClick(client, request, account.getName(), failure);
        }
    }

    private static void LoadCharacterPacket(CUserSocket client, Account account,
                                        CUserSocket.LoginDbLoad request) {
        if (!client.isCurrentLoginDbLoad(request)) {
            client.finishLoginDbLoad(request);
            return;
        }
        try {
            final List<CharacterInfo> rows = CAccount.GetChars(account.getName());
            int first = 0;
            while (first < rows.size() && !rows.get(first).expired()) first++;
            if (first == rows.size()) {
                readCommonClick(client, account, request, rows);
                return;
            }
            final CacheD cache = CacheD.getInstance();
            final int accountKey = CacheD.accountOrderKey(account.getName());
            final CWorld world = CWorld.getInstance();
            final int ownerShard = client.affinityShard();
            // The scan owns only the account. Deletion must reserve the character too,
            // so it cannot wait for an older job that this account lane is blocking.
            for (int i = first; i < rows.size(); i++) {
                final CharacterInfo entry = rows.get(i);
                if (!entry.expired()) continue;
                cache.submitDbJobOrdered(entry.objectId(), accountKey, () -> {
                    if (client.isCurrentLoginDbLoad(request))
                        deleteExpiredCharacter(account.getName(), entry, world, ownerShard);
                });
            }
            cache.submitDbJobOrdered(accountKey, () -> readCommonClick(client, account, request, null));
        } catch (SQLException | RuntimeException failure) {
            finishCommonClick(client, request, account.getName(), failure);
        }
    }

    private static void readCommonClick(CUserSocket client, Account account, CUserSocket.LoginDbLoad request,
                                        List<CharacterInfo> initialRows) {
        if (!client.isCurrentLoginDbLoad(request)) {
            client.finishLoginDbLoad(request);
            return;
        }
        final String accountName = account.getName();
        try {
            // Deletion may have been cancelled, refused, or committed. Only that path needs a fresh read.
            final List<CharacterInfo> rows = initialRows != null ? initialRows : CAccount.GetChars(accountName);
            try {
                account.tamUpdate(account);
                account.getTamHandler().refreshCacheOnDbWorker();
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "TAM update failed: " + accountName, e);
            }
            CIOThreadCallback.getInstance().completeSession(client, () -> {
                if (client.isCurrentLoginDbLoad(request)) completeCommonClick(client, account, rows);
            }, failure -> finishCommonClick(client, request, accountName, failure));
        } catch (SQLException | RuntimeException failure) {
            finishCommonClick(client, request, accountName, failure);
        }
    }

    private static void finishCommonClick(
            CUserSocket client, CUserSocket.LoginDbLoad request, String account, Throwable failure) {
        try {
            if (failure != null && client.isCurrentLoginDbLoad(request)) {
                LOG.log(Level.WARNING, "Character list load failed: " + account, failure);
                client.closeIfCurrentLogin(request);
            }
        } finally {
            client.finishLoginDbLoad(request);
        }
    }

    private static void completeCommonClick(CUserSocket client, Account account, List<CharacterInfo> rows) {
        SC_NewCreateItem.sendTamPoint(client);
        if (Config.CHAR_PASSWORD && (account.getCPW() == null || account.getCPW().isEmpty())) {
            SC_CharPass.send(client, SC_CharPass._케릭선택창진입3);
        }
        SC_CharAmount.send(client, rows.size(), account.getCharSlot());
        SC_CharPass.send(client, SC_CharPass._케릭선택창진입2);
        for (int i = 0, size = rows.size(); i < size; i++) {
            CharacterInfo row = rows.get(i);
            RankBusiness.getInstance().noti(client, row.objectId());
            sendCharPack(client, row);
        }
        SC_CharPass.send(client, SC_CharPass._케릭선택창진입);
        SC_Unknown2.send(client, 0);
    }

    private static void deleteExpiredCharacter(
            String account, CharacterInfo entry, CWorld world, int ownerShard) {
        try {
            // Another queued account operation may have changed this row since the scan.
            if (!CDB.RequestDeleteExpiredCharacter(account, entry)) return;
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Expired character delete failed: " + entry.name(), e);
            return;
        }
        if (entry.clanName() == null || entry.clanName().isEmpty()) return;
        CIOThreadCallback.getInstance().completeOnShard(ownerShard, () -> {
            if (CWorld.getInstance() != world) return;
            final CPledge clan = world.findClan(entry.clanName());
            if (clan != null) clan.removeClanMember(entry.objectId());
        }, failure -> {
            if (failure != null) LOG.log(Level.WARNING, "Expired character clan cleanup failed: " + entry.name(), failure);
        });
    }

    private static void sendCharPack(CUserSocket client, CharacterInfo row) {
        SC_CharPacks.send(client, 
                row.name(), row.clanName(), row.type(), row.sex(), row.lawful(),
                row.hp(), row.mp(), row.ac(), row.level(), row.str(), row.dex(),
                row.con(), row.wis(), row.cha(), row.intel(), row.accessLevel(), row.birth());
    }

    public static void sendCharPacks(CUserSocket client) {
        submitCharList(client, false);
    }

    /** Account-ordered DB read replaces a synchronous countCharacters() on the
     * CIO owner. Count and packets use the SAME snapshot on the SAME session.
     */
    public static void sendCharAmountAndPacks(CUserSocket client) {
        submitCharList(client, true);
    }

    private static void submitCharList(CUserSocket client, boolean includeAmount) {
        if (client == null || client.getAccount() == null || !client.isConnected()) return;
        final Account account = client.getAccount();
        if (!canSendCharacterList(client, account)) return;
        try {
            CacheD.getInstance().submitDbJobOrdered(account.getName(), () -> {
                try {
                    if (!canSendCharacterList(client, account)) return;
                    List<CharacterInfo> rows = CAccount.GetChars(account.getName());
                    if (!canSendCharacterList(client, account)) return;
                    if (!CIOThreadCallback.getInstance().completeSession(client, () -> {
                        if (!canSendCharacterList(client, account)) return;
                        if (includeAmount) SC_CharAmount.send(client, rows.size(), account.getCharSlot());
                        for (int i = 0; i < rows.size(); i++) {
                            CharacterInfo row = rows.get(i);
                            RankBusiness.getInstance().noti(client, row.objectId());
                            sendCharPack(client, row);
                        }
                    })) LOG.warning("Char packs completion rejected: " + account.getName());
                } catch (Exception e) {
                    LOG.log(Level.SEVERE, "Char packs async load failed", e);
                }
            });
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Char packs request rejected", e);
        }
    }

    public String getType() {
        return C_COMMON_CLICK;
    }
}
