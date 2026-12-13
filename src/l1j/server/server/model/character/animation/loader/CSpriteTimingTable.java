package l1j.server.server.model.character.animation.loader;

import l1j.server.server.model.item.CDefinitionScript;

import java.io.File;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.xml.parsers.DocumentBuilderFactory;

import gnu.trove.map.TIntLongMap;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntLongHashMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.animation.CActionTiming;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.animation.CSpriteTiming;
import l1j.server.server.model.character.animation.intervaldecorator.ActionIntervalDecoratorFactory;
import l1j.server.server.shared.arrangement.ArrangeParseeFactory;
import l1j.server.server.shared.arrangement.ArrangeParser;

public final class CSpriteTimingTable {
    public static final int DEFAULT_SPRITE_ID = 1120;
    private static final int LEVEL_LIMIT = 128;
    private static final Logger LOG = Logger.getLogger(CSpriteTimingTable.class.getName());
    private static final SpriteData EMPTY = new SpriteData(new CSpriteTiming[0], null, new int[LEVEL_LIMIT]);
    private static final CSpriteTimingTable INSTANCE = new CSpriteTimingTable();

    /** Each published generation retains one index. Dense IDs need no hash keys or bucket states. */
    private record SpriteData(CSpriteTiming[] byId, TIntObjectMap<CSpriteTiming> sparse, int[] levelIndices) {
        static SpriteData freeze(TIntObjectMap<CSpriteTiming> sprites, int[] levels) {
            var interner = new CActionTiming.LoadInterner();
            int limit = 0;
            boolean dense = true;
            for (CSpriteTiming sprite : sprites.valueCollection()) {
                sprite.shareLoadedTimings(interner);
                int id = sprite.getSpriteId();
                // External scripts can use arbitrary signed IDs. Bound space by row count.
                if (id < 0 || id >= 2L * sprites.size() || id == Integer.MAX_VALUE) dense = false;
                else limit = Math.max(limit, id + 1);
            }
            if (!dense) return new SpriteData(null, sprites, levels);
            CSpriteTiming[] byId = new CSpriteTiming[limit];
            for (CSpriteTiming sprite : sprites.valueCollection()) byId[sprite.getSpriteId()] = sprite;
            return new SpriteData(byId, null, levels);
        }

        CSpriteTiming find(int id) {
            if (byId == null) return sparse.get(id);
            return id >= 0 && id < byId.length ? byId[id] : null;
        }
    }

    private volatile SpriteData spriteData = EMPTY;
    private volatile TIntLongMap spellDelays;

    private CSpriteTimingTable() {}

    public static CSpriteTimingTable getInstance() {
        return INSTANCE;
    }

    public static int levelToIndex(int level, int spriteId) {
        return CSpriteTiming.levelIndex(INSTANCE.spriteData.levelIndices(), level, spriteId);
    }

    private TIntLongMap loadSpellDelayInformation() throws SQLException {
        final TIntLongMap sps = new TIntLongHashMap(320);
        try (var rs = CDefinitionScript.open("magicdelay")) {
            while (rs.next()) {
                sps.put(rs.getInt("skill_id"), rs.getLong("delay"));
            }
        }
        return sps;
    }

    public synchronized boolean reloadSpellDelayInformation() {
        try {
            spellDelays = loadSpellDelayInformation();
            return true;
        } catch (SQLException | RuntimeException error) {
            LOG.log(Level.SEVERE, "Could not load spell delays; keeping the previous table", error);
            return false;
        }
    }

    public void load() {
        reloadSprites();
        reloadSpellDelayInformation();
    }

    public synchronized boolean reloadSprites() {
        try {
            spriteData = readSpriteData();
            return true;
        } catch (Exception error) {
            LOG.log(Level.SEVERE, "Could not load SPR timing data; keeping the previous table", error);
            return false;
        }
    }

    private SpriteData readSpriteData() throws Exception {
        File file = new File("./data/xml/PolyFrame/polyframerate.xml");
        Document document = file.exists() ? DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(file) : null;
        int[] levelIndices = document == null ? new int[LEVEL_LIMIT] : loadLevelInformation(document);
        TIntObjectMap<CSpriteTiming> sprites = loadBaseSprites(levelIndices);
        if (!sprites.containsKey(DEFAULT_SPRITE_ID)) {
            throw new SQLException("Missing default SPR " + DEFAULT_SPRITE_ID);
        }
        if (document != null) {
            loadActionRates(document, sprites);
            loadExceptionActionRates(document, sprites);
        }
        // Intern only after all XML rates and exception overrides have been applied.
        return SpriteData.freeze(sprites, levelIndices);
    }

    private TIntObjectMap<CSpriteTiming> loadBaseSprites(int[] levelIndices) throws SQLException {
        final TIntObjectMap<List<CActionTiming>> actionsBySprite = loadAllActions();

        final TIntObjectMap<CSpriteTiming> sprInfos = new TIntObjectHashMap<>();
        try (var rs = CDefinitionScript.open("spr_info")) {

            while (rs.next()) {
                int spriteId = rs.getInt("spr_id");
                sprInfos.put(spriteId, CSpriteTiming.read(rs, levelIndices, actionsBySprite.get(spriteId)));
            }
        }
        return sprInfos;
    }

    private TIntObjectMap<List<CActionTiming>> loadAllActions() throws SQLException {
        final TIntObjectMap<List<CActionTiming>> map = new TIntObjectHashMap<>();
        try (var rs = CDefinitionScript.open("spr_action")) {

            while (rs.next()) {
                final int sprId = rs.getInt("spr_id");
                List<CActionTiming> list = map.get(sprId);
                if (list == null) {
                    list = new ArrayList<>();
                    map.put(sprId, list);
                }
                list.add(CActionTiming.read(rs));
            }
        }
        return map;
    }

    private int[] loadLevelInformation(Document document) {
        int[] indices = new int[LEVEL_LIMIT];
        Element levels = (Element) document.getElementsByTagName("Level").item(0);
        Integer[] boundaries = (Integer[]) ArrangeParser.parsing(
                levels.getAttribute("range"), ",", ArrangeParseeFactory.createIntArrange()).result();
        for (int i = 0; i < boundaries.length; i++) {
            int from = Math.clamp(boundaries[i], 0, LEVEL_LIMIT);
            int to = i + 1 == boundaries.length ? LEVEL_LIMIT : Math.clamp(boundaries[i + 1], 0, LEVEL_LIMIT);
            if (from < to) Arrays.fill(indices, from, to, i);
        }
        return indices;
    }

    private Integer[] loadTargetSprite(Document doc) {
        return (Integer[]) ArrangeParser.parsing(
                doc.getElementsByTagName("Target"), ArrangeParseeFactory.createIntArrange()).result();
    }

    private Integer[] loadExceptionTargetSprite(Document doc) {
        return (Integer[]) ArrangeParser
                .parsing(((Element) ((NodeList) doc.getElementsByTagName("Sprite")).item(0)).getAttribute("target"),
                        ",", ArrangeParseeFactory.createIntArrange())
                .result();
    }

    private void loadActionRates(Document doc, TIntObjectMap<CSpriteTiming> sprInfos) {
        final Integer[] targets = loadTargetSprite(doc);
        final NodeList nodes = ((Element) ((NodeList) doc.getElementsByTagName("PolyFrameRate")).item(0)).getChildNodes();
        final int size = nodes.getLength();
        for (int i = size - 1; i >= 0; --i) {
            final Node node = nodes.item(i);
            if (Node.ELEMENT_NODE != node.getNodeType()) {
                continue;
            }

            final Element element = (Element) node;
            final Double[] rates = (Double[]) ArrangeParser.parsing(element.getAttribute("rate"), ",", ArrangeParseeFactory.createFrameRateArrange()).result();
            final Integer[] actions = (Integer[]) ArrangeParser.parsing(element.getAttribute("action"), ",", ArrangeParseeFactory.createIntArrange()).result();
            for (Integer a : actions) {
                if (EActionCodes.fromInt(a) == null) {
                    continue;
                }

                for (Integer target : targets) {
                    final CSpriteTiming sInfo = sprInfos.get(target);
                    if (sInfo == null) {
                        LOG.warning(String.format("invalid user sprite : %d", target));
                    } else {
                        sInfo.registerLevelRates(a, rates);
                    }
                }
            }
        }
    }

    private void loadExceptionActionRates(Document doc, TIntObjectMap<CSpriteTiming> sprInfos) {
        final Integer[] targets = loadExceptionTargetSprite(doc);
        final NodeList nodes = ((Element) ((NodeList) doc.getElementsByTagName("PolyFrameException")).item(0)).getChildNodes();
        final int size = nodes.getLength();
        for (int i = size - 1; i >= 0; --i) {
            final Node node = nodes.item(i);
            if (Node.ELEMENT_NODE != node.getNodeType()) {
                continue;
            }

            if (!node.getNodeName().equalsIgnoreCase("Frame")) {
                continue;
            }

            final Element element = (Element) node;
            final Double[] rates = (Double[]) ArrangeParser.parsing(element.getAttribute("rate"), ",", ArrangeParseeFactory.createFrameRateArrange()).result();
            final Integer[] actions = (Integer[]) ArrangeParser.parsing(element.getAttribute("action"), ",", ArrangeParseeFactory.createIntArrange()).result();

            for (Integer a : actions) {
                for (Integer target : targets) {
                    final CSpriteTiming sInfo = sprInfos.get(target);
                    if (sInfo == null) {
                        LOG.warning(String.format("invalid user exception sprite : %d", target));
                    } else {
                        sInfo.registerLevelRates(a, rates);
                    }
                }
            }
            break;
        }
    }

    public CSpriteTiming get(int spriteId) {
        SpriteData current = spriteData;
        CSpriteTiming sprite = current.find(spriteId);
        return sprite != null ? sprite : current.find(DEFAULT_SPRITE_ID);
    }

    public CSpriteTiming refresh(CSpriteTiming held) {
        SpriteData current = spriteData;
        if (held.belongsTo(current.levelIndices())) return held;
        CSpriteTiming replacement = current.find(held.getSpriteId());
        return replacement == null ? held : replacement;
    }

    public long getUseSpellInterval(User pc, int skillId) {
        TIntLongMap delays = spellDelays;
        if (delays == null || !delays.containsKey(skillId)) return 0L;
        return (long) ActionIntervalDecoratorFactory.PC_NON_ATTACK_DECORATOR.decoration(pc, delays.get(skillId));
    }
}
