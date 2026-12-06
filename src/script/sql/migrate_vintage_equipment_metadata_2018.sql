-- Apply to the game schema while the server is stopped. The four template
-- checks accept both the previous and corrected values for MyISAM retries.
-- 2019 preview archive: https://www.lineagenews.info/article/464748286.html
-- Original glove classes: https://www.inven.co.kr/board/lineage/3761/526
-- Axe handedness: https://lineage.inven.co.kr/dataninfo2/item/?code=196
-- Spear material: https://lineage.inven.co.kr/dataninfo2/item/?code=156

SET @rkern_vintage_equipment_error = 'Could not validate the equipment loadout tables';
SET @rkern_vintage_equipment_error = CASE
    WHEN NOT EXISTS (SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'character_items' AND ENGINE = 'InnoDB') THEN
        'Equipment loadout changes require InnoDB character_items'
    WHEN NOT EXISTS (SELECT 1 FROM weapon
        WHERE item_id = 180 AND name_id = '$784' AND bless = 1 AND type IN ('singlebow', 'bow')) THEN
        'Unexpected normal crossbow template 180'
    WHEN NOT EXISTS (SELECT 1 FROM weapon
        WHERE item_id = 145 AND name_id = '$418' AND bless = 1 AND type IN ('blunt', 'tohandblunt')) THEN
        'Unexpected Berserker Axe template 145'
    WHEN NOT EXISTS (SELECT 1 FROM weapon
        WHERE item_id = 106 AND name_id = '$71' AND bless = 1 AND material IN ('steel', 'iron')) THEN
        'Unexpected Bec de Corbin template 106'
    WHEN NOT EXISTS (SELECT 1 FROM armor
        WHERE item_id = 222317 AND name_id = '$10964' AND bless = 1 AND type = 'glove' AND use_elf IN (0, 1) AND use_darkelf IN (0, 1)) THEN
        'Unexpected Rage Gloves template 222317'
END;

UPDATE weapon SET type = 'bow'
WHERE item_id = 180 AND name_id = '$784' AND bless = 1 AND type = 'singlebow'
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not update the crossbow template' END);

UPDATE weapon SET type = 'tohandblunt'
WHERE item_id = 145 AND name_id = '$418' AND bless = 1 AND type = 'blunt'
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not update the Berserker Axe template' END);

UPDATE weapon SET material = 'iron'
WHERE item_id = 106 AND name_id = '$71' AND bless = 1 AND material = 'steel'
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not update the Bec de Corbin template' END);

UPDATE armor SET use_elf = 0, use_darkelf = 0
WHERE item_id = 222317 AND name_id = '$10964' AND bless = 1 AND type = 'glove'
  AND (use_elf = 1 OR use_darkelf = 1)
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not update Rage Gloves classes' END);

START TRANSACTION;

-- Login replays the worn flag. Clear it for ordinary Elf/Dark Elf owners.
UPDATE character_items gloves
JOIN characters owner ON owner.objid = gloves.char_id
SET gloves.is_equipped = 0
WHERE gloves.item_id = 222317 AND gloves.is_equipped <> 0
  AND owner.AccessLevel = 0 AND owner.`Class` IN (37, 138, 2786, 2796)
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not unequip invalid Rage Gloves' END);

-- A lone corrected weapon keeps its slot. Guarders stay worn. With
-- multiple equipped weapons the primary slot cannot be inferred.
UPDATE character_items shield
JOIN armor shield_template ON shield_template.item_id = shield.item_id AND shield_template.type = 'shield'
JOIN characters owner ON owner.objid = shield.char_id
JOIN character_items worn_weapon ON worn_weapon.char_id = shield.char_id AND worn_weapon.is_equipped <> 0
JOIN weapon weapon_template ON weapon_template.item_id = worn_weapon.item_id
LEFT JOIN (character_items other_weapon
    JOIN weapon other_template ON other_template.item_id = other_weapon.item_id)
  ON other_weapon.char_id = shield.char_id AND other_weapon.is_equipped <> 0
    AND other_weapon.id <> worn_weapon.id
SET shield.is_equipped = 0
WHERE shield.is_equipped <> 0
  AND ((weapon_template.item_id = 180 AND weapon_template.type = 'bow')
       OR (weapon_template.item_id = 145 AND weapon_template.type = 'tohandblunt'))
  AND other_weapon.id IS NULL
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not unequip conflicting shields' END);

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
WHERE axe.item_id = 145 AND axe.is_equipped <> 0
  AND @rkern_vintage_equipment_error IS NULL;
SET @rkern_vintage_equipment_error = COALESCE(@rkern_vintage_equipment_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not unequip paired Berserker Axes' END);

SET @rkern_vintage_equipment_sql = IF(@rkern_vintage_equipment_error IS NULL, 'COMMIT', 'ROLLBACK');
PREPARE rkern_vintage_equipment_end FROM @rkern_vintage_equipment_sql;
EXECUTE rkern_vintage_equipment_end;
DEALLOCATE PREPARE rkern_vintage_equipment_end;
SELECT COALESCE(@rkern_vintage_equipment_error, 'OK') AS migration_status;
SET @rkern_vintage_equipment_error = NULL, @rkern_vintage_equipment_sql = NULL;
