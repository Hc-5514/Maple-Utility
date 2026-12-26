// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import RewardPicker from './RewardPicker'
import type { RewardOption } from './api'

const items: RewardOption[] = [
  { id: 1, itemName: '강렬한 힘의 결정', itemKind: 'CRYSTAL', defaultQuantity: 1, detailOptions: [], acquired: false },
  { id: 2, itemName: '거대한 공포', itemKind: 'RANDOM', defaultQuantity: 1, detailOptions: [], acquired: false },
  { id: 3, itemName: '흑옥의 보스 반지 상자', itemKind: 'RANDOM', defaultQuantity: 1, detailOptions: [], acquired: true },
]
afterEach(cleanup)

describe('RewardPicker', () => {
  it('shows only selected chips and allows deselecting the default crystal', () => {
    const onToggle = vi.fn()
    render(<RewardPicker items={items} selected={[1]} onToggle={onToggle} />)
    expect(screen.queryByText('거대한 공포')).toBeNull()
    const crystal = screen.getByRole('button', { name: '강렬한 힘의 결정 선택 해제' })
    expect(crystal.getAttribute('aria-pressed')).toBe('true')
    expect(crystal.querySelector('img')).toBeNull()
    fireEvent.click(crystal)
    expect(onToggle).toHaveBeenCalledWith(1, 1)
  })

  it('prevents adding an acquired reward and highlights selection without check icons', () => {
    const onToggle = vi.fn()
    const { container } = render(<RewardPicker items={items} selected={[1]} onToggle={onToggle} />)
    fireEvent.click(screen.getByRole('button', { name: '보상 선택' }))
    const popup = container.querySelector('[aria-label="획득 보상 선택"]') as HTMLElement
    const selected = within(popup).getByRole('button', { name: '강렬한 힘의 결정', exact: true })
    expect(selected.getAttribute('aria-pressed')).toBe('true')
    expect(selected.querySelector('img')).toBeNull()
    const acquired = within(popup).getByRole('button', { name: '흑옥의 보스 반지 상자 · 등록됨' }) as HTMLButtonElement
    expect(acquired.disabled).toBe(true)
    fireEvent.click(acquired)
    expect(onToggle).not.toHaveBeenCalled()
    fireEvent.click(within(popup).getByRole('button', { name: '거대한 공포' }))
    expect(onToggle).toHaveBeenCalledWith(2, 1)
  })

  it('closes the reward popup with Escape', () => {
    render(<RewardPicker items={items} selected={[]} onToggle={vi.fn()} />)
    const trigger = screen.getByRole('button', { name: '보상 선택' })
    fireEvent.click(trigger)
    expect(trigger.getAttribute('aria-expanded')).toBe('true')
    fireEvent.keyDown(trigger, { key: 'Escape' })
    expect(trigger.getAttribute('aria-expanded')).toBe('false')
  })
})
