export const types = {
  Food: ['Breakfast', 'Lunch', 'Dinner', 'Snacks', 'Tea / Coffee', 'Groceries'],
  Travel: ['Bus', 'Metro', 'Train', 'Auto', 'Cab', 'Flight'],
  Shopping: ['Clothes', 'Electronics', 'Home', 'Personal care', 'Gifts', 'Online'],
  Bills: ['Rent', 'Electricity', 'Water', 'Gas', 'Internet', 'Subscription'],
  Recharge: ['Mobile', 'DTH', 'Data pack', 'Metro card', 'FASTag', 'Wallet'],
  Health: ['Doctor', 'Medicine', 'Tests', 'Fitness', 'Insurance', 'Hospital'],
  Education: ['Fees', 'Books', 'Stationery', 'Course', 'Exam', 'Printing'],
  Other: ['Family', 'Donation', 'Entertainment', 'Repairs', 'Fine', 'Miscellaneous'],
}
export type Category = keyof typeof types
export const categories = Object.keys(types) as Category[]
export const payments = ['Saving', 'Credit Card', 'Cash'] as const
export type Payment = (typeof payments)[number]
export const subtitles = { Saving: 'UPI · bank', 'Credit Card': 'UPI · card', Cash: 'Notes, coins' }

export interface Expense {
  id: string
  date: string
  category: Category
  type: string
  paise: number
  payment: Payment
  note: string
  created: number
  updated: number
}

export const maxPaise = 99_999_999_999
export function parseAmount(value: string) {
  if (!/^\d{1,9}(\.\d{0,2})?$/.test(value)) return 0
  const [whole, fraction = ''] = value.split('.')
  return Number(whole) * 100 + Number(fraction.padEnd(2, '0'))
}
export function keyAmount(value: string, key: string) {
  if (key === 'delete') return value.slice(0, -1)
  if (key === '.') return value.includes('.') ? value : (value || '0') + '.'
  const next = (value === '0' ? '' : value) + key
  return /^\d{1,9}(\.\d{0,2})?$/.test(next) ? next : value
}
const number = new Intl.NumberFormat('en-IN')
export function amountText(paise: number, grouped = true) {
  const whole = Math.floor(paise / 100)
  const fraction = paise % 100
  return (grouped ? number.format(whole) : String(whole)) + (fraction ? '.' + pad(fraction) : '')
}
export const money = (paise: number) => '₹' + amountText(paise)
const pad = (n: number) => String(n).padStart(2, '0')
export function localDate(d = new Date()) {
  return [String(d.getFullYear()).padStart(4, '0'), pad(d.getMonth() + 1), pad(d.getDate())].join(
    '-',
  )
}
export function isDate(value: unknown): value is string {
  return (
    typeof value === 'string' &&
    /^[1-9]\d{3}-\d\d-\d\d$/.test(value) &&
    localDate(new Date(value + 'T12:00:00')) === value
  )
}
export function shiftMonth(month: string, by: number) {
  const d = new Date(month + '-01T12:00:00')
  d.setMonth(d.getMonth() + by)
  return localDate(d).slice(0, 7)
}
export function monthTitle(month: string) {
  return new Date(month + '-01T12:00:00').toLocaleDateString('en-GB', {
    month: 'long',
    year: 'numeric',
  })
}
const dayFormat = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' })
export function dayTitle(date: string, today: string, header = false) {
  const d = new Date(date + 'T12:00:00')
  if (!header) {
    if (date === today) return 'Today'
    const yesterday = new Date(today + 'T12:00:00')
    yesterday.setDate(yesterday.getDate() - 1)
    if (date === localDate(yesterday)) return 'Yesterday'
  }
  return (
    (date === today ? 'Today, ' : '') +
    dayFormat.format(d) +
    (date.slice(0, 4) !== today.slice(0, 4) ? ' ' + date.slice(0, 4) : '')
  )
}
export function totals(rows: readonly Expense[]) {
  const byCategory = Object.fromEntries(categories.map((c) => [c, 0])) as Record<Category, number>
  const byPayment = { Saving: 0, 'Credit Card': 0, Cash: 0 }
  let total = 0
  for (const row of rows) {
    byCategory[row.category] += row.paise
    byPayment[row.payment] += row.paise
    total += row.paise
  }
  if (!Number.isSafeInteger(total)) throw new Error('Total is too large to display safely.')
  const ranked = categories
    .filter((c) => byCategory[c] > 0)
    .sort((a, b) => byCategory[b] - byCategory[a])
  return { byCategory, byPayment, total, ranked }
}
export function validExpense(row: Expense) {
  return (
    !!row &&
    typeof row.id === 'string' &&
    /^[\w-]{1,80}$/.test(row.id) &&
    isDate(row.date) &&
    categories.includes(row.category) &&
    payments.includes(row.payment) &&
    Number.isSafeInteger(row.paise) &&
    row.paise > 0 &&
    row.paise <= maxPaise &&
    typeof row.type === 'string' &&
    row.type.length <= 60 &&
    typeof row.note === 'string' &&
    row.note.length <= 500 &&
    Number.isSafeInteger(row.created) &&
    row.created > 0 &&
    Number.isSafeInteger(row.updated) &&
    row.updated >= row.created
  )
}
export function backupText(entries: Expense[]) {
  return JSON.stringify({ app: 'SpendDiary', version: 1, entries })
}
export function parseBackup(text: string): Expense[] {
  const data = JSON.parse(text)
  if (data?.app !== 'SpendDiary' || data.version !== 1 || !Array.isArray(data.entries))
    throw new Error('Invalid backup')
  const ids = new Set<string>()
  return data.entries.map((row: Expense) => {
    if (!validExpense(row) || ids.has(row.id)) throw new Error('Invalid expense or duplicate ID')
    ids.add(row.id)
    const { id, date, category, type, paise, payment, note, created, updated } = row
    return { id, date, category, type, paise, payment, note, created, updated }
  })
}
