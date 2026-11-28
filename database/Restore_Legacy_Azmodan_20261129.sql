-- Restore the archived data before rolling back to the old server.
-- Stop all writers and retain the full pre-migration backup as well.
DELIMITER //
DROP PROCEDURE IF EXISTS rkern_restore_legacy_azmodan//
CREATE PROCEDURE rkern_restore_legacy_azmodan()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rkern_azmodan_backup_clan'
    ) THEN
        IF NOT EXISTS (
            SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'clan_data' AND COLUMN_NAME = 'under_dungeon'
        ) THEN
            ALTER TABLE clan_data ADD COLUMN under_dungeon TINYINT NOT NULL DEFAULT 0 AFTER pvpdefence;
        END IF;
        UPDATE clan_data AS clan JOIN rkern_azmodan_backup_clan AS backup
            ON clan.clan_id = backup.clan_id AND clan.clan_birthday = backup.clan_birthday
        SET clan.under_dungeon = backup.under_dungeon, clan.Castle_hasdate = clan.Castle_hasdate
        WHERE clan.under_dungeon <> backup.under_dungeon;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rkern_azmodan_backup_map'
    ) THEN
        INSERT INTO mapids SELECT backup.* FROM rkern_azmodan_backup_map AS backup
            LEFT JOIN mapids AS current_map ON current_map.mapid = backup.mapid
        WHERE current_map.mapid IS NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rkern_azmodan_backup_door'
    ) THEN
        INSERT INTO npc SELECT backup.* FROM rkern_azmodan_backup_door AS backup
            LEFT JOIN npc AS current_npc ON current_npc.npcid = backup.npcid
        WHERE current_npc.npcid IS NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rkern_azmodan_backup_scroll'
    ) THEN
        UPDATE etcitem AS item JOIN rkern_azmodan_backup_scroll AS backup ON item.item_id = backup.item_id
        SET item.item_type = backup.item_type, item.locx = backup.locx, item.locy = backup.locy, item.mapid = backup.mapid
        WHERE item.item_type = 'other' AND item.locx = 0 AND item.locy = 0 AND item.mapid = 0;
    END IF;
END//
CALL rkern_restore_legacy_azmodan()//
DROP PROCEDURE rkern_restore_legacy_azmodan//
DELIMITER ;
