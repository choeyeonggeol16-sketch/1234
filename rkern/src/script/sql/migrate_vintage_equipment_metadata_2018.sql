-- Apply to the game schema while the server is stopped. The four template
-- checks accept both the previous and corrected values for MyISAM retries.
-- 2019 preview archive: https://www.lineagenews.info/article/464748286.html
-- Original glove classes: https://www.inven.co.kr/board/lineage/3761/526
-- Axe handedness: https://lineage.inven.co.kr/dataninfo2/item/?code=196
-- Spear material: https://lineage.inven.co.kr/dataninfo2/item/?code=156

DROP PROCEDURE IF EXISTS rkern_migrate_vintage_equipment_metadata_2018;
DELIMITER $$
CREATE PROCEDURE rkern_migrate_vintage_equipment_metadata_2018()
SQL SECURITY INVOKER
BEGIN
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF NOT EXISTS (SELECT 1 FROM information_schema.TABLES
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'character_items' AND ENGINE = 'InnoDB') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Equipment loadout changes require InnoDB character_items';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM weapon WHERE item_id = 180 AND name_id = '$784'
                   AND bless = 1 AND type IN ('singlebow', 'bow')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected normal crossbow template 180';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM weapon WHERE item_id = 145 AND name_id = '$418'
                   AND bless = 1 AND type IN ('blunt', 'tohandblunt')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected Berserker Axe template 145';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM weapon WHERE item_id = 106 AND name_id = '$71'
                   AND bless = 1 AND material IN ('steel', 'iron')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected Bec de Corbin template 106';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM armor WHERE item_id = 222317 AND name_id = '$10964'
                   AND bless = 1 AND type = 'glove' AND use_elf IN (0, 1) AND use_darkelf IN (0, 1)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected Rage Gloves template 222317';
    END IF;

    UPDATE weapon SET type = 'bow'
    WHERE item_id = 180 AND name_id = '$784' AND bless = 1 AND type = 'singlebow';

    UPDATE weapon SET type = 'tohandblunt'
    WHERE item_id = 145 AND name_id = '$418' AND bless = 1 AND type = 'blunt';

    UPDATE weapon SET material = 'iron'
    WHERE item_id = 106 AND name_id = '$71' AND bless = 1 AND material = 'steel';

    UPDATE armor SET use_elf = 0, use_darkelf = 0
    WHERE item_id = 222317 AND name_id = '$10964' AND bless = 1 AND type = 'glove'
      AND (use_elf = 1 OR use_darkelf = 1);

    START TRANSACTION;

    -- Login replays the worn flag. Clear it for ordinary Elf/Dark Elf owners.
    UPDATE character_items gloves
    JOIN characters owner ON owner.objid = gloves.char_id
    SET gloves.is_equipped = 0
    WHERE gloves.item_id = 222317 AND gloves.is_equipped <> 0
      AND owner.AccessLevel = 0 AND owner.`Class` IN (37, 138, 2786, 2796);

    -- A lone corrected weapon keeps its slot. Guarders stay worn. With
    -- multiple equipped weapons the primary slot cannot be inferred.
    UPDATE character_items shield
    JOIN armor shield_template ON shield_template.item_id = shield.item_id AND shield_template.type = 'shield'
    JOIN characters owner ON owner.objid = shield.char_id
    JOIN character_items worn_weapon ON worn_weapon.char_id = shield.char_id AND worn_weapon.is_equipped <> 0
    JOIN weapon weapon_template ON weapon_template.item_id = worn_weapon.item_id
    SET shield.is_equipped = 0
    WHERE shield.is_equipped <> 0
      AND ((weapon_template.item_id = 180 AND weapon_template.type = 'bow')
           OR (weapon_template.item_id = 145 AND weapon_template.type = 'tohandblunt'))
      AND NOT EXISTS (
          SELECT 1 FROM character_items other_weapon
          JOIN weapon other_template ON other_template.item_id = other_weapon.item_id
          WHERE other_weapon.char_id = shield.char_id AND other_weapon.is_equipped <> 0
            AND other_weapon.id <> worn_weapon.id
      );

    -- Exactly two worn copies of this axe used to be eligible for Slayer.
    -- Clear both worn flags and leave the player's choice of axe to re-equip.
    UPDATE character_items axe
    JOIN (
        SELECT worn.char_id
        FROM character_items worn
        JOIN weapon weapon_template ON weapon_template.item_id = worn.item_id
        JOIN characters owner ON owner.objid = worn.char_id
        WHERE worn.is_equipped <> 0
        GROUP BY worn.char_id
        HAVING COUNT(*) = 2 AND SUM(worn.item_id = 145) = 2
    ) obsolete_pair ON obsolete_pair.char_id = axe.char_id
    SET axe.is_equipped = 0
    WHERE axe.item_id = 145 AND axe.is_equipped <> 0;

    COMMIT;
END$$
DELIMITER ;
CALL rkern_migrate_vintage_equipment_metadata_2018();
DROP PROCEDURE rkern_migrate_vintage_equipment_metadata_2018;
