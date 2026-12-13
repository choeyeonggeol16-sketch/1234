-- RKern / MySQL 5.7+ and MariaDB. Stop all writers, back up the game DB,
-- select it, and run the entire file with foreign_key_checks enabled.
-- READY confirms the schema. Unverified letters are retained, never shown.
-- A name alone does not prove who owned it when the message was delivered.
-- Only the first successful schema install can recover verified item links.
-- If installation is interrupted after ALTER, review remaining NULLs manually.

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

SET @post_ddl = IF(@post_fresh,
    'ALTER TABLE letter
        ADD COLUMN receiver_id INT UNSIGNED NULL DEFAULT NULL,
        ADD COLUMN sender_id INT UNSIGNED NULL DEFAULT NULL,
        ADD INDEX idx_post_receiver_page (receiver_id,template_id,date,item_object_id),
        ADD INDEX idx_post_receiver_unread (receiver_id,isCheck),
        ADD INDEX idx_post_sender (sender_id),
        ADD CONSTRAINT fk_rkern_post_receiver FOREIGN KEY (receiver_id) REFERENCES characters(objid) ON DELETE SET NULL,
        ADD CONSTRAINT fk_rkern_post_sender FOREIGN KEY (sender_id) REFERENCES characters(objid) ON DELETE SET NULL',
    'SET @post_skipped = 1');
PREPARE post_action FROM @post_ddl;
EXECUTE post_action;
DEALLOCATE PREPARE post_action;
EXECUTE post_probe;
DEALLOCATE PREPARE post_probe;

SET @post_recover = IF(@post_fresh AND @post_installed,
    'UPDATE letter l
        JOIN character_items i ON i.id = l.item_object_id AND i.item_id BETWEEN 49016 AND 49025 AND i.count > 0
        JOIN characters c ON c.objid = i.char_id AND BINARY c.char_name = BINARY l.receiver
        SET l.receiver_id = c.objid
        WHERE l.receiver_id IS NULL AND l.item_object_id > 0 AND c.objid BETWEEN 1 AND 2147483647
          AND c.char_name <> ''''',
    'SET @post_skipped = 1');
PREPARE post_action FROM @post_recover;
EXECUTE post_action;
DEALLOCATE PREPARE post_action;

SET @post_result = CASE
    WHEN @post_db IS NULL THEN 'SELECT ''BLOCKED: select the game database'' AS migration_status'
    WHEN NOT @post_base THEN 'SELECT ''BLOCKED: check foreign_key_checks, InnoDB, columns, primary keys and unsigned characters.objid'' AS migration_status'
    WHEN NOT @post_installed THEN 'SELECT ''BLOCKED: incompatible or incomplete letter identity schema'' AS migration_status'
    ELSE 'SELECT IF(EXISTS (
        SELECT 1 FROM letter l LEFT JOIN characters r ON r.objid=l.receiver_id LEFT JOIN characters s ON s.objid=l.sender_id
        WHERE (l.receiver_id IS NOT NULL AND (r.objid IS NULL OR l.receiver_id NOT BETWEEN 1 AND 2147483647))
           OR (l.sender_id IS NOT NULL AND (s.objid IS NULL OR l.sender_id NOT BETWEEN 1 AND 2147483647))
        ), ''BLOCKED: invalid character ID in letter'', ''READY'') AS migration_status,
        (SELECT COUNT(*) FROM letter WHERE receiver_id IS NULL) AS quarantined_count'
END;
PREPARE post_action FROM @post_result;
EXECUTE post_action;
DEALLOCATE PREPARE post_action;

-- Optional recovery for a single independently verified historical owner.
-- While offline, verify the original recipient ID against a trusted delivery log
-- or historical backup. Verify the same character still owns that ID and
-- that this is the original message. Leave ambiguous and deleted owners NULL.
-- Replace both NULL placeholders, then run ONLY the reviewed statements below.
-- SET @reviewed_mail = NULL, @verified_owner = NULL;
-- START TRANSACTION;
-- UPDATE letter l JOIN characters c ON c.objid = @verified_owner
-- LEFT JOIN character_items i ON i.id = l.item_object_id
-- SET l.receiver_id = c.objid
-- WHERE l.item_object_id = @reviewed_mail AND l.receiver_id IS NULL
--   AND c.objid BETWEEN 1 AND 2147483647
--   AND (i.id IS NULL OR (i.item_id BETWEEN 49016 AND 49025 AND i.char_id = c.objid AND i.count > 0));
-- SELECT ROW_COUNT() AS reviewed_rows;
-- COMMIT only when reviewed_rows = 1. Otherwise ROLLBACK.
