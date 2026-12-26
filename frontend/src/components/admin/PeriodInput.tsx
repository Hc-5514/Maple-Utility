import { useRef } from 'react'
import { localDate } from '../../utils/date'
export default function PeriodInput({
  start,
  end,
  onChange,
  label,
  compact = false,
}: {
  start: string
  end?: string
  onChange: (date: string) => void
  label: string
  compact?: boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <div className="relative min-w-0">
      <button
        type="button"
        aria-label={label}
        onClick={() => {
          if (input.current?.showPicker) input.current.showPicker()
          else input.current?.focus()
        }}
        className={`${compact ? 'h-[38px] px-2 text-[13px]' : 'h-12 px-4 text-[14px]'} w-full rounded-[10px] border border-[var(--dash-border)] bg-[var(--dash-card)] text-left whitespace-nowrap text-[var(--dash-text)]`}
      >
        {start}
        {end ? ` ~ ${end}` : ''}
      </button>
      <input
        ref={input}
        aria-label={`${label} 날짜 선택`}
        type="date"
        tabIndex={-1}
        className="pointer-events-none absolute inset-0 opacity-0"
        value={start}
        max={localDate(new Date())}
        onChange={(e) => e.target.value && onChange(e.target.value)}
      />
    </div>
  )
}
