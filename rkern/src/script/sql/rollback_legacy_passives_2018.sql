-- Run offline. Remove only grants recorded by the migration, keeping original skill records.
SET NAMES utf8mb4;
START TRANSACTION;
DELETE learned FROM passive_user_info AS learned
JOIN rkern_2018_passive_entitlement_20261203 AS receipt
    ON receipt.character_id=learned.character_id AND receipt.passive_id=learned.passive_id
JOIN characters AS owner ON owner.objid=receipt.character_id
JOIN character_skills AS old_skill ON old_skill.char_obj_id=owner.objid
      AND ((receipt.passive_id=18 AND old_skill.skill_id=108 AND owner.`Type`=4)
        OR (receipt.passive_id=21 AND old_skill.skill_id=138 AND owner.`Type`=2))
WHERE BINARY CONVERT(learned.passive_name USING utf8mb4)=BINARY receipt.passive_name;
SELECT ROW_COUNT() AS removed_migrated_passives;
COMMIT;
