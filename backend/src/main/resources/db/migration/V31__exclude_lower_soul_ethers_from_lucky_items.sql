UPDATE boss_drop_items
SET item_kind = 'RANDOM'
WHERE item_kind = 'LUCKY'
  AND item_name IN ('1단계 소울 에테르', '2단계 소울 에테르', '3단계 소울 에테르');
