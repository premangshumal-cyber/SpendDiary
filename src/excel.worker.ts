// Vite emits a separate worker. SheetJS runs only on an explicit export.
import { utils, write } from 'xlsx'
import { categories, payments, totals, type Expense } from './ledger'

self.onmessage = ({ data: rows }: MessageEvent<Expense[]>) => {
  const book = utils.book_new()
  const detail = utils.aoa_to_sheet([
    ['Date', 'Category', 'Type', 'Amount', 'Paid by', 'Note'],
    ...rows.map((e) => [e.date, e.category, e.type, e.paise / 100, e.payment, e.note]),
  ])
  detail['!cols'] = [14, 16, 25, 18, 16, 48].map((wch) => ({ wch }))
  for (let i = 2; i <= rows.length + 1; i++) detail['D' + i].z = '#,##0.00'
  utils.book_append_sheet(book, detail, 'Expenses')
  const { total, byCategory, byPayment } = totals(rows)
  const summary = utils.aoa_to_sheet([
    ['Category', 'Amount', null, 'Paid by', 'Amount'],
    ...categories.map((c, i) => [
      c,
      byCategory[c] / 100,
      null,
      payments[i] ?? null,
      payments[i] ? byPayment[payments[i]] / 100 : null,
    ]),
    ['Total', total / 100, null, 'Total', total / 100],
  ])
  summary['!cols'] = [18, 18, 4, 18, 18].map((wch) => ({ wch }))
  for (const cell of Object.values(summary)) if (cell.t === 'n') cell.z = '#,##0.00'
  utils.book_append_sheet(book, summary, 'Monthly totals')
  const file: ArrayBuffer = write(book, { bookType: 'xlsx', type: 'array', compression: true })
  self.postMessage(file, { transfer: [file] })
}
