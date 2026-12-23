// 백엔드 BossItemDetailOptions와 동일한 상자 상세 옵션 (목 API용)
const RING_BOX = ['리스트레인트 링 Lv4', '컨티뉴어스링 Lv4', '기타']
const CHAOS_BLACK_ACCESSORY_BOX = [
  '루즈 컨트롤 머신 마크', '마력이 깃든 안대', '몽환의 벨트', '저주받은 마도서 선택 상자',
  '거대한 공포', '커맨더 포스 이어링', '고통의 근원',
]

export function detailOptionsFor(itemName: string): string[] {
  if (itemName.endsWith('보스 반지 상자')) return RING_BOX
  if (itemName === '힐데의 찬란한 칠흑 장신구 상자') return ['미트라의 분노 선택 상자', '창세의 뱃지', '컴플리트 언더컨트롤']
  if (itemName === '힐데의 에테르넬 방어구 상자') return ['에테르넬 신발', '에테르넬 장갑', '에테르넬 망토']
  if (itemName === '단절의 에테르넬 방어구 상자') return ['에테르넬 모자', '에테르넬 상의', '에테르넬 하의', '에테르넬 어깨장식']
  if (itemName.endsWith('의 칠흑 장신구 상자')) return CHAOS_BLACK_ACCESSORY_BOX
  return []
}
