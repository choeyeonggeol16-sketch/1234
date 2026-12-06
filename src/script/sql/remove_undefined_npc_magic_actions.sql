-- Remove the 11 retired actions whose skill IDs have no definition. Leave other slots in place.
DELETE FROM mobskill
WHERE Type = 2
  AND (
        (SkillId = 249 AND ((mobid IN (203054, 7310015) AND actNo = 2)
                           OR (mobid = 8500119 AND actNo = 0)))
     OR (mobid, actNo, SkillId) IN (
            (701100, 1, 120871), (701101, 0, 120873), (701102, 0, 120874),
            (701103, 0, 120875), (701105, 1, 120876), (701107, 0, 120877),
            (701108, 0, 120877), (701109, 0, 120877)
        )
  )
  AND NOT EXISTS (SELECT 1 FROM skills AS s WHERE s.skill_id = mobskill.SkillId)
  AND NOT EXISTS (SELECT 1 FROM npc_skills AS n WHERE n.skill_id = mobskill.SkillId);
