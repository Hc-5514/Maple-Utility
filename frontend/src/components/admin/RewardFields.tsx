import { useState } from 'react'
import client from '../../api/client'
import type { ApiResponse } from '../../types'
import PeriodInput from './PeriodInput'
import GlassSelect from '../common/GlassSelect'
import type { RewardGroup, RewardRow } from './api'
import { useRewardOptions } from './api'
import type { ResetPeriod } from '../../types'
export const inputClass =
  'h-[38px] w-full rounded-[10px] border border-[var(--dash-border)] bg-[var(--dash-card)] px-2 text-[13px] text-[var(--dash-text)] outline-none focus:border-[var(--dash-accent)]'
export function RewardRowFields({
  row,
  characters,
  onChange,
  onMoving,
  disabled = false,
}: {
  row: RewardRow
  characters: { id: number; characterName: string }[]
  onChange: (next: RewardRow, targetPartySize?: number) => void
  onMoving: (id: number, moving: boolean) => void
  disabled?: boolean
}) {
  const [moving, setMoving] = useState(false)
  const [moveError, setMoveError] = useState<string | null>(null)
  const reset: ResetPeriod =
    row.periodStart.endsWith('-01') && !row.periodEnd.endsWith('-07') ? 'MONTHLY' : 'WEEKLY'
  const options = useRewardOptions(row.characterId, row.periodStart, reset)
  const selected = options.data?.find((group) => group.bossId === row.bossId)
  const move = async (characterId: number, requestedDate: string) => {
    if (disabled || moving) return
    setMoving(true)
    onMoving(row.id, true)
    setMoveError(null)
    const date = new Date(`${requestedDate}T12:00:00`)
    if (reset === 'MONTHLY') date.setDate(1)
    else date.setDate(date.getDate() - ((date.getDay() + 3) % 7))
    const periodStart = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
    try {
      const groups = (
        await client.get<ApiResponse<RewardGroup[]>>('/admin/boss-rewards/options', {
          params: { characterId, periodStart, resetPeriod: reset },
        })
      ).data.data
      const group = groups.find((candidate) => candidate.bossId === row.bossId)
      const item = group?.items.find(
        (candidate) => candidate.id === row.dropItemId && !candidate.acquired
      )
      if (!group || !item) {
        setMoveError(
          '선택한 캐릭터·기간에 같은 보스의 처치 기록 또는 같은 미등록 보상이 없습니다. 원래 기록을 유지합니다. 보스·보상을 직접 변경한 뒤 다시 이동해 주세요.'
        )
        return
      }
      if (
        (row.detailItem !== null && !item.detailOptions.includes(row.detailItem)) ||
        (item.itemKind === 'MESO_POUCH' && row.quantity > item.defaultQuantity)
      ) {
        setMoveError(
          '대상 기간에서 현재 수량 또는 상세 보상을 사용할 수 없습니다. 값을 직접 변경한 뒤 다시 이동해 주세요.'
        )
        return
      }
      onChange(
        {
          ...row,
          ...group,
          characterId,
          characterName:
            characters.find((c) => c.id === characterId)?.characterName ?? row.characterName,
          dropItemId: item.id,
          itemName: item.itemName,
          itemKind: item.itemKind,
          quantity: row.quantity,
          detailItem: row.detailItem,
        },
        group.partySize
      )
    } catch {
      setMoveError('이동할 대상의 정보를 불러오지 못했습니다.')
    } finally {
      setMoving(false)
      onMoving(row.id, false)
    }
  }
  const select = (
    label: string,
    value: number,
    values: { value: number; label: string }[],
    change: (v: number) => void
  ) => (
    <GlassSelect
      disabled={disabled || moving}
      variant="cell"
      label={`${row.id} ${label}`}
      value={value}
      options={values}
      onChange={change}
    />
  )
  const applyGroup = (bossId: number) => {
    if (disabled || moving) return
    const group = options.data?.find((item) => item.bossId === bossId)
    if (!group) return
    const item =
      group.items.find((item) => item.itemKind === row.itemKind && !item.acquired) ??
      group.items.find((item) => !item.acquired)
    if (!item) return
    onChange(
      {
        ...row,
        ...group,
        dropItemId: item.id,
        itemName: item.itemName,
        itemKind: item.itemKind,
        detailItem: null,
        quantity: item.defaultQuantity,
      },
      group.partySize
    )
  }
  return (
    <>
      {' '}
      {[
        <div key="period">
          <PeriodInput
            compact
            disabled={disabled || moving}
            label={`${row.id} 획득 기간`}
            start={row.periodStart}
            end={row.periodEnd}
            onChange={(date) => void move(row.characterId, date)}
          />
          {moving && <span role="status">대상 확인 중…</span>}
          {moveError && (
            <p role="alert" className="text-[var(--dash-danger)] whitespace-normal">
              {moveError}
            </p>
          )}
        </div>,
        select(
          '캐릭터',
          row.characterId,
          characters.map((c) => ({ value: c.id, label: c.characterName })),
          (characterId) => void move(characterId, row.periodStart)
        ),
        select(
          '보스',
          row.bossId,
          options.data?.map((g) => ({ value: g.bossId, label: g.bossName })) ?? [
            { value: row.bossId, label: row.bossName },
          ],
          applyGroup
        ),
        <GlassSelect
          key="difficulty"
          disabled={disabled || moving}
          variant="cell"
          label={`${row.id} 난이도`}
          value={row.bossId}
          options={
            options.data
              ?.filter((g) => g.bossName === row.bossName)
              .map((g) => ({
                value: g.bossId,
                label: {
                  EASY: '이지',
                  NORMAL: '노멀',
                  HARD: '하드',
                  CHAOS: '카오스',
                  EXTREME: '익스트림',
                }[g.difficulty],
              })) ?? [{ value: row.bossId, label: row.difficulty }]
          }
          onChange={applyGroup}
        />,
        <div key="item" className="flex flex-col gap-1 py-1">
          {select(
            '아이템',
            row.dropItemId,
            selected?.items.map((i) => ({ value: i.id, label: i.itemName })) ?? [
              { value: row.dropItemId, label: row.itemName },
            ],
            (dropItemId) => {
              const item = selected?.items.find((i) => i.id === dropItemId)
              if (item)
                onChange({
                  ...row,
                  dropItemId,
                  itemName: item.itemName,
                  itemKind: item.itemKind,
                  quantity: item.defaultQuantity,
                  detailItem: null,
                })
            }
          )}
          {!!selected?.items.find((i) => i.id === row.dropItemId)?.detailOptions.length && (
            <GlassSelect
              disabled={disabled || moving}
              variant="cell"
              label={`${row.id} 상세 보상`}
              value={row.detailItem}
              options={[
                { value: null, label: '상세 보상 선택' },
                ...(selected.items.find((i) => i.id === row.dropItemId)?.detailOptions ?? []).map(
                  (value) => ({ value, label: value })
                ),
              ]}
              onChange={(detailItem) => onChange({ ...row, detailItem })}
            />
          )}
        </div>,
        <input
          key="quantity"
          disabled={disabled || moving}
          aria-label={`${row.id} 수량`}
          className={inputClass}
          type="number"
          min="1"
          max={selected?.items.find((i) => i.id === row.dropItemId)?.defaultQuantity ?? undefined}
          value={row.quantity}
          onChange={(e) => onChange({ ...row, quantity: Number(e.target.value) })}
        />,
        select(
          '파티 인원',
          row.partySize,
          Array.from({ length: row.maxPartySize }, (_, index) => ({
            value: index + 1,
            label: `${index + 1}명`,
          })),
          (partySize) => onChange({ ...row, partySize })
        ),
        <span key="meso" className="block pl-2 text-[var(--dash-meso)]">
          {row.itemKind === 'CRYSTAL'
            ? Math.floor(row.crystalPrice / row.partySize).toLocaleString('ko-KR')
            : '—'}
        </span>,
      ].map((field, index) => (
        <td key={index} className="py-1 pr-2">
          {field}
        </td>
      ))}{' '}
    </>
  )
}
