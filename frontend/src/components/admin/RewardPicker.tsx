import { useEffect, useRef, useState } from 'react'
import type { RewardOption } from './api'
import { useThemeStore } from '../../stores/themeStore'
import { huntingAssets } from '../hunting/assets'
export default function RewardPicker({
  items,
  selected,
  onToggle,
}: {
  items: RewardOption[]
  selected: number[]
  onToggle: (id: number, quantity: number) => void
}) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const [menuAbove, setMenuAbove] = useState(false)
  const [menuHeight, setMenuHeight] = useState(240)
  const toggleMenu = () => {
    if (!open && root.current) {
      const bounds = root.current.getBoundingClientRect()
      const spaceBelow = window.innerHeight - bounds.bottom - 16
      const spaceAbove = bounds.top - 16
      const above = spaceBelow < 240 && spaceAbove > spaceBelow
      setMenuAbove(above)
      setMenuHeight(Math.max(72, Math.min(240, above ? spaceAbove : spaceBelow)))
    }
    setOpen(!open)
  }
  const closeOnEscape = (event: React.KeyboardEvent) => {
    if (event.key !== 'Escape') return
    event.preventDefault()
    setOpen(false)
    trigger.current?.focus()
  }
  const theme = useThemeStore((state) => state.theme)
  useEffect(() => {
    const dismiss = (event: MouseEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', dismiss)
    return () => document.removeEventListener('mousedown', dismiss)
  }, [])
  return (
    <div ref={root} className="relative flex flex-wrap items-start gap-2">
      {items
        .filter((item) => selected.includes(item.id))
        .map((item) => (
          <button
            key={item.id}
            type="button"
            aria-pressed="true"
            aria-label={`${item.itemName} 선택 해제`}
            onClick={() => onToggle(item.id, item.defaultQuantity)}
            className="min-h-[38px] max-w-full rounded-[10px] border border-[var(--dash-accent)]/30 bg-[var(--dash-selected)] px-3 py-2 text-left text-[13px]"
          >
            {item.itemName}
          </button>
        ))}
      <div>
        <button
          type="button"
          ref={trigger}
          aria-expanded={open}
          aria-label="보상 선택"
          onClick={toggleMenu}
          onKeyDown={closeOnEscape}
          className="flex h-[38px] items-center gap-3 rounded-[10px] border border-[var(--dash-border)] px-3 text-[13px]"
        >
          보상 선택
          <img src={open ? huntingAssets[theme].chevronUp : huntingAssets[theme].chevron} alt="" />
        </button>
        {open && (
          <div
            aria-label="획득 보상 선택"
            className={`absolute left-0 z-30 w-full max-w-[300px] overflow-auto rounded-xl border border-[var(--dash-border)] bg-[var(--dash-popover)] p-2 shadow-[var(--dash-popover-shadow)] ${menuAbove ? 'bottom-full mb-1.5' : 'top-full mt-1.5'}`}
            style={{ maxHeight: menuHeight }}
            onKeyDown={closeOnEscape}
          >
            {items.map((item) => (
              <button
                key={item.id}
                type="button"
                disabled={item.acquired}
                aria-pressed={selected.includes(item.id)}
                onClick={() => onToggle(item.id, item.defaultQuantity)}
                className={`block min-h-9 w-full rounded-md px-3 py-2 text-left text-[13px] disabled:opacity-40 ${selected.includes(item.id) ? 'bg-[var(--dash-selected)] font-bold text-[var(--dash-accent)]' : 'hover:bg-[var(--dash-track)]'}`}
              >
                {item.itemName}
                {item.acquired ? ' · 등록됨' : ''}
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
