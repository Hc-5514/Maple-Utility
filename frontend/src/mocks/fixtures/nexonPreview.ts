import { luckyItemNames } from './statsItemPolicy'
import { detailOptionsFor } from './bossDetailOptions'
import snapshot from './nexonPreview.json'
import catalog from './nexonPreviewCatalog.json'
import type { BossDifficulty, BossItemKind, BossPeriod, Character, ResetPeriod, SchedulerBossRecord } from '../../types'

export const previewDate = snapshot.snapshotDate
export const previewWeekStart = '2026-10-01'
export const previewCharacters: Character[] = snapshot.characters.map((character, index) => ({
  id: character.id,
  userId: 1,
  ocid: `preview-character-${character.id}`,
  characterName: character.characterName,
  worldName: character.worldName,
  characterClass: character.characterClass,
  characterLevel: character.characterLevel,
  characterImage: character.characterImage,
  guildName: character.guildName,
  favorite: true,
  sortOrder: index,
  createdAt: `${previewDate}T00:00:00`,
  updatedAt: `${previewDate}T00:00:00`,
}))

export function previewCharacter(characterId: number) {
  return snapshot.characters.find((character) => character.id === characterId)
}

// 시즌 5 최초 주의 합성 시나리오. 원본 스냅샷과 분리.
export const seasonWeek = '2026-12-17'
export const seasonBosses = (['NORMAL', 'HARD', 'EXTREME'] as const).map((difficulty, index) => {
  const id = 9001 + index
  const items = [
    '황금 메소 주머니',
    ...(index === 2 ? ['프리아로이드', '힐데의 찬란한 칠흑 장신구 상자'] : []),
    '힐데의 칠흑 장신구 상자',
    ...(index ? ['힐데의 에테르넬 방어구 상자'] : []),
    ...(index === 1 ? ['단절의 에테르넬 방어구 상자'] : []),
    ...(index ? ['단절된 인연의 흔적'] : []),
    `힐데의 ${['하급', '상급', '최상급'][index]} 솔 에르다 조각 상자`,
  ]
  return {
    id, difficulty, seasonNumber: 5, bossName: '시즌 보스 힐데', resetPeriod: 'WEEKLY' as const, bossImage: null, crystalPrice: 0,
    dropItems: items.map((itemName, i) => ({
      id: id * 1000 + i, bossId: id, itemName,
      itemKind: i === 0 ? 'MESO_POUCH' : /칠흑|에테르넬/.test(itemName) ? 'LUCKY' : 'RANDOM',
      defaultQuantity: i === 0 ? [20, 45, 75][index] : 1,
    })),
  }
})

export function previewBoss(bossId: number) {
  return catalog.find((boss) => boss.id === bossId) ?? seasonBosses.find((boss) => boss.id === bossId)
}

export function previewBossRecords(characterId: number): SchedulerBossRecord[] {
  const character = previewCharacter(characterId)
  if (!character) return []
  return character.bosses.flatMap((state) => {
    const boss = catalog.find((candidate) => candidate.bossName === state.bossName
      && candidate.difficulty === state.difficulty)
    if (!boss) return []
    return [{
      id: characterId * 10000 + boss.id,
      characterId,
      characterName: character.characterName,
      bossId: boss.id,
      bossName: boss.bossName,
      difficulty: boss.difficulty as BossDifficulty,
      bossImage: null,
      crystalPrice: boss.crystalPrice,
      recordDate: previewDate,
      resetPeriod: boss.resetPeriod as ResetPeriod,
      isCompleted: state.isCompleted,
      syncedAt: `${previewDate}T00:00:00`,
    }]
  })
}

const THREE_PARTY_BOSSES = ['최초의 대적자', '카링', '림보', '발드릭스', '유피테르', '벨로나']

/** 보스·난이도별 최대 인원: 기본 6인, 대적자·카링·림보·발드릭스·유피테르·벨로나 3인, 익스트림 스우 2인 */
export function previewMaxPartySize(bossName: string, difficulty: string) {
  if (bossName === '시즌 보스 힐데') return 1
  if (bossName === '스우' && difficulty === 'EXTREME') return 2
  return THREE_PARTY_BOSSES.includes(bossName) ? 3 : 6
}

export function previewPartySize(characterId: number, bossId: number) {
  const boss = previewBoss(bossId)
  const max = boss ? previewMaxPartySize(boss.bossName, boss.difficulty) : 6
  return Math.min(max, 1 + ((characterId * 17 + bossId * 13) % 3))
}

const savedPeriods = new Map<string, BossPeriod>()

export function resetPreviewPeriods() {
  savedPeriods.clear()
}

function periodKey(characterId: number, bossId: number, periodStart: string) {
  return `${characterId}:${bossId}:${periodStart}`
}

export function getPreviewPeriod(characterId: number, bossId: number, periodStart: string): BossPeriod | null {
  const boss = previewBoss(bossId)
  if (!boss || !previewCharacter(characterId)) return null
  const key = periodKey(characterId, bossId, periodStart)
  const saved = savedPeriods.get(key)
  if (saved) return saved
  const partySize = previewPartySize(characterId, bossId)
  return {
    bossId,
    characterId,
    periodStart,
    partySize,
    maxPartySize: previewMaxPartySize(boss.bossName, boss.difficulty),
    crystalPrice: boss.crystalPrice,
    savedAt: null,
    items: boss.dropItems.map((dropItem) => ({
      dropItem: {
        ...dropItem,
        itemKind: (luckyItemNames.has(dropItem.itemName) ? 'LUCKY' : dropItem.itemKind) as BossItemKind,
        itemImage: null,
        itemDescription: null,
        dropRateTier: null,
        detailOptions: detailOptionsFor(dropItem.itemName),
      },
      acquired: ['CRYSTAL', 'MESO_POUCH'].includes(dropItem.itemKind),
      quantity: dropItem.defaultQuantity,
      mesoAmount: dropItem.itemKind === 'MESO_POUCH' ? dropItem.defaultQuantity * 10_000_000
        : dropItem.itemKind === 'CRYSTAL' ? Math.floor(boss.crystalPrice / partySize) : null,
      detailItem: null,
    })),
  }
}

export function savePreviewPeriod(period: BossPeriod) {
  const saved = { ...period, savedAt: new Date().toISOString() }
  savedPeriods.set(periodKey(period.characterId, period.bossId, period.periodStart), saved)
  return saved
}

export function previewPeriods(characterId?: number | null) {
  const characters = characterId ? [characterId] : snapshot.characters.map((character) => character.id)
  return characters.flatMap((id) => previewBossRecords(id).map((record) =>
    getPreviewPeriod(id, record.bossId ?? 0, previewWeekStart)).filter((period): period is BossPeriod => period !== null))
}

/** 이미 저장한 모든 기간 기록. 조회 날짜와 겹치는지 여부는 호출부에서 판별. */
export function savedPreviewPeriods(characterId: number | null) {
  return [...savedPeriods.values()].filter((period) => characterId === null || period.characterId === characterId)
}
