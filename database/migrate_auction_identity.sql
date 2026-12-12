-- Stop the game server and select its database. Back up first. MySQL 5.7+ / MariaDB.
-- Start the new build only after migration_status = READY. Safe to rerun.
-- An old paid bid records the payer but not the clan or the starting price.
-- Let these auctions finish on the old build before upgrading. Never guess a
-- historical clan from today's leader or silently clear an outstanding bid.
-- A BLOCKED result leaves legacy bid amounts and ownership untouched.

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

SET @rk_au_ddl = IF(@rk_au_base AND @rk_au_pending = 0 AND @rk_au_ok = @rk_au_count AND @rk_au_count < 4,
    CONCAT('ALTER TABLE board_auction ', CONCAT_WS(', ',
        IF(@rk_au_round = 0, 'ADD COLUMN auction_id BIGINT NOT NULL DEFAULT 0',NULL),
        IF(@rk_au_bidder = 0, 'ADD COLUMN bidder_clan_id INT UNSIGNED NOT NULL DEFAULT 0',NULL),
        IF(@rk_au_seller = 0, 'ADD COLUMN seller_clan_id INT UNSIGNED NOT NULL DEFAULT 0',NULL),
        IF(@rk_au_opening = 0, 'ADD COLUMN opening_price INT UNSIGNED NOT NULL DEFAULT 0',NULL))),
    'SET @rk_au_skipped = 1');
PREPARE rk_au_step FROM @rk_au_ddl;
EXECUTE rk_au_step;
DEALLOCATE PREPARE rk_au_step;
EXECUTE rk_au_columns;
DEALLOCATE PREPARE rk_au_columns;

-- A legacy round is keyed by its house. All new rounds use IDs above 2^32.
-- Only initialize complete blank, unpaid rows. Private listings must have
-- exactly one matching house owner, with the original seller as leader.
SET @rk_au_allowed = @rk_au_base AND @rk_au_pending = 0 AND @rk_au_ok = 4;
SET @rk_au_fill = IF(@rk_au_allowed,
    'UPDATE board_auction b JOIN house h ON h.house_id=b.house_id AND h.is_on_sale=1
     LEFT JOIN (SELECT hashouse, COUNT(*) owners, MIN(clan_id) clan_id, MIN(leader_id) leader_id
                  FROM clan_data WHERE hashouse>0 GROUP BY hashouse) s ON s.hashouse=b.house_id
     LEFT JOIN characters c ON c.objid=b.old_owner_id
     SET b.auction_id=b.house_id, b.opening_price=b.price, b.seller_clan_id=COALESCE(s.clan_id,0)
     WHERE b.auction_id=0 AND b.opening_price=0 AND b.bidder_id=0
       AND b.bidder_clan_id=0 AND b.seller_clan_id=0 AND b.deadline IS NOT NULL
       AND b.house_id BETWEEN 1 AND 2147483647 AND b.price BETWEEN 1 AND 2000000000
       AND ((b.old_owner_id=0 AND s.owners IS NULL)
         OR (b.old_owner_id>0 AND s.owners=1 AND s.leader_id=b.old_owner_id AND c.objid IS NOT NULL))',
    'SET @rk_au_skipped = 1');
PREPARE rk_au_step FROM @rk_au_fill;
EXECUTE rk_au_step;
DEALLOCATE PREPARE rk_au_step;

SET @rk_au_status = CASE
    WHEN @rk_au_db IS NULL THEN 'SELECT ''BLOCKED: select the game database'' AS migration_status'
    WHEN NOT @rk_au_base THEN 'SELECT ''BLOCKED: check auction tables, InnoDB, pending credits, house keys and legacy columns'' AS migration_status'
    WHEN @rk_au_pending > 0 THEN 'SELECT ''BLOCKED: settle outstanding legacy bids before upgrade'' AS migration_status, @rk_au_pending AS legacy_bids'
    WHEN @rk_au_ok <> 4 THEN 'SELECT ''BLOCKED: incompatible auction identity columns'' AS migration_status'
    ELSE 'SELECT IF(EXISTS (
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
      ), ''BLOCKED: verify auction owner, identities, price and deadline'', ''READY'') AS migration_status'
END;
PREPARE rk_au_step FROM @rk_au_status;
EXECUTE rk_au_step;
DEALLOCATE PREPARE rk_au_step;
