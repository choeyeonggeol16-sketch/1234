-- Run while the game server is stopped. Existing active and passive rows stay intact.
-- 108 Final Burn (Dark Elf) moves to passive 18; 138 Resist Element (Elf) to passive 21.
-- Receipts are created only when a grant is missing. Older receipts are renamed with their rows intact.
SET NAMES utf8mb4;

SET @passive_old_receipts = EXISTS (SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='rkern_2018_passive_entitlement_20261203');
SET @passive_new_receipts = EXISTS (SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='passive_migration_receipts');
SET @passive_receipt_error = 'Could not validate the passive migration tables';
SET @passive_receipt_error = CASE
    WHEN @passive_old_receipts AND @passive_new_receipts THEN
        'Both passive migration receipt tables exist; inspect them before proceeding'
    WHEN NOT EXISTS (SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='passive_user_info' AND ENGINE='InnoDB') THEN
        'Passive migration requires InnoDB passive_user_info'
    WHEN EXISTS (SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('rkern_2018_passive_entitlement_20261203', 'passive_migration_receipts')
          AND NOT (ENGINE <=> 'InnoDB')) THEN
        'Passive migration requires InnoDB receipts'
END;

SET @passive_receipt_ddl = CASE
    WHEN @passive_receipt_error IS NOT NULL OR @passive_new_receipts THEN 'DO 0'
    WHEN @passive_old_receipts THEN 'RENAME TABLE rkern_2018_passive_entitlement_20261203 TO passive_migration_receipts'
    WHEN EXISTS (
        SELECT 1
        FROM character_skills AS known
        JOIN characters AS owner ON owner.objid=known.char_obj_id
        LEFT JOIN passive_user_info AS passive ON passive.character_id=known.char_obj_id
                  AND passive.passive_id=IF(known.skill_id=108, 18, 21)
        WHERE passive.character_id IS NULL
          AND ((known.skill_id=108 AND owner.`Type`=4) OR (known.skill_id=138 AND owner.`Type`=2))
    ) THEN 'CREATE TABLE passive_migration_receipts (
    character_id INT NOT NULL,
    passive_id INT NOT NULL,
    passive_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (character_id, passive_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4'
    ELSE 'DO 0'
END;
PREPARE passive_migration_step FROM @passive_receipt_ddl;
EXECUTE passive_migration_step;
SET @passive_receipt_error = COALESCE(@passive_receipt_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not initialize passive migration receipts' END);
DEALLOCATE PREPARE passive_migration_step;
SET @passive_new_receipts = EXISTS (SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='passive_migration_receipts' AND ENGINE='InnoDB');

START TRANSACTION;
SET @passive_migration_sql = IF(@passive_receipt_error IS NULL AND @passive_new_receipts,
    'INSERT IGNORE INTO passive_migration_receipts (character_id, passive_id, passive_name)
SELECT known.char_obj_id, IF(known.skill_id=108, 18, 21),
       IF(known.skill_id=108, ''파이널 번'', ''레지스트 엘리멘트'')
FROM character_skills AS known
JOIN characters AS owner ON owner.objid=known.char_obj_id
LEFT JOIN passive_user_info AS passive ON passive.character_id=known.char_obj_id
          AND passive.passive_id=IF(known.skill_id=108, 18, 21)
WHERE passive.character_id IS NULL
  AND ((known.skill_id=108 AND owner.`Type`=4) OR (known.skill_id=138 AND owner.`Type`=2))', 'DO 0');
PREPARE passive_migration_step FROM @passive_migration_sql;
EXECUTE passive_migration_step;
SET @passive_receipt_error = COALESCE(@passive_receipt_error,
    CASE WHEN ROW_COUNT() < 0 THEN 'Could not record passive entitlements' END);
DEALLOCATE PREPARE passive_migration_step;

SET @passive_migration_sql = IF(@passive_receipt_error IS NULL AND @passive_new_receipts,
    'INSERT INTO passive_user_info (character_id, passive_id, passive_name)
SELECT receipt.character_id, receipt.passive_id, receipt.passive_name
FROM passive_migration_receipts AS receipt
LEFT JOIN passive_user_info AS current_passive
  ON current_passive.character_id=receipt.character_id AND current_passive.passive_id=receipt.passive_id
JOIN characters AS owner ON owner.objid=receipt.character_id
JOIN character_skills AS old_skill ON old_skill.char_obj_id=owner.objid
  AND ((receipt.passive_id=18 AND old_skill.skill_id=108 AND owner.`Type`=4)
    OR (receipt.passive_id=21 AND old_skill.skill_id=138 AND owner.`Type`=2))
WHERE current_passive.character_id IS NULL', 'DO 0');
PREPARE passive_migration_step FROM @passive_migration_sql;
EXECUTE passive_migration_step;
SET @passive_migrate_count = ROW_COUNT();
SET @passive_receipt_error = COALESCE(@passive_receipt_error,
    CASE WHEN @passive_migrate_count < 0 THEN 'Could not copy passive skills' END);
DEALLOCATE PREPARE passive_migration_step;

SET @passive_migration_sql = IF(@passive_receipt_error IS NULL, 'COMMIT', 'ROLLBACK');
PREPARE passive_migration_step FROM @passive_migration_sql;
EXECUTE passive_migration_step;
DEALLOCATE PREPARE passive_migration_step;
SELECT COALESCE(@passive_receipt_error, 'OK') AS migration_status,
    IF(@passive_receipt_error IS NULL, @passive_migrate_count, 0) AS copied_passives;
SET @passive_old_receipts=NULL, @passive_new_receipts=NULL, @passive_receipt_error=NULL,
    @passive_receipt_ddl=NULL, @passive_migration_sql=NULL, @passive_migrate_count=NULL;
