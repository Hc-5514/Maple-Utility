import { http, HttpResponse } from 'msw'
import type { RewardBatch, RewardGroup, RewardRow } from '../../components/admin/api'
const preview = import.meta.env.VITE_ADMIN_PREVIEW === 'true'
const characters = [
  { id: 1, characterName: '단풍빛' },
  { id: 2, characterName: '별빛' },
]
const catalog = [
  {
    id: 100,
    itemName: '강렬한 힘의 결정',
    itemKind: 'CRYSTAL' as const,
    defaultQuantity: 1,
    detailOptions: [],
  },
  {
    id: 101,
    itemName: '황홀한 환상의 단편',
    itemKind: 'FIXED' as const,
    defaultQuantity: 18,
    detailOptions: [],
  },
  {
    id: 102,
    itemName: '흉성로이드',
    itemKind: 'RANDOM' as const,
    defaultQuantity: 1,
    detailOptions: [],
  },
  {
    id: 103,
    itemName: '환상의 에테르넬 방어구 상자',
    itemKind: 'RANDOM' as const,
    defaultQuantity: 1,
    detailOptions: [],
  },
  {
    id: 104,
    itemName: '황홀한 악몽',
    itemKind: 'LUCKY' as const,
    defaultQuantity: 1,
    detailOptions: [],
  },
  {
    id: 105,
    itemName: '혼돈의 칠흑 장신구 상자',
    itemKind: 'RANDOM' as const,
    defaultQuantity: 1,
    detailOptions: ['거대한 공포', '저주받은 마도서 선택 상자'],
  },
  {
    id: 106,
    itemName: '신념의 연마석',
    itemKind: 'FIXED' as const,
    defaultQuantity: 1,
    detailOptions: [],
  },
  {
    id: 107,
    itemName: '생명의 보스 반지 상자',
    itemKind: 'RANDOM' as const,
    defaultQuantity: 1,
    detailOptions: ['리스트레인트 링 Lv4', '기타'],
  },
]
let rows: RewardRow[] = [
  {
    id: 1,
    version: '2026-12-24T10:00:00',
    characterId: 1,
    characterName: '단풍빛',
    bossId: 10,
    bossName: '더스크',
    difficulty: 'CHAOS',
    periodStart: '2026-12-24',
    periodEnd: '2026-12-30',
    dropItemId: 100,
    itemName: '강렬한 힘의 결정',
    detailItem: null,
    quantity: 1,
    itemKind: 'CRYSTAL',
    mesoAmount: 166666666,
    partySize: 3,
    maxPartySize: 6,
    crystalPrice: 500000000,
    periodVersion: '2026-12-24T10:00:00',
  },
  {
    id: 2,
    version: '2026-12-24T10:00:00',
    characterId: 1,
    characterName: '단풍빛',
    bossId: 10,
    bossName: '더스크',
    difficulty: 'CHAOS',
    periodStart: '2026-12-24',
    periodEnd: '2026-12-30',
    dropItemId: 105,
    itemName: '혼돈의 칠흑 장신구 상자',
    detailItem: '거대한 공포',
    quantity: 1,
    itemKind: 'RANDOM',
    mesoAmount: null,
    partySize: 3,
    maxPartySize: 6,
    crystalPrice: 500000000,
    periodVersion: '2026-12-24T10:00:00',
  },
]
const ok = <T>(data: T) => HttpResponse.json({ success: true, data })
function endDate(start: string, monthly: boolean) {
  const date = new Date(`${start}T12:00:00`)
  if (monthly) {
    date.setMonth(date.getMonth() + 1, 0)
  } else date.setDate(date.getDate() + 6)
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}
function groups(characterId: number, start: string, monthly: boolean): RewardGroup[] {
  return [
    {
      bossId: 10,
      bossName: '더스크',
      difficulty: 'CHAOS',
      periodStart: start,
      periodEnd: endDate(start, monthly),
      partySize: 3,
      maxPartySize: 6,
      crystalPrice: 500000000,
      periodVersion:
        rows.find((row) => row.characterId === characterId && row.periodStart === start)
          ?.periodVersion ?? null,
      items: catalog.map((item) => ({
        ...item,
        acquired: rows.some(
          (row) =>
            row.characterId === characterId &&
            row.periodStart === start &&
            row.bossId === 10 &&
            row.dropItemId === item.id
        ),
      })),
    },
    {
      bossId: 11,
      bossName: '찬란한 흉성',
      difficulty: 'HARD',
      periodStart: start,
      periodEnd: endDate(start, monthly),
      partySize: 3,
      maxPartySize: 6,
      crystalPrice: 600000000,
      periodVersion: null,
      items: catalog.map((item) => ({ ...item, acquired: false })),
    },
  ]
}
export const adminHandlers = [
  http.get('*/api/v1/boss/acquisition-column-labels', () =>
    ok({
      bossNames: ['선택받은 세렌', '감시자 칼로스', '찬란한 흉성'],
      rewardLabels: [
        ...catalog.map((item) => item.itemName),
        '힐데의 찬란한 칠흑 장신구 상자 (미트라의 분노 선택 상자)',
      ],
    })
  ),
  http.get('*/api/v1/admin/boss-rewards/characters', () =>
    preview ? ok(characters) : new HttpResponse(null, { status: 403 })
  ),
  http.get('*/api/v1/admin/boss-rewards/options', ({ request }) => {
    if (!preview) return new HttpResponse(null, { status: 403 })
    const q = new URL(request.url).searchParams
    return ok(
      groups(
        Number(q.get('characterId')),
        q.get('periodStart')!,
        q.get('resetPeriod') === 'MONTHLY'
      )
    )
  }),
  http.get('*/api/v1/admin/boss-rewards', ({ request }) => {
    if (!preview) return new HttpResponse(null, { status: 403 })
    const q = new URL(request.url).searchParams,
      page = Number(q.get('page') ?? 0),
      size = 10
    return ok({
      content: rows.slice(page * size, (page + 1) * size),
      totalElements: rows.length,
      totalPages: Math.ceil(rows.length / size),
      page,
      size,
    })
  }),
  http.post('*/api/v1/admin/boss-rewards/batch', async ({ request }) => {
    if (!preview) return new HttpResponse(null, { status: 403 })
    const batch = (await request.json()) as RewardBatch
    const next = structuredClone(rows),
      stamp = new Date().toISOString(),
      removed = new Set<number>()
    for (const change of batch.changes) {
      if (change.id && !next.some((row) => row.id === change.id && row.version === change.version))
        return new HttpResponse(null, { status: 409 })
      if (!change.target) {
        removed.add(change.id!)
        continue
      }
      const target = change.target,
        item = catalog.find((item) => item.id === target.dropItemId),
        character = characters.find((c) => c.id === target.characterId)
      if (!item || !character || target.quantity < 1) return new HttpResponse(null, { status: 400 })
      const group = groups(
        target.characterId,
        target.periodStart,
        target.periodStart.endsWith('-01')
      ).find((g) => g.bossId === target.bossId)!
      const row: RewardRow = {
        ...target,
        ...item,
        id: change.id ?? Math.max(0, ...next.map((row) => row.id)) + 1,
        version: stamp,
        characterName: character.characterName,
        bossName: group.bossName,
        difficulty: group.difficulty,
        periodEnd: group.periodEnd,
        partySize: group.partySize,
        maxPartySize: group.maxPartySize,
        crystalPrice: group.crystalPrice,
        mesoAmount:
          item.itemKind === 'CRYSTAL' ? Math.floor(group.crystalPrice / group.partySize) : null,
        periodVersion: stamp,
      }
      const index = next.findIndex((row) => row.id === change.id)
      if (index >= 0) next[index] = row
      else next.push(row)
    }
    rows = next
      .filter((row) => !removed.has(row.id))
      .map((row) => {
        const party = batch.partySizes.find(
          (p) =>
            p.characterId === row.characterId &&
            p.bossId === row.bossId &&
            p.periodStart === row.periodStart
        )
        return party
          ? {
              ...row,
              partySize: party.partySize,
              mesoAmount:
                row.itemKind === 'CRYSTAL' ? Math.floor(row.crystalPrice / party.partySize) : null,
              periodVersion: stamp,
            }
          : row
      })
    return new HttpResponse(null, { status: 204 })
  }),
]
