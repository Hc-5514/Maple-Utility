import { useEffect, useState } from 'react'
import { Link, Navigate, Outlet } from 'react-router-dom'
import { isAxiosError } from 'axios'
import { useAuthStore } from '../stores/authStore'
import { useUnsavedChanges } from '../router/UnsavedChangesGuard'
import { useAcquisitionWidths } from '../components/common/useAcquisitionWidths'
import Pagination from '../components/common/Pagination'
import StatsDifficultyBadge from '../components/stats/StatsDifficultyBadge'
import { RewardRowFields } from '../components/admin/RewardFields'
import {
  groupKey,
  useRewardCharacters,
  useRewardRows,
  useSaveRewards,
  type RewardBatch,
  type RewardRow,
} from '../components/admin/api'
export const adminButton =
  'flex h-[38px] items-center justify-center rounded-[10px] px-5 text-[13px] font-bold disabled:opacity-50'
export const primaryButton = `${adminButton} bg-[var(--dash-accent)] text-[var(--dash-button-text)]`
export const cardClass =
  'rounded-2xl border border-[var(--dash-border)] bg-[var(--dash-card)] shadow-[var(--dash-card-shadow)]'
export function adminError(error: unknown) {
  if (isAxiosError(error) && error.response?.status === 409)
    return '기록이 변경되었습니다. 입력 내용을 확인하고 취소 후 다시 불러와 주세요.'
  if (isAxiosError(error) && error.response?.status === 403)
    return '관리 권한이 변경되었습니다. 계정과 즐겨찾기를 확인해 주세요.'
  return '저장하지 못했습니다. 입력 내용과 처치 기록을 확인해 주세요.'
}
export function AdminLayout() {
  const user = useAuthStore((state) => state.user)
  if (!user?.isAdmin) return <Navigate to="/settings" replace />
  return <Outlet />
}
export default function AdminPage() {
  const [movingRows, setMovingRows] = useState<number[]>([])
  const [page, setPage] = useState(0)
  const query = useRewardRows(page)
  const characters = useRewardCharacters()
  const save = useSaveRewards()
  const [draft, setDraft] = useState<RewardRow[] | null>(null)
  const [initialParties, setInitialParties] = useState<Record<string, number>>({})
  const [baseline, setBaseline] = useState<RewardRow[]>([])
  const [deleted, setDeleted] = useState<number[]>([])
  const guard = useUnsavedChanges()
  const setDirty = guard.setDirty
  const widths = useAcquisitionWidths()
  const rows = draft ?? query.data?.content ?? []
  const dirty =
    draft !== null && (deleted.length > 0 || JSON.stringify(draft) !== JSON.stringify(baseline))
  useEffect(() => {
    setDirty(dirty)
    return () => setDirty(false)
  }, [dirty, setDirty])
  const cancel = () => {
    setDraft(null)
    setDeleted([])
    save.reset()
  }
  const update = (next: RewardRow, targetPartySize?: number) => {
    if (save.isPending) return
    if (targetPartySize !== undefined)
      setInitialParties((previous) => ({ ...previous, [groupKey(next)]: targetPartySize }))
    setDraft(
      (previous) =>
        previous?.map((row) =>
          groupKey(row) === groupKey(next)
            ? { ...(row.id === next.id ? next : row), partySize: next.partySize }
            : row.id === next.id
              ? next
              : row
        ) ?? null
    )
  }
  const submit = () => {
    if (save.isPending || movingRows.length > 0) return
    const changed = rows.filter(
      (row) =>
        deleted.includes(row.id) ||
        JSON.stringify(row) !== JSON.stringify(baseline.find((original) => original.id === row.id))
    )
    const batch: RewardBatch = {
      changes: changed.map((row) => ({
        id: row.id,
        version: row.version,
        originalPeriodVersion: baseline.find((old) => old.id === row.id)?.periodVersion,
        ...(deleted.includes(row.id)
          ? {}
          : {
              target: {
                characterId: row.characterId,
                bossId: row.bossId,
                periodStart: row.periodStart,
                periodVersion: row.periodVersion,
                dropItemId: row.dropItemId,
                quantity: row.quantity,
                detailItem: row.detailItem,
              },
            }),
      })),
      partySizes: Array.from(
        new Map(
          changed
            .filter(
              (row) =>
                !deleted.includes(row.id) &&
                initialParties[groupKey(row)] !== undefined &&
                initialParties[groupKey(row)] !== row.partySize
            )
            .map((row) => [
              groupKey(row),
              {
                characterId: row.characterId,
                bossId: row.bossId,
                periodStart: row.periodStart,
                periodVersion: row.periodVersion,
                partySize: row.partySize,
              },
            ])
        ).values()
      ),
    }
    save.mutate(batch, { onSuccess: cancel })
  }
  return (
    <div className="flex flex-col gap-7">
      <h1 className="text-[30px] font-bold">보스 획득 아이템 관리</h1>
      {save.isError && (
        <p role="alert" className="text-[var(--dash-danger)]">
          {adminError(save.error)}
        </p>
      )}
      <section className={cardClass}>
        <div className="flex min-h-[70px] flex-wrap items-center justify-between gap-3 px-6 py-3">
          <span className="text-[13px] text-[var(--dash-muted)]">
            {draft ? `삭제 예정 ${deleted.length}개` : `총 ${query.data?.totalElements ?? 0}개`}
          </span>
          <div className="flex gap-3">
            {draft ? (
              <>
                <button className={adminButton} disabled={save.isPending} onClick={cancel}>
                  취소
                </button>
                <button
                  className={primaryButton}
                  disabled={!dirty || save.isPending || movingRows.length > 0}
                  onClick={submit}
                >
                  {save.isPending ? '저장 중…' : '저장'}
                </button>
              </>
            ) : (
              <>
                <button
                  className={`${adminButton} bg-[var(--dash-selected)]`}
                  disabled={!rows.length}
                  onClick={() => {
                    setInitialParties(
                      Object.fromEntries(rows.map((row) => [groupKey(row), row.partySize]))
                    )
                    setBaseline(structuredClone(rows))
                    setDraft(structuredClone(rows))
                  }}
                >
                  아이템 수정
                </button>
                <Link className={primaryButton} to="/admin/boss-rewards/new">
                  아이템 추가
                </Link>
              </>
            )}
          </div>
        </div>
        {query.isLoading ? (
          <p role="status" className="p-8">
            불러오는 중…
          </p>
        ) : query.isError ? (
          <p role="alert" className="p-8">
            획득 기록을 불러오지 못했습니다.{' '}
            <button onClick={() => void query.refetch()}>다시 시도</button>
          </p>
        ) : (
          <div className="overflow-x-auto pb-2">
            <table
              style={{ width: widths.reduce((sum, width) => sum + width, 0) + (draft ? 64 : 0) }}
              className="table-fixed border-collapse text-left text-[13px]"
            >
              <colgroup>
                {draft && <col style={{ width: 64 }} />}
                {widths.map((width, i) => (
                  <col key={i} style={{ width }} />
                ))}
              </colgroup>
              <thead className="h-11 bg-[var(--dash-track)] text-[12px] text-[var(--dash-muted)]">
                <tr>
                  {draft && <th aria-label="삭제 또는 복원" />}
                  {[
                    '획득 기간',
                    '캐릭터',
                    '보스',
                    '난이도',
                    '획득 아이템',
                    '수량',
                    '파티 인원',
                    '결정석 분배액',
                  ].map((label) => (
                    <th key={label} className="px-2 font-normal">
                      {label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr
                    key={row.id}
                    className={`h-[62px] border-b border-[var(--dash-border)] ${deleted.includes(row.id) ? 'bg-[var(--dash-danger)]/8' : ''}`}
                  >
                    {draft && (
                      <td className="pl-2">
                        <button
                          disabled={save.isPending}
                          aria-label={`${row.characterName} ${row.itemName} ${deleted.includes(row.id) ? '복원' : '삭제'}`}
                          className={`flex h-[38px] w-[50px] items-center justify-center rounded-lg text-[13px] font-bold ${deleted.includes(row.id) ? 'bg-[var(--dash-selected)]' : 'bg-[var(--dash-danger)]/10 text-[var(--dash-danger)]'}`}
                          onClick={() =>
                            setDeleted((previous) =>
                              previous.includes(row.id)
                                ? previous.filter((id) => id !== row.id)
                                : [...previous, row.id]
                            )
                          }
                        >
                          {deleted.includes(row.id) ? '복원' : '삭제'}
                        </button>
                      </td>
                    )}
                    {draft && !deleted.includes(row.id) ? (
                      <RewardRowFields
                        disabled={save.isPending}
                        row={row}
                        characters={characters.data ?? []}
                        onChange={update}
                        onMoving={(id, moving) =>
                          setMovingRows((previous) =>
                            moving
                              ? [...previous.filter((value) => value !== id), id]
                              : previous.filter((value) => value !== id)
                          )
                        }
                      />
                    ) : (
                      [
                        <span className="whitespace-nowrap">
                          {row.periodStart} ~ {row.periodEnd}
                        </span>,
                        row.characterName,
                        row.bossName,
                        <StatsDifficultyBadge difficulty={row.difficulty} />,
                        row.detailItem ? `${row.itemName} (${row.detailItem})` : row.itemName,
                        row.quantity,
                        `${row.partySize}명`,
                        <span className="text-[var(--dash-meso)]">
                          {row.mesoAmount?.toLocaleString('ko-KR') ?? '—'}
                        </span>,
                      ].map((value, i) => (
                        <td key={i} className="pl-2 pr-10 whitespace-nowrap">
                          {value}
                        </td>
                      ))
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
            {!rows.length && (
              <p className="p-10 text-center text-[var(--dash-muted)]">획득 기록이 없습니다.</p>
            )}
          </div>
        )}
        {!draft && !!query.data?.totalPages && (
          <Pagination
            label="관리자 획득 기록 페이지"
            page={page}
            totalPages={query.data.totalPages}
            onPageChange={setPage}
          />
        )}
      </section>
    </div>
  )
}
