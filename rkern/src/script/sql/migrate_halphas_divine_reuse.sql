-- Select the staging schema before running this script.
-- Keep the legacy 2329 rows. The new server uses the absolute character deadline.
SET NAMES utf8mb4;
DROP PROCEDURE IF EXISTS rkern_migrate_halphas_divine_reuse_20261203;
DELIMITER $$
CREATE PROCEDURE rkern_migrate_halphas_divine_reuse_20261203()
SQL SECURITY INVOKER
BEGIN
    DECLARE migration_time BIGINT DEFAULT 0;
    DECLARE initialized_rows INTEGER DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF (SELECT COUNT(*) FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('characters', 'character_buff')
          AND ENGINE = 'InnoDB') <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Halphas migration requires InnoDB character and buff tables';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
                     AND COLUMN_NAME = 'halphas_divine_reuse_until') THEN
        ALTER TABLE characters ADD COLUMN halphas_divine_reuse_until BIGINT NOT NULL DEFAULT -1;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
                     AND COLUMN_NAME = 'halphas_divine_reuse_until' AND DATA_TYPE = 'bigint'
                     AND IS_NULLABLE = 'NO' AND COLUMN_TYPE NOT LIKE '%unsigned%') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected Halphas character deadline column definition';
    END IF;

    -- New characters start ready. Existing sentinel rows remain fail-closed until backfill.
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
                     AND COLUMN_NAME = 'halphas_divine_reuse_until' AND COLUMN_DEFAULT = '0') THEN
        ALTER TABLE characters ALTER COLUMN halphas_divine_reuse_until SET DEFAULT 0;
    END IF;

    START TRANSACTION;
    SET migration_time = CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED);
    UPDATE characters AS owner
    LEFT JOIN character_buff AS legacy
           ON legacy.char_obj_id = owner.objid AND legacy.skill_id = 2329
    SET owner.halphas_divine_reuse_until =
        CASE WHEN legacy.remaining_time > 0
             THEN migration_time + LEAST(legacy.remaining_time, 2147483) * 1000
             ELSE 0
        END
    WHERE owner.halphas_divine_reuse_until = -1;
    SET initialized_rows = ROW_COUNT();
    COMMIT;
    SELECT initialized_rows AS initialized_characters;
END$$
DELIMITER ;
CALL rkern_migrate_halphas_divine_reuse_20261203();
DROP PROCEDURE rkern_migrate_halphas_divine_reuse_20261203;
