import { useRef, useState, useEffect } from 'react'
import {
  categories,
  payments,
  subtitles,
  dayTitle,
  amountText,
  parseAmount,
  keyAmount,
  localDate,
  isDate,
  type Expense,
  type Payment,
  type Category,
} from './ledger'
import { saveExpense, requestPersistence } from './storage'
import { Icon } from './icons'
import { TypeSheet } from './Sheet'
import s from './ui.module.css'

function CategoryButton({
  name,
  active,
  select,
  open,
}: {
  name: Category
  active: boolean
  select: () => void
  open: () => void
}) {
  const last = useRef(-Infinity)
  const timeout = useRef<number>(undefined)
  const held = useRef(false)
  const cancel = () => clearTimeout(timeout.current)
  useEffect(() => cancel, [])
  return (
    <button
      aria-pressed={active}
      aria-haspopup="dialog"
      aria-describedby="type-hint"
      onContextMenu={(e) => e.preventDefault()}
      onPointerDown={(e) => {
        if (!e.isPrimary || e.button !== 0) return
        cancel()
        held.current = false
        timeout.current = window.setTimeout(() => {
          held.current = true
          last.current = -Infinity
          open()
        }, 500)
      }}
      onPointerCancel={cancel}
      onPointerLeave={cancel}
      onPointerUp={cancel}
      onKeyDown={(e) => {
        if (e.key === 'ArrowDown') {
          e.preventDefault()
          open()
        }
      }}
      onClick={(e) => {
        if (held.current && e.detail) {
          held.current = false
          return
        }
        const now = performance.now()
        if (now - last.current <= 300) {
          last.current = -Infinity
          open()
        } else {
          last.current = now
          select()
        }
      }}
    >
      <Icon name={name} />
      {name}
    </button>
  )
}

export interface Draft {
  amount: string
  category?: Category
  payment?: Payment
  type: string
  note: string
  date?: string
}
export const blank: Draft = { amount: '', type: '', note: '' }
export function draftOf(e: Expense): Draft {
  return {
    amount: amountText(e.paise, false),
    category: e.category,
    payment: e.payment,
    type: e.type,
    note: e.note,
    date: e.date,
  }
}

type Props = {
  today: string
  original?: Expense
  draft: Draft
  change: (draft: Draft) => void
  navigate: () => void
  saved: (date: string) => void
  notify: (text: string) => void
}
export function Entry({ today, original, draft, change, navigate, saved, notify }: Props) {
  const { category, payment, amount, type, note } = draft
  const date = draft.date || today
  const [panel, setPanel] = useState(false)
  const [busy, setBusy] = useState(false)
  const saving = useRef(false)
  function patch(fields: Partial<Draft>) {
    change({ ...draft, ...fields })
  }
  function pick(c: Category) {
    if (category !== c) patch({ category: c, type: '' })
  }
  async function submit() {
    if (saving.current) return
    const paise = parseAmount(amount)
    if (!paise) return notify('Enter an amount above ₹0')
    if (!category) return notify('Choose a category')
    if (!payment) return notify('Choose how you paid')
    const day = draft.date || localDate()
    if (!isDate(day) || day > localDate()) return notify('Choose today or an earlier date')
    saving.current = true
    setBusy(true)
    try {
      const now = Date.now()
      await saveExpense(
        {
          id: original?.id ?? crypto.randomUUID(),
          created: original?.created ?? now,
          updated: Math.max(now, (original?.updated ?? 0) + 1),
          date: day,
          category,
          payment,
          paise,
          type,
          note: note.trim(),
        },
        original,
      )
      requestPersistence()
      saved(day)
    } catch {
      notify('Could not save. Check storage or reopen the entry and retry.')
    } finally {
      saving.current = false
      setBusy(false)
    }
  }
  return (
    <main className={s.entry}>
      <header>
        <h1>{original ? 'Edit expense' : 'New expense'}</h1>
        <label className={s.date}>
          {dayTitle(date, today, true)}
          <input
            type="date"
            aria-label="Expense date"
            value={date}
            min="1000-01-01"
            max={today}
            onChange={(e) => {
              const next = e.target.value
              if (isDate(next) && next <= today)
                patch({ date: next === today && !original ? undefined : next })
            }}
          />
        </label>
      </header>
      <output aria-label="Amount" className={s.amount}>
        <span style={{ fontSize: 'min(60px, ' + 100 / (1 + amount.length * 0.61) + 'cqw)' }}>
          <small>₹</small>
          {amount || '0'}
        </span>
      </output>
      <div className={s.categories}>
        {categories.map((c) => (
          <CategoryButton
            key={c}
            name={c}
            active={c === category}
            select={() => pick(c)}
            open={() => {
              pick(c)
              setPanel(true)
            }}
          />
        ))}
      </div>
      <button
        id="type-hint"
        className={s.hint}
        onClick={() => (category ? setPanel(true) : notify('Choose a category first'))}
      >
        {type ? category + ' › ' + type : 'Double-tap a category to add its type'}
      </button>
      <div className={s.payments}>
        {payments.map((p) => (
          <button key={p} aria-pressed={p === payment} onClick={() => patch({ payment: p })}>
            <strong>{p}</strong>
            <span>{subtitles[p]}</span>
          </button>
        ))}
      </div>
      <input
        className={s.note}
        placeholder="Add a note"
        aria-label="Add a note"
        value={note}
        maxLength={500}
        onChange={(e) => patch({ note: e.target.value })}
        onKeyDown={(e) => {
          if (e.key === 'Enter') e.currentTarget.blur()
        }}
      />
      <div className={s.keys}>
        {['1', '2', '3', '4', '5', '6', '7', '8', '9', '.', '0', 'delete'].map((key) => (
          <button
            key={key}
            aria-label={key === 'delete' ? 'Delete digit' : key}
            onClick={() => patch({ amount: keyAmount(amount, key) })}
          >
            {key === 'delete' ? <Icon name="Delete" /> : key}
          </button>
        ))}
      </div>
      <button className={s.primary} disabled={busy} onClick={submit}>
        Save ₹{amount || '0'}
      </button>
      <button className={s.link} disabled={busy} onClick={navigate}>
        {original ? 'Cancel' : 'Summary'}
      </button>
      {panel && category && (
        <TypeSheet
          category={category}
          current={type}
          close={() => setPanel(false)}
          choose={(value) => {
            patch({ type: value })
            setPanel(false)
          }}
        />
      )}
    </main>
  )
}
