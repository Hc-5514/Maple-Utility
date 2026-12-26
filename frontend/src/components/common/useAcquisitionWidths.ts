import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import client from '../../api/client'
import type { ApiResponse } from '../../types'
const fallback = {
  bossNames: ['선택받은 세렌', '감시자 칼로스'],
  rewardLabels: ['힐데의 찬란한 칠흑 장신구 상자 (미트라의 분노 선택 상자)'],
}
export function useAcquisitionWidths() {
  const labels = useQuery({
    queryKey: ['boss-column-labels'],
    staleTime: Infinity,
    queryFn: async () =>
      (await client.get<ApiResponse<typeof fallback>>('/boss/acquisition-column-labels')).data.data,
  })
  const [fontsReady, setFontsReady] = useState(false)
  useEffect(() => {
    let active = true
    void document.fonts?.ready.then(() => {
      if (active) setFontsReady(true)
    })
    return () => {
      active = false
    }
  }, [])
  const values = {
    bossNames: Array.isArray(labels.data?.bossNames) ? labels.data.bossNames : fallback.bossNames,
    rewardLabels: Array.isArray(labels.data?.rewardLabels)
      ? labels.data.rewardLabels
      : fallback.rewardLabels,
  }
  const measure = (candidates: string[], title: string, numeric = false) => {
    const context =
      typeof CanvasRenderingContext2D === 'undefined'
        ? null
        : document.createElement('canvas').getContext('2d')
    const width = (value: string) => {
      if (!context) return value.length * 13
      context.font = `13px ${numeric ? 'Inter' : '"Noto Sans KR"'}, sans-serif`
      return context.measureText(value).width
    }
    return Math.ceil(Math.max(width(title), ...candidates.map(width))) + 48
  }
  void fontsReady
  return [
    measure(['2026-12-24 ~ 2026-12-30'], '획득 기간', true),
    measure(['가나다라마바'], '캐릭터'),
    measure(values.bossNames, '보스'),
    measure(['익스트림'], '난이도') + 20,
    measure(values.rewardLabels, '획득 아이템'),
    measure(['999'], '수량', true),
    measure(['6명'], '파티 인원'),
    measure(['100,000,000,000'], '결정석 분배액', true),
  ]
}
