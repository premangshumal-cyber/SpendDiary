import { useState, useEffect } from 'react'
import { monthTitle, payments, dayTitle, shiftMonth, money, type Expense } from './ledger'
import { deleteExpense, watchMonth, type MonthData } from './storage'
import { exportMonth } from './files'
import { Sheet } from './Sheet'
import { Icon } from './icons'
import s from './ui.module.css'

type Props = {
  today: string
  month: string
  all: boolean
  move: (month: string) => void
  back: () => void
  seeAll: () => void
  edit: (row: Expense) => void
  notify: (message: string) => void
  backup: () => void
}
function Overview({ data }: { data: MonthData }) {
  const { total, byPayment } = data
  const label = money(total)
  return (
    <>
      <h1 className={s.total} style={{ fontSize: 'min(52px, ' + 153 / label.length + 'cqw)' }}>
        {label}
      </h1>
      <div className={s.split} aria-hidden="true">
        {payments.map((p) => (
          <div key={p} hidden={!byPayment[p]} style={{ flex: byPayment[p] }} />
        ))}
      </div>
      <div className={s.breakdown}>
        {payments.map((p) => (
          <div key={p}>
            {p}
            <strong style={{ fontSize: 'min(20px, ' + 160 / money(byPayment[p]).length + 'cqw)' }}>
              {money(byPayment[p])}
            </strong>
          </div>
        ))}
      </div>
    </>
  )
}
function Categories({ data }: { data: MonthData }) {
  const { byCategory, ranked, total } = data
  return (
    <>
      <h2>Where it went</h2>
      {!total && <p className={s.empty}>No expenses this month</p>}
      {ranked.map((c) => (
        <div className={s.rank} key={c}>
          <div>
            {c}
            <strong>{money(byCategory[c])}</strong>
          </div>
          <div className={s.track}>
            <div style={{ width: (100 * byCategory[c]) / total + '%' }} />
          </div>
        </div>
      ))}
    </>
  )
}
const title = (e: Expense) => e.category + (e.type ? ' › ' + e.type : '')
export function Summary({ today, month, all, move, back, seeAll, edit, notify, backup }: Props) {
  const [data, setData] = useState<MonthData>()
  const [failed, setFailed] = useState(false)
  const [limit, setLimit] = useState(50)
  const [removing, setRemoving] = useState<Expense>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => watchMonth(month, setData, () => setFailed(true)), [month])
  const current = data?.month === month ? data : undefined
  async function excel() {
    if (!current || busy) return
    setBusy(true)
    try {
      const saved = await exportMonth(month, current.rows)
      if (saved && import.meta.env.MODE === 'android') notify('Excel file saved')
    } catch {
      notify('Export failed. Please try again.')
    } finally {
      setBusy(false)
    }
  }
  async function remove(row: Expense) {
    setBusy(true)
    try {
      await deleteExpense(row)
      setRemoving(undefined)
      notify('Expense deleted')
    } catch {
      setError('Could not delete. Reopen the entry and retry.')
    } finally {
      setBusy(false)
    }
  }
  return (
    <main className={s.summary}>
      <div className={s.blue}>
        <header>
          <button aria-label="Back" onClick={back}>
            <Icon name="Back" />
          </button>
          <div className={s.month}>
            <button
              aria-label="Previous month"
              disabled={month === '1000-01'}
              onClick={() => move(shiftMonth(month, -1))}
            >
              <Icon name="Prev" />
            </button>
            {monthTitle(month)}
            <button
              aria-label="Next month"
              disabled={month >= today.slice(0, 7)}
              onClick={() => move(shiftMonth(month, 1))}
            >
              <Icon name="Next" />
            </button>
          </div>
        </header>
        {current && !all && <Overview data={current} />}
      </div>
      <div className={s.body}>
        {failed ? (
          <p role="alert">Storage unavailable. Check browser storage and reopen SpendDiary.</p>
        ) : !current ? (
          <p>Loading…</p>
        ) : (
          <>
            {!all && <Categories data={current} />}
            <h2 className={s.recent}>
              {all ? 'All expenses' : 'Recent'}
              {!all && (
                <button className={s.link} onClick={seeAll}>
                  See all
                </button>
              )}
            </h2>
            {all && !current.rows.length && <p className={s.empty}>No expenses this month</p>}
            {current.rows.slice(0, all ? limit : 2).map((row) => (
              <div key={row.id} className={s.record}>
                <div className={s.line}>
                  <div>
                    <span>{title(row)}</span>
                    <small>
                      {dayTitle(row.date, today)} · {row.payment}
                    </small>
                  </div>
                  <strong>{money(row.paise)}</strong>
                </div>
                {all && (
                  <>
                    {row.note && <p>{row.note}</p>}
                    <div className={s.controls}>
                      <button onClick={() => edit(row)}>Edit</button>
                      <button
                        onClick={() => {
                          setError('')
                          setRemoving(row)
                        }}
                      >
                        Delete
                      </button>
                    </div>
                  </>
                )}
              </div>
            ))}
            {all && limit < current.rows.length && (
              <button className={s.link} onClick={() => setLimit(limit + 50)}>
                Show more
              </button>
            )}
          </>
        )}
      </div>
      {!all && (
        <footer>
          <button className={s.link} onClick={backup}>
            Backup &amp; restore
          </button>
          <button className={s.outline} disabled={busy || !current} onClick={excel}>
            {busy ? 'Exporting…' : 'Export to Excel'}
          </button>
        </footer>
      )}
      {removing && (
        <Sheet
          title="Delete expense?"
          close={() => {
            if (!busy) setRemoving(undefined)
          }}
        >
          <div className={s.actions}>
            <p>
              {title(removing)} · {money(removing.paise)} · {removing.date}
            </p>
            <button disabled={busy} className={s.primary} onClick={() => remove(removing)}>
              Delete expense
            </button>
            {error && <p role="alert">{error}</p>}
            <button disabled={busy} className={s.link} onClick={() => setRemoving(undefined)}>
              Cancel
            </button>
          </div>
        </Sheet>
      )}
    </main>
  )
}
