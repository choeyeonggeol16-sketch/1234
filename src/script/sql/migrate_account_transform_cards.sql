-- RKern account transform-card migration for MySQL 5.7+.
-- Stop the game server and back up the net database before running the entire file.
-- All statements must run in a single connection. No stored procedure or custom delimiter.
-- Check the migration_status in the final result. A BLOCKED status keeps legacy columns.
USE `net`;

-- Resolve the exact login charset/collation from this server, including utf8mb3 aliases.
SET @rkern_tc_charset = NULL, @rkern_tc_collation = NULL;
SELECT CHARACTER_SET_NAME, COLLATION_NAME
INTO @rkern_tc_charset, @rkern_tc_collation
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'login'
    AND DATA_TYPE = 'varchar' AND CHARACTER_MAXIMUM_LENGTH = 50 AND IS_NULLABLE = 'NO';

SET @rkern_tc_parent_ok = COALESCE(
    @rkern_tc_charset REGEXP '^[a-zA-Z0-9_]+$' AND @rkern_tc_collation REGEXP '^[a-zA-Z0-9_]+$'
    AND EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'accounts' AND ENGINE = 'InnoDB'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'accounts' AND NON_UNIQUE = 0
        GROUP BY INDEX_NAME
        HAVING COUNT(*) = 1 AND SUM(COLUMN_NAME = 'login' AND SUB_PART IS NULL) = 1
    ), 0);

SELECT COUNT(*), COALESCE(SUM(DATA_TYPE IN ('tinyint', 'smallint', 'mediumint', 'int', 'bigint')), 0)
INTO @rkern_tc_legacy_columns, @rkern_tc_integer_columns
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'accounts' AND COLUMN_NAME IN (
    'info_heaven_poly', 'hero01', 'hero02', 'hero03', 'hero04',
    'hero13', 'hero14', 'hero05', 'hero06', 'hero07',
    'info_assm_poly', 'hero08', 'hero09', 'info_unik_poly', 'hero10',
    'info_unir_poly', 'info_unim_poly', 'hero11', 'info_val_poly', 'info_larry_poly',
    'info_gunter_poly', 'info_depor_poly', 'info_deathred_poly', 'info_ecil_poly', 'hero12',
    'hero15', 'hero16', 'info_yozil_poly', 'info_owen_poly', 'info_helv_poly',
    'hero17', 'hero18', 'hero19', 'hero20', 'info_kerep_poly',
    'info_jowo_poly', 'info_ds_poly', 'info_dru_poly', 'info_ga_poly', 'info_ger_poly',
    'info_dev_poly', 'info_pen_poly', 'info_atun_poly', 'info_moon_poly', 'info_mar_poly',
    'legend01', 'legend12', 'legend02', 'legend03', 'legend04',
    'legend05', 'legend06', 'legend07', 'legend08', 'legend09',
    'legend10', 'legend11', 'legend13', 'legend14', 'legend15',
    'legend16', 'legend17', 'legend18', 'legend19', 'legend20',
    'legend21', 'legend22', 'legend23', 'legend24', 'legend25',
    'info_class_poly', 'info_ki_poly', 'info_el_poly', 'info_wi_poly', 'info_da_poly',
    'info_wa_poly', 'info_drag_poly', 'info_il_poly', 'info_dsn_poly', 'info_bapo_poly',
    'myth01', 'myth02', 'info_kir_poly', 'info_hal_poly', 'myth03',
    'hero22', 'hero23', 'hero24', 'hero25', 'hero26',
    'hero27', 'hero28', 'hero29'
);

SET @rkern_tc_noop = 'SET @rkern_tc_skipped = 1';
SET @rkern_tc_sql = IF(@rkern_tc_parent_ok = 1
        AND @rkern_tc_legacy_columns = 93 AND @rkern_tc_integer_columns = 93,
    CONCAT('CREATE TABLE IF NOT EXISTS `net`.`account_transform_card` (
        `login` varchar(50) CHARACTER SET ', @rkern_tc_charset, ' COLLATE ', @rkern_tc_collation, ' NOT NULL,
        `card_id` smallint unsigned NOT NULL,
        `card_count` int NOT NULL,
        PRIMARY KEY (`login`, `card_id`),
        CONSTRAINT `fk_account_transform_card_login`
            FOREIGN KEY (`login`) REFERENCES `net`.`accounts` (`login`)
            ON DELETE CASCADE ON UPDATE CASCADE
    ) ENGINE=InnoDB'), @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

-- Check both the newly created table and a table left by an earlier attempt.
SET @rkern_tc_target_ok = @rkern_tc_parent_ok AND EXISTS (
    SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'account_transform_card' AND ENGINE = 'InnoDB'
) AND EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'account_transform_card' AND INDEX_NAME = 'PRIMARY'
    GROUP BY INDEX_NAME
    HAVING COUNT(*) = 2
        AND SUM(SEQ_IN_INDEX = 1 AND COLUMN_NAME = 'login' AND SUB_PART IS NULL) = 1
        AND SUM(SEQ_IN_INDEX = 2 AND COLUMN_NAME = 'card_id' AND SUB_PART IS NULL) = 1
) AND (
    SELECT COUNT(*) = 3
        AND SUM(COLUMN_NAME = 'login' AND DATA_TYPE = 'varchar' AND CHARACTER_MAXIMUM_LENGTH = 50
            AND CHARACTER_SET_NAME = @rkern_tc_charset AND COLLATION_NAME = @rkern_tc_collation
            AND IS_NULLABLE = 'NO') = 1
        AND SUM(COLUMN_NAME = 'card_id' AND DATA_TYPE = 'smallint'
            AND COLUMN_TYPE LIKE '%unsigned' AND IS_NULLABLE = 'NO') = 1
        AND SUM(COLUMN_NAME = 'card_count' AND DATA_TYPE = 'int'
            AND COLUMN_TYPE NOT LIKE '%unsigned' AND IS_NULLABLE = 'NO') = 1
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'account_transform_card'
) AND EXISTS (
    SELECT 1 FROM information_schema.REFERENTIAL_CONSTRAINTS r
    JOIN information_schema.KEY_COLUMN_USAGE k ON k.CONSTRAINT_SCHEMA = r.CONSTRAINT_SCHEMA
        AND k.TABLE_NAME = r.TABLE_NAME AND k.CONSTRAINT_NAME = r.CONSTRAINT_NAME
    WHERE r.CONSTRAINT_SCHEMA = 'net' AND r.TABLE_NAME = 'account_transform_card'
        AND r.DELETE_RULE = 'CASCADE' AND r.UPDATE_RULE = 'CASCADE'
    GROUP BY r.CONSTRAINT_NAME
    HAVING COUNT(*) = 1
        AND SUM(k.COLUMN_NAME = 'login' AND k.REFERENCED_TABLE_SCHEMA = 'net'
            AND k.REFERENCED_TABLE_NAME = 'accounts' AND k.REFERENCED_COLUMN_NAME = 'login') = 1
);

SET @rkern_tc_source_ready = @rkern_tc_target_ok = 1
    AND @rkern_tc_legacy_columns = 93 AND @rkern_tc_integer_columns = 93;
SET @rkern_tc_source = '
    SELECT login, 1 AS card_id, COALESCE(`info_heaven_poly`, 0) AS card_count FROM `net`.`accounts` WHERE COALESCE(`info_heaven_poly`, 0) <> 0
    UNION ALL
    SELECT login, 2, COALESCE(`hero01`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero01`, 0) <> 0
    UNION ALL
    SELECT login, 3, COALESCE(`hero02`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero02`, 0) <> 0
    UNION ALL
    SELECT login, 4, COALESCE(`hero03`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero03`, 0) <> 0
    UNION ALL
    SELECT login, 5, COALESCE(`hero04`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero04`, 0) <> 0
    UNION ALL
    SELECT login, 6, COALESCE(`hero13`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero13`, 0) <> 0
    UNION ALL
    SELECT login, 7, COALESCE(`hero14`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero14`, 0) <> 0
    UNION ALL
    SELECT login, 8, COALESCE(`hero05`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero05`, 0) <> 0
    UNION ALL
    SELECT login, 9, COALESCE(`hero06`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero06`, 0) <> 0
    UNION ALL
    SELECT login, 10, COALESCE(`hero07`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero07`, 0) <> 0
    UNION ALL
    SELECT login, 11, COALESCE(`info_assm_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_assm_poly`, 0) <> 0
    UNION ALL
    SELECT login, 12, COALESCE(`hero08`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero08`, 0) <> 0
    UNION ALL
    SELECT login, 13, COALESCE(`hero09`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero09`, 0) <> 0
    UNION ALL
    SELECT login, 14, COALESCE(`info_unik_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_unik_poly`, 0) <> 0
    UNION ALL
    SELECT login, 15, COALESCE(`hero10`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero10`, 0) <> 0
    UNION ALL
    SELECT login, 16, COALESCE(`info_unir_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_unir_poly`, 0) <> 0
    UNION ALL
    SELECT login, 17, COALESCE(`info_unim_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_unim_poly`, 0) <> 0
    UNION ALL
    SELECT login, 18, COALESCE(`hero11`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero11`, 0) <> 0
    UNION ALL
    SELECT login, 19, COALESCE(`info_val_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_val_poly`, 0) <> 0
    UNION ALL
    SELECT login, 20, COALESCE(`info_larry_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_larry_poly`, 0) <> 0
    UNION ALL
    SELECT login, 21, COALESCE(`info_gunter_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_gunter_poly`, 0) <> 0
    UNION ALL
    SELECT login, 22, COALESCE(`info_depor_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_depor_poly`, 0) <> 0
    UNION ALL
    SELECT login, 23, COALESCE(`info_deathred_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_deathred_poly`, 0) <> 0
    UNION ALL
    SELECT login, 24, COALESCE(`info_ecil_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_ecil_poly`, 0) <> 0
    UNION ALL
    SELECT login, 25, COALESCE(`hero12`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero12`, 0) <> 0
    UNION ALL
    SELECT login, 26, COALESCE(`hero15`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero15`, 0) <> 0
    UNION ALL
    SELECT login, 27, COALESCE(`hero16`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero16`, 0) <> 0
    UNION ALL
    SELECT login, 28, COALESCE(`info_yozil_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_yozil_poly`, 0) <> 0
    UNION ALL
    SELECT login, 29, COALESCE(`info_owen_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_owen_poly`, 0) <> 0
    UNION ALL
    SELECT login, 30, COALESCE(`info_helv_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_helv_poly`, 0) <> 0
    UNION ALL
    SELECT login, 31, COALESCE(`hero17`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero17`, 0) <> 0
    UNION ALL
    SELECT login, 32, COALESCE(`hero18`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero18`, 0) <> 0
    UNION ALL
    SELECT login, 33, COALESCE(`hero19`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero19`, 0) <> 0
    UNION ALL
    SELECT login, 34, COALESCE(`hero20`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero20`, 0) <> 0
    UNION ALL
    SELECT login, 35, COALESCE(`info_kerep_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_kerep_poly`, 0) <> 0
    UNION ALL
    SELECT login, 36, COALESCE(`info_jowo_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_jowo_poly`, 0) <> 0
    UNION ALL
    SELECT login, 101, COALESCE(`info_ds_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_ds_poly`, 0) <> 0
    UNION ALL
    SELECT login, 102, COALESCE(`info_dru_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_dru_poly`, 0) <> 0
    UNION ALL
    SELECT login, 103, COALESCE(`info_ga_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_ga_poly`, 0) <> 0
    UNION ALL
    SELECT login, 104, COALESCE(`info_ger_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_ger_poly`, 0) <> 0
    UNION ALL
    SELECT login, 105, COALESCE(`info_dev_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_dev_poly`, 0) <> 0
    UNION ALL
    SELECT login, 106, COALESCE(`info_pen_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_pen_poly`, 0) <> 0
    UNION ALL
    SELECT login, 107, COALESCE(`info_atun_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_atun_poly`, 0) <> 0
    UNION ALL
    SELECT login, 108, COALESCE(`info_moon_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_moon_poly`, 0) <> 0
    UNION ALL
    SELECT login, 109, COALESCE(`info_mar_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_mar_poly`, 0) <> 0
    UNION ALL
    SELECT login, 110, COALESCE(`legend01`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend01`, 0) <> 0
    UNION ALL
    SELECT login, 111, COALESCE(`legend12`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend12`, 0) <> 0
    UNION ALL
    SELECT login, 112, COALESCE(`legend02`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend02`, 0) <> 0
    UNION ALL
    SELECT login, 113, COALESCE(`legend03`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend03`, 0) <> 0
    UNION ALL
    SELECT login, 114, COALESCE(`legend04`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend04`, 0) <> 0
    UNION ALL
    SELECT login, 115, COALESCE(`legend05`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend05`, 0) <> 0
    UNION ALL
    SELECT login, 116, COALESCE(`legend06`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend06`, 0) <> 0
    UNION ALL
    SELECT login, 117, COALESCE(`legend07`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend07`, 0) <> 0
    UNION ALL
    SELECT login, 118, COALESCE(`legend08`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend08`, 0) <> 0
    UNION ALL
    SELECT login, 119, COALESCE(`legend09`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend09`, 0) <> 0
    UNION ALL
    SELECT login, 120, COALESCE(`legend10`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend10`, 0) <> 0
    UNION ALL
    SELECT login, 121, COALESCE(`legend11`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend11`, 0) <> 0
    UNION ALL
    SELECT login, 122, COALESCE(`legend13`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend13`, 0) <> 0
    UNION ALL
    SELECT login, 123, COALESCE(`legend14`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend14`, 0) <> 0
    UNION ALL
    SELECT login, 124, COALESCE(`legend15`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend15`, 0) <> 0
    UNION ALL
    SELECT login, 125, COALESCE(`legend16`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend16`, 0) <> 0
    UNION ALL
    SELECT login, 126, COALESCE(`legend17`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend17`, 0) <> 0
    UNION ALL
    SELECT login, 127, COALESCE(`legend18`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend18`, 0) <> 0
    UNION ALL
    SELECT login, 128, COALESCE(`legend19`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend19`, 0) <> 0
    UNION ALL
    SELECT login, 129, COALESCE(`legend20`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend20`, 0) <> 0
    UNION ALL
    SELECT login, 130, COALESCE(`legend21`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend21`, 0) <> 0
    UNION ALL
    SELECT login, 131, COALESCE(`legend22`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend22`, 0) <> 0
    UNION ALL
    SELECT login, 132, COALESCE(`legend23`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend23`, 0) <> 0
    UNION ALL
    SELECT login, 133, COALESCE(`legend24`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend24`, 0) <> 0
    UNION ALL
    SELECT login, 134, COALESCE(`legend25`, 0) FROM `net`.`accounts` WHERE COALESCE(`legend25`, 0) <> 0
    UNION ALL
    SELECT login, 201, COALESCE(`info_class_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_class_poly`, 0) <> 0
    UNION ALL
    SELECT login, 202, COALESCE(`info_ki_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_ki_poly`, 0) <> 0
    UNION ALL
    SELECT login, 203, COALESCE(`info_el_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_el_poly`, 0) <> 0
    UNION ALL
    SELECT login, 204, COALESCE(`info_wi_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_wi_poly`, 0) <> 0
    UNION ALL
    SELECT login, 205, COALESCE(`info_da_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_da_poly`, 0) <> 0
    UNION ALL
    SELECT login, 206, COALESCE(`info_wa_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_wa_poly`, 0) <> 0
    UNION ALL
    SELECT login, 207, COALESCE(`info_drag_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_drag_poly`, 0) <> 0
    UNION ALL
    SELECT login, 208, COALESCE(`info_il_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_il_poly`, 0) <> 0
    UNION ALL
    SELECT login, 209, COALESCE(`info_dsn_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_dsn_poly`, 0) <> 0
    UNION ALL
    SELECT login, 210, COALESCE(`info_bapo_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_bapo_poly`, 0) <> 0
    UNION ALL
    SELECT login, 211, COALESCE(`myth01`, 0) FROM `net`.`accounts` WHERE COALESCE(`myth01`, 0) <> 0
    UNION ALL
    SELECT login, 212, COALESCE(`myth02`, 0) FROM `net`.`accounts` WHERE COALESCE(`myth02`, 0) <> 0
    UNION ALL
    SELECT login, 301, COALESCE(`info_kir_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_kir_poly`, 0) <> 0
    UNION ALL
    SELECT login, 401, COALESCE(`info_hal_poly`, 0) FROM `net`.`accounts` WHERE COALESCE(`info_hal_poly`, 0) <> 0
    UNION ALL
    SELECT login, 402, COALESCE(`myth03`, 0) FROM `net`.`accounts` WHERE COALESCE(`myth03`, 0) <> 0
    UNION ALL
    SELECT login, 403, COALESCE(`hero22`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero22`, 0) <> 0
    UNION ALL
    SELECT login, 404, COALESCE(`hero23`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero23`, 0) <> 0
    UNION ALL
    SELECT login, 405, COALESCE(`hero24`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero24`, 0) <> 0
    UNION ALL
    SELECT login, 406, COALESCE(`hero25`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero25`, 0) <> 0
    UNION ALL
    SELECT login, 407, COALESCE(`hero26`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero26`, 0) <> 0
    UNION ALL
    SELECT login, 408, COALESCE(`hero27`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero27`, 0) <> 0
    UNION ALL
    SELECT login, 409, COALESCE(`hero28`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero28`, 0) <> 0
    UNION ALL
    SELECT login, 410, COALESCE(`hero29`, 0) FROM `net`.`accounts` WHERE COALESCE(`hero29`, 0) <> 0
';

START TRANSACTION;

-- Reject invalid counts and detect discrepancies left by a previous migration.
SET @rkern_tc_expected = NULL, @rkern_tc_invalid = NULL, @rkern_tc_compatible = 0;
SET @rkern_tc_sql = IF(@rkern_tc_source_ready = 1,
    CONCAT('SELECT COUNT(*), COALESCE(SUM(card_count < 1 OR card_count > 2147483647), 0)
        INTO @rkern_tc_expected, @rkern_tc_invalid FROM (', @rkern_tc_source, ') AS legacy'),
    @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

SET @rkern_tc_sql = IF(@rkern_tc_source_ready = 1 AND @rkern_tc_invalid = 0,
    CONCAT('SELECT NOT EXISTS (
        SELECT 1 FROM `net`.`account_transform_card` AS current_cards
        LEFT JOIN (', @rkern_tc_source, ') AS legacy
            ON legacy.login = current_cards.login AND legacy.card_id = current_cards.card_id
        WHERE legacy.card_id IS NULL OR legacy.card_count <> current_cards.card_count
    ) INTO @rkern_tc_compatible'), @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

-- Allow retry after an interrupted copy. Insert missing rows and preserve existing rows.
SET @rkern_tc_sql = IF(@rkern_tc_compatible = 1,
    CONCAT('INSERT INTO `net`.`account_transform_card` (login, card_id, card_count)
        SELECT legacy.login, legacy.card_id, legacy.card_count FROM (', @rkern_tc_source, ') AS legacy
        LEFT JOIN `net`.`account_transform_card` AS current_cards
            ON legacy.login = current_cards.login AND legacy.card_id = current_cards.card_id
        WHERE current_cards.card_id IS NULL'), @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

COMMIT;

-- Confirm the saved data before the one DDL statement that removes legacy data.
SET @rkern_tc_verified = 0, @rkern_tc_rows = NULL;
SET @rkern_tc_sql = IF(@rkern_tc_compatible = 1,
    CONCAT('SELECT (SELECT COUNT(*) FROM `net`.`account_transform_card`),
        ((SELECT COUNT(*) FROM `net`.`account_transform_card`) = @rkern_tc_expected AND NOT EXISTS (
            SELECT 1 FROM (', @rkern_tc_source, ') AS legacy
            LEFT JOIN `net`.`account_transform_card` AS current_cards
                ON legacy.login = current_cards.login AND legacy.card_id = current_cards.card_id
            WHERE current_cards.card_id IS NULL OR current_cards.card_count <> legacy.card_count
        )) INTO @rkern_tc_rows, @rkern_tc_verified'), @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

SET @rkern_tc_sql = IF(@rkern_tc_verified = 1,
'ALTER TABLE `net`.`accounts`
    DROP COLUMN `info_heaven_poly`,
    DROP COLUMN `hero01`,
    DROP COLUMN `hero02`,
    DROP COLUMN `hero03`,
    DROP COLUMN `hero04`,
    DROP COLUMN `hero13`,
    DROP COLUMN `hero14`,
    DROP COLUMN `hero05`,
    DROP COLUMN `hero06`,
    DROP COLUMN `hero07`,
    DROP COLUMN `info_assm_poly`,
    DROP COLUMN `hero08`,
    DROP COLUMN `hero09`,
    DROP COLUMN `info_unik_poly`,
    DROP COLUMN `hero10`,
    DROP COLUMN `info_unir_poly`,
    DROP COLUMN `info_unim_poly`,
    DROP COLUMN `hero11`,
    DROP COLUMN `info_val_poly`,
    DROP COLUMN `info_larry_poly`,
    DROP COLUMN `info_gunter_poly`,
    DROP COLUMN `info_depor_poly`,
    DROP COLUMN `info_deathred_poly`,
    DROP COLUMN `info_ecil_poly`,
    DROP COLUMN `hero12`,
    DROP COLUMN `hero15`,
    DROP COLUMN `hero16`,
    DROP COLUMN `info_yozil_poly`,
    DROP COLUMN `info_owen_poly`,
    DROP COLUMN `info_helv_poly`,
    DROP COLUMN `hero17`,
    DROP COLUMN `hero18`,
    DROP COLUMN `hero19`,
    DROP COLUMN `hero20`,
    DROP COLUMN `info_kerep_poly`,
    DROP COLUMN `info_jowo_poly`,
    DROP COLUMN `info_ds_poly`,
    DROP COLUMN `info_dru_poly`,
    DROP COLUMN `info_ga_poly`,
    DROP COLUMN `info_ger_poly`,
    DROP COLUMN `info_dev_poly`,
    DROP COLUMN `info_pen_poly`,
    DROP COLUMN `info_atun_poly`,
    DROP COLUMN `info_moon_poly`,
    DROP COLUMN `info_mar_poly`,
    DROP COLUMN `legend01`,
    DROP COLUMN `legend12`,
    DROP COLUMN `legend02`,
    DROP COLUMN `legend03`,
    DROP COLUMN `legend04`,
    DROP COLUMN `legend05`,
    DROP COLUMN `legend06`,
    DROP COLUMN `legend07`,
    DROP COLUMN `legend08`,
    DROP COLUMN `legend09`,
    DROP COLUMN `legend10`,
    DROP COLUMN `legend11`,
    DROP COLUMN `legend13`,
    DROP COLUMN `legend14`,
    DROP COLUMN `legend15`,
    DROP COLUMN `legend16`,
    DROP COLUMN `legend17`,
    DROP COLUMN `legend18`,
    DROP COLUMN `legend19`,
    DROP COLUMN `legend20`,
    DROP COLUMN `legend21`,
    DROP COLUMN `legend22`,
    DROP COLUMN `legend23`,
    DROP COLUMN `legend24`,
    DROP COLUMN `legend25`,
    DROP COLUMN `info_class_poly`,
    DROP COLUMN `info_ki_poly`,
    DROP COLUMN `info_el_poly`,
    DROP COLUMN `info_wi_poly`,
    DROP COLUMN `info_da_poly`,
    DROP COLUMN `info_wa_poly`,
    DROP COLUMN `info_drag_poly`,
    DROP COLUMN `info_il_poly`,
    DROP COLUMN `info_dsn_poly`,
    DROP COLUMN `info_bapo_poly`,
    DROP COLUMN `myth01`,
    DROP COLUMN `myth02`,
    DROP COLUMN `info_kir_poly`,
    DROP COLUMN `info_hal_poly`,
    DROP COLUMN `myth03`,
    DROP COLUMN `hero22`,
    DROP COLUMN `hero23`,
    DROP COLUMN `hero24`,
    DROP COLUMN `hero25`,
    DROP COLUMN `hero26`,
    DROP COLUMN `hero27`,
    DROP COLUMN `hero28`,
    DROP COLUMN `hero29`',
    @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;

SELECT COUNT(*) INTO @rkern_tc_remaining
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'net' AND TABLE_NAME = 'accounts' AND COLUMN_NAME IN (
    'info_heaven_poly', 'hero01', 'hero02', 'hero03', 'hero04',
    'hero13', 'hero14', 'hero05', 'hero06', 'hero07',
    'info_assm_poly', 'hero08', 'hero09', 'info_unik_poly', 'hero10',
    'info_unir_poly', 'info_unim_poly', 'hero11', 'info_val_poly', 'info_larry_poly',
    'info_gunter_poly', 'info_depor_poly', 'info_deathred_poly', 'info_ecil_poly', 'hero12',
    'hero15', 'hero16', 'info_yozil_poly', 'info_owen_poly', 'info_helv_poly',
    'hero17', 'hero18', 'hero19', 'hero20', 'info_kerep_poly',
    'info_jowo_poly', 'info_ds_poly', 'info_dru_poly', 'info_ga_poly', 'info_ger_poly',
    'info_dev_poly', 'info_pen_poly', 'info_atun_poly', 'info_moon_poly', 'info_mar_poly',
    'legend01', 'legend12', 'legend02', 'legend03', 'legend04',
    'legend05', 'legend06', 'legend07', 'legend08', 'legend09',
    'legend10', 'legend11', 'legend13', 'legend14', 'legend15',
    'legend16', 'legend17', 'legend18', 'legend19', 'legend20',
    'legend21', 'legend22', 'legend23', 'legend24', 'legend25',
    'info_class_poly', 'info_ki_poly', 'info_el_poly', 'info_wi_poly', 'info_da_poly',
    'info_wa_poly', 'info_drag_poly', 'info_il_poly', 'info_dsn_poly', 'info_bapo_poly',
    'myth01', 'myth02', 'info_kir_poly', 'info_hal_poly', 'myth03',
    'hero22', 'hero23', 'hero24', 'hero25', 'hero26',
    'hero27', 'hero28', 'hero29'
);

SELECT CASE
    WHEN @rkern_tc_parent_ok <> 1 THEN 'BLOCKED: unsupported accounts.login or accounts engine'
    WHEN @rkern_tc_legacy_columns NOT IN (0, 93) THEN 'BLOCKED: incomplete legacy card columns'
    WHEN @rkern_tc_integer_columns <> @rkern_tc_legacy_columns THEN 'BLOCKED: unsupported legacy card column type'
    WHEN @rkern_tc_target_ok <> 1 THEN 'BLOCKED: account_transform_card schema or foreign key mismatch'
    WHEN @rkern_tc_legacy_columns = 0 THEN 'ALREADY_MIGRATED'
    WHEN @rkern_tc_invalid IS NULL THEN 'BLOCKED: could not read legacy card rows'
    WHEN @rkern_tc_invalid <> 0 THEN 'BLOCKED: invalid legacy card counts'
    WHEN @rkern_tc_compatible <> 1 THEN 'BLOCKED: existing account_transform_card rows conflict'
    WHEN @rkern_tc_verified <> 1 THEN 'BLOCKED: copy verification failed'
    WHEN @rkern_tc_remaining <> 0 THEN 'BLOCKED: legacy cleanup failed after verified copy'
    ELSE 'MIGRATED'
END AS migration_status,
    @rkern_tc_legacy_columns AS legacy_columns_before,
    @rkern_tc_remaining AS legacy_columns_after,
    @rkern_tc_expected AS expected_card_rows,
    @rkern_tc_rows AS copied_card_rows;
