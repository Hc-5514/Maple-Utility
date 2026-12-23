import { http, HttpResponse } from 'msw'
import {
  getPreviewPeriod, seasonBosses, seasonWeek, previewBossRecords, previewCharacter, previewCharacters, previewDate, previewWeekStart,
} from '../fixtures/nexonPreview'

const syncedAt = `${previewDate}T00:00:00+09:00`
const bossLimits = { WEEKLY: 12, MONTHLY: 1 } as const

function dailyRecords(characterId: number) {
  return (previewCharacter(characterId)?.daily ?? []).map((item, index) => ({
    id: characterId * 100 + index,
    characterId,
    recordDate: previewDate,
    contentName: item.contentName,
    completedCount: item.nowCount,
    totalCount: Math.max(1, item.maxCount),
    syncedAt,
  }))
}

function weeklyRecords(characterId: number) {
  return (previewCharacter(characterId)?.weekly ?? []).map((item, index) => ({
    id: characterId * 100 + index,
    characterId,
    weekStartDate: previewWeekStart,
    contentName: item.contentName,
    isCompleted: item.questState === '1' || (item.maxCount > 0 && item.nowCount >= item.maxCount),
    score: item.contentName.includes('지하 수로') ? item.nowCount : null,
    syncedAt,
  }))
}

export const schedulerHandlers = [
  http.post('*/api/v1/scheduler/sync', () => HttpResponse.json({
    success: true,
    data: {
      id: 2, jobType: 'SCHEDULER', status: 'COMPLETED', totalCount: 2,
      completedCount: 2, skippedCount: 0, failedCount: 0, errorMessage: null, startedAt: syncedAt, completedAt: syncedAt,
    },
  })),

  http.get('*/api/v1/scheduler/sync-jobs/:jobId', () => HttpResponse.json({
    success: true,
    data: {
      id: 2, jobType: 'SCHEDULER', status: 'COMPLETED', totalCount: 2,
      completedCount: 2, skippedCount: 0, failedCount: 0, errorMessage: null, startedAt: syncedAt, completedAt: syncedAt,
    },
  })),

  http.get('*/api/v1/scheduler/:characterId/daily', ({ params }) => HttpResponse.json({
    success: true, data: dailyRecords(Number(params.characterId)),
  })),

  http.get('*/api/v1/scheduler/:characterId/weekly', ({ params }) => HttpResponse.json({
    success: true, data: weeklyRecords(Number(params.characterId)),
  })),

  // 실처치 전환 이후 수동 등록 및 선택 API 미제공
  http.all('*/api/v1/scheduler/:characterId/boss/*', () => new HttpResponse(null, { status: 404 })),

  http.get('*/api/v1/scheduler/:characterId/boss', ({ params, request }) => {
    const characterId = Number(params.characterId)
    const searchParams = new URL(request.url).searchParams
    const weeklyDate = searchParams.get('weeklyDate') ?? searchParams.get('date') ?? previewDate
    const monthlyDate = searchParams.get('monthlyDate') ?? searchParams.get('date') ?? previewDate
    const demo = characterId === 1 && weeklyDate === seasonWeek
    const records = previewBossRecords(characterId)
    const weekly = records.filter((record) => record.resetPeriod === 'WEEKLY')
    const pouch = getPreviewPeriod(characterId, seasonBosses[1].id, seasonWeek)?.items[0]
    const { dropItems, ...hard } = seasonBosses[1]
    return HttpResponse.json({ success: true, data: {
      weeklyBosses: demo ? weekly.filter((record) => record.isCompleted).slice(0, 7)
        : weeklyDate === previewWeekStart ? weekly : [],
      monthlyBosses: monthlyDate.startsWith(previewDate.slice(0, 7))
        ? records.filter((record) => record.resetPeriod === 'MONTHLY') : [],
      weeklyCustomizable: false, monthlyCustomizable: false,
      weeklyClearMode: weeklyDate >= '2026-12-10', monthlyClearMode: monthlyDate >= '2026-12-01',
      seasonCandidates: demo ? seasonBosses : [],
      seasonBosses: demo ? [{
        ...hard, characterId, bossId: dropItems[0].bossId, recordDate: weeklyDate,
        isCompleted: true, syncedAt, acquiredCrystalMeso: pouch?.acquired ? pouch.mesoAmount : 0,
      }] : [],
    } })
  }),

  http.get('*/api/v1/scheduler/:characterId/guild', ({ params }) => {
    const characterId = Number(params.characterId)
    const guild = previewCharacter(characterId)?.weekly.find((item) => item.contentName.includes('지하 수로'))
    return HttpResponse.json({ success: true, data: guild ? [{
      id: characterId, characterId, recordDate: previewDate,
      contentName: '지하 수로', score: guild.nowCount, syncedAt,
    }] : [] })
  }),

  http.get('*/api/v1/scheduler/summary', ({ request }) => HttpResponse.json({
    success: true,
    data: {
      characters: previewCharacters.map((character) => {
        const date = new URL(request.url).searchParams.get('date')
        const demo = character.id === 1 && date && date >= seasonWeek && date <= '2026-12-23'
        const daily = dailyRecords(character.id)
        const weekly = weeklyRecords(character.id)
        const bosses = previewBossRecords(character.id)
        const weeklyBosses = bosses.filter((boss) => boss.resetPeriod === 'WEEKLY')
        const monthlyBosses = bosses.filter((boss) => boss.resetPeriod === 'MONTHLY')
        return {
          hasRecords: demo || !new URL(request.url).searchParams.get('date') || new URL(request.url).searchParams.get('date') === previewDate,
          characterId: character.id,
          characterName: character.characterName,
          characterLevel: character.characterLevel,
          characterClass: character.characterClass,
          characterImage: character.characterImage,
          worldName: demo ? '챌린저스' : character.worldName,
          seasonBoss: demo ? { completed: 1, total: 1 } : null,
          daily: {
            completed: daily.reduce((sum, record) => sum + Math.min(record.completedCount, record.totalCount), 0),
            total: daily.reduce((sum, record) => sum + record.totalCount, 0),
          },
          weekly: { completed: weekly.filter((record) => record.isCompleted).length, total: weekly.length },
          // Cleared bosses out of the in-game clear limit, independent of registered scheduler entries.
          weeklyBoss: { completed: demo ? 7 : weeklyBosses.filter((boss) => boss.isCompleted).length, total: weeklyBosses.length > 0 ? bossLimits.WEEKLY : 0 },
          monthlyBoss: { completed: monthlyBosses.filter((boss) => boss.isCompleted).length, total: monthlyBosses.length > 0 ? bossLimits.MONTHLY : 0 },
        }
      }),
      syncedAt,
    },
  })),
]
