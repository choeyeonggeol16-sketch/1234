-- Vintage equipment before the 2019 Korean PC remaster.
-- https://www.lineagenews.info/article/464748286.html
-- Run on the existing game schema. Match the original template identities.
UPDATE armor_set
SET ac = -2, hp = 10
WHERE polyid = -1
  AND ((id = 38 AND main_id = 0 AND sets = '20012,20111')
       OR (id = 39 AND main_id = 20091 AND sets = '20003,20091,20163,20194,20220'));

UPDATE weapon
SET material = 'iron'
WHERE type = 'sword'
  AND ((item_id = 30 AND name_id = '$313')
       OR (item_id = 57 AND name_id = '$17'));
