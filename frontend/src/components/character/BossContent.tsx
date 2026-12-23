import { useCallback, useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import BossCard from './BossCard'
import DifficultyBadge from '../common/DifficultyBadge'
import BossDropModal from './BossDropModal'
import { useThemeStore } from '../../stores/themeStore'
import { characterAssets } from './assets'
import { countPill, detailCard } from './styles'
import { BOSS_LIMITS, clearedCount, countLabel } from './BossSelectionModal'
import { saveBossPeriod, useCharacterBoss } from '../../hooks/useCharacterDetail'
import { monthLabel, weekMonths } from '../../utils/date'
import type { BossPeriod, BossPeriodDraft, SchedulerBossRecord } from '../../types'

interface Props {
  characterId: number
  date: string
  weekStart: string
}

// 월간 기록에 조회한 월 시작일을 붙여 기간 키로 사용
type BossRecord = SchedulerBossRecord & { monthStart?: string }

function BossGroup({
  title,
  counts,
  records,
  onClickDetail,
  emptySlots = 0,
  monthBadge,
  showHeading = true,
}: {
  title: string
  counts: string[]
  records: BossRecord[]
  onClickDetail: (record: BossRecord) => void
  emptySlots?: number
  monthBadge?: string
  showHeading?: boolean
}) {
  return (
    <>
      {showHeading && <div className="flex items-center gap-[10px]">
        <h3 className="text-[15px] font-bold">{title}</h3>
        {counts.map((count) => <span key={count} className={countPill}>{count}</span>)}
      </div>}
      {(records.length > 0 || emptySlots > 0) && (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {records.map((record, idx) => (
            <BossCard
              key={record.id ?? `${record.characterId}-${record.bossId}-${idx}`}
              record={record}
              onClickDetail={() => onClickDetail(record)}
              badge={record.monthStart && monthLabel(record.monthStart)}
            />
          ))}
          {Array.from({ length: emptySlots }, (_, index) => (
            <div key={`empty-${index}`} aria-label={monthBadge ? `${monthBadge} 빈 슬롯` : '빈 슬롯'}
              className="flex min-h-[131px] items-center justify-center rounded-[14px] border border-[var(--dash-subtle-border)] bg-[var(--dash-subtle)] text-[13px] text-[var(--dash-muted)]">
              {monthBadge && <span className="mr-2">{monthBadge}</span>}빈 슬롯
            </div>
          ))}
        </div>
      )}
    </>
  )
}

export default function BossContent({ characterId, date, weekStart: selectedWeekStart }: Props) {
  const queryClient = useQueryClient()
  const months = weekMonths(selectedWeekStart, date)
  const first = useCharacterBoss(characterId, selectedWeekStart, months[0])
  const second = useCharacterBoss(characterId, selectedWeekStart, months[1] ?? months[0])
  const queries = months.length > 1 ? [first, second] : [first]
  const isLoading = queries.some((query) => query.isLoading)
  const isError = queries.some((query) => query.isError)
  const [selectedRecord, setSelectedRecord] = useState<BossRecord | null>(null)
  const [shownWeekStart, setShownWeekStart] = useState(selectedWeekStart)
  if (shownWeekStart !== selectedWeekStart) {
    setShownWeekStart(selectedWeekStart)
    setSelectedRecord(null)
  }
  const assets = characterAssets[useThemeStore().theme]
  const [drafts, setDrafts] = useState<Record<string, BossPeriodDraft>>({})
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState(false)
  const [saveSuccess, setSaveSuccess] = useState(false)

  const periodStart = (record: BossRecord) => record.resetPeriod === 'MONTHLY'
    ? record.monthStart ?? months[0]
    : selectedWeekStart
  const keyFor = (bossId: number, start: string) => `${characterId}:${bossId}:${start}`
  const selectedStart = selectedRecord ? periodStart(selectedRecord) : ''
  const selectedKey = selectedRecord ? keyFor(selectedRecord.bossId ?? 0, selectedStart) : ''
  const dirtyDrafts = Object.values(drafts).filter((draft) => draft.dirty && draft.characterId === characterId)

  const handleLoaded = useCallback((period: BossPeriod) => {
    const key = `${period.characterId}:${period.bossId}:${period.periodStart}`
    setDrafts((previous) => previous[key] ? previous : {
      ...previous,
      [key]: { ...period, dirty: false },
    })
  }, [setDrafts])

  useEffect(() => {
    if (dirtyDrafts.length === 0) return
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      event.returnValue = ''
    }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirtyDrafts.length])

  const handleSave = async () => {
    if (saving || dirtyDrafts.length === 0) return
    setSaving(true)
    setSaveError(false)
    setSaveSuccess(false)
    try {
      for (const draft of dirtyDrafts) {
        const saved = await saveBossPeriod(draft)
        const key = keyFor(draft.bossId, draft.periodStart)
        queryClient.setQueryData(['boss-period', characterId, draft.bossId, draft.periodStart], saved)
        setDrafts((previous) => previous[key] === draft
          ? { ...previous, [key]: { ...saved, dirty: false } }
          : previous)
      }
      await queryClient.invalidateQueries({
        predicate: (query) => typeof query.queryKey[0] === 'string'
          && (query.queryKey[0].startsWith('stats/') || query.queryKey[0] === 'scheduler/boss' || query.queryKey[0] === 'scheduler/summary'),
      })
      setSaveSuccess(true)
    } catch {
      setSaveError(true)
    } finally {
      setSaving(false)
    }
  }

  const weeklyRecords: BossRecord[] = first.data?.weeklyBosses ?? []
  const seasonRecords: BossRecord[] = first.data?.seasonBosses ?? []
  const monthBlocks = months.map((start, index) => ({
    start,
    records: (queries[index]?.data?.monthlyBosses ?? []).map((record) => ({ ...record, monthStart: start })),
    clearMode: queries[index]?.data?.monthlyClearMode === true,
  }))
  // 수동 스케줄러 등록·수정·삭제 중단. 과거 저장 내역은 서버의 기존 조회 규칙으로 보존.
  // 기존 BossSelectionModal과 선택 API는 재활성화 없이 보관.

  return (
    <section className={`${detailCard} flex flex-col gap-5 p-6`}>
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="text-[18px] font-bold">보스 컨텐츠</h2>
        <div className="ml-auto flex flex-wrap items-center gap-2">
          {/* 보스 선택 버튼 비활성화. 보스 목록은 실제 처치 기록에서 자동 구성. */}
          <button
            type="button"
            onClick={() => void handleSave()}
            disabled={dirtyDrafts.length === 0 || saving}
            className="flex h-10 shrink-0 items-center gap-2 rounded-[10px] bg-[var(--dash-accent)] px-4 text-[14px] font-bold text-[var(--dash-button-text)] disabled:cursor-not-allowed"
          >
            <img src={assets.imgSave} alt="" className="size-4" />
            {saving ? '저장 중' : '저장'}
          </button>
        </div>
      </div>
      {saveError && <p role="alert" className="text-[13px] text-[var(--dash-danger)]">저장에 실패했습니다.</p>}
      {saveSuccess && !saveError && <p role="status" className="text-[13px] text-[var(--dash-success)]">저장 완료</p>}

      {isLoading ? (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {[...Array(4)].map((_, i) => (
            <div key={i} className="h-[118px] animate-pulse rounded-[14px] bg-[var(--dash-subtle)]" />
          ))}
        </div>
      ) : isError ? (
        <p className="text-[14px] text-[var(--dash-danger)]">불러오는 중 오류가 발생했습니다.</p>
      ) : (
        <>
          <BossGroup
            title="주간 보스"
            counts={[countLabel(clearedCount(weeklyRecords.map((record) => record.isCompleted)), BOSS_LIMITS.WEEKLY)]}
            records={weeklyRecords}
            emptySlots={first.data?.weeklyClearMode ? Math.max(0, 12 - weeklyRecords.length) : 0}
            onClickDetail={setSelectedRecord}
          />
          {(seasonRecords.length > 0 || (first.data?.seasonCandidates?.length ?? 0) > 0) && (
            <>
              <BossGroup title="시즌 보스" counts={[`${seasonRecords.length}/1`]}
                records={seasonRecords} emptySlots={Math.max(0, 1 - seasonRecords.length)}
                onClickDetail={setSelectedRecord} />
              {seasonRecords.length === 0 && <div className="flex flex-wrap gap-2">
                {(first.data?.seasonCandidates ?? []).map((candidate) => (
                  <button type="button" key={candidate.id}
                    className="flex items-center gap-2 rounded-lg border border-[var(--dash-subtle-border)] bg-[var(--dash-subtle)] px-3 py-2 text-[12px]"
                    aria-label={`${candidate.bossName} ${candidate.difficulty} 보상 보기`}
                    onClick={() => setSelectedRecord({
                      ...candidate, bossId: candidate.id, characterId, isCompleted: false,
                      syncedAt: null,
                    })}>
                    {candidate.bossName}<DifficultyBadge difficulty={candidate.difficulty} />
                  </button>
                ))}
              </div>}
              <p className="text-[12px] text-[var(--dash-muted)]">힐데는 명의당 주 1회 클리어할 수 있습니다.</p>
            </>
          )}
          <div className="flex items-center gap-[10px]">
            <h3 className="text-[15px] font-bold">월간 보스</h3>
            {monthBlocks.map((block) => (
              <span key={block.start} className={countPill}>
                {countLabel(clearedCount(block.records.map((record) => record.isCompleted)), BOSS_LIMITS.MONTHLY, block.start)}
              </span>
            ))}
          </div>
          {monthBlocks.map((block) => (
            <BossGroup key={block.start} title="월간 보스" showHeading={false}
              counts={[countLabel(clearedCount(block.records.map((record) => record.isCompleted)), BOSS_LIMITS.MONTHLY, block.start)]}
              records={block.records} emptySlots={block.clearMode ? Math.max(0, 1 - block.records.length) : 0}
              monthBadge={months.length > 1 ? monthLabel(block.start) : undefined}
              onClickDetail={setSelectedRecord} />
          ))}
        </>
      )}

      {selectedRecord && (
        <BossDropModal
          readOnly={!selectedRecord.isCompleted}
          key={selectedKey}
          onClose={() => setSelectedRecord(null)}
          record={selectedRecord}
          characterId={characterId}
          periodStart={selectedStart}
          draft={drafts[selectedKey]}
          onLoaded={handleLoaded}
          onChange={(draft) => {
            setDrafts((previous) => ({ ...previous, [selectedKey]: draft }))
            setSaveSuccess(false)
          }}
        />
      )}

    </section>
  )
}
