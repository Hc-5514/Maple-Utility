ALTER TABLE boss_period_entries
    ADD COLUMN reward_source VARCHAR(8) NOT NULL DEFAULT 'LEGACY',
    ADD CONSTRAINT chk_boss_period_entries_reward_source
        CHECK (reward_source IN ('LEGACY', 'AUTO', 'MANUAL'));
