-- Run while the game server is stopped, using the selected staging or game schema.
-- The supplied skills table is MyISAM. Back up the entire database before production migration.
-- Only the reviewed fields are changed. Every selected row must match the audited old or new values.
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `skills_rkern_2018_20261203_backup` LIKE `skills`;

SET @rkern_skill_apply_error = 'Could not validate the audited skill rows';
SET @rkern_skill_apply_error = CASE
    WHEN (SELECT COUNT(*) FROM `skills` AS s WHERE
        (s.skill_id=50 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '프리징 아머' AND ((s.`mpConsume`=36 AND s.`damage_value`=20 AND s.`damage_dice`=10 AND s.`damage_dice_count`=6 AND s.`probability_value`=14 AND s.`probability_dice`=9 AND s.`attr`=4 AND s.`type`=64 AND s.`ranged`=10) OR (s.`mpConsume`=20 AND s.`damage_value`=0 AND s.`damage_dice`=0 AND s.`damage_dice_count`=0 AND s.`probability_value`=0 AND s.`probability_dice`=0 AND s.`attr`=0 AND s.`type`=2 AND s.`ranged`=0)))
        OR (s.skill_id=88 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '리덕션 아머' AND ((s.`buffDuration`=192) OR (s.`buffDuration`=300)))
        OR (s.skill_id=91 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '카운터 배리어' AND ((s.`mpConsume`=10 AND s.`hpConsume`=100 AND s.`itemConsumeId`=0 AND s.`itemConsumeCount`=0) OR (s.`mpConsume`=15 AND s.`hpConsume`=0 AND s.`itemConsumeId`=41246 AND s.`itemConsumeCount`=100)))
        OR (s.skill_id=92 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '앱솔루트 블레이드' AND ((s.`mpConsume`=7) OR (s.`mpConsume`=10)))
        OR (s.skill_id=106 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '언케니 닷지' AND ((s.`mpConsume`=20 AND s.`itemConsumeId`=0 AND s.`itemConsumeCount`=0) OR (s.`mpConsume`=40 AND s.`itemConsumeId`=40321 AND s.`itemConsumeCount`=1)))
        OR (s.skill_id=112 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '아머 브레이크' AND ((s.`buffDuration`=8 AND s.`ranged`=2) OR (s.`buffDuration`=10 AND s.`ranged`=1)))
        OR (s.skill_id=136 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '인페르노' AND ((s.`mpConsume`=40 AND s.`hpConsume`=50 AND s.`itemConsumeCount`=3 AND s.`buffDuration`=127) OR (s.`mpConsume`=50 AND s.`hpConsume`=70 AND s.`itemConsumeCount`=5 AND s.`buffDuration`=128)))
        OR (s.skill_id=147 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '프로텍션 프롬 엘리멘트' AND ((s.`itemConsumeId`=40319 AND s.`itemConsumeCount`=1) OR (s.`itemConsumeId`=0 AND s.`itemConsumeCount`=0)))
        OR (s.skill_id=175 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '소울 오브 프레임' AND ((s.`mpConsume`=30 AND s.`itemConsumeCount`=3 AND s.`buffDuration`=128) OR (s.`mpConsume`=40 AND s.`itemConsumeCount`=5 AND s.`buffDuration`=320)))
        OR (s.skill_id=225 AND BINARY CONVERT(s.name USING utf8mb4) = BINARY '하울' AND ((s.`damage_dice`=15 AND s.`damage_dice_count`=8) OR (s.`damage_dice`=0 AND s.`damage_dice_count`=0)))) <> 10 THEN
        'Skill rows differ from the audited versions'
    WHEN (SELECT COUNT(*) FROM `skills_rkern_2018_20261203_backup` AS b WHERE
        (b.skill_id=50 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '프리징 아머' AND ((b.`mpConsume`=36 AND b.`damage_value`=20 AND b.`damage_dice`=10 AND b.`damage_dice_count`=6 AND b.`probability_value`=14 AND b.`probability_dice`=9 AND b.`attr`=4 AND b.`type`=64 AND b.`ranged`=10) OR (b.`mpConsume`=20 AND b.`damage_value`=0 AND b.`damage_dice`=0 AND b.`damage_dice_count`=0 AND b.`probability_value`=0 AND b.`probability_dice`=0 AND b.`attr`=0 AND b.`type`=2 AND b.`ranged`=0)))
        OR (b.skill_id=88 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '리덕션 아머' AND ((b.`buffDuration`=192) OR (b.`buffDuration`=300)))
        OR (b.skill_id=91 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '카운터 배리어' AND ((b.`mpConsume`=10 AND b.`hpConsume`=100 AND b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0) OR (b.`mpConsume`=15 AND b.`hpConsume`=0 AND b.`itemConsumeId`=41246 AND b.`itemConsumeCount`=100)))
        OR (b.skill_id=92 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '앱솔루트 블레이드' AND ((b.`mpConsume`=7) OR (b.`mpConsume`=10)))
        OR (b.skill_id=106 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '언케니 닷지' AND ((b.`mpConsume`=20 AND b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0) OR (b.`mpConsume`=40 AND b.`itemConsumeId`=40321 AND b.`itemConsumeCount`=1)))
        OR (b.skill_id=112 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '아머 브레이크' AND ((b.`buffDuration`=8 AND b.`ranged`=2) OR (b.`buffDuration`=10 AND b.`ranged`=1)))
        OR (b.skill_id=136 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '인페르노' AND ((b.`mpConsume`=40 AND b.`hpConsume`=50 AND b.`itemConsumeCount`=3 AND b.`buffDuration`=127) OR (b.`mpConsume`=50 AND b.`hpConsume`=70 AND b.`itemConsumeCount`=5 AND b.`buffDuration`=128)))
        OR (b.skill_id=147 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '프로텍션 프롬 엘리멘트' AND ((b.`itemConsumeId`=40319 AND b.`itemConsumeCount`=1) OR (b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0)))
        OR (b.skill_id=175 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '소울 오브 프레임' AND ((b.`mpConsume`=30 AND b.`itemConsumeCount`=3 AND b.`buffDuration`=128) OR (b.`mpConsume`=40 AND b.`itemConsumeCount`=5 AND b.`buffDuration`=320)))
        OR (b.skill_id=225 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '하울' AND ((b.`damage_dice`=15 AND b.`damage_dice_count`=8) OR (b.`damage_dice`=0 AND b.`damage_dice_count`=0)))) <> (SELECT COUNT(*) FROM `skills_rkern_2018_20261203_backup`
                WHERE skill_id IN (50, 88, 91, 92, 106, 112, 136, 147, 175, 225)) THEN
        'The skill backup conflicts with the audited rows'
END;

INSERT IGNORE INTO `skills_rkern_2018_20261203_backup`
SELECT s.* FROM `skills` AS s WHERE s.skill_id IN (50, 88, 91, 92, 106, 112, 136, 147, 175, 225)
  AND @rkern_skill_apply_error IS NULL;
SET @rkern_skill_backup_written = ROW_COUNT(), @rkern_skill_backup_count = -1;
SET @rkern_skill_backup_count = (SELECT COUNT(*) FROM `skills_rkern_2018_20261203_backup` AS b WHERE
        (b.skill_id=50 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '프리징 아머' AND ((b.`mpConsume`=36 AND b.`damage_value`=20 AND b.`damage_dice`=10 AND b.`damage_dice_count`=6 AND b.`probability_value`=14 AND b.`probability_dice`=9 AND b.`attr`=4 AND b.`type`=64 AND b.`ranged`=10) OR (b.`mpConsume`=20 AND b.`damage_value`=0 AND b.`damage_dice`=0 AND b.`damage_dice_count`=0 AND b.`probability_value`=0 AND b.`probability_dice`=0 AND b.`attr`=0 AND b.`type`=2 AND b.`ranged`=0)))
        OR (b.skill_id=88 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '리덕션 아머' AND ((b.`buffDuration`=192) OR (b.`buffDuration`=300)))
        OR (b.skill_id=91 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '카운터 배리어' AND ((b.`mpConsume`=10 AND b.`hpConsume`=100 AND b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0) OR (b.`mpConsume`=15 AND b.`hpConsume`=0 AND b.`itemConsumeId`=41246 AND b.`itemConsumeCount`=100)))
        OR (b.skill_id=92 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '앱솔루트 블레이드' AND ((b.`mpConsume`=7) OR (b.`mpConsume`=10)))
        OR (b.skill_id=106 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '언케니 닷지' AND ((b.`mpConsume`=20 AND b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0) OR (b.`mpConsume`=40 AND b.`itemConsumeId`=40321 AND b.`itemConsumeCount`=1)))
        OR (b.skill_id=112 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '아머 브레이크' AND ((b.`buffDuration`=8 AND b.`ranged`=2) OR (b.`buffDuration`=10 AND b.`ranged`=1)))
        OR (b.skill_id=136 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '인페르노' AND ((b.`mpConsume`=40 AND b.`hpConsume`=50 AND b.`itemConsumeCount`=3 AND b.`buffDuration`=127) OR (b.`mpConsume`=50 AND b.`hpConsume`=70 AND b.`itemConsumeCount`=5 AND b.`buffDuration`=128)))
        OR (b.skill_id=147 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '프로텍션 프롬 엘리멘트' AND ((b.`itemConsumeId`=40319 AND b.`itemConsumeCount`=1) OR (b.`itemConsumeId`=0 AND b.`itemConsumeCount`=0)))
        OR (b.skill_id=175 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '소울 오브 프레임' AND ((b.`mpConsume`=30 AND b.`itemConsumeCount`=3 AND b.`buffDuration`=128) OR (b.`mpConsume`=40 AND b.`itemConsumeCount`=5 AND b.`buffDuration`=320)))
        OR (b.skill_id=225 AND BINARY CONVERT(b.name USING utf8mb4) = BINARY '하울' AND ((b.`damage_dice`=15 AND b.`damage_dice_count`=8) OR (b.`damage_dice`=0 AND b.`damage_dice_count`=0))));
SET @rkern_skill_apply_error = COALESCE(@rkern_skill_apply_error,
    CASE WHEN @rkern_skill_backup_written < 0 OR @rkern_skill_backup_count <> 10 THEN
        'Could not record all audited skill preimages'
    END);

UPDATE `skills` AS s
SET s.`mpConsume` = CASE s.skill_id WHEN 50 THEN 20 WHEN 91 THEN 15 WHEN 92 THEN 10 WHEN 106 THEN 40 WHEN 136 THEN 50 WHEN 175 THEN 40 ELSE s.`mpConsume` END,
    s.`damage_value` = CASE s.skill_id WHEN 50 THEN 0 ELSE s.`damage_value` END,
    s.`damage_dice` = CASE s.skill_id WHEN 50 THEN 0 WHEN 225 THEN 0 ELSE s.`damage_dice` END,
    s.`damage_dice_count` = CASE s.skill_id WHEN 50 THEN 0 WHEN 225 THEN 0 ELSE s.`damage_dice_count` END,
    s.`probability_value` = CASE s.skill_id WHEN 50 THEN 0 ELSE s.`probability_value` END,
    s.`probability_dice` = CASE s.skill_id WHEN 50 THEN 0 ELSE s.`probability_dice` END,
    s.`attr` = CASE s.skill_id WHEN 50 THEN 0 ELSE s.`attr` END,
    s.`type` = CASE s.skill_id WHEN 50 THEN 2 ELSE s.`type` END,
    s.`ranged` = CASE s.skill_id WHEN 50 THEN 0 WHEN 112 THEN 1 ELSE s.`ranged` END,
    s.`buffDuration` = CASE s.skill_id WHEN 88 THEN 300 WHEN 112 THEN 10 WHEN 136 THEN 128 WHEN 175 THEN 320 ELSE s.`buffDuration` END,
    s.`hpConsume` = CASE s.skill_id WHEN 91 THEN 0 WHEN 136 THEN 70 ELSE s.`hpConsume` END,
    s.`itemConsumeId` = CASE s.skill_id WHEN 91 THEN 41246 WHEN 106 THEN 40321 WHEN 147 THEN 0 ELSE s.`itemConsumeId` END,
    s.`itemConsumeCount` = CASE s.skill_id WHEN 91 THEN 100 WHEN 106 THEN 1 WHEN 136 THEN 5 WHEN 147 THEN 0 WHEN 175 THEN 5 ELSE s.`itemConsumeCount` END
WHERE s.skill_id IN (50, 88, 91, 92, 106, 112, 136, 147, 175, 225)
  AND @rkern_skill_apply_error IS NULL;
SELECT CASE WHEN @rkern_skill_apply_error IS NOT NULL THEN @rkern_skill_apply_error
            WHEN ROW_COUNT() < 0 THEN 'The skill update failed'
            ELSE 'OK' END AS migration_status,
       IF(@rkern_skill_apply_error IS NULL AND ROW_COUNT() >= 0, ROW_COUNT(), 0) AS updated_skills;
SET @rkern_skill_apply_error = NULL, @rkern_skill_backup_written = NULL, @rkern_skill_backup_count = NULL;
