import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { setupServer } from 'msw/node'
import { schedulerHandlers } from './scheduler'

const server = setupServer(...schedulerHandlers)
const base = 'http://localhost/api/v1/scheduler/1'
beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => { server.resetHandlers(); vi.useRealTimers() })
afterAll(() => server.close())

async function policy(week: string, month = '2026-10-01') {
  return (await (await fetch(`${base}/boss?weeklyDate=${week}&monthlyDate=${month}`)).json()).data
}

describe('클리어 전환 목 API 계약', () => {
  it('고정 전환 경계 이전의 주간 목록과 월간 목록을 보존한다', async () => {
    const past = await policy('2026-10-01')
    expect(past.weeklyClearMode).toBe(false)
    expect(past.monthlyClearMode).toBe(false)
    expect(past.weeklyBosses.length).toBeGreaterThan(0)
    expect(past.weeklyCustomizable).toBe(false)
  })

  it('전환 이후 주간 7개와 시즌 힐데를 별도로 반환한다', async () => {
    const current = await policy('2026-12-17', '2026-12-01')
    expect(current.weeklyClearMode).toBe(true)
    expect(current.monthlyClearMode).toBe(true)
    expect(current.weeklyBosses).toHaveLength(7)
    expect(current.seasonBosses[0].acquiredCrystalMeso).toBe(450_000_000)
  })

  it('수동 추가 API를 제공하지 않는다', async () => {
    const response = await fetch(`${base}/boss/selection`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ periodStart: '2026-10-08', resetPeriod: 'WEEKLY', bossIds: [5] }),
    })
    expect(response.status).toBe(404)
  })
})
