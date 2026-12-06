-- Run in the game schema with item loading stopped.
-- 2018 Korean live patch, including the blessed Tempest Axe variant:
-- https://www.inven.co.kr/board/lineage/3761/1550
-- 2017 Korean PowerBook record and PC item data identify the Demon King's Bow as a one-handed platinum bow:
-- https://www.lineagenews.info/article/450038983.html#L149
-- https://lineage.inven.co.kr/dataninfo2/item/?code=102
-- The single MyISAM update changes nothing unless all six templates match.
-- Reapplying accepts the corrected values. Check the final result for OK or ERROR.

UPDATE weapon AS w
JOIN (
    SELECT COUNT(*) AS matched_templates
    FROM weapon
    WHERE (type = 'blunt' AND (
           (item_id = 203005 AND name_id = '$17835' AND bless = 1 AND weight IN (110000, 100000))
        OR (item_id = 203006 AND name_id = '$17837' AND bless = 1 AND weight IN (110000, 100000))
        OR (item_id = 616 AND name_id = '$227 $17837' AND bless = 0 AND weight IN (110000, 100000))
        OR (item_id = 203007 AND name_id = '$17836' AND bless = 1 AND weight IN (120000, 100000))
        OR (item_id = 203014 AND name_id = '$17897' AND bless = 1 AND weight IN (50000, 40000))
    )) OR (item_id = 1014 AND name_id = '$22376' AND bless = 1
           AND type IN ('bow', 'singlebow') AND material IN ('iron', 'platinum'))
) AS validation ON validation.matched_templates = 6
SET w.weight = CASE w.item_id WHEN 1014 THEN w.weight WHEN 203014 THEN 40000 ELSE 100000 END,
    w.type = CASE WHEN w.item_id = 1014 THEN 'singlebow' ELSE w.type END,
    w.material = CASE WHEN w.item_id = 1014 THEN 'platinum' ELSE w.material END
WHERE w.item_id IN (616, 1014, 203005, 203006, 203007, 203014);

SELECT CASE WHEN COUNT(*) = 6 THEN 'OK: All six 2018 weapon templates are correct'
    ELSE 'ERROR: Unexpected 2018 axe or Demon King Bow template identity, weight, type or material. No rows updated.'
    END AS rkern_weapon_metadata_2018
FROM weapon
WHERE (type = 'blunt' AND (
       (item_id = 203005 AND name_id = '$17835' AND bless = 1 AND weight = 100000)
    OR (item_id = 203006 AND name_id = '$17837' AND bless = 1 AND weight = 100000)
    OR (item_id = 616 AND name_id = '$227 $17837' AND bless = 0 AND weight = 100000)
    OR (item_id = 203007 AND name_id = '$17836' AND bless = 1 AND weight = 100000)
    OR (item_id = 203014 AND name_id = '$17897' AND bless = 1 AND weight = 40000)
)) OR (item_id = 1014 AND name_id = '$22376' AND bless = 1
       AND type = 'singlebow' AND material = 'platinum');
