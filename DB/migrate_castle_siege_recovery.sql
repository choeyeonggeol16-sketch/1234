-- Run after the last pre-upgrade siege ends, with the game server stopped.
-- Select the game database first. MySQL 5.7+ / MariaDB. Final result must be READY.
-- Never rewrite a live deadline on rerun. Legacy rows only know war_time.
-- siege_phase: 0 idle, 1 ready, 2 running. End/limit are absolute Unix milliseconds.
-- New rounds close by atomically replacing the schedule with the next idle round.

SET @rkern_cs_db = DATABASE();
SET @rkern_cs_base = (
    SELECT COUNT(*) = 2 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @rkern_cs_db AND TABLE_NAME IN ('castle', 'clan_data') AND ENGINE = 'InnoDB'
) AND EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = @rkern_cs_db AND TABLE_NAME = 'castle' AND INDEX_NAME = 'PRIMARY'
    GROUP BY INDEX_NAME HAVING COUNT(*) = 1 AND SUM(COLUMN_NAME = 'castle_id') = 1
) AND (
    SELECT COUNT(*) = 7 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_cs_db AND (
        (TABLE_NAME = 'castle' AND COLUMN_NAME IN ('castle_id', 'name', 'tax_rate', 'public_money'))
        OR (TABLE_NAME = 'castle' AND COLUMN_NAME = 'war_time' AND DATA_TYPE = 'datetime' AND DATETIME_PRECISION = 0)
        OR (TABLE_NAME = 'clan_data' AND COLUMN_NAME IN ('clan_id', 'hascastle'))
    )
);

SELECT COUNT(*), COUNT(IF(COLUMN_NAME = 'siege_phase', 1, NULL)),
       COUNT(IF(COLUMN_NAME = 'siege_end_ms', 1, NULL)),
       COUNT(IF(COLUMN_NAME = 'siege_limit_ms', 1, NULL))
INTO @rkern_cs_count, @rkern_cs_phase, @rkern_cs_end, @rkern_cs_limit
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = @rkern_cs_db AND TABLE_NAME = 'castle'
  AND COLUMN_NAME IN ('siege_phase', 'siege_end_ms', 'siege_limit_ms');

SET @rkern_cs_valid = 'SELECT COUNT(*) INTO @rkern_cs_ok FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_cs_db AND TABLE_NAME = ''castle''
      AND IS_NULLABLE = ''NO'' AND COLUMN_DEFAULT = ''0''
      AND ((COLUMN_NAME = ''siege_phase'' AND DATA_TYPE = ''tinyint'' AND COLUMN_TYPE LIKE ''%unsigned%'')
        OR (COLUMN_NAME IN (''siege_end_ms'', ''siege_limit_ms'') AND DATA_TYPE = ''bigint''
            AND COLUMN_TYPE NOT LIKE ''%unsigned%''))';
PREPARE rkern_cs_check FROM @rkern_cs_valid;
EXECUTE rkern_cs_check;

SET @rkern_cs_ddl = IF(@rkern_cs_base AND @rkern_cs_ok = @rkern_cs_count AND @rkern_cs_count < 3,
    CONCAT('ALTER TABLE `castle` ', CONCAT_WS(', ',
        IF(@rkern_cs_phase = 0, 'ADD COLUMN `siege_phase` TINYINT UNSIGNED NOT NULL DEFAULT 0', NULL),
        IF(@rkern_cs_end = 0, 'ADD COLUMN `siege_end_ms` BIGINT NOT NULL DEFAULT 0', NULL),
        IF(@rkern_cs_limit = 0, 'ADD COLUMN `siege_limit_ms` BIGINT NOT NULL DEFAULT 0', NULL))),
    'SET @rkern_cs_skipped = 1');
PREPARE rkern_cs_step FROM @rkern_cs_ddl;
EXECUTE rkern_cs_step;
DEALLOCATE PREPARE rkern_cs_step;
EXECUTE rkern_cs_check;
DEALLOCATE PREPARE rkern_cs_check;

SET @rkern_cs_status = CASE
    WHEN @rkern_cs_db IS NULL THEN 'SELECT ''BLOCKED: select the game database'' AS migration_status'
    WHEN NOT @rkern_cs_base THEN 'SELECT ''BLOCKED: check castle and clan_data, InnoDB, castle primary key and legacy columns'' AS migration_status'
    WHEN @rkern_cs_ok <> 3 THEN 'SELECT ''BLOCKED: incompatible castle recovery columns'' AS migration_status'
    ELSE 'SELECT IF(EXISTS (
        SELECT 1 FROM castle WHERE war_time IS NULL OR castle_id <= 0 OR siege_phase NOT IN (0, 1, 2)
            OR TIMESTAMPDIFF(SECOND, ''1970-01-01 09:00:00'', war_time) IS NULL
            OR NOT ((siege_phase = 0 AND siege_end_ms = 0 AND siege_limit_ms = 0)
                OR (siege_end_ms > 0 AND siege_end_ms <= siege_limit_ms
                    AND siege_end_ms > TIMESTAMPDIFF(SECOND, ''1970-01-01 09:00:00'', war_time) * 1000
                    AND (siege_phase = 2 OR siege_end_ms = siege_limit_ms)))
        ), ''BLOCKED: check castle schedule values'', ''READY'') AS migration_status'
END;
PREPARE rkern_cs_step FROM @rkern_cs_status;
EXECUTE rkern_cs_step;
DEALLOCATE PREPARE rkern_cs_step;
