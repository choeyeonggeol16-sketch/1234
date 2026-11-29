-- Existing Net DB only. Stop CacheD, the game server and other DB writers.
-- Export the table or back up the database before removal. The old server
-- requires this table, so restore it before rolling back to that server.
-- Preserve the current game day and month if the old server already settled
-- them. Use the same game clock and UUID v3 keys the old server used.
-- A monthly settlement also closes the day when its old claim was written.
SET @rkern_game_date = DATE(TIMESTAMPADD(SECOND,
    FLOOR((UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 - 1057233600000) / 500) * 3 - 4294967296,
    CAST('1970-01-01 00:00:00' AS DATETIME)));
SET @rkern_month_key = YEAR(@rkern_game_date) * 12 + MONTH(@rkern_game_date) - 1;
SET @rkern_day_key = @rkern_month_key * 32 + DAYOFMONTH(@rkern_game_date);
SET @rkern_preserve_town_stamps = IF(EXISTS (
    SELECT 1 FROM information_schema.TABLES
    WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='cached_transaction_receipts'
), 'INSERT INTO tb_index_stamp (idx, stamp)
    SELECT legacy.idx, legacy.boundary
    FROM (
        SELECT 2 AS idx, @rkern_game_date AS boundary,
            MD5(CONCAT(''town-day:'', @rkern_day_key)) AS digest, 0 AS require_same_day
        UNION ALL
        SELECT 3, DATE_SUB(@rkern_game_date, INTERVAL (DAYOFMONTH(@rkern_game_date) - 1) DAY),
            MD5(CONCAT(''town-month:'', @rkern_month_key)), 0
        UNION ALL
        SELECT 2, @rkern_game_date, MD5(CONCAT(''town-month:'', @rkern_month_key)), 1
    ) legacy JOIN cached_transaction_receipts receipt ON receipt.tx_id=CONVERT(CONCAT(
        SUBSTRING(legacy.digest, 1, 8), ''-'', SUBSTRING(legacy.digest, 9, 4), ''-3'',
        SUBSTRING(legacy.digest, 14, 3), ''-'',
        ELT(MOD(CONV(SUBSTRING(legacy.digest, 17, 1), 16, 10), 4) + 1, ''8'', ''9'', ''a'', ''b''),
        SUBSTRING(legacy.digest, 18, 3), ''-'', SUBSTRING(legacy.digest, 21, 12)) USING ascii) COLLATE ascii_bin
    WHERE legacy.require_same_day=0 OR DATE(TIMESTAMPADD(SECOND,
        FLOOR((UNIX_TIMESTAMP(receipt.committed_at) * 1000 - 1057233600000) / 500) * 3 - 4294967296,
        CAST(''1970-01-01 00:00:00'' AS DATETIME)))=@rkern_game_date
    ON DUPLICATE KEY UPDATE stamp=IF(stamp IS NULL OR stamp<VALUES(stamp), VALUES(stamp), stamp)', 'DO 0');
PREPARE rkern_preserve_town_stamps FROM @rkern_preserve_town_stamps;
EXECUTE rkern_preserve_town_stamps;
DEALLOCATE PREPARE rkern_preserve_town_stamps;

DROP TABLE IF EXISTS cached_transaction_receipts;
