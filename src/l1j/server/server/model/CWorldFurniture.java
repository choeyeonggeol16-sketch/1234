package l1j.server.server.model;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.server.model.Instance.CFurniture;

/** Published furniture by backing item, in the same unsigned ID order as the object factory. */
final class CWorldFurniture {
    private final ConcurrentHashMap<Integer, List<CFurniture>> byItem = new ConcurrentHashMap<>();
    private final IdentityHashMap<CFurniture, Integer> installedKeys = new IdentityHashMap<>();

    synchronized void install(CFurniture furniture) {
        int itemId = furniture.getItemObjId();
        Integer old = installedKeys.put(furniture, itemId);
        if (old != null) {
            if (old == itemId) return;
            unlink(old, furniture);
        }
        List<CFurniture> previous = byItem.get(itemId);
        if (previous == null) {
            byItem.put(itemId, List.of(furniture));
            return;
        }
        ArrayList<CFurniture> updated = new ArrayList<>(previous.size() + 1);
        updated.addAll(previous);
        int index = 0;
        while (index < updated.size()
                && Integer.compareUnsigned(updated.get(index).getId(), furniture.getId()) < 0) index++;
        updated.add(index, furniture);
        byItem.put(itemId, List.copyOf(updated));
    }

    synchronized void rekey(CFurniture furniture) {
        if (installedKeys.containsKey(furniture)) install(furniture);
    }

    synchronized void remove(CFurniture furniture) {
        Integer old = installedKeys.remove(furniture);
        if (old != null) unlink(old, furniture);
    }

    private void unlink(int itemId, CFurniture furniture) {
        List<CFurniture> previous = byItem.get(itemId);
        if (previous.size() == 1) {
            byItem.remove(itemId);
        } else {
            ArrayList<CFurniture> updated = new ArrayList<>(previous);
            updated.removeIf(value -> value == furniture);
            byItem.put(itemId, List.copyOf(updated));
        }
    }

    List<CFurniture> find(int itemId) {
        return byItem.getOrDefault(itemId, List.of());
    }
}
