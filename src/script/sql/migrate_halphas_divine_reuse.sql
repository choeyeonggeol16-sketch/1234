-- Select the staging schema before running this script.
-- Keep the legacy 2329 rows. The new server uses the absolute character deadline.
SET NAMES utf8mb4;

SET @halphas_tables_ok = (
    SELECT COUNT(*) = 2
    FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('characters', 'character_buff')
      AND ENGINE = 'InnoDB'
);
SET @halphas_ddl = IF(@halphas_tables_ok AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
      AND COLUMN_NAME = 'halphas_divine_reuse_until'
), 'ALTER TABLE characters ADD COLUMN halphas_divine_reuse_until BIGINT NOT NULL DEFAULT -1', 'DO 0');
PREPARE halphas_step FROM @halphas_ddl;
EXECUTE halphas_step;
DEALLOCATE PREPARE halphas_step;

SET @halphas_column_ok = EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
      AND COLUMN_NAME = 'halphas_divine_reuse_until' AND DATA_TYPE = 'bigint'
      AND IS_NULLABLE = 'NO' AND COLUMN_TYPE NOT LIKE '%unsigned%'
);
SET @halphas_migration_ok = @halphas_tables_ok AND @halphas_column_ok;

-- New characters start ready. Existing sentinel rows remain fail-closed until backfill.
SET @halphas_ddl = IF(@halphas_migration_ok AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
      AND COLUMN_NAME = 'halphas_divine_reuse_until' AND COLUMN_DEFAULT = '0'
), 'ALTER TABLE characters ALTER COLUMN halphas_divine_reuse_until SET DEFAULT 0', 'DO 0');
PREPARE halphas_step FROM @halphas_ddl;
EXECUTE halphas_step;
DEALLOCATE PREPARE halphas_step;

START TRANSACTION;
SET @halphas_migration_time = CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED);
SET @halphas_backfill = IF(@halphas_migration_ok,
    'UPDATE characters AS owner
     LEFT JOIN character_buff AS legacy
            ON legacy.char_obj_id = owner.objid AND legacy.skill_id = 2329
     SET owner.halphas_divine_reuse_until =
         CASE WHEN legacy.remaining_time > 0
              THEN @halphas_migration_time + LEAST(legacy.remaining_time, 2147483) * 1000
              ELSE 0
         END
     WHERE owner.halphas_divine_reuse_until = -1', 'DO 0');
PREPARE halphas_step FROM @halphas_backfill;
EXECUTE halphas_step;
SET @halphas_initialized = ROW_COUNT();
DEALLOCATE PREPARE halphas_step;
COMMIT;

SELECT CASE
           WHEN NOT @halphas_tables_ok THEN 'Skipped: character and buff tables must use InnoDB'
           WHEN NOT @halphas_column_ok THEN 'Skipped: expected a signed BIGINT NOT NULL deadline'
           ELSE 'OK'
       END AS halphas_migration_status,
       @halphas_initialized AS initialized_characters;
