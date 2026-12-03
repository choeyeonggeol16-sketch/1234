-- Run in the game schema with item loading stopped.
-- 2018 Korean live patch, including the blessed Tempest Axe variant:
-- https://www.inven.co.kr/board/lineage/3761/1550
-- 2017 Korean PowerBook record and PC item data identify the Demon King's Bow as a one-handed platinum bow:
-- https://www.lineagenews.info/article/450038983.html#L149
-- https://lineage.inven.co.kr/dataninfo2/item/?code=102
-- Check all identities and preimages before updating the MyISAM weapon table.
-- Reapplying this file accepts the corrected values.

DROP PROCEDURE IF EXISTS rkern_migrate_weapon_metadata_2018;
DELIMITER $$
CREATE PROCEDURE rkern_migrate_weapon_metadata_2018()
SQL SECURITY INVOKER
BEGIN
    IF (SELECT COUNT(*) FROM weapon
        WHERE type = 'blunt' AND (
            (item_id = 203005 AND name_id = '$17835' AND bless = 1 AND weight IN (110000, 100000))
         OR (item_id = 203006 AND name_id = '$17837' AND bless = 1 AND weight IN (110000, 100000))
         OR (item_id = 616 AND name_id = '$227 $17837' AND bless = 0 AND weight IN (110000, 100000))
         OR (item_id = 203007 AND name_id = '$17836' AND bless = 1 AND weight IN (120000, 100000))
         OR (item_id = 203014 AND name_id = '$17897' AND bless = 1 AND weight IN (50000, 40000))
        )) <> 5 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected 2018 axe template identity or weight';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM weapon WHERE item_id = 1014 AND name_id = '$22376'
          AND bless = 1 AND type IN ('bow', 'singlebow') AND material IN ('iron', 'platinum')
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected 2018 Demon King Bow template';
    END IF;

    UPDATE weapon
    SET weight = CASE WHEN item_id = 203014 THEN 40000 ELSE 100000 END
    WHERE item_id IN (616, 203005, 203006, 203007, 203014);

    UPDATE weapon SET type = 'singlebow', material = 'platinum'
    WHERE item_id = 1014 AND (type = 'bow' OR material = 'iron');
END$$
DELIMITER ;
CALL rkern_migrate_weapon_metadata_2018();
DROP PROCEDURE rkern_migrate_weapon_metadata_2018;
