-- Select the existing game database and run this file while the game server is stopped.
-- The final migration_status must be READY. Compatible with MySQL 5.7+ and MariaDB.
-- Legacy trained pets get the migration's UTC epoch timestamp once. The server applies
-- the configured Korean daily cutoff to that timestamp, including after a restart.

SET @rkern_pt_schema = DATABASE();
SET @rkern_pt_pet_ok = EXISTS (
    SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_instance' AND ENGINE = 'InnoDB'
) AND (
    SELECT COUNT(*) = 3 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_instance'
      AND COLUMN_NAME IN ('object_id', 'control_object_id', 'is_traning')
);
SET @rkern_pt_already_added = EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_instance'
      AND COLUMN_NAME = 'last_trained_at'
);
SET @rkern_pt_noop = 'SET @rkern_pt_skipped = 1';
SET @rkern_pt_sql = IF(@rkern_pt_pet_ok AND NOT @rkern_pt_already_added,
    'ALTER TABLE `companion_instance` ADD COLUMN `last_trained_at` BIGINT NOT NULL DEFAULT 0',
    @rkern_pt_noop);
PREPARE rkern_pet_cycle_step FROM @rkern_pt_sql;
EXECUTE rkern_pet_cycle_step;
DEALLOCATE PREPARE rkern_pet_cycle_step;

SET @rkern_pt_timestamp_ok = EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_instance'
      AND COLUMN_NAME = 'last_trained_at' AND DATA_TYPE = 'bigint' AND IS_NULLABLE = 'NO'
      AND COLUMN_TYPE NOT LIKE '%unsigned%' AND COLUMN_DEFAULT = '0'
);
SET @rkern_pt_sql = IF(@rkern_pt_pet_ok AND @rkern_pt_timestamp_ok,
    'CREATE TABLE IF NOT EXISTS `companion_training_reset` (
        `id` TINYINT UNSIGNED NOT NULL,
        `reset_at` BIGINT NOT NULL DEFAULT 0,
        `bootstrap_at` BIGINT NOT NULL DEFAULT 0,
        PRIMARY KEY (`id`)
    ) ENGINE=InnoDB', @rkern_pt_noop);
PREPARE rkern_pet_cycle_step FROM @rkern_pt_sql;
EXECUTE rkern_pet_cycle_step;
DEALLOCATE PREPARE rkern_pet_cycle_step;

SET @rkern_pt_reset_ok = EXISTS (
    SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_training_reset' AND ENGINE = 'InnoDB'
) AND EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_training_reset' AND INDEX_NAME = 'PRIMARY'
    GROUP BY INDEX_NAME
    HAVING COUNT(*) = 1 AND SUM(COLUMN_NAME = 'id') = 1
) AND (
    SELECT COUNT(*) = 3 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_training_reset' AND IS_NULLABLE = 'NO'
      AND ((COLUMN_NAME = 'id' AND DATA_TYPE = 'tinyint' AND COLUMN_TYPE LIKE '%unsigned%')
        OR (COLUMN_NAME IN ('reset_at', 'bootstrap_at') AND DATA_TYPE = 'bigint'
            AND COLUMN_TYPE NOT LIKE '%unsigned%' AND COLUMN_DEFAULT = '0'))
);
SET @rkern_pt_ready = @rkern_pt_pet_ok AND @rkern_pt_timestamp_ok AND @rkern_pt_reset_ok;

START TRANSACTION;
SET @rkern_pt_sql = IF(@rkern_pt_ready,
    'INSERT INTO `companion_training_reset` (`id`) VALUES (1)
        ON DUPLICATE KEY UPDATE `id` = `id`', @rkern_pt_noop);
PREPARE rkern_pet_cycle_step FROM @rkern_pt_sql;
EXECUTE rkern_pet_cycle_step;
DEALLOCATE PREPARE rkern_pet_cycle_step;

-- The legacy backfill and its completion marker are one transactional statement.
-- Keep any training timestamp already present after an interrupted deployment.
SET @rkern_pt_bootstrap = TIMESTAMPDIFF(MICROSECOND, '1970-01-01 00:00:00', UTC_TIMESTAMP(3)) DIV 1000;
SET @rkern_pt_sql = IF(@rkern_pt_ready,
    'UPDATE `companion_training_reset` r LEFT JOIN `companion_instance` p
        ON p.`last_trained_at` = 0 AND p.`is_traning` <> 0
        SET p.`last_trained_at` = @rkern_pt_bootstrap, r.`bootstrap_at` = @rkern_pt_bootstrap
        WHERE r.`id` = 1 AND r.`bootstrap_at` = 0', @rkern_pt_noop);
PREPARE rkern_pet_cycle_step FROM @rkern_pt_sql;
EXECUTE rkern_pet_cycle_step;
DEALLOCATE PREPARE rkern_pet_cycle_step;
COMMIT;

SET @rkern_pt_sql = CASE
    WHEN @rkern_pt_schema IS NULL THEN 'SELECT ''BLOCKED: select the game database'' AS migration_status'
    WHEN NOT @rkern_pt_pet_ok THEN 'SELECT ''BLOCKED: companion_instance or its legacy fields are missing, or the table is not InnoDB'' AS migration_status'
    WHEN NOT @rkern_pt_timestamp_ok THEN 'SELECT ''BLOCKED: invalid companion_instance.last_trained_at column'' AS migration_status'
    WHEN NOT @rkern_pt_reset_ok THEN 'SELECT ''BLOCKED: invalid companion_training_reset table'' AS migration_status'
    ELSE 'SELECT COALESCE((SELECT IF(`bootstrap_at` > 0, ''READY'', ''BLOCKED: legacy backfill incomplete'')
        FROM `companion_training_reset` WHERE `id` = 1), ''BLOCKED: reset row missing'') AS migration_status'
END;
PREPARE rkern_pet_cycle_step FROM @rkern_pt_sql;
EXECUTE rkern_pet_cycle_step;
DEALLOCATE PREPARE rkern_pet_cycle_step;
