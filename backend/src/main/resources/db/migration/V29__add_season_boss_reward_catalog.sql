-- 시즌별 정규 도전 기간과 드랍 카탈로그. 기존 메이린 ID 및 사용자 기록 보존.
-- 공식 근거: https://maplestory.nexon.com/News/Update/790 (카이)
-- https://maplestory.nexon.com/News/Update/805 (메이린)
-- https://maplestory.nexon.com/news/update/819 (힐데)
-- 난이도별 배분: 참고 이미지/00_카이 보상 정리.png, 00_메이린 보상 정리.png,
-- 00_힐데 보상 정리.png. 카이·메이린 주머니 30/60개는 승인된 참고 수량.
-- 시즌 5 메이린 재오픈 미션은 기존 정규 시즌 보상 기간과 별도 취급.
ALTER TABLE boss_master
    ADD COLUMN season_number INTEGER,
    ADD COLUMN season_start DATE,
    ADD COLUMN season_end DATE,
    ADD CONSTRAINT chk_boss_master_season CHECK (
        (season_number IS NULL AND season_start IS NULL AND season_end IS NULL)
        OR (season_number IS NOT NULL AND season_number > 0
            AND season_start IS NOT NULL AND season_end IS NOT NULL AND season_start <= season_end)
    );

ALTER TABLE boss_drop_items DROP CONSTRAINT chk_boss_drop_items_kind;
ALTER TABLE boss_drop_items ADD CONSTRAINT chk_boss_drop_items_kind
    CHECK (item_kind IN ('CRYSTAL', 'FIXED', 'RANDOM', 'LUCKY', 'MESO_POUCH'));

INSERT INTO boss_master (
    boss_name, difficulty, reset_period, crystal_price, boss_image, sort_order,
    max_party_size, season_number, season_start, season_end
)
VALUES
    ('시즌 보스 카이', 'NORMAL', 'WEEKLY', 0, NULL, 320, 1, 3, DATE '2025-12-18', DATE '2026-04-15'),
    ('시즌 보스 카이', 'HARD', 'WEEKLY', 0, NULL, 320, 1, 3, DATE '2025-12-18', DATE '2026-04-15'),
    ('시즌 보스 메이린', 'NORMAL', 'WEEKLY', 0, NULL, 330, 1, 4, DATE '2026-06-18', DATE '2026-09-16'),
    ('시즌 보스 메이린', 'HARD', 'WEEKLY', 0, NULL, 330, 1, 4, DATE '2026-06-18', DATE '2026-09-16'),
    ('시즌 보스 힐데', 'NORMAL', 'WEEKLY', 0, NULL, 340, 1, 5, DATE '2026-12-17', DATE '2027-03-17'),
    ('시즌 보스 힐데', 'HARD', 'WEEKLY', 0, NULL, 340, 1, 5, DATE '2026-12-17', DATE '2027-03-17'),
    ('시즌 보스 힐데', 'EXTREME', 'WEEKLY', 0, NULL, 340, 1, 5, DATE '2026-12-17', DATE '2027-03-17')
ON CONFLICT (boss_name, difficulty) DO UPDATE SET
    season_number = EXCLUDED.season_number,
    season_start = EXCLUDED.season_start,
    season_end = EXCLUDED.season_end;

-- 주머니 가격은 개당 1,000만 메소 고정. default_quantity는 난이도별 최대 지급 수량.
-- 그 외 수량 1은 입력 초기값이며 확정 지급 개수 및 확률을 뜻하지 않음.
INSERT INTO boss_drop_items (
    boss_id, item_name, item_image, item_description, drop_rate_tier,
    item_kind, default_quantity, is_active
)
SELECT boss.id, seed.item_name, NULL, seed.description, NULL,
       seed.item_kind, seed.quantity, TRUE
FROM (VALUES
    ('시즌 보스 카이', 'NORMAL', '황금 메소 주머니', 'MESO_POUCH', 30, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 카이', 'NORMAL', '카이의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 카이', 'NORMAL', '카이의 하급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 카이', 'HARD', '황금 메소 주머니', 'MESO_POUCH', 60, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 카이', 'HARD', '카이의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 카이', 'HARD', '카이의 상급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 카이', 'HARD', '카이의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 신발, 장갑, 망토 중 1개 선택'),
    ('시즌 보스 카이', 'HARD', '시간의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 모자, 상의, 하의, 어깨장식 중 1개 선택'),
    ('시즌 보스 카이', 'HARD', '불안정한 시간의 파편', 'FIXED', 1, '10개로 에테르넬 모자, 상의, 하의, 어깨장식 중 1개 교환'),
    ('시즌 보스 메이린', 'NORMAL', '황금 메소 주머니', 'MESO_POUCH', 30, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 메이린', 'NORMAL', '메이린의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 메이린', 'NORMAL', '메이린의 하급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 메이린', 'HARD', '황금 메소 주머니', 'MESO_POUCH', 60, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 메이린', 'HARD', '메이린의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 메이린', 'HARD', '메이린의 상급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 메이린', 'HARD', '메이린의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 신발, 장갑, 망토 중 1개 선택'),
    ('시즌 보스 메이린', 'HARD', '운명의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 모자, 상의, 하의, 어깨장식 중 1개 선택'),
    ('시즌 보스 메이린', 'HARD', '변화하는 운명의 파편', 'FIXED', 1, '10개로 에테르넬 모자, 상의, 하의, 어깨장식 중 1개 교환'),
    ('시즌 보스 힐데', 'NORMAL', '황금 메소 주머니', 'MESO_POUCH', 20, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 힐데', 'NORMAL', '힐데의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 힐데', 'NORMAL', '힐데의 하급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 힐데', 'HARD', '황금 메소 주머니', 'MESO_POUCH', 45, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 힐데', 'HARD', '힐데의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 힐데', 'HARD', '힐데의 상급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 힐데', 'HARD', '힐데의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 신발, 장갑, 망토 중 1개 선택'),
    ('시즌 보스 힐데', 'HARD', '단절의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 모자, 상의, 하의, 어깨장식 중 1개 선택'),
    ('시즌 보스 힐데', 'HARD', '단절된 인연의 흔적', 'FIXED', 1, '10개로 에테르넬 모자, 상의, 하의, 어깨장식 중 1개 교환'),
    ('시즌 보스 힐데', 'EXTREME', '황금 메소 주머니', 'MESO_POUCH', 75, '개당 10,000,000 메소. 클리어 시 전량 획득 기본값, 획득 여부 및 수량 수정 가능'),
    ('시즌 보스 힐데', 'EXTREME', '힐데의 칠흑 장신구 상자', 'LUCKY', 1, '칠흑의 보스 세트 장신구 7종 중 1개 획득'),
    ('시즌 보스 힐데', 'EXTREME', '힐데의 최상급 솔 에르다 조각 상자', 'RANDOM', 1, '교환 불가 솔 에르다 조각을 정해진 확률에 따라 획득'),
    ('시즌 보스 힐데', 'EXTREME', '힐데의 에테르넬 방어구 상자', 'LUCKY', 1, '에테르넬 신발, 장갑, 망토 중 1개 선택'),
    ('시즌 보스 힐데', 'EXTREME', '단절된 인연의 흔적', 'FIXED', 1, '10개로 에테르넬 모자, 상의, 하의, 어깨장식 중 1개 교환'),
    ('시즌 보스 힐데', 'EXTREME', '힐데의 찬란한 칠흑 장신구 상자', 'LUCKY', 1, '미트라의 분노 선택 상자, 창세의 뱃지, 컴플리트 언더컨트롤 중 1개 획득'),
    ('시즌 보스 힐데', 'EXTREME', '프리아로이드', 'RANDOM', 1, '장비 아이템')
) AS seed(boss_name, difficulty, item_name, item_kind, quantity, description)
JOIN boss_master boss ON boss.boss_name = seed.boss_name AND boss.difficulty = seed.difficulty
ON CONFLICT (boss_id, item_name) DO NOTHING;
