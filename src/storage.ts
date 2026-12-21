import Dexie, { liveQuery, type Table } from 'dexie'
import { type Expense, localDate, validExpense, totals } from './ledger'

class Diary extends Dexie {
  expenses!: Table<Expense, string>
  settings!: Table<{ name: string; value: string }, string>
  constructor() {
    super('SpendDiary')
    this.version(1).stores({ expenses: 'id,date' })
    this.version(2)
      .stores({ expenses: 'id,date,[date+created]', settings: 'name' })
      .upgrade((tx) =>
        tx
          .table('expenses')
          .toCollection()
          .modify((row) => {
            row.updated ??= row.created
            row.type ??= ''
            row.note ??= ''
          }),
      )
  }
}
const db = new Diary()
export function watchMonth(month: string, receive: (data: MonthData) => void, fail: () => void) {
  const subscription = liveQuery(async () => {
    const rows = await db.expenses
      .where('[date+created]')
      .between([month + '-01', 0], [month + '-31', Number.MAX_SAFE_INTEGER], true, true)
      .reverse()
      .toArray()
    return { month, rows, ...totals(rows) }
  }).subscribe({ next: receive, error: fail })
  return () => subscription.unsubscribe()
}
export type MonthData = { month: string; rows: Expense[] } & ReturnType<typeof totals>

export async function saveExpense(entry: Expense, original?: Expense) {
  if (!validExpense(entry) || entry.date > localDate()) throw new Error('Invalid expense')
  return db.transaction('rw', db.expenses, db.settings, async () => {
    if (original) {
      await verifyCurrent(original)
      await db.expenses.put(entry)
    } else {
      await db.expenses.add(entry)
      await startReminders()
    }
  })
}
async function verifyCurrent(entry: Expense) {
  const current = await db.expenses.get(entry.id)
  if (current?.updated !== entry.updated) throw new Error('The expense has changed.')
}
export function deleteExpense(entry: Expense) {
  return db.transaction('rw', db.expenses, async () => {
    await verifyCurrent(entry)
    await db.expenses.delete(entry.id)
  })
}
export const allExpenses = () => db.expenses.toArray()

export function restore(entries: Expense[]) {
  return db.transaction('rw', db.expenses, db.settings, async () => {
    const present = new Set(await db.expenses.toCollection().primaryKeys())
    const missing = entries.filter((row) => !present.has(row.id))
    if (missing.length) {
      await db.expenses.bulkAdd(missing)
      await startReminders()
    }
    return missing.length
  })
}

const reminder = 'backupMonth'
async function startReminders() {
  if (!(await db.settings.get(reminder))) await markReminder()
}
export async function backupDue(month: string) {
  const last = await db.settings.get(reminder)
  if (!last && (await db.expenses.count())) return true
  return !!last && last.value < month && (await db.expenses.count()) > 0
}
export function markReminder() {
  return db.settings.put({ name: reminder, value: localDate().slice(0, 7) })
}
export function requestPersistence() {
  void navigator.storage?.persist?.().catch(() => false)
}
