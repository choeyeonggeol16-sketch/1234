-- Optional cleanup for an existing Net schema after deploying the new server.
-- Stop the server and other DB writers, check custom dependencies, and take a full backup.
-- The rkern_azmodan_backup_* tables retain the rows for the companion restore script.
DELIMITER //
DROP PROCEDURE IF EXISTS rkern_remove_legacy_azmodan//
CREATE PROCEDURE rkern_remove_legacy_azmodan()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'clan_data' AND COLUMN_NAME = 'under_dungeon'
    ) THEN
        CREATE TABLE IF NOT EXISTS rkern_azmodan_backup_clan (
            clan_id INT UNSIGNED NOT NULL PRIMARY KEY,
            clan_birthday DATETIME NOT NULL,
            under_dungeon TINYINT NOT NULL
        ) ENGINE=InnoDB;
        REPLACE INTO rkern_azmodan_backup_clan (clan_id, clan_birthday, under_dungeon)
            SELECT clan_id, clan_birthday, under_dungeon FROM clan_data;
        ALTER TABLE clan_data DROP COLUMN under_dungeon;
    END IF;

    CREATE TABLE IF NOT EXISTS rkern_azmodan_backup_map LIKE mapids;
    REPLACE INTO rkern_azmodan_backup_map SELECT * FROM mapids
        WHERE mapid = 12014 AND startX = 32768 AND endX = 32959 AND startY = 32832 AND endY = 33215;
    DELETE FROM mapids
        WHERE mapid = 12014 AND startX = 32768 AND endX = 32959 AND startY = 32832 AND endY = 33215;

    CREATE TABLE IF NOT EXISTS rkern_azmodan_backup_door LIKE npc;
    REPLACE INTO rkern_azmodan_backup_door SELECT * FROM npc
        WHERE npcid IN (14911, 14912) AND impl = 'L1Door' AND gfxid = 14149;
    DELETE FROM npc WHERE npcid IN (14911, 14912) AND impl = 'L1Door' AND gfxid = 14149;

    -- Existing copies remain visible in inventories and warehouses, with no teleport action.
    CREATE TABLE IF NOT EXISTS rkern_azmodan_backup_scroll LIKE etcitem;
    REPLACE INTO rkern_azmodan_backup_scroll SELECT * FROM etcitem
        WHERE item_id = 3000109 AND item_type = 'teleport_scroll' AND locx = 32922 AND locy = 32860 AND mapid = 1214;
    UPDATE etcitem SET item_type = 'other', locx = 0, locy = 0, mapid = 0
        WHERE item_id = 3000109 AND item_type = 'teleport_scroll' AND locx = 32922 AND locy = 32860 AND mapid = 1214;
END//
CALL rkern_remove_legacy_azmodan()//
DROP PROCEDURE rkern_remove_legacy_azmodan//
DELIMITER ;
