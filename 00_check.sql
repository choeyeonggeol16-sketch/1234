-- 기존 게임 DB를 선택한 다음 이 파일 전체를 같은 연결에서 실행한다. 데이터나 스키마를 변경하지 않는다.
-- READY는 생략, APPLY는 run_file만 실행, BLOCKED가 하나라도 있으면 변경 전에 원인을 먼저 확인한다.
-- 실행 후 재검사한다. 아래 검사는 이 버전의 이관 대상과 서버 시작 시 확인하는 기본 거래 테이블에 한정한다.

SET @rk_missing = (
  SELECT GROUP_CONCAT(required_name ORDER BY required_name)
  FROM (
    SELECT 'characters' required_name UNION ALL SELECT 'character_items'
    UNION ALL SELECT 'character_warehouse' UNION ALL SELECT 'clan_warehouse'
    UNION ALL SELECT 'character_elf_warehouse' UNION ALL SELECT 'character_special_warehouse'
    UNION ALL SELECT 'character_supplementary_service' UNION ALL SELECT 'character_quests'
    UNION ALL SELECT 'character_level_gifts'
  ) AS r
  WHERE NOT EXISTS (SELECT 1 FROM information_schema.TABLES t WHERE t.TABLE_SCHEMA=DATABASE()
    AND t.TABLE_NAME=r.required_name AND t.ENGINE='InnoDB')
);
SET @rk_keys = (
  SELECT COUNT(DISTINCT TABLE_NAME) FROM (
    SELECT TABLE_NAME,INDEX_NAME FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA=DATABASE() AND NON_UNIQUE=0 AND TABLE_NAME IN ('character_quests','character_level_gifts')
    GROUP BY TABLE_NAME,INDEX_NAME HAVING COUNT(*)=2 AND COUNT(SUB_PART)=0
      AND GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX)=
        IF(TABLE_NAME='character_quests','char_id,quest_id','char_id,gift_level')
  ) q
);
SET @rk_base = IF(DATABASE() IS NOT NULL AND @rk_missing IS NULL AND @rk_keys=2
    AND @@autocommit=1 AND @@foreign_key_checks=1 AND @@group_concat_max_len>=512,'READY','BLOCKED');
-- 구형 진행 데이터 테이블 10개만 확인한다. 이름 충돌, 열 누락, 대상 부재가 있으면 전체를 보류한다.
SELECT GROUP_CONCAT(IF(found<>1 OR shape_ok<>1,dest,NULL) ORDER BY dest),
       GROUP_CONCAT(IF(old_name=1,CONCAT('`tb_',dest,'` TO `',dest,'`'),NULL) ORDER BY dest SEPARATOR ', ')
INTO @rk_name_issues,@rk_pairs
FROM (
    SELECT 'captcha' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_captcha') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('surfId', 'answer'))=2) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_captcha','captcha')
    UNION ALL
    SELECT 'character_block' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_character_block') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('objid', 'name'))=2) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_character_block','character_block')
    UNION ALL
    SELECT 'dungeon_time_account_information' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_dungeon_time_account_information') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('owner_info', 'timer_id', 'remain_seconds'))=3) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_dungeon_time_account_information','dungeon_time_account_information')
    UNION ALL
    SELECT 'dungeon_time_char_information' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_dungeon_time_char_information') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('owner_info', 'timer_id', 'remain_seconds'))=3) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_dungeon_time_char_information','dungeon_time_char_information')
    UNION ALL
    SELECT 'index_stamp' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_index_stamp') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('idx', 'stamp'))=2) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_index_stamp','index_stamp')
    UNION ALL
    SELECT 'kda' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_kda') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('objid', 'name', 'killing', 'death', 'is_chart'))=5) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_kda','kda')
    UNION ALL
    SELECT 'mbook_characterinfo' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_mbook_characterinfo') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('character_id', 'character_data'))=2) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_mbook_characterinfo','mbook_characterinfo')
    UNION ALL
    SELECT 'mbook_wq_decks' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_mbook_wq_decks') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('difficulty', 'col1', 'col2', 'col3'))=4) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_mbook_wq_decks','mbook_wq_decks')
    UNION ALL
    SELECT 'mbook_wq_startup' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_mbook_wq_startup') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('id', 'update_info'))=2) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_mbook_wq_startup','mbook_wq_startup')
    UNION ALL
    SELECT 'mjct_mapping' AS dest, COUNT(*) AS found, MAX(t.TABLE_NAME='tb_mjct_mapping') AS old_name,
        MAX(t.TABLE_TYPE='BASE TABLE' AND t.ENGINE='InnoDB'
            AND (SELECT COUNT(*) FROM information_schema.COLUMNS c
                 WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=t.TABLE_NAME
                   AND c.COLUMN_NAME IN ('marble_id', 'char_id', 'char_str', 'char_dex', 'char_con', 'char_wis', 'char_int', 'char_cha', 'char_potion', 'char_hp', 'char_mp', 'char_class', 'char_level', 'char_name'))=14) AS shape_ok
    FROM information_schema.TABLES t
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('tb_mjct_mapping','mjct_mapping')
) AS known_names;
SET @rk_names = CASE
    WHEN DATABASE() IS NULL OR @@autocommit<>1 OR @@foreign_key_checks<>1 OR @@group_concat_max_len<512 OR @rk_name_issues IS NOT NULL THEN 'BLOCKED'
    WHEN @rk_pairs IS NOT NULL THEN 'APPLY'
    ELSE 'READY' END;

-- 계정 카드 저장 형식과 구형 데이터 일치 여부를 확인한다.
SET @rkern_tc_charset = NULL, @rkern_tc_collation = NULL;
SELECT CHARACTER_SET_NAME, COLLATION_NAME
INTO @rkern_tc_charset, @rkern_tc_collation
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'login'
    AND DATA_TYPE = 'varchar' AND CHARACTER_MAXIMUM_LENGTH = 50 AND IS_NULLABLE = 'NO';

SET @rkern_tc_parent_ok = COALESCE(
    @rkern_tc_charset REGEXP '^[a-zA-Z0-9_]+$' AND @rkern_tc_collation REGEXP '^[a-zA-Z0-9_]+$'
    AND EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND ENGINE = 'InnoDB'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND NON_UNIQUE = 0
        GROUP BY INDEX_NAME
        HAVING COUNT(*) = 1 AND SUM(COLUMN_NAME = 'login' AND SUB_PART IS NULL) = 1
    ), 0);

SELECT COUNT(*), COALESCE(SUM(DATA_TYPE IN ('tinyint', 'smallint', 'mediumint', 'int', 'bigint')), 0)
 , COALESCE(SUM(IS_NULLABLE='NO' AND COLUMN_DEFAULT IS NULL),0)
INTO @rkern_tc_legacy_columns, @rkern_tc_integer_columns, @rk_no_default
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME IN (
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
SET @rkern_tc_target_ok = @rkern_tc_parent_ok AND EXISTS (
    SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'account_transform_card' AND ENGINE = 'InnoDB'
) AND EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'account_transform_card' AND INDEX_NAME = 'PRIMARY'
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
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'account_transform_card'
) AND EXISTS (
    SELECT 1 FROM information_schema.REFERENTIAL_CONSTRAINTS r
    JOIN information_schema.KEY_COLUMN_USAGE k ON k.CONSTRAINT_SCHEMA = r.CONSTRAINT_SCHEMA
        AND k.TABLE_NAME = r.TABLE_NAME AND k.CONSTRAINT_NAME = r.CONSTRAINT_NAME
    WHERE r.CONSTRAINT_SCHEMA = DATABASE() AND r.TABLE_NAME = 'account_transform_card'
        AND r.DELETE_RULE = 'CASCADE' AND r.UPDATE_RULE = 'CASCADE'
    GROUP BY r.CONSTRAINT_NAME
    HAVING COUNT(*) = 1
        AND SUM(k.COLUMN_NAME = 'login' AND k.REFERENCED_TABLE_SCHEMA = DATABASE()
            AND k.REFERENCED_TABLE_NAME = 'accounts' AND k.REFERENCED_COLUMN_NAME = 'login') = 1
);

SET @rkern_tc_source = '
    SELECT login, 1 AS card_id, COALESCE(`info_heaven_poly`, 0) AS card_count FROM `accounts` WHERE COALESCE(`info_heaven_poly`, 0) <> 0
    UNION ALL
    SELECT login, 2, COALESCE(`hero01`, 0) FROM `accounts` WHERE COALESCE(`hero01`, 0) <> 0
    UNION ALL
    SELECT login, 3, COALESCE(`hero02`, 0) FROM `accounts` WHERE COALESCE(`hero02`, 0) <> 0
    UNION ALL
    SELECT login, 4, COALESCE(`hero03`, 0) FROM `accounts` WHERE COALESCE(`hero03`, 0) <> 0
    UNION ALL
    SELECT login, 5, COALESCE(`hero04`, 0) FROM `accounts` WHERE COALESCE(`hero04`, 0) <> 0
    UNION ALL
    SELECT login, 6, COALESCE(`hero13`, 0) FROM `accounts` WHERE COALESCE(`hero13`, 0) <> 0
    UNION ALL
    SELECT login, 7, COALESCE(`hero14`, 0) FROM `accounts` WHERE COALESCE(`hero14`, 0) <> 0
    UNION ALL
    SELECT login, 8, COALESCE(`hero05`, 0) FROM `accounts` WHERE COALESCE(`hero05`, 0) <> 0
    UNION ALL
    SELECT login, 9, COALESCE(`hero06`, 0) FROM `accounts` WHERE COALESCE(`hero06`, 0) <> 0
    UNION ALL
    SELECT login, 10, COALESCE(`hero07`, 0) FROM `accounts` WHERE COALESCE(`hero07`, 0) <> 0
    UNION ALL
    SELECT login, 11, COALESCE(`info_assm_poly`, 0) FROM `accounts` WHERE COALESCE(`info_assm_poly`, 0) <> 0
    UNION ALL
    SELECT login, 12, COALESCE(`hero08`, 0) FROM `accounts` WHERE COALESCE(`hero08`, 0) <> 0
    UNION ALL
    SELECT login, 13, COALESCE(`hero09`, 0) FROM `accounts` WHERE COALESCE(`hero09`, 0) <> 0
    UNION ALL
    SELECT login, 14, COALESCE(`info_unik_poly`, 0) FROM `accounts` WHERE COALESCE(`info_unik_poly`, 0) <> 0
    UNION ALL
    SELECT login, 15, COALESCE(`hero10`, 0) FROM `accounts` WHERE COALESCE(`hero10`, 0) <> 0
    UNION ALL
    SELECT login, 16, COALESCE(`info_unir_poly`, 0) FROM `accounts` WHERE COALESCE(`info_unir_poly`, 0) <> 0
    UNION ALL
    SELECT login, 17, COALESCE(`info_unim_poly`, 0) FROM `accounts` WHERE COALESCE(`info_unim_poly`, 0) <> 0
    UNION ALL
    SELECT login, 18, COALESCE(`hero11`, 0) FROM `accounts` WHERE COALESCE(`hero11`, 0) <> 0
    UNION ALL
    SELECT login, 19, COALESCE(`info_val_poly`, 0) FROM `accounts` WHERE COALESCE(`info_val_poly`, 0) <> 0
    UNION ALL
    SELECT login, 20, COALESCE(`info_larry_poly`, 0) FROM `accounts` WHERE COALESCE(`info_larry_poly`, 0) <> 0
    UNION ALL
    SELECT login, 21, COALESCE(`info_gunter_poly`, 0) FROM `accounts` WHERE COALESCE(`info_gunter_poly`, 0) <> 0
    UNION ALL
    SELECT login, 22, COALESCE(`info_depor_poly`, 0) FROM `accounts` WHERE COALESCE(`info_depor_poly`, 0) <> 0
    UNION ALL
    SELECT login, 23, COALESCE(`info_deathred_poly`, 0) FROM `accounts` WHERE COALESCE(`info_deathred_poly`, 0) <> 0
    UNION ALL
    SELECT login, 24, COALESCE(`info_ecil_poly`, 0) FROM `accounts` WHERE COALESCE(`info_ecil_poly`, 0) <> 0
    UNION ALL
    SELECT login, 25, COALESCE(`hero12`, 0) FROM `accounts` WHERE COALESCE(`hero12`, 0) <> 0
    UNION ALL
    SELECT login, 26, COALESCE(`hero15`, 0) FROM `accounts` WHERE COALESCE(`hero15`, 0) <> 0
    UNION ALL
    SELECT login, 27, COALESCE(`hero16`, 0) FROM `accounts` WHERE COALESCE(`hero16`, 0) <> 0
    UNION ALL
    SELECT login, 28, COALESCE(`info_yozil_poly`, 0) FROM `accounts` WHERE COALESCE(`info_yozil_poly`, 0) <> 0
    UNION ALL
    SELECT login, 29, COALESCE(`info_owen_poly`, 0) FROM `accounts` WHERE COALESCE(`info_owen_poly`, 0) <> 0
    UNION ALL
    SELECT login, 30, COALESCE(`info_helv_poly`, 0) FROM `accounts` WHERE COALESCE(`info_helv_poly`, 0) <> 0
    UNION ALL
    SELECT login, 31, COALESCE(`hero17`, 0) FROM `accounts` WHERE COALESCE(`hero17`, 0) <> 0
    UNION ALL
    SELECT login, 32, COALESCE(`hero18`, 0) FROM `accounts` WHERE COALESCE(`hero18`, 0) <> 0
    UNION ALL
    SELECT login, 33, COALESCE(`hero19`, 0) FROM `accounts` WHERE COALESCE(`hero19`, 0) <> 0
    UNION ALL
    SELECT login, 34, COALESCE(`hero20`, 0) FROM `accounts` WHERE COALESCE(`hero20`, 0) <> 0
    UNION ALL
    SELECT login, 35, COALESCE(`info_kerep_poly`, 0) FROM `accounts` WHERE COALESCE(`info_kerep_poly`, 0) <> 0
    UNION ALL
    SELECT login, 36, COALESCE(`info_jowo_poly`, 0) FROM `accounts` WHERE COALESCE(`info_jowo_poly`, 0) <> 0
    UNION ALL
    SELECT login, 101, COALESCE(`info_ds_poly`, 0) FROM `accounts` WHERE COALESCE(`info_ds_poly`, 0) <> 0
    UNION ALL
    SELECT login, 102, COALESCE(`info_dru_poly`, 0) FROM `accounts` WHERE COALESCE(`info_dru_poly`, 0) <> 0
    UNION ALL
    SELECT login, 103, COALESCE(`info_ga_poly`, 0) FROM `accounts` WHERE COALESCE(`info_ga_poly`, 0) <> 0
    UNION ALL
    SELECT login, 104, COALESCE(`info_ger_poly`, 0) FROM `accounts` WHERE COALESCE(`info_ger_poly`, 0) <> 0
    UNION ALL
    SELECT login, 105, COALESCE(`info_dev_poly`, 0) FROM `accounts` WHERE COALESCE(`info_dev_poly`, 0) <> 0
    UNION ALL
    SELECT login, 106, COALESCE(`info_pen_poly`, 0) FROM `accounts` WHERE COALESCE(`info_pen_poly`, 0) <> 0
    UNION ALL
    SELECT login, 107, COALESCE(`info_atun_poly`, 0) FROM `accounts` WHERE COALESCE(`info_atun_poly`, 0) <> 0
    UNION ALL
    SELECT login, 108, COALESCE(`info_moon_poly`, 0) FROM `accounts` WHERE COALESCE(`info_moon_poly`, 0) <> 0
    UNION ALL
    SELECT login, 109, COALESCE(`info_mar_poly`, 0) FROM `accounts` WHERE COALESCE(`info_mar_poly`, 0) <> 0
    UNION ALL
    SELECT login, 110, COALESCE(`legend01`, 0) FROM `accounts` WHERE COALESCE(`legend01`, 0) <> 0
    UNION ALL
    SELECT login, 111, COALESCE(`legend12`, 0) FROM `accounts` WHERE COALESCE(`legend12`, 0) <> 0
    UNION ALL
    SELECT login, 112, COALESCE(`legend02`, 0) FROM `accounts` WHERE COALESCE(`legend02`, 0) <> 0
    UNION ALL
    SELECT login, 113, COALESCE(`legend03`, 0) FROM `accounts` WHERE COALESCE(`legend03`, 0) <> 0
    UNION ALL
    SELECT login, 114, COALESCE(`legend04`, 0) FROM `accounts` WHERE COALESCE(`legend04`, 0) <> 0
    UNION ALL
    SELECT login, 115, COALESCE(`legend05`, 0) FROM `accounts` WHERE COALESCE(`legend05`, 0) <> 0
    UNION ALL
    SELECT login, 116, COALESCE(`legend06`, 0) FROM `accounts` WHERE COALESCE(`legend06`, 0) <> 0
    UNION ALL
    SELECT login, 117, COALESCE(`legend07`, 0) FROM `accounts` WHERE COALESCE(`legend07`, 0) <> 0
    UNION ALL
    SELECT login, 118, COALESCE(`legend08`, 0) FROM `accounts` WHERE COALESCE(`legend08`, 0) <> 0
    UNION ALL
    SELECT login, 119, COALESCE(`legend09`, 0) FROM `accounts` WHERE COALESCE(`legend09`, 0) <> 0
    UNION ALL
    SELECT login, 120, COALESCE(`legend10`, 0) FROM `accounts` WHERE COALESCE(`legend10`, 0) <> 0
    UNION ALL
    SELECT login, 121, COALESCE(`legend11`, 0) FROM `accounts` WHERE COALESCE(`legend11`, 0) <> 0
    UNION ALL
    SELECT login, 122, COALESCE(`legend13`, 0) FROM `accounts` WHERE COALESCE(`legend13`, 0) <> 0
    UNION ALL
    SELECT login, 123, COALESCE(`legend14`, 0) FROM `accounts` WHERE COALESCE(`legend14`, 0) <> 0
    UNION ALL
    SELECT login, 124, COALESCE(`legend15`, 0) FROM `accounts` WHERE COALESCE(`legend15`, 0) <> 0
    UNION ALL
    SELECT login, 125, COALESCE(`legend16`, 0) FROM `accounts` WHERE COALESCE(`legend16`, 0) <> 0
    UNION ALL
    SELECT login, 126, COALESCE(`legend17`, 0) FROM `accounts` WHERE COALESCE(`legend17`, 0) <> 0
    UNION ALL
    SELECT login, 127, COALESCE(`legend18`, 0) FROM `accounts` WHERE COALESCE(`legend18`, 0) <> 0
    UNION ALL
    SELECT login, 128, COALESCE(`legend19`, 0) FROM `accounts` WHERE COALESCE(`legend19`, 0) <> 0
    UNION ALL
    SELECT login, 129, COALESCE(`legend20`, 0) FROM `accounts` WHERE COALESCE(`legend20`, 0) <> 0
    UNION ALL
    SELECT login, 130, COALESCE(`legend21`, 0) FROM `accounts` WHERE COALESCE(`legend21`, 0) <> 0
    UNION ALL
    SELECT login, 131, COALESCE(`legend22`, 0) FROM `accounts` WHERE COALESCE(`legend22`, 0) <> 0
    UNION ALL
    SELECT login, 132, COALESCE(`legend23`, 0) FROM `accounts` WHERE COALESCE(`legend23`, 0) <> 0
    UNION ALL
    SELECT login, 133, COALESCE(`legend24`, 0) FROM `accounts` WHERE COALESCE(`legend24`, 0) <> 0
    UNION ALL
    SELECT login, 134, COALESCE(`legend25`, 0) FROM `accounts` WHERE COALESCE(`legend25`, 0) <> 0
    UNION ALL
    SELECT login, 201, COALESCE(`info_class_poly`, 0) FROM `accounts` WHERE COALESCE(`info_class_poly`, 0) <> 0
    UNION ALL
    SELECT login, 202, COALESCE(`info_ki_poly`, 0) FROM `accounts` WHERE COALESCE(`info_ki_poly`, 0) <> 0
    UNION ALL
    SELECT login, 203, COALESCE(`info_el_poly`, 0) FROM `accounts` WHERE COALESCE(`info_el_poly`, 0) <> 0
    UNION ALL
    SELECT login, 204, COALESCE(`info_wi_poly`, 0) FROM `accounts` WHERE COALESCE(`info_wi_poly`, 0) <> 0
    UNION ALL
    SELECT login, 205, COALESCE(`info_da_poly`, 0) FROM `accounts` WHERE COALESCE(`info_da_poly`, 0) <> 0
    UNION ALL
    SELECT login, 206, COALESCE(`info_wa_poly`, 0) FROM `accounts` WHERE COALESCE(`info_wa_poly`, 0) <> 0
    UNION ALL
    SELECT login, 207, COALESCE(`info_drag_poly`, 0) FROM `accounts` WHERE COALESCE(`info_drag_poly`, 0) <> 0
    UNION ALL
    SELECT login, 208, COALESCE(`info_il_poly`, 0) FROM `accounts` WHERE COALESCE(`info_il_poly`, 0) <> 0
    UNION ALL
    SELECT login, 209, COALESCE(`info_dsn_poly`, 0) FROM `accounts` WHERE COALESCE(`info_dsn_poly`, 0) <> 0
    UNION ALL
    SELECT login, 210, COALESCE(`info_bapo_poly`, 0) FROM `accounts` WHERE COALESCE(`info_bapo_poly`, 0) <> 0
    UNION ALL
    SELECT login, 211, COALESCE(`myth01`, 0) FROM `accounts` WHERE COALESCE(`myth01`, 0) <> 0
    UNION ALL
    SELECT login, 212, COALESCE(`myth02`, 0) FROM `accounts` WHERE COALESCE(`myth02`, 0) <> 0
    UNION ALL
    SELECT login, 301, COALESCE(`info_kir_poly`, 0) FROM `accounts` WHERE COALESCE(`info_kir_poly`, 0) <> 0
    UNION ALL
    SELECT login, 401, COALESCE(`info_hal_poly`, 0) FROM `accounts` WHERE COALESCE(`info_hal_poly`, 0) <> 0
    UNION ALL
    SELECT login, 402, COALESCE(`myth03`, 0) FROM `accounts` WHERE COALESCE(`myth03`, 0) <> 0
    UNION ALL
    SELECT login, 403, COALESCE(`hero22`, 0) FROM `accounts` WHERE COALESCE(`hero22`, 0) <> 0
    UNION ALL
    SELECT login, 404, COALESCE(`hero23`, 0) FROM `accounts` WHERE COALESCE(`hero23`, 0) <> 0
    UNION ALL
    SELECT login, 405, COALESCE(`hero24`, 0) FROM `accounts` WHERE COALESCE(`hero24`, 0) <> 0
    UNION ALL
    SELECT login, 406, COALESCE(`hero25`, 0) FROM `accounts` WHERE COALESCE(`hero25`, 0) <> 0
    UNION ALL
    SELECT login, 407, COALESCE(`hero26`, 0) FROM `accounts` WHERE COALESCE(`hero26`, 0) <> 0
    UNION ALL
    SELECT login, 408, COALESCE(`hero27`, 0) FROM `accounts` WHERE COALESCE(`hero27`, 0) <> 0
    UNION ALL
    SELECT login, 409, COALESCE(`hero28`, 0) FROM `accounts` WHERE COALESCE(`hero28`, 0) <> 0
    UNION ALL
    SELECT login, 410, COALESCE(`hero29`, 0) FROM `accounts` WHERE COALESCE(`hero29`, 0) <> 0
';


SET @rk_new_cards = EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='account_transform_card');
SET @rkern_tc_expected=NULL, @rkern_tc_invalid=NULL, @rkern_tc_same=NULL;
SET @rkern_tc_source_ready = @rkern_tc_parent_ok AND @rkern_tc_legacy_columns=93 AND @rkern_tc_integer_columns=93;
SET @rkern_tc_sql = IF(@rkern_tc_source_ready = 1,
    CONCAT('SELECT COUNT(*), COALESCE(SUM(card_count < 1 OR card_count > 2147483647), 0)
        INTO @rkern_tc_expected, @rkern_tc_invalid FROM (', @rkern_tc_source, ') AS legacy'),
    @rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;


SET @rkern_tc_sql = IF(@rkern_tc_source_ready AND @rkern_tc_target_ok AND @rkern_tc_invalid=0,
    CONCAT('SELECT ((SELECT COUNT(*) FROM account_transform_card) = @rkern_tc_expected
        AND NOT EXISTS (SELECT 1 FROM (', @rkern_tc_source, ') AS src
        LEFT JOIN account_transform_card AS dst ON dst.login=src.login AND dst.card_id=src.card_id
        WHERE dst.card_id IS NULL OR dst.card_count<>src.card_count)) INTO @rkern_tc_same'),@rkern_tc_noop);
PREPARE rkern_tc_step FROM @rkern_tc_sql;
EXECUTE rkern_tc_step;
DEALLOCATE PREPARE rkern_tc_step;
SET @rk_cards = CASE
    WHEN @@autocommit<>1 OR @@foreign_key_checks<>1 OR @rk_no_default>0 THEN 'BLOCKED'
    WHEN @rkern_tc_target_ok AND (@rkern_tc_legacy_columns=0 OR @rkern_tc_same=1) THEN 'READY'
    WHEN @rkern_tc_source_ready AND @rkern_tc_invalid=0 AND NOT @rk_new_cards AND @@foreign_key_checks=1 THEN 'APPLY'
    ELSE 'BLOCKED' END;

-- 경매 기록과 미정산 입찰
SET @rk_au_db = DATABASE();
SET @rk_au_base = (
    SELECT COUNT(*) = 5 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @rk_au_db AND ENGINE = 'InnoDB'
      AND TABLE_NAME IN ('board_auction','house','clan_data','characters','character_pending_credits')
) AND (
    SELECT COUNT(*) = 22 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @rk_au_db AND (
        (TABLE_NAME = 'board_auction' AND COLUMN_NAME IN ('house_id','house_name','house_area','price','location',
            'old_owner','old_owner_id','bidder','bidder_id'))
        OR (TABLE_NAME = 'board_auction' AND COLUMN_NAME = 'deadline' AND DATA_TYPE = 'datetime' AND DATETIME_PRECISION = 0)
        OR (TABLE_NAME = 'house' AND COLUMN_NAME IN ('house_id','is_on_sale','is_purchase_basement','tax_deadline'))
        OR (TABLE_NAME = 'clan_data' AND COLUMN_NAME IN ('clan_id','leader_id','hashouse'))
        OR (TABLE_NAME = 'characters' AND COLUMN_NAME = 'objid')
        OR (TABLE_NAME = 'character_pending_credits' AND COLUMN_NAME IN ('credit_id','char_id','amount','reason'))
    )
) AND (
    SELECT COUNT(*) = 2 AND SUM(COLUMN_NAME = 'house_id') = 2 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = @rk_au_db AND TABLE_NAME IN ('board_auction','house') AND INDEX_NAME = 'PRIMARY'
);

SELECT COUNT(*), COUNT(IF(COLUMN_NAME = 'auction_id',1,NULL)),
    COUNT(IF(COLUMN_NAME = 'bidder_clan_id',1,NULL)), COUNT(IF(COLUMN_NAME = 'seller_clan_id',1,NULL)),
    COUNT(IF(COLUMN_NAME = 'opening_price',1,NULL))
INTO @rk_au_count, @rk_au_round, @rk_au_bidder, @rk_au_seller, @rk_au_opening
FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @rk_au_db AND TABLE_NAME = 'board_auction'
    AND COLUMN_NAME IN ('auction_id','bidder_clan_id','seller_clan_id','opening_price');

SET @rk_au_check = 'SELECT COUNT(*) INTO @rk_au_ok FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rk_au_db AND TABLE_NAME = ''board_auction''
        AND IS_NULLABLE = ''NO'' AND COLUMN_DEFAULT = ''0'' AND EXTRA NOT LIKE ''%GENERATED%''
        AND ((COLUMN_NAME = ''auction_id'' AND DATA_TYPE = ''bigint'' AND COLUMN_TYPE NOT LIKE ''%unsigned%'')
          OR (COLUMN_NAME IN (''bidder_clan_id'',''seller_clan_id'',''opening_price'') AND DATA_TYPE = ''int''
                AND COLUMN_TYPE LIKE ''%unsigned%''))';
PREPARE rk_au_columns FROM @rk_au_check;
EXECUTE rk_au_columns;

SET @rk_au_pending = 0;
SET @rk_au_query = IF(@rk_au_base AND @rk_au_ok = @rk_au_count,
    CONCAT('SELECT COUNT(*) INTO @rk_au_pending FROM board_auction WHERE bidder_id <> 0',
           IF(@rk_au_count = 4,' AND (auction_id <= 0 OR bidder_clan_id = 0 OR opening_price = 0)','')),
    'SET @rk_au_pending = 0');
PREPARE rk_au_step FROM @rk_au_query;
EXECUTE rk_au_step;
DEALLOCATE PREPARE rk_au_step;

DEALLOCATE PREPARE rk_au_columns;
SET @rk_au_data=NULL;
SET @rk_cmd = IF(@rk_au_base AND @rk_au_ok=4, 'SELECT NOT EXISTS (
      SELECT 1 FROM board_auction b LEFT JOIN house h ON h.house_id=b.house_id
      LEFT JOIN characters payer ON payer.objid=b.bidder_id
      LEFT JOIN characters seller ON seller.objid=b.old_owner_id
      WHERE b.auction_id<=0 OR b.house_id NOT BETWEEN 1 AND 2147483647 OR b.deadline IS NULL
        OR h.house_id IS NULL OR h.is_on_sale<>1 OR b.opening_price NOT BETWEEN 1 AND 2000000000
        OR b.price NOT BETWEEN b.opening_price AND 2000000000
        OR (b.bidder_id=0) <> (b.bidder_clan_id=0) OR (b.old_owner_id=0) <> (b.seller_clan_id=0)
        OR (b.bidder_id=0 AND b.price<>b.opening_price)
        OR (b.bidder_id>0 AND (payer.objid IS NULL OR b.bidder_id=b.old_owner_id OR b.bidder_clan_id=b.seller_clan_id))
        OR (b.old_owner_id>0 AND seller.objid IS NULL)
        OR GREATEST(b.bidder_id,b.old_owner_id,b.bidder_clan_id,b.seller_clan_id)>2147483647
      ) INTO @rk_au_data', 'SET @rk_skipped=1');
PREPARE rk_read FROM @rk_cmd;
EXECUTE rk_read;
DEALLOCATE PREPARE rk_read;

SET @rk_auction=CASE WHEN NOT @rk_au_base OR @rk_au_pending>0 OR @rk_au_ok<>@rk_au_count THEN 'BLOCKED'
    WHEN @rk_au_count<4 THEN 'APPLY' WHEN @rk_au_data=1 THEN 'READY' ELSE 'BLOCKED' END;

-- 공성 일정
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

DEALLOCATE PREPARE rkern_cs_check;
SET @rk_cs_data=NULL;
SET @rk_cmd = IF(@rkern_cs_base AND @rkern_cs_ok=3, 'SELECT NOT EXISTS (
        SELECT 1 FROM castle WHERE war_time IS NULL OR castle_id <= 0 OR siege_phase NOT IN (0, 1, 2)
            OR TIMESTAMPDIFF(SECOND, ''1970-01-01 09:00:00'', war_time) IS NULL
            OR NOT ((siege_phase = 0 AND siege_end_ms = 0 AND siege_limit_ms = 0)
                OR (siege_end_ms > 0 AND siege_end_ms <= siege_limit_ms
                    AND siege_end_ms > TIMESTAMPDIFF(SECOND, ''1970-01-01 09:00:00'', war_time) * 1000
                    AND (siege_phase = 2 OR siege_end_ms = siege_limit_ms)))
        ) INTO @rk_cs_data', 'SET @rk_skipped=1');
PREPARE rk_read FROM @rk_cmd;
EXECUTE rk_read;
DEALLOCATE PREPARE rk_read;

SET @rk_castle=CASE WHEN NOT @rkern_cs_base OR @rkern_cs_ok<>@rkern_cs_count THEN 'BLOCKED'
    WHEN @rkern_cs_count<3 THEN 'APPLY' WHEN @rk_cs_data=1 THEN 'READY' ELSE 'BLOCKED' END;

-- 펫 훈련 주기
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
SET @rkern_pt_timestamp_ok = EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @rkern_pt_schema AND TABLE_NAME = 'companion_instance'
      AND COLUMN_NAME = 'last_trained_at' AND DATA_TYPE = 'bigint' AND IS_NULLABLE = 'NO'
      AND COLUMN_TYPE NOT LIKE '%unsigned%' AND COLUMN_DEFAULT = '0'
);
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

SET @rk_pt_init=NULL;
SET @rk_cmd = IF(@rkern_pt_reset_ok, 'SELECT COALESCE((SELECT bootstrap_at FROM companion_training_reset WHERE id=1),0) INTO @rk_pt_init', 'SET @rk_skipped=1');
PREPARE rk_read FROM @rk_cmd;
EXECUTE rk_read;
DEALLOCATE PREPARE rk_read;

SET @rk_pet=CASE WHEN NOT @rkern_pt_pet_ok OR (@rkern_pt_already_added AND NOT @rkern_pt_timestamp_ok)
    OR (EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='companion_training_reset') AND NOT @rkern_pt_reset_ok)
    OR @rk_pt_init < 0 THEN 'BLOCKED'
    WHEN @rkern_pt_ready AND @rk_pt_init>0 THEN 'READY' ELSE 'APPLY' END;

-- 우편 수신자 및 발신자
SET @post_db = DATABASE();
SET @post_base = @post_db IS NOT NULL AND @@foreign_key_checks = 1
    AND (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = @post_db
        AND TABLE_NAME IN ('characters','character_items','letter') AND ENGINE = 'InnoDB') = 3
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @post_db AND (
        (TABLE_NAME = 'characters' AND COLUMN_NAME = 'objid' AND DATA_TYPE = 'int' AND COLUMN_TYPE LIKE '%unsigned%')
        OR (TABLE_NAME = 'characters' AND COLUMN_NAME = 'char_name')
        OR (TABLE_NAME = 'character_items' AND COLUMN_NAME IN ('id','item_id','char_id','count'))
        OR (TABLE_NAME = 'letter' AND COLUMN_NAME IN
            ('item_object_id','code','sender','receiver','date','template_id','subject','content','isCheck'))
    )) = 15
    AND (SELECT COUNT(*) FROM (
        SELECT TABLE_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = @post_db
          AND TABLE_NAME IN ('characters','character_items','letter') AND INDEX_NAME = 'PRIMARY'
        GROUP BY TABLE_NAME HAVING COUNT(*) = 1 AND MAX(COLUMN_NAME) =
          CASE TABLE_NAME WHEN 'characters' THEN 'objid' WHEN 'letter' THEN 'item_object_id' ELSE 'id' END
    ) AS post_primary_keys) = 3;

-- Recognize complete installations, including explicit index shape and FK actions.
-- An incompatible or partial custom schema is left untouched.
SET @post_probe = 'SELECT
    (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @post_db
        AND TABLE_NAME = ''letter'' AND COLUMN_NAME IN (''receiver_id'',''sender_id'')
        AND DATA_TYPE = ''int'' AND COLUMN_TYPE LIKE ''%unsigned%'' AND IS_NULLABLE = ''YES''
        AND (COLUMN_DEFAULT IS NULL OR COLUMN_DEFAULT = ''NULL'') AND EXTRA = '''') = 2
    AND (SELECT COUNT(*) FROM (
        SELECT INDEX_NAME FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = @post_db AND TABLE_NAME = ''letter'' AND INDEX_NAME IN
            (''idx_post_receiver_page'', ''idx_post_receiver_unread'', ''idx_post_sender'')
        GROUP BY INDEX_NAME HAVING MIN(NON_UNIQUE) = 1 AND COUNT(SUB_PART) = 0
          AND GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) =
              CASE INDEX_NAME WHEN ''idx_post_receiver_page'' THEN ''receiver_id,template_id,date,item_object_id''
                WHEN ''idx_post_receiver_unread'' THEN ''receiver_id,isCheck'' ELSE ''sender_id'' END
    ) AS post_indexes) = 3
    AND (SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE k
        JOIN information_schema.REFERENTIAL_CONSTRAINTS r ON r.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA
            AND r.TABLE_NAME=k.TABLE_NAME AND r.CONSTRAINT_NAME=k.CONSTRAINT_NAME
        WHERE k.TABLE_SCHEMA = @post_db AND k.TABLE_NAME = ''letter''
          AND k.REFERENCED_TABLE_SCHEMA = @post_db AND k.REFERENCED_TABLE_NAME = ''characters''
          AND k.REFERENCED_COLUMN_NAME = ''objid'' AND r.DELETE_RULE = ''SET NULL''
          AND r.UPDATE_RULE IN (''RESTRICT'', ''NO ACTION'')
          AND ((k.COLUMN_NAME = ''receiver_id'' AND k.CONSTRAINT_NAME = ''fk_rkern_post_receiver'')
            OR (k.COLUMN_NAME = ''sender_id'' AND k.CONSTRAINT_NAME = ''fk_rkern_post_sender''))) = 2
    INTO @post_installed';
PREPARE post_probe FROM @post_probe;
EXECUTE post_probe;

SET @post_fresh = @post_base AND NOT @post_installed
    AND NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @post_db
        AND TABLE_NAME = 'letter' AND COLUMN_NAME IN ('receiver_id','sender_id'))
    AND NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = @post_db
        AND TABLE_NAME = 'letter' AND INDEX_NAME IN ('idx_post_receiver_page','idx_post_receiver_unread','idx_post_sender'))
    AND NOT EXISTS (SELECT 1 FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = @post_db
        AND CONSTRAINT_NAME IN ('fk_rkern_post_receiver','fk_rkern_post_sender'));

DEALLOCATE PREPARE post_probe;
SET @rk_po_data=NULL;
SET @rk_cmd = IF(@post_base AND @post_installed, 'SELECT NOT EXISTS (
        SELECT 1 FROM letter l LEFT JOIN characters r ON r.objid=l.receiver_id LEFT JOIN characters s ON s.objid=l.sender_id
        WHERE (l.receiver_id IS NOT NULL AND (r.objid IS NULL OR l.receiver_id NOT BETWEEN 1 AND 2147483647))
           OR (l.sender_id IS NOT NULL AND (s.objid IS NULL OR l.sender_id NOT BETWEEN 1 AND 2147483647))
        ) INTO @rk_po_data', 'SET @rk_skipped=1');
PREPARE rk_read FROM @rk_cmd;
EXECUTE rk_read;
DEALLOCATE PREPARE rk_read;

SET @rk_post=CASE WHEN @post_fresh THEN 'APPLY'
    WHEN @post_base AND @post_installed AND @rk_po_data=1 THEN 'READY' ELSE 'BLOCKED' END;

SET @rk_hold = 'BLOCKED' IN (@rk_base, @rk_names, @rk_cards, @rk_auction, @rk_castle, @rk_pet, @rk_post);

SELECT DATABASE() AS selected_db, result.check_name, result.status, IF(@rk_hold,'-',result.run_file) AS run_file, result.detail FROM (
SELECT 'rk_base' AS check_name, @rk_base AS status,
    IF(@rk_base='APPLY', '-', '-') AS run_file, CASE WHEN DATABASE() IS NULL THEN 'Select the test database first'
    WHEN @@autocommit<>1 THEN 'Use a fresh connection with autocommit=1'
    WHEN @@foreign_key_checks<>1 THEN 'foreign_key_checks must be 1'
    WHEN @@group_concat_max_len<512 THEN 'group_concat_max_len must be at least 512'
    WHEN @rk_missing IS NOT NULL THEN CONCAT('Missing / not InnoDB: ',@rk_missing)
    WHEN @rk_keys<>2 THEN 'Check unique keys on character_quests and character_level_gifts'
    ELSE DATABASE() END AS detail
UNION ALL
SELECT 'rk_names' AS check_name, @rk_names AS status,
    IF(@rk_names='APPLY', 'legacy/01_table_names.sql', '-') AS run_file, COALESCE(@rk_name_issues, @rk_pairs, '10 table names') AS detail
UNION ALL
SELECT 'rk_cards' AS check_name, @rk_cards AS status,
    IF(@rk_cards='APPLY', 'legacy/02_transform_cards.sql', '-') AS run_file, CASE WHEN @rkern_tc_parent_ok<>1 THEN 'Check accounts.login and InnoDB'
    WHEN @rkern_tc_legacy_columns NOT IN (0,93) THEN 'Incomplete old columns'
    WHEN @rk_no_default>0 THEN 'Legacy columns require default values'
    WHEN @rkern_tc_invalid>0 THEN 'Invalid counts'
    WHEN @rk_new_cards AND NOT @rkern_tc_target_ok THEN 'Check account_transform_card schema / FK'
    WHEN @rk_new_cards AND @rkern_tc_same=0 THEN 'Old and new cards differ. Do not recopy'
    WHEN NOT @rk_new_cards AND @rkern_tc_legacy_columns=0 THEN 'No old columns or target table'
    ELSE CONCAT('Legacy columns: ',@rkern_tc_legacy_columns) END AS detail
UNION ALL
SELECT 'rk_auction' AS check_name, @rk_auction AS status,
    IF(@rk_auction='APPLY', 'migrate_auction_identity.sql', '-') AS run_file, CASE WHEN NOT @rk_au_base THEN 'Check auction tables, keys and pending credits'
    WHEN @rk_au_pending>0 THEN 'Outstanding legacy bids'
    WHEN @rk_auction='BLOCKED' THEN 'Check columns, owner, price, deadline and auction ID'
    ELSE CONCAT('Identity columns: ',@rk_au_count) END AS detail
UNION ALL
SELECT 'rk_castle' AS check_name, @rk_castle AS status,
    IF(@rk_castle='APPLY', 'migrate_castle_siege_recovery.sql', '-') AS run_file, CASE WHEN NOT @rkern_cs_base THEN 'Check castle and clan_data tables'
    WHEN @rk_castle='BLOCKED' THEN 'Check column types and schedule'
    ELSE CONCAT('Recovery columns: ',@rkern_cs_count) END AS detail
UNION ALL
SELECT 'rk_pet' AS check_name, @rk_pet AS status,
    IF(@rk_pet='APPLY', 'migrate_companion_training_cycle.sql', '-') AS run_file, IF(@rk_pet='BLOCKED','Check companion_instance / companion_training_reset', 'last_trained_at / bootstrap_at') AS detail
UNION ALL
SELECT 'rk_post' AS check_name, @rk_post AS status,
    IF(@rk_post='APPLY', 'migrate_post_identity.sql', '-') AS run_file, IF(@rk_post='BLOCKED','Check FK, indexes, character IDs and letter schema','receiver_id / sender_id') AS detail
) AS result;
