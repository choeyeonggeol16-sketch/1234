-- 00_check.sql에서 이 파일이 표시된 경우만 사용한다. 서버를 중지하고 백업한 테스트 DB를 선택한다.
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

SET @rk_change = IF(@rk_names='APPLY',CONCAT('RENAME TABLE ',@rk_pairs),'SET @rk_skipped=1');
PREPARE rk_rename FROM @rk_change;
EXECUTE rk_rename;
DEALLOCATE PREPARE rk_rename;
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

SELECT DATABASE() AS selected_db, IF(@rk_names='READY','READY','BLOCKED') AS migration_status, @rk_name_issues AS review_tables;
