import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import client from '../../api/client'
import type {
  ApiResponse,
  BossDifficulty,
  BossItemKind,
  PageResponse,
  ResetPeriod,
} from '../../types'
export interface RewardOption {
  id: number
  itemName: string
  itemKind: BossItemKind
  defaultQuantity: number
  detailOptions: string[]
  acquired: boolean
}
export interface RewardGroup {
  bossId: number
  bossName: string
  difficulty: BossDifficulty
  periodStart: string
  periodEnd: string
  partySize: number
  maxPartySize: number
  crystalPrice: number
  periodVersion: string | null
  items: RewardOption[]
}
export interface RewardRow {
  id: number
  version: string
  characterId: number
  characterName: string
  bossId: number
  bossName: string
  difficulty: BossDifficulty
  periodStart: string
  periodEnd: string
  dropItemId: number
  itemName: string
  detailItem: string | null
  quantity: number
  itemKind: BossItemKind
  mesoAmount: number | null
  partySize: number
  maxPartySize: number
  crystalPrice: number
  periodVersion: string | null
}
export interface RewardTarget {
  characterId: number
  bossId: number
  periodStart: string
  periodVersion: string | null
  dropItemId: number
  quantity: number
  detailItem: string | null
}
export interface RewardBatch {
  changes: {
    id?: number
    version?: string
    originalPeriodVersion?: string | null
    target?: RewardTarget
  }[]
  partySizes: {
    characterId: number
    bossId: number
    periodStart: string
    periodVersion: string | null
    partySize: number
  }[]
}
export const groupKey = (row: { characterId: number; bossId: number; periodStart: string }) =>
  `${row.characterId}/${row.bossId}/${row.periodStart}`
export function useRewardCharacters() {
  return useQuery({
    queryKey: ['admin/characters'],
    queryFn: async () =>
      (
        await client.get<ApiResponse<{ id: number; characterName: string }[]>>(
          '/admin/boss-rewards/characters'
        )
      ).data.data,
  })
}
export function useRewardOptions(
  characterId: number | null,
  periodStart: string,
  resetPeriod: ResetPeriod
) {
  return useQuery({
    queryKey: ['admin/options', characterId, periodStart, resetPeriod],
    enabled: characterId !== null,
    queryFn: async () =>
      (
        await client.get<ApiResponse<RewardGroup[]>>('/admin/boss-rewards/options', {
          params: { characterId, periodStart, resetPeriod },
        })
      ).data.data,
  })
}
export function useRewardRows(page: number) {
  return useQuery({
    queryKey: ['admin/rewards', page],
    queryFn: async () =>
      (
        await client.get<ApiResponse<PageResponse<RewardRow>>>('/admin/boss-rewards', {
          params: { page, size: 10 },
        })
      ).data.data,
  })
}
export function useSaveRewards() {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (batch: RewardBatch) => client.post('/admin/boss-rewards/batch', batch),
    onSuccess: async () => {
      await queries.invalidateQueries({
        predicate: (query) =>
          /^(admin\/|stats\/|boss-|scheduler\/)/.test(String(query.queryKey[0])),
      })
    },
  })
}
