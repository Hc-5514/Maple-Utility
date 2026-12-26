import { useRef } from 'react'
import { localDate } from '../../utils/date'
export default function PeriodInput({
  start,
  end,
  onChange,
  label,
  compact = false,
  disabled = false,
}: {
  start: string
  end?: string
  onChange: (date: string) => void
  label: string
  compact?: boolean
  disabled?: boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <div className="relative min-w-0">
      <button
        type="button"
        disabled={disabled}
        aria-label={label}
        onClick={() => {
          if (disabled) return
          if (input.current?.showPicker) input.current.showPicker()
          else input.current?.focus()
        }}
        className={`${compact ? 'h-[38px] px-2 text-[13px]' : 'h-12 px-2 text-[14px] sm:px-4'} w-full rounded-[10px] border border-[var(--dash-border)] bg-[var(--dash-card)] text-left whitespace-nowrap text-[var(--dash-text)]`}
      >
        {start}
        {end ? ` ~ ${end}` : ''}
      </button>
      <input
        ref={input}
        aria-label={`${label} 날짜 선택`}
        type="date"
        disabled={disabled}
        tabIndex={-1}
        className="pointer-events-none absolute inset-0 opacity-0"
        value={start}
        max={localDate(new Date())}
        onChange={(e) => !disabled && e.target.value && onChange(e.target.value)}
      />
    </div>
  )
}
