-- NPC-specific cast metadata. Shared spells continue reading their original skills rows.
-- Damage, probability, element and heal numerics are loaded from the skill scripts.
CREATE TABLE IF NOT EXISTS npc_skills (
    skill_id INT UNSIGNED NOT NULL,
    name VARCHAR(45) NOT NULL DEFAULT '',
    skill_level INT NOT NULL DEFAULT 0,
    skill_number INT NOT NULL DEFAULT 0,
    mpConsume INT UNSIGNED NOT NULL DEFAULT 0,
    hpConsume INT UNSIGNED NOT NULL DEFAULT 0,
    itemConsumeId INT UNSIGNED NOT NULL DEFAULT 0,
    itemConsumeCount INT UNSIGNED NOT NULL DEFAULT 0,
    reuseDelay INT UNSIGNED NOT NULL DEFAULT 0,
    buffDuration INT UNSIGNED NOT NULL DEFAULT 0,
    target VARCHAR(45) NOT NULL DEFAULT '',
    target_to INT NOT NULL DEFAULT 0,
    type INT UNSIGNED NOT NULL DEFAULT 0,
    lawful INT NOT NULL DEFAULT 0,
    ranged INT NOT NULL DEFAULT 0,
    area INT NOT NULL DEFAULT 0,
    through INT NOT NULL DEFAULT 0,
    id INT UNSIGNED NOT NULL DEFAULT 0,
    nameid VARCHAR(45) NOT NULL DEFAULT '',
    action_id INT UNSIGNED NOT NULL DEFAULT 0,
    action_id2 INT UNSIGNED NOT NULL DEFAULT 0,
    action_id3 INT UNSIGNED NOT NULL DEFAULT 0,
    castgfx INT UNSIGNED NOT NULL DEFAULT 0,
    castgfx2 INT UNSIGNED NOT NULL DEFAULT 0,
    castgfx3 INT UNSIGNED NOT NULL DEFAULT 0,
    sysmsgID_happen INT UNSIGNED NOT NULL DEFAULT 0,
    sysmsgID_stop INT UNSIGNED NOT NULL DEFAULT 0,
    sysmsgID_fail INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (skill_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Copy the supplied NPC-only heal/stun metadata without overwriting operator edits.
INSERT INTO npc_skills (
    skill_id, name, skill_level, skill_number, mpConsume, hpConsume, itemConsumeId,
    itemConsumeCount, reuseDelay, buffDuration, target, target_to, type, lawful, ranged,
    area, through, id, nameid, action_id, action_id2, action_id3, castgfx, castgfx2,
    castgfx3, sysmsgID_happen, sysmsgID_stop, sysmsgID_fail
)
SELECT s.skill_id, s.name, s.skill_level, s.skill_number, s.mpConsume, s.hpConsume, s.itemConsumeId,
    s.itemConsumeCount, s.reuseDelay, s.buffDuration, s.target, s.target_to, s.type, s.lawful, s.ranged,
    s.area, s.through, s.id, s.nameid, s.action_id, s.action_id2, s.action_id3, s.castgfx, s.castgfx2,
    s.castgfx3, s.sysmsgID_happen, s.sysmsgID_stop, s.sysmsgID_fail
FROM skills s
LEFT JOIN npc_skills n ON n.skill_id = s.skill_id
WHERE s.skill_id IN (20032, 20167, 30082, 40007, 707041, 707056)
    AND n.skill_id IS NULL;

-- Missing casts recovered from the L1J-KR 3.80 skills table, db/anfro.sql.
-- Earth breath uses the current 800 ms reuse shared by sibling IDs 21001-21003.
-- Build the seed rows first so MySQL 5.7 can filter existing rows in the outer SELECT.
INSERT INTO npc_skills (
    skill_id, name, skill_level, skill_number, mpConsume, hpConsume, itemConsumeId,
    itemConsumeCount, reuseDelay, buffDuration, target, target_to, type, lawful, ranged,
    area, through, id, nameid, action_id, action_id2, action_id3, castgfx, castgfx2,
    castgfx3, sysmsgID_happen, sysmsgID_stop, sysmsgID_fail
)
SELECT seed.*
FROM (
    SELECT 20029 AS skill_id, '(추가)파이어 스톰(테베호루스)19번모션' AS name,
        9 AS skill_level, 5 AS skill_number, 48 AS mpConsume, 0 AS hpConsume,
        0 AS itemConsumeId, 0 AS itemConsumeCount, 400 AS reuseDelay, 0 AS buffDuration,
        'none' AS target, 3 AS target_to, 64 AS type, 0 AS lawful, 4 AS ranged,
        4 AS area, 0 AS through, 32 AS id, '$1,975 ' AS nameid, 19 AS action_id,
        0 AS action_id2, 0 AS action_id3, 1819 AS castgfx, 0 AS castgfx2,
        0 AS castgfx3, 0 AS sysmsgID_happen, 0 AS sysmsgID_stop, 0 AS sysmsgID_fail
    FROM DUAL
    UNION ALL
    SELECT 21000, '유니드래곤(땅-불뿜기)', 0, 0, 45, 0, 0, 0, 800, 0,
        'attack', 3, 64, 0, 3, 3, 0, 0, '', 18, 0, 0, 2510, 0, 0, 0, 0, 0
    FROM DUAL
    UNION ALL
    SELECT 21018, '해츨링(여-불날리기)', 0, 0, 50, 0, 0, 0, 0, 0,
        'attack', 3, 64, 0, 5, 1, 0, 0, '', 18, 0, 0, 7367, 0, 0, 0, 0, 0
    FROM DUAL
) AS seed
LEFT JOIN npc_skills AS existing ON existing.skill_id = seed.skill_id
WHERE existing.skill_id IS NULL;

-- The hatchling has only this action. Move it to the vacant first slot so
-- the existing ordered action loader can reach it.
UPDATE mobskill AS action
LEFT JOIN mobskill AS first_slot ON first_slot.mobid = action.mobid AND first_slot.actNo = 0
SET action.actNo = 0
WHERE action.mobid = 900020 AND action.actNo = 1 AND action.type = 2
    AND action.SkillId = 21018 AND first_slot.mobid IS NULL;
