-- Apply to the selected RKern database after all servers run the updated source.
-- Keep a backup before running this migration. MySQL and MariaDB commit DDL implicitly.

SET @rkern_legacy_character_columns = (
    SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `', COLUMN_NAME, '`')
                        ORDER BY ORDINAL_POSITION SEPARATOR ', ')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'characters'
      AND LOWER(COLUMN_NAME) IN ('adddamage', 'adddamagerate', 'addreduction',
                                'addreductionrate', 'bug_check', 'kir_time', 'sealingpw')
);

SET @rkern_legacy_character_ddl = IF(@rkern_legacy_character_columns IS NULL,
    'DO 0', CONCAT('ALTER TABLE `characters` ', @rkern_legacy_character_columns));
PREPARE rkern_legacy_character_status FROM @rkern_legacy_character_ddl;
EXECUTE rkern_legacy_character_status;
DEALLOCATE PREPARE rkern_legacy_character_status;

DROP TABLE IF EXISTS `tb_lateral_status`;

DELETE FROM `character_buff` WHERE `skill_id` IN (300200, 300201, 300202, 300203);
