-- Run while the game server is stopped. Existing active and passive rows stay intact.
-- 108 Final Burn (Dark Elf) moves to passive 18; 138 Resist Element (Elf) to passive 21.
SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS rkern_2018_passive_entitlement_20261203 (
    character_id INT NOT NULL,
    passive_id INT NOT NULL,
    passive_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (character_id, passive_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SET @rkern_passive_migrate_error = 'Could not validate the passive migration tables';
SET @rkern_passive_migrate_error = CASE WHEN (SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA=DATABASE() AND ENGINE='InnoDB'
      AND TABLE_NAME IN ('passive_user_info', 'rkern_2018_passive_entitlement_20261203')) <> 2 THEN
    'Legacy passive migration requires InnoDB for both written tables'
END;

START TRANSACTION;
INSERT IGNORE INTO rkern_2018_passive_entitlement_20261203 (character_id, passive_id, passive_name)
SELECT known.char_obj_id, IF(known.skill_id=108, 18, 21),
       IF(known.skill_id=108, '파이널 번', '레지스트 엘리멘트')
FROM character_skills AS known
JOIN characters AS owner ON owner.objid=known.char_obj_id
LEFT JOIN passive_user_info AS passive ON passive.character_id=known.char_obj_id
          AND passive.passive_id=IF(known.skill_id=108, 18, 21)
WHERE passive.character_id IS NULL
  AND ((known.skill_id=108 AND owner.`Type`=4) OR (known.skill_id=138 AND owner.`Type`=2))
  AND @rkern_passive_migrate_error IS NULL;
SET @rkern_passive_migrate_error = COALESCE(@rkern_passive_migrate_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not record passive entitlements' END);

INSERT INTO passive_user_info (character_id, passive_id, passive_name)
SELECT receipt.character_id, receipt.passive_id, receipt.passive_name
FROM rkern_2018_passive_entitlement_20261203 AS receipt
LEFT JOIN passive_user_info AS current_passive
  ON current_passive.character_id=receipt.character_id AND current_passive.passive_id=receipt.passive_id
JOIN characters AS owner ON owner.objid=receipt.character_id
JOIN character_skills AS old_skill ON old_skill.char_obj_id=owner.objid
  AND ((receipt.passive_id=18 AND old_skill.skill_id=108 AND owner.`Type`=4)
    OR (receipt.passive_id=21 AND old_skill.skill_id=138 AND owner.`Type`=2))
WHERE current_passive.character_id IS NULL
  AND @rkern_passive_migrate_error IS NULL;
SET @rkern_passive_migrate_count = ROW_COUNT();
SET @rkern_passive_migrate_error = COALESCE(@rkern_passive_migrate_error,
    CASE WHEN @rkern_passive_migrate_count < 0 THEN 'Could not copy passive skills' END);

SET @rkern_passive_migrate_sql = IF(@rkern_passive_migrate_error IS NULL, 'COMMIT', 'ROLLBACK');
PREPARE rkern_passive_migrate_end FROM @rkern_passive_migrate_sql;
EXECUTE rkern_passive_migrate_end;
DEALLOCATE PREPARE rkern_passive_migrate_end;
SELECT COALESCE(@rkern_passive_migrate_error, 'OK') AS migration_status,
    IF(@rkern_passive_migrate_error IS NULL, @rkern_passive_migrate_count, 0) AS copied_passives;
SET @rkern_passive_migrate_error = NULL, @rkern_passive_migrate_sql = NULL, @rkern_passive_migrate_count = NULL;
