// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { afterEach, describe, expect, it, vi } from 'vitest'
import client from '../../api/client'
import type { BossPeriod } from '../../types'
import BossContent from './BossContent'

const period: BossPeriod = {
  bossId: 5, characterId: 1, periodStart: '2026-10-08', partySize: 1, maxPartySize: 6,
  crystalPrice: 48_900_000, savedAt: null,
  items: [{
    dropItem: {
      id: 10, bossId: 5, itemName: '강렬한 힘의 결정', itemImage: null,
      itemDescription: null, dropRateTier: 'HIGH', itemKind: 'CRYSTAL', defaultQuantity: 1, detailOptions: [],
    },
    acquired: false, quantity: 1, mesoAmount: 48_900_000, detailItem: null,
  }],
}

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
})

describe('BossContent', () => {
  it('shows monthly bosses for every month the selected week spans', async () => {
    const get = vi.spyOn(client, 'get').mockImplementation(async (url) => {
      if (url.includes('/candidates')) {
        return { data: { success: true, data: url.includes('MONTHLY') ? [
          { id: 30, bossName: '검은 마법사', difficulty: 'EXTREME', bossImage: null, crystalPrice: 1, resetPeriod: 'MONTHLY' },
        ] : [] } } as AxiosResponse
      }
      const july = url.includes('monthlyDate=2026-07-01')
      return { data: { success: true, data: {
        weeklyBosses: [],
        monthlyBosses: july ? [{
          characterId: 1, bossId: 30, bossName: '검은 마법사', difficulty: 'EXTREME',
          resetPeriod: 'MONTHLY', isCompleted: true, syncedAt: null,
        }] : [],
        weeklyCustomizable: true, monthlyCustomizable: true,
      } } } as AxiosResponse
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-13" weekStart="2026-07-30" /></QueryClientProvider>)

    await waitFor(() => {
      expect(get).toHaveBeenCalledWith('/scheduler/1/boss?weeklyDate=2026-07-30&monthlyDate=2026-07-01')
      expect(get).toHaveBeenCalledWith('/scheduler/1/boss?weeklyDate=2026-07-30&monthlyDate=2026-08-01')
    })
    expect(await screen.findByText('7월 1 / 1')).toBeTruthy()
    expect(screen.getByText('8월 0 / 1')).toBeTruthy()
    expect(screen.getByText('7월')).toBeTruthy()
    expect(screen.queryByRole('button', { name: /^보스 월/ })).toBeNull()

    expect(screen.queryByRole('button', { name: '보스 선택' })).toBeNull()
  })

  it('labels a single-month week with its month', async () => {
    vi.spyOn(client, 'get').mockResolvedValue({
      data: { success: true, data: { weeklyBosses: [], monthlyBosses: [], weeklyCustomizable: true, monthlyCustomizable: true } },
    } as AxiosResponse)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-13" weekStart="2026-07-23" /></QueryClientProvider>)

    expect(await screen.findByText('7월 0 / 1')).toBeTruthy()
    expect(screen.getByText('0 / 12')).toBeTruthy()
  })

  it('follows the week chosen in the page header', async () => {
    const get = vi.spyOn(client, 'get').mockResolvedValue({
      data: { success: true, data: { weeklyBosses: [], monthlyBosses: [] } },
    } as AxiosResponse)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const view = (weekStart: string) => <QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-08" weekStart={weekStart} /></QueryClientProvider>
    const { rerender } = render(view('2026-10-08'))
    expect(screen.queryByRole('button', { name: /^보스 주차/ })).toBeNull()

    rerender(view('2026-10-01'))
    await waitFor(() => expect(get).toHaveBeenLastCalledWith(
      '/scheduler/1/boss?weeklyDate=2026-10-01&monthlyDate=2026-10-01',
    ))
  })

  it('writes one period snapshot only after the section save command', async () => {
    vi.spyOn(client, 'get').mockImplementation(async (url) => ({
      data: { success: true, data: url.startsWith('/scheduler/') ? {
        weeklyBosses: [{
          characterId: 1, bossId: 5, bossName: '스우', difficulty: 'HARD',
          resetPeriod: 'WEEKLY', isCompleted: true, syncedAt: null,
        }], monthlyBosses: [],
      } : period },
    } as AxiosResponse))
    const put = vi.spyOn(client, 'put').mockResolvedValue({
      data: { success: true, data: { ...period, savedAt: '2026-10-08T12:00:00' } },
    } as AxiosResponse)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-08" weekStart="2026-10-08" /></QueryClientProvider>)

    fireEvent.click((await screen.findAllByRole('button', { name: /스우/ }))[0])
    fireEvent.click(await screen.findByRole('checkbox', { name: '강렬한 힘의 결정 획득 여부' }))
    expect(put).not.toHaveBeenCalled()
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '저장' }))
    fireEvent.click(screen.getByRole('button', { name: '저장' }))

    await waitFor(() => expect(put).toHaveBeenCalledWith('/boss/5/period', expect.objectContaining({
      characterId: 1,
      periodStart: '2026-10-08',
      items: [expect.objectContaining({ bossDropItemId: 10, acquired: true })],
    })))
  })

  it('restores the modal edits on cancel before the section save', async () => {
    vi.spyOn(client, 'get').mockImplementation(async (url) => ({
      data: { success: true, data: url.startsWith('/scheduler/') ? {
        weeklyBosses: [{
          characterId: 1, bossId: 5, bossName: '스우', difficulty: 'HARD',
          resetPeriod: 'WEEKLY', isCompleted: true, syncedAt: null,
        }], monthlyBosses: [],
      } : period },
    } as AxiosResponse))
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-08" weekStart="2026-10-08" /></QueryClientProvider>)

    fireEvent.click((await screen.findAllByRole('button', { name: /스우/ }))[0])
    const checkbox = await screen.findByRole('checkbox', { name: '강렬한 힘의 결정 획득 여부' })
    fireEvent.click(checkbox)
    expect((checkbox as HTMLInputElement).checked).toBe(true)
    fireEvent.click(screen.getByRole('button', { name: '취소' }))
    fireEvent.click((await screen.findAllByRole('button', { name: /스우/ }))[0])
    expect((await screen.findByRole('checkbox', { name: '강렬한 힘의 결정 획득 여부' }) as HTMLInputElement).checked).toBe(false)
  })

  it('counts cleared bosses regardless of how many the scheduler lists', async () => {
    const boss = (bossId: number, isCompleted: boolean) => ({
      characterId: 1, bossId, bossName: `보스${bossId}`, difficulty: 'HARD',
      resetPeriod: 'WEEKLY', isCompleted, syncedAt: null,
    })
    vi.spyOn(client, 'get').mockResolvedValue({
      data: { success: true, data: {
        weeklyBosses: [...Array.from({ length: 12 }, (_, index) => boss(index + 1, true)), boss(13, false), boss(14, false)],
        monthlyBosses: [{ ...boss(30, false), resetPeriod: 'MONTHLY' }],
        weeklyCustomizable: false, monthlyCustomizable: false,
      } },
    } as AxiosResponse)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-10-08" weekStart="2026-10-08" /></QueryClientProvider>)

    expect(await screen.findByText('12 / 12')).toBeTruthy()
    expect(screen.getByText('10월 0 / 1')).toBeTruthy()
    expect(screen.getAllByText(/^보스\d+$/)).toHaveLength(15)
  })

  it('shows seven clears, five weekly slots, then a season card and a monthly slot', async () => {
    const weeklyBosses = Array.from({ length: 7 }, (_, index) => ({
      characterId: 1, bossId: index + 10, bossName: `보스${index}`, difficulty: 'HARD',
      resetPeriod: 'WEEKLY', isCompleted: true, syncedAt: null,
    }))
    vi.spyOn(client, 'get').mockImplementation(async (url) => ({
      data: { success: true, data: url.startsWith('/scheduler/') ? {
        weeklyBosses, monthlyBosses: [],
        weeklyClearMode: true, monthlyClearMode: true,
        seasonBosses: [{ ...weeklyBosses[0], bossId: 9002, bossName: '힐데',
          seasonNumber: 5, acquiredCrystalMeso: 450_000_000 }],
      } : { ...period, bossId: 9002, maxPartySize: 1, items: [] } },
    } as AxiosResponse))
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={queryClient}><BossContent characterId={1} date="2026-12-23" weekStart="2026-12-17" /></QueryClientProvider>)
    await screen.findByText('7 / 12')
    expect(screen.getAllByText('빈 슬롯')).toHaveLength(6)
    expect(screen.getAllByRole('heading', { level: 3 }).map((node) => node.textContent))
      .toEqual(['주간 보스', '시즌 보스', '월간 보스'])
    fireEvent.click(screen.getByRole('button', { name: '힐데 드랍 아이템' }))
    expect(await screen.findByRole('dialog', { name: '힐데 드랍 아이템' })).toBeTruthy()
  })
})
