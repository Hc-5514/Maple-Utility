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
  const theme = useThemeStore((state) => state.theme)
  useEffect(() => {
    const dismiss = (event: MouseEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', dismiss)
    return () => document.removeEventListener('mousedown', dismiss)
  }, [])
  return (
    <div className="relative flex flex-wrap items-start gap-2">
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
      <div ref={root}>
        <button
          type="button"
          aria-expanded={open}
          aria-label="보상 선택"
          onClick={() => setOpen(!open)}
          onKeyDown={(e) => {
            if (e.key === 'Escape') setOpen(false)
          }}
          className="flex h-[38px] items-center gap-3 rounded-[10px] border border-[var(--dash-border)] px-3 text-[13px]"
        >
          보상 선택
          <img src={open ? huntingAssets[theme].chevronUp : huntingAssets[theme].chevron} alt="" />
        </button>
        {open && (
          <div
            aria-label="획득 보상 선택"
            className="absolute top-full mt-1.5 left-0 z-30 max-h-60 w-[min(300px,calc(100vw-64px))] overflow-auto rounded-xl border border-[var(--dash-border)] bg-[var(--dash-popover)] p-2 shadow-[var(--dash-popover-shadow)]"
            onKeyDown={(e) => {
              if (e.key === 'Escape') setOpen(false)
            }}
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
