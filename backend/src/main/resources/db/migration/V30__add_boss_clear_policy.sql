-- 배포 시점 서울 날짜로 전환 경계를 한 번만 고정. 이후 주차에도 새 규칙 유지.
-- 사용자 기록·수동 설정·기존 확정 작업 변경 제외.
CREATE TABLE boss_clear_policy (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    weekly_start DATE NOT NULL CHECK (EXTRACT(ISODOW FROM weekly_start) = 4),
    monthly_start DATE NOT NULL CHECK (EXTRACT(DAY FROM monthly_start) = 1),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

WITH seoul AS (
    SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::DATE AS today
)
INSERT INTO boss_clear_policy (id, weekly_start, monthly_start)
SELECT 1,
       today - ((EXTRACT(ISODOW FROM today)::INTEGER + 3) % 7) - 7,
       DATE_TRUNC('month', today)::DATE
FROM seoul
ON CONFLICT (id) DO NOTHING;

CREATE TRIGGER trg_boss_clear_policy_updated_at
    BEFORE UPDATE ON boss_clear_policy FOR EACH ROW EXECUTE FUNCTION update_updated_at();

-- 이미 확정된 지난주의 전환 후 1회 재수집 여부. 기존 상태와 확정 시각 보존.
ALTER TABLE scheduler_week_finalizations
    ADD COLUMN clear_records_refetched BOOLEAN NOT NULL DEFAULT FALSE;
