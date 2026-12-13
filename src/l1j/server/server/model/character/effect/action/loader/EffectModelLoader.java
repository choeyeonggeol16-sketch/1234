// 동작별 시각 효과 설정을 불러오고 갱신한다.
package l1j.server.server.model.character.effect.action.loader;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.character.effect.action.EffectModel;
import l1j.server.server.model.character.effect.action.realize.OnEffectThread;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

public final class EffectModelLoader {
    private static final Logger LOG = Logger.getLogger(EffectModelLoader.class.getName());
    private static final EffectModelLoader INSTANCE = new EffectModelLoader();
    private static final int RELOAD_ORDER_KEY = 0x7EF00E11;

    private volatile Map<Integer, EffectModel> models = Collections.emptyMap();

    private EffectModelLoader() {
    }

    public static EffectModelLoader getInstance() {
        return INSTANCE;
    }

    public static void initialize() {
        if (CIOThreadCallback.currentShardIndex() >= 0) {
            reload();
        } else {
            INSTANCE.loadSnapshot();
        }
    }

    public static void reload() {
        CacheD.getInstance().submitDbJobOrdered(RELOAD_ORDER_KEY, INSTANCE::loadSnapshot);
    }

    public static void release() {
        OnEffectThread.cancelAll();
        INSTANCE.clear();
    }

    public void clear() {
        models = Collections.emptyMap();
    }

    public static boolean reloadNow() { return INSTANCE.loadSnapshot(); }

    private synchronized boolean loadSnapshot() {
        HashMap<Integer, EffectModel> next = new HashMap<>(32);
        try (var rs = CDefinitionScript.open("mjeffects")) {
            while (rs.next()) {
                EffectModel model = new EffectModel();
                model.setType(rs.getString("type"));
                model.setEffectId(rs.getInt("effectId"));
                model.setActionId(rs.getInt("actId"));
                model.setImpact(rs.getInt("impact"));
                model.setRange(rs.getInt("range"));
                model.setDelay(rs.getInt("delay"));
                model.setDamageMin(rs.getInt("dmgMin"));
                model.setDamageMax(rs.getInt("dmgMax"));
                model.setZPos(rs.getInt("zpos"));
                model.setRatio(rs.getInt("ratio"));
                if (!model.isSafe()) {
                    LOG.warning("Invalid MJEffect row skipped: effectId=" + model.getEffectId()
                            + " type=" + rs.getString("type")
                            + " range=" + model.getRange() + " impact=" + model.getImpact()
                            + " zpos=" + model.getZPos() + " delay=" + model.getDelay());
                    continue;
                }
                String ownerIds = rs.getString("owner_ids");
                if (ownerIds == null || ownerIds.isEmpty()) continue;
                String[] keys = ownerIds.split(",");
                for (int i = 0; i < keys.length; i++) {
                    try {
                        next.put(Integer.parseInt(keys[i].trim()), model);
                    } catch (NumberFormatException ex) {
                        LOG.log(Level.WARNING, "Invalid MJEffect owner_id: " + keys[i], ex);
                    }
                }
            }
            models = next;
            return true;
        } catch (Exception ex) {
            LOG.log(Level.SEVERE, "MJEffect snapshot load failed; previous snapshot retained", ex);
            return false;
        }
    }

    public EffectModel get(int id) {
        return models.get(id);
    }
}
