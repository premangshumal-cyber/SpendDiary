import { it, expect } from 'vitest'
import {
  keyAmount,
  parseAmount,
  amountText,
  money,
  totals,
  shiftMonth,
  backupText,
  parseBackup,
  isDate,
  dayTitle,
  type Expense,
} from './ledger'
const row: Expense = {
  id: 'test',
  category: 'Food',
  payment: 'Saving',
  paise: 10,
  date: '2024-02-29',
  type: 'Lunch',
  note: '',
  created: 1,
  updated: 1,
}
it('preserves paise, including leading zeroes and exact decimals', () => {
  expect(parseAmount('0.01')).toBe(1)
  expect(parseAmount('0.1') + parseAmount('0.2')).toBe(30)
  expect(parseAmount('10.999')).toBe(0)
  expect(parseAmount('5e4')).toBe(0)
  expect(money(12345678)).toBe('₹1,23,456.78')
  for (const value of [1, 10, 19, 99, 100, 1333, 99999999999])
    expect(parseAmount(amountText(value, false))).toBe(value)
})
it('handles keypad edge cases', () => {
  expect(['.', '0', '0', '1', 'delete', '5', '.'].reduce(keyAmount, '')).toBe('0.05')
  expect(keyAmount('0', '5')).toBe('5')
  expect(keyAmount('999999999', '0')).toBe('999999999')
})
it('ranks nonzero categories and matches payment totals', () => {
  const data = totals([
    row,
    { ...row, category: 'Travel', paise: 53, payment: 'Cash' },
    { ...row, paise: 20, payment: 'Credit Card' },
  ])
  expect(data.total).toBe(83)
  expect(data.ranked).toEqual(['Travel', 'Food'])
  expect(data.byCategory.Food).toBe(30)
  expect(data.byPayment).toEqual({ 'Credit Card': 20, Saving: 10, Cash: 53 })
  expect(totals([]).ranked).toEqual([])
  expect(totals(Array(10000).fill({ ...row, paise: 99999999999 })).total).toBe(999999999990000)
})
it('handles leap dates and month boundaries', () => {
  expect(isDate('2023-02-29')).toBe(false)
  expect(isDate('2024-02-29')).toBe(true)
  expect(shiftMonth('2026-12', 1)).toBe('2027-01')
  expect(shiftMonth('2027-01', -1)).toBe('2026-12')
  expect(dayTitle('2026-12-31', '2027-01-01')).toBe('Yesterday')
})
it('validates the complete backup before accepting a single record', () => {
  expect(parseBackup(backupText([row]))).toEqual([row])
  expect(() => parseBackup(backupText([row, row]))).toThrow()
  expect(() => parseBackup('{"app":"SpendDiary","version":2,"entries":[]}')).toThrow()
  for (const change of [
    { paise: -2 },
    { paise: 0.1 },
    { date: '2024-02-31' },
    { note: {} },
    { category: 'Fake' },
    { payment: 'Fake' },
    { id: '' },
  ]) {
    expect(() =>
      parseBackup(
        JSON.stringify({
          app: 'SpendDiary',
          version: 1,
          entries: [row, { ...row, id: 'other', ...change }],
        }),
      ),
    ).toThrow()
  }
})
