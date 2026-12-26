import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import RewardPicker from '../components/admin/RewardPicker'
import PeriodInput from '../components/admin/PeriodInput'
import GlassSelect from '../components/common/GlassSelect'
import { localDate } from '../utils/date'
import { useUnsavedChanges } from '../router/UnsavedChangesGuard'
import {
  groupKey,
  useRewardCharacters,
  useRewardOptions,
  useSaveRewards,
  type RewardBatch,
  type RewardGroup,
} from '../components/admin/api'
import type { ResetPeriod } from '../types'
import { adminButton, primaryButton, cardClass, adminError } from './AdminPage'
interface Draft {
  key: number
  characterId: number | null
  resetPeriod: ResetPeriod
  periodStart: string
  bossId: number | null
  group: RewardGroup | null
  partySize: number
  items: Record<number, { quantity: number; detailItem: string | null }>
}
function startOfPeriod(date: string, reset: ResetPeriod) {
  if (reset === 'MONTHLY') return `${date.slice(0, 7)}-01`
  const day = new Date(`${date}T12:00:00`)
  day.setDate(day.getDate() - ((day.getDay() + 3) % 7))
  return localDate(day)
}
const newDraft = (key: number): Draft => ({
  key,
  characterId: null,
  resetPeriod: 'WEEKLY',
  periodStart: startOfPeriod(localDate(new Date()), 'WEEKLY'),
  bossId: null,
  group: null,
  partySize: 1,
  items: {},
})
function RewardCard({
  value,
  onChange,
  onRemove,
  disabled,
}: {
  value: Draft
  onChange: (draft: Draft) => void
  onRemove: () => void
  disabled: boolean
}) {
  const characters = useRewardCharacters()
  const options = useRewardOptions(value.characterId, value.periodStart, value.resetPeriod)
  const set = (fields: Partial<Draft>) => onChange({ ...value, ...fields })
  const fields = 'flex flex-col gap-2 text-[12px] text-[var(--dash-muted)]'
  const selectBoss = (bossId: number | null) => {
    const group = options.data?.find((group) => group.bossId === bossId) ?? null
    const crystal = group?.items.find((item) => item.itemKind === 'CRYSTAL' && !item.acquired)
    set({
      bossId,
      group,
      partySize: group?.partySize ?? 1,
      items: crystal
        ? { [crystal.id]: { quantity: crystal.defaultQuantity, detailItem: null } }
        : {},
    })
  }
  const toggle = (id: number, quantity: number) => {
    const items = { ...value.items }
    if (items[id]) delete items[id]
    else items[id] = { quantity, detailItem: null }
    set({ items })
  }
  const crystalSelected = value.group?.items.some(
    (item) => item.itemKind === 'CRYSTAL' && value.items[item.id]
  )
  return (
    <fieldset disabled={disabled} className={`${cardClass} min-w-0 p-4 sm:p-6`}>
      <div className="mb-4 flex items-center justify-between gap-3">
        <h2 className="text-[17px] font-bold">
          {characters.data?.find((c) => c.id === value.characterId)?.characterName ?? '캐릭터 선택'}
        </h2>
        <button
          type="button"
          className={`${adminButton} bg-[var(--dash-danger)]/10 text-[var(--dash-danger)]`}
          onClick={onRemove}
        >
          항목 제거
        </button>
      </div>
      <div className="grid grid-cols-12 gap-3 lg:grid-cols-[minmax(112px,176px)_minmax(230px,272px)_minmax(190px,258px)_minmax(90px,124px)] lg:gap-6">
        <div className={`${fields} col-span-5 min-w-0 lg:col-span-1`}>
          캐릭터
          <GlassSelect
            variant="field"
            label={`캐릭터 ${value.key}`}
            compactOnMobile
            value={value.characterId}
            options={[
              { value: null, label: '캐릭터 선택' },
              ...(characters.data ?? []).map((c) => ({ value: c.id, label: c.characterName })),
            ]}
            onChange={(characterId) => set({ characterId, bossId: null, group: null, items: {} })}
          />
        </div>
        <div className={`${fields} col-span-7 min-w-0 lg:col-span-1`}>
          <div className="flex min-h-[18px] items-center justify-between gap-1">
            <span>획득 기간</span>
            <div role="group" aria-label={`기간 구분 ${value.key}`} className="flex gap-1">
              {(['WEEKLY', 'MONTHLY'] as const).map((resetPeriod) => (
                <button
                  key={resetPeriod}
                  type="button"
                  aria-pressed={value.resetPeriod === resetPeriod}
                  className="rounded-sm px-1 aria-pressed:bg-[var(--dash-selected)] aria-pressed:text-[var(--dash-accent)]"
                  onClick={() => {
                    if (resetPeriod === value.resetPeriod) return
                    set({
                      resetPeriod,
                      periodStart: startOfPeriod(value.periodStart, resetPeriod),
                      bossId: null,
                      group: null,
                      items: {},
                    })
                  }}
                >
                  {resetPeriod === 'WEEKLY' ? '주간' : '월간'}
                </button>
              ))}
            </div>
          </div>
          <PeriodInput
            label={`획득 기간 ${value.key}`}
            start={value.periodStart}
            end={value.group?.periodEnd}
            onChange={(date) =>
              set({
                periodStart: startOfPeriod(date, value.resetPeriod),
                bossId: null,
                group: null,
                items: {},
              })
            }
          />
        </div>
        <div className={`${fields} col-span-8 min-w-0 lg:col-span-1`}>
          실제 처치한 보스
          <GlassSelect
            variant="field"
            label={`실제 처치한 보스 ${value.key}`}
            value={value.bossId}
            disabled={!value.characterId || options.isLoading}
            options={[
              { value: null, label: '보스 선택' },
              ...(options.data ?? []).map((group) => ({
                value: group.bossId,
                label: `${group.bossName} · ${{ EASY: '이지', NORMAL: '노멀', HARD: '하드', CHAOS: '카오스', EXTREME: '익스트림' }[group.difficulty]}`,
              })),
            ]}
            onChange={selectBoss}
          />
        </div>
        <div className={`${fields} col-span-4 min-w-0 lg:col-span-1`}>
          파티 인원
          <GlassSelect
            variant="field"
            label={`파티 인원 ${value.key}`}
            disabled={!value.group}
            value={value.partySize}
            options={Array.from({ length: value.group?.maxPartySize ?? 1 }, (_, i) => ({
              value: i + 1,
              label: `${i + 1}명`,
            }))}
            onChange={(partySize) => set({ partySize })}
          />
        </div>
      </div>
      {options.isError && (
        <p role="alert" className="mt-3 text-[var(--dash-danger)]">
          보스 목록을 불러오지 못했습니다.{' '}
          <button type="button" onClick={() => void options.refetch()}>
            다시 시도
          </button>
        </p>
      )}
      {value.characterId && options.data?.length === 0 && (
        <p className="mt-4 text-[13px] text-[var(--dash-muted)]">
          이 기간의 실제 처치 기록이 없습니다.
        </p>
      )}
      <div className="mt-5">
        <h3 className="mb-2 text-[13px] font-bold">획득 보상</h3>
        {value.group ? (
          <RewardPicker
            items={value.group.items}
            selected={Object.keys(value.items).map(Number)}
            onToggle={toggle}
          />
        ) : (
          <span className="text-[13px] text-[var(--dash-muted)]">
            캐릭터와 처치 보스를 선택해 주세요.
          </span>
        )}
        <p className="mt-3 text-[13px] font-bold text-[var(--dash-meso)]">
          결정 금액{' '}
          {crystalSelected
            ? `${Math.floor((value.group?.crystalPrice ?? 0) / value.partySize).toLocaleString('ko-KR')} 메소`
            : '—'}
        </p>
        {value.group?.items
          .filter(
            (item) =>
              value.items[item.id] && (item.defaultQuantity > 1 || item.detailOptions.length > 0)
          )
          .map((item) => (
            <div key={item.id} className="mt-3 flex flex-wrap items-center gap-3">
              <span className="text-[13px]">{item.itemName}</span>
              <label className="text-[12px]">
                수량{' '}
                <input
                  aria-label={`${value.key} ${item.itemName} 수량`}
                  className="h-[38px] w-20 rounded-lg border border-[var(--dash-border)] bg-[var(--dash-card)] px-2"
                  type="number"
                  min="1"
                  max={item.defaultQuantity}
                  value={value.items[item.id].quantity}
                  onChange={(e) =>
                    set({
                      items: {
                        ...value.items,
                        [item.id]: { ...value.items[item.id], quantity: Number(e.target.value) },
                      },
                    })
                  }
                />
              </label>
              {!!item.detailOptions.length && (
                <GlassSelect
                  label={`${value.key} ${item.itemName} 상세 보상`}
                  size="sm"
                  value={value.items[item.id].detailItem}
                  options={[
                    { value: null, label: '상세 보상 선택' },
                    ...item.detailOptions.map((value) => ({ value, label: value })),
                  ]}
                  onChange={(detailItem) =>
                    set({
                      items: { ...value.items, [item.id]: { ...value.items[item.id], detailItem } },
                    })
                  }
                />
              )}
            </div>
          ))}
      </div>
    </fieldset>
  )
}
export default function AdminRewardNewPage() {
  const [drafts, setDrafts] = useState<Draft[]>([newDraft(1)])
  const [nextKey, setNextKey] = useState(2)
  const [validation, setValidation] = useState<string | null>(null)
  const save = useSaveRewards(),
    navigate = useNavigate(),
    guard = useUnsavedChanges()
  const count = drafts.reduce((sum, draft) => sum + Object.keys(draft.items).length, 0)
  const setDirty = guard.setDirty
  const dirty = drafts.some((draft) => draft.characterId !== null)
  useEffect(() => {
    setDirty(dirty)
    return () => setDirty(false)
  }, [dirty, setDirty])
  const submit = () => {
    const ready = drafts.filter((draft) => Object.keys(draft.items).length > 0)
    if (!ready.length) {
      setValidation('획득 보상을 선택해 주세요.')
      return
    }
    if (
      new Set(
        ready.map((draft) =>
          groupKey({
            characterId: draft.characterId!,
            bossId: draft.bossId!,
            periodStart: draft.periodStart,
          })
        )
      ).size !== ready.length
    ) {
      setValidation('같은 캐릭터·보스·기간의 보상은 한 항목에서 선택해 주세요.')
      return
    }
    const batch: RewardBatch = {
      changes: ready.flatMap((draft) =>
        Object.entries(draft.items).map(([dropItemId, item]) => ({
          target: {
            characterId: draft.characterId!,
            bossId: draft.bossId!,
            periodStart: draft.periodStart,
            periodVersion: draft.group!.periodVersion,
            dropItemId: Number(dropItemId),
            ...item,
          },
        }))
      ),
      partySizes: ready
        .filter((draft) => draft.partySize !== draft.group?.partySize)
        .map((draft) => ({
          characterId: draft.characterId!,
          bossId: draft.bossId!,
          periodStart: draft.periodStart,
          periodVersion: draft.group!.periodVersion,
          partySize: draft.partySize,
        })),
    }
    save.mutate(batch, {
      onSuccess: () => {
        guard.setDirty(false)
        setDrafts([])
        navigate('/admin')
      },
    })
  }
  return (
    <div className="flex flex-col gap-7">
      <Link to="/admin" className="text-[13px] text-[var(--dash-accent)]">
        ‹ 보스 획득 아이템 관리
      </Link>
      <h1 className="text-[30px] font-bold">획득 아이템 추가</h1>
      {(validation || save.isError) && (
        <p role="alert" className="text-[var(--dash-danger)]">
          {validation ?? adminError(save.error)}
        </p>
      )}
      {drafts.map((draft) => (
        <RewardCard
          key={draft.key}
          value={draft}
          disabled={save.isPending}
          onChange={(next) => {
            setValidation(null)
            setDrafts((previous) => previous.map((item) => (item.key === next.key ? next : item)))
          }}
          onRemove={() =>
            setDrafts((previous) => previous.filter((item) => item.key !== draft.key))
          }
        />
      ))}
      <div className="flex flex-wrap justify-between gap-3">
        <button
          className={`${adminButton} bg-[var(--dash-selected)]`}
          disabled={save.isPending}
          onClick={() => {
            setDrafts((previous) => [...previous, newDraft(nextKey)])
            setNextKey(nextKey + 1)
          }}
        >
          ＋ 캐릭터·보스 추가
        </button>
        <div className="flex gap-3">
          <Link to="/admin" className={adminButton}>
            취소
          </Link>
          <button className={primaryButton} disabled={save.isPending || !count} onClick={submit}>
            {save.isPending ? '저장 중…' : `${count}개 보상 저장`}
          </button>
        </div>
      </div>
    </div>
  )
}
