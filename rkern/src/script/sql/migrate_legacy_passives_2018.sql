-- Run while the game server is stopped. Existing active and passive rows stay intact.
-- 108 Final Burn (Dark Elf) moves to passive 18; 138 Resist Element (Elf) to passive 21.
SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS rkern_2018_passive_entitlement_20261203 (
    character_id INT NOT NULL,
    passive_id INT NOT NULL,
    passive_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (character_id, passive_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DROP PROCEDURE IF EXISTS rkern_migrate_2018_passive_entitlement;
DELIMITER $$
CREATE PROCEDURE rkern_migrate_2018_passive_entitlement()
SQL SECURITY INVOKER
BEGIN
    DECLARE added INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF (SELECT COUNT(*) FROM information_schema.TABLES
        WHERE TABLE_SCHEMA=DATABASE() AND ENGINE='InnoDB'
              AND TABLE_NAME IN ('passive_user_info', 'rkern_2018_passive_entitlement_20261203')) <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Legacy passive migration requires InnoDB for both written tables';
    END IF;

    START TRANSACTION;
    INSERT IGNORE INTO rkern_2018_passive_entitlement_20261203 (character_id, passive_id, passive_name)
    SELECT known.char_obj_id, IF(known.skill_id=108, 18, 21),
           IF(known.skill_id=108, '파이널 번', '레지스트 엘리멘트')
    FROM character_skills AS known
    JOIN characters AS owner ON owner.objid=known.char_obj_id
    LEFT JOIN passive_user_info AS passive ON passive.character_id=known.char_obj_id
              AND passive.passive_id=IF(known.skill_id=108, 18, 21)
    WHERE passive.character_id IS NULL
      AND ((known.skill_id=108 AND owner.`Type`=4) OR (known.skill_id=138 AND owner.`Type`=2));

    INSERT INTO passive_user_info (character_id, passive_id, passive_name)
    SELECT receipt.character_id, receipt.passive_id, receipt.passive_name
    FROM rkern_2018_passive_entitlement_20261203 AS receipt
    LEFT JOIN passive_user_info AS current_passive
      ON current_passive.character_id=receipt.character_id AND current_passive.passive_id=receipt.passive_id
    JOIN characters AS owner ON owner.objid=receipt.character_id
    JOIN character_skills AS old_skill ON old_skill.char_obj_id=owner.objid
      AND ((receipt.passive_id=18 AND old_skill.skill_id=108 AND owner.`Type`=4)
        OR (receipt.passive_id=21 AND old_skill.skill_id=138 AND owner.`Type`=2))
    WHERE current_passive.character_id IS NULL;
    SET added=ROW_COUNT();
    COMMIT;
    SELECT added AS copied_passives;
END$$
DELIMITER ;
CALL rkern_migrate_2018_passive_entitlement();
DROP PROCEDURE rkern_migrate_2018_passive_entitlement;
