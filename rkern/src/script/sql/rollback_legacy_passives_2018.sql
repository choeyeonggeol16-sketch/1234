-- Run offline. Remove only grants recorded by the migration, keeping original skill records.
-- Earlier receipt names remain readable so rollback also works before the forward migration is rerun.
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

SET @passive_receipt_table = CASE
    WHEN @passive_new_receipts THEN 'passive_migration_receipts'
    WHEN @passive_old_receipts THEN 'rkern_2018_passive_entitlement_20261203'
END;

START TRANSACTION;
SET @passive_migration_sql = IF(@passive_receipt_error IS NULL AND @passive_receipt_table IS NOT NULL,
    CONCAT('DELETE learned FROM passive_user_info AS learned
JOIN ', @passive_receipt_table, ' AS receipt
    ON receipt.character_id=learned.character_id AND receipt.passive_id=learned.passive_id
JOIN characters AS owner ON owner.objid=receipt.character_id
JOIN character_skills AS old_skill ON old_skill.char_obj_id=owner.objid
      AND ((receipt.passive_id=18 AND old_skill.skill_id=108 AND owner.`Type`=4)
        OR (receipt.passive_id=21 AND old_skill.skill_id=138 AND owner.`Type`=2))
WHERE BINARY CONVERT(learned.passive_name USING utf8mb4)=BINARY receipt.passive_name'), 'DO 0');
PREPARE passive_migration_step FROM @passive_migration_sql;
EXECUTE passive_migration_step;
SET @passive_migrate_count = ROW_COUNT();
SET @passive_receipt_error = COALESCE(@passive_receipt_error,
    CASE WHEN @passive_migrate_count < 0 THEN 'Could not roll back the migrated passives' END);
DEALLOCATE PREPARE passive_migration_step;

SET @passive_migration_sql = IF(@passive_receipt_error IS NULL, 'COMMIT', 'ROLLBACK');
PREPARE passive_migration_step FROM @passive_migration_sql;
EXECUTE passive_migration_step;
DEALLOCATE PREPARE passive_migration_step;
SELECT COALESCE(@passive_receipt_error, 'OK') AS migration_status,
    IF(@passive_receipt_error IS NULL, @passive_migrate_count, 0) AS removed_migrated_passives;
SET @passive_old_receipts=NULL, @passive_new_receipts=NULL, @passive_receipt_error=NULL,
    @passive_receipt_table=NULL, @passive_migration_sql=NULL, @passive_migrate_count=NULL;
