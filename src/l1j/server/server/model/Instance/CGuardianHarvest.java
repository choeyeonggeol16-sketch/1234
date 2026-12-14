// 요정 숲 수호자마다 재료별 지급 횟수를 관리하고 소진된 재료만 시간이 지나면 보충한다.
package l1j.server.server.model.Instance;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

final class CGuardianHarvest {
    private static final Logger LOG = Logger.getLogger(CGuardianHarvest.class.getName());
    private static final int ENT = 70848, PAN = 70850, ARACHNE = 70846;

    enum Material {
        FRUIT(0, 40506, 1, "$794", "열매가 다 떨어졌다. 나중에 다시 오거라."),
        STEM(1, 40507, 2, "$763 (2)", "지금은 줄기가 없다. 나중에 다시 오거라."),
        BARK(2, 40505, 1, "$770", "껍질이 다시 자랄 때까지 기다려 다오."),
        MANE(0, 40519, 5, "$760 (5)", "갈기털이 다시 자라면 오게나."),
        WEB(0, 40503, 2, "$769 (2)", "아직 거미줄을 다 못 쳤어. 나중에 다시 와.");

        final int slot, itemId, count;
        final String name, depleted;

        Material(int slot, int itemId, int count, String name, String depleted) {
            this.slot = slot;
            this.itemId = itemId;
            this.count = count;
            this.name = name;
            this.depleted = depleted;
        }
    }

    private final int npcId;
    private final Stock[] stock;

    static CGuardianHarvest Create(int npcId) {
        return switch (npcId) {
            case ENT, PAN, ARACHNE -> new CGuardianHarvest(npcId);
            default -> null;
        };
    }

    private CGuardianHarvest(int npcId) {
        this.npcId = npcId;
        stock = new Stock[npcId == ENT ? 3 : 1];
        for (int i = 0; i < stock.length; i++) stock[i] = new Stock();
    }

    Material SelectMaterial(int roll) {
        return switch (npcId) {
            case ENT -> roll < 5 ? Material.FRUIT : roll < 40 ? Material.STEM : roll < 50 ? Material.BARK : null;
            case PAN -> roll < 30 ? Material.MANE : null;
            case ARACHNE -> roll < 30 ? Material.WEB : null;
            default -> null;
        };
    }

    void OnHit(CGuardian npc, User player) {
        if (player.isItemTransferBusy() || player.isLogoutStarted() || player.isDead()
                || player.getCurrentHp() <= 0 || player.get_teleport()) return;
        final Material item = SelectMaterial(GameRandom.nextInt(100));
        if (item == null) return;
        final Stock resource = stock[item.slot];
        if (!resource.Reserve(System.nanoTime())) {
            if (resource.CanNotify(System.nanoTime())) SC_NpcChatPacket.sendNpc(player, npc, item.depleted, 0);
            return;
        }

        boolean delivered = false;
        try {
            final CUserInventory inventory = player.getInventory();
            synchronized (inventory) {
                if (player.isItemTransferBusy() || player.isLogoutStarted()) return;
                if (inventory.CheckAddable(item.itemId, item.count) == CInventory.OK) {
                    delivered = inventory.CreateOrAddItem(item.itemId, item.count) != null;
                }
            }
        } catch (IllegalStateException failure) {
            if (!player.isItemTransferBusy()) LOG.log(Level.WARNING, "수호자 재료 지급 실패", failure);
            return;
        } finally {
            resource.Complete(delivered, System.nanoTime());
        }
        if (delivered) {
            SC_ServerMessage.send(player, 143, npc.getNpcTemplate().get_nameid(), item.name);
        } else {
            SC_SystemMessage.send(player, "소지품 공간과 무게를 확인하세요.");
        }
    }

    static final class Stock {
        private int remaining = Config.GUARDIAN_HARVEST_STOCK;
        private int pending;
        private long refillAt;
        private long nextNotice;

        synchronized boolean Reserve(long now) {
            if (remaining == 0) {
                if (pending != 0 || now - refillAt < 0) return false;
                remaining = Config.GUARDIAN_HARVEST_STOCK;
            }
            remaining--;
            pending++;
            return true;
        }

        synchronized void Complete(boolean delivered, long now) {
            pending--;
            if (!delivered) remaining++;
            if (remaining == 0 && pending == 0) {
                refillAt = now + TimeUnit.SECONDS.toNanos(Config.GUARDIAN_HARVEST_REFILL_SECONDS);
                nextNotice = now;
            }
        }

        synchronized boolean CanNotify(long now) {
            if (remaining != 0 || pending != 0 || now - nextNotice < 0) return false;
            nextNotice = now + TimeUnit.SECONDS.toNanos(3);
            return true;
        }
    }
}
