package l1j.server.server.model.character.TileOccupancy;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.function.Function;
import java.util.function.IntFunction;

import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

/** Each occupancy layer has its own map slots and initialization lock. */
final class TileContextRegistry<T extends TileOccupancyContext> {
    private final T[] contexts;
    private final VarHandle element;
    private final Function<CMap, T> factory;
    private final Object initLock = new Object();

    TileContextRegistry(IntFunction<T[]> arrayFactory, Function<CMap, T> factory) {
        contexts = arrayFactory.apply(32768);
        element = MethodHandles.arrayElementVarHandle(contexts.getClass());
        this.factory = factory;
    }

    @SuppressWarnings("unchecked") // The handle reads only this registry's T[].
    private T current(int id) {
        return (T) element.getAcquire(contexts, id);
    }

    T peekContext(int id) {
        if (id < 0 || id >= contexts.length) return null;
        T ctx = current(id);
        return ctx != null && ctx.terrain == CWorldMap.getInstance().findMap(id) ? ctx : null;
    }

    T getContext(int id) {
        if (id < 0 || id >= contexts.length) return null;
        T ctx = peekContext(id);
        if (ctx != null) return ctx;
        synchronized (initLock) {
            CMap terrain = CWorldMap.getInstance().findMap(id);
            if (terrain == null || terrain.isNull()) return null;
            ctx = current(id);
            if (ctx == null || ctx.terrain != terrain) {
                ctx = factory.apply(terrain);
                element.setRelease(contexts, id, ctx);
            }
            return ctx;
        }
    }

    void retireMap(CMap terrain) {
        int id = terrain.getId();
        if (id < 0 || id >= contexts.length) return;
        synchronized (initLock) {
            T ctx = current(id);
            if (ctx != null && ctx.terrain == terrain) element.setRelease(contexts, id, null);
        }
    }

    void resetAll() {
        for (int i = 0; i < contexts.length; i++) {
            T ctx = current(i);
            if (ctx != null) {
                ctx.clear();
                element.setRelease(contexts, i, null);
            }
        }
    }
}
