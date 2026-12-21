import { test, expect, type Page } from '@playwright/test'
import { readFile, writeFile } from 'node:fs/promises'
import * as XLSX from 'xlsx'

const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
async function tap(page: Page, ...names: string[]) {
  for (const name of names) await button(page, name).tap()
}
const bank = 'Saving UPI · bank'
const cash = 'Cash Notes, coins'
const card = 'Credit Card UPI · card'
const date = '2026-12-21'
const entry = {
  id: 'a',
  category: 'Food',
  type: 'Lunch',
  paise: 25000,
  note: '',
  payment: 'Saving',
  date,
  created: 1,
  updated: 1,
}
async function start(page: Page) {
  await page.clock.setFixedTime(new Date(date + 'T00:10:00+05:30'))
  await page.goto('./')
  await expect(page.getByText('Today, 21 Dec')).toBeVisible()
}
async function ready(page: Page) {
  await page.waitForFunction(() => Boolean(navigator.serviceWorker.controller))
}
async function submitFile(page: Page, entries: unknown[]) {
  const buffer = Buffer.from(JSON.stringify({ app: 'SpendDiary', version: 1, entries }))
  await page
    .locator('input[type=file]')
    .setInputFiles({ name: 'backup.json', mimeType: 'application/json', buffer })
}
test('validates, adds, edits, moves months, cancels and confirms deletion', async ({ page }) => {
  await start(page)
  await tap(page, 'Save ₹0')
  await expect(page.getByText('Enter an amount above ₹0')).toBeVisible()
  await tap(page, '2', '5', '0', 'Save ₹250')
  await expect(page.getByText('Choose a category')).toBeVisible()
  await tap(page, 'Food', 'Food', 'Lunch', 'Done', 'Save ₹250')
  await expect(page.getByText('Choose how you paid')).toBeVisible()
  await page.getByLabel('Add a note').fill('Canteen')
  await tap(page, bank, 'Save ₹250')
  await expect(page.getByText('Expense saved')).toBeVisible()
  await expect(button(page, 'Save ₹0')).toBeVisible()
  await tap(page, 'Summary')
  await expect(page.getByText('Food › Lunch')).toBeVisible()
  await expect(page.getByText('Today · Saving')).toBeVisible()
  await tap(page, 'See all')
  await expect(page.getByText('Canteen')).toBeVisible()
  await tap(page, 'Edit', 'Travel', 'Delete digit', '.', '0', '5', cash)
  await page.getByLabel('Expense date').fill('2026-11-30')
  await tap(page, 'Save ₹25.05')
  await expect(page.getByText('November 2026')).toBeVisible()
  await expect(page.getByText('Travel', { exact: true })).toBeVisible()
  await expect(page.getByText('30 Nov · Cash')).toBeVisible()
  await tap(page, 'Back')
  await expect(page.locator('h1')).toHaveText('₹25.05')
  await tap(page, 'Next month')
  await expect(page.locator('h1')).toHaveText('₹0')
  await tap(page, 'Previous month', 'See all', 'Delete', 'Cancel')
  await expect(page.getByText('Canteen')).toBeVisible()
  await tap(page, 'Delete', 'Delete expense')
  await expect(page.getByText('No expenses this month')).toBeVisible()
  await page.reload()
  await tap(page, 'Summary', 'Previous month')
  await expect(page.locator('h1')).toHaveText('₹0')
})
test('long press, custom type, skip and phone geometry', async ({ page }) => {
  await start(page)
  await tap(page, '2', '5', '0', 'Food', bank)
  expect(await button(page, 'Food').boundingBox()).toMatchObject({ x: 24, y: 185, height: 64 })
  expect(await button(page, 'Save ₹250').boundingBox()).toMatchObject({ y: 706, height: 54 })
  const box = (await button(page, 'Food').boundingBox())!
  await page.mouse.move(box.x + 10, box.y + 10)
  await page.mouse.down()
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.mouse.up()
  await expect(page.getByText('What kind of food?')).toBeVisible()
  await page.getByPlaceholder('Or type your own').fill('Brunch')
  await tap(page, 'Done', 'Food › Brunch', 'Skip, keep just Food')
  await expect(button(page, 'Double-tap a category to add its type')).toBeVisible()
  for (const width of [320, 360, 375, 390, 430]) {
    await page.setViewportSize({ width, height: 740 })
    await tap(page, '9', '9', '9', '9', '9', '9', '.', '9', '9')
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width)
  }
})
test('changes the local date at midnight and prompts the next month', async ({ page }) => {
  await page.clock.install({ time: new Date('2026-12-31T23:59:40+05:30') })
  await page.goto('./')
  await expect(page.getByText('Today, 31 Dec')).toBeVisible()
  await tap(page, '1', 'Other', cash, 'Save ₹1')
  await expect(page.getByText('Expense saved')).toBeVisible()
  await page.clock.fastForward(25000)
  await expect(page.getByText('Today, 1 Jan')).toBeVisible()
  await tap(page, 'Remind me next month', 'Summary', 'Previous month')
  await expect(page.getByText('Yesterday · Cash')).toBeVisible()
})
test('offline cold reload, offline additions, real Excel download and both sheets', async ({
  page,
  context,
}) => {
  await start(page)
  await ready(page)
  await context.setOffline(true)
  await page.reload()
  await tap(page, '2', '5', '0', 'Food', 'Food', 'Lunch', 'Done', bank)
  await page.getByLabel('Add a note').fill('=2+2')
  await tap(page, 'Save ₹250')
  await expect(page.getByText('Expense saved')).toBeVisible()
  await tap(page, '1', '.', '2', '5', 'Travel', card, 'Save ₹1.25')
  await expect(button(page, 'Save ₹0')).toBeVisible()
  await page.reload()
  await tap(page, 'Summary')
  await expect(page.locator('h1')).toHaveText('₹251.25')
  expect(page.workers()).toHaveLength(0)
  const download = page.waitForEvent('download')
  await tap(page, 'Export to Excel')
  const file = await download
  expect(file.suggestedFilename()).toBe('SpendDiary_2026-12.xlsx')
  const book = XLSX.read(await readFile(await file.path()))
  expect(book.SheetNames).toEqual(['Expenses', 'Monthly totals'])
  const detail = XLSX.utils.sheet_to_json(book.Sheets.Expenses, { header: 1 })
  expect(detail[0]).toEqual(['Date', 'Category', 'Type', 'Amount', 'Paid by', 'Note'])
  expect(detail).toContainEqual([date, 'Food', 'Lunch', 250, 'Saving', '=2+2'])
  expect(book.Sheets['Monthly totals'].B10.v).toBe(251.25)
  expect(book.Sheets['Monthly totals'].E3.v).toBe(1.25)
})
test('backup download, validation, conflict handling and 10,000 records', async ({ page }) => {
  await start(page)
  await tap(page, 'Summary', 'Backup & restore')
  await submitFile(page, [entry, { ...entry, id: 'invalid', paise: -100 }])
  await expect(page.getByRole('alert')).toContainText('Nothing changed')
  await submitFile(
    page,
    Array.from({ length: 10000 }, (_, i) => ({
      ...entry,
      id: String(i),
      created: i + 1,
      updated: i + 1,
    })),
  )
  await tap(page, 'Restore missing entries')
  await expect(page.locator('h1')).toHaveText('₹25,00,000', { timeout: 12000 })
  await tap(page, 'Backup & restore')
  const download = page.waitForEvent('download')
  await tap(page, 'Back up all expenses')
  const file = await download
  const bytes = await readFile(await file.path())
  expect(JSON.parse(bytes.toString()).entries.length).toBe(10000)
  await tap(page, 'See all')
  await expect(button(page, 'Edit')).toHaveCount(50)
  await tap(page, 'Show more')
  await expect(button(page, 'Edit')).toHaveCount(100)
  await button(page, 'Delete').first().tap()
  await tap(page, 'Delete expense')
  await expect(page.getByText('Expense deleted')).toBeVisible()
  await tap(page, 'Back', 'Backup & restore')
  await page.locator('input[type=file]').setInputFiles(await file.path())
  await tap(page, 'Restore missing entries')
  await expect(page.getByText('Restored 1 · Skipped 9999')).toBeVisible()
  await expect(page.locator('h1')).toHaveText('₹25,00,000')
})
test('real worker change waits for consent and preserves storage after reload', async ({
  page,
}) => {
  await start(page)
  await ready(page)
  await tap(page, '4', 'Other', cash, 'Save ₹4')
  await expect(page.getByText('Expense saved')).toBeVisible()
  await tap(page, '3')
  const path = 'dist/sw.js'
  const source = await readFile(path, 'utf8')
  try {
    await writeFile(path, source + '\n// Test the browser update lifecycle\n')
    await page.evaluate(async () => {
      await (await navigator.serviceWorker.ready).update()
    })
    await tap(page, 'Later')
    await expect(button(page, 'Save ₹3')).toBeVisible()
    await page.reload()
    await expect(page.getByText('Update ready')).toBeVisible()
    await Promise.all([page.waitForEvent('load'), tap(page, 'Reload')])
    await tap(page, 'Summary')
    await expect(page.locator('h1')).toHaveText('₹4')
  } finally {
    await writeFile(path, source)
  }
})

test('upgrades a v1 IndexedDB record without losing it', async ({ page }) => {
  await page.route('**/legacy', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<!doctype html><title>Legacy</title>' }),
  )
  await page.goto('./legacy')
  await page.evaluate(
    (old) =>
      new Promise<void>((resolve, reject) => {
        // Dexie represents a schema version of 1 as native IndexedDB version 10.
        const req = indexedDB.open('SpendDiary', 10)
        req.onupgradeneeded = () => {
          const table = req.result.createObjectStore('expenses', { keyPath: 'id' })
          table.createIndex('date', 'date')
          table.add(old)
        }
        req.onerror = () => reject(req.error)
        req.onsuccess = () => {
          req.result.close()
          resolve()
        }
      }),
    { id: 'v1', date, category: 'Bills', payment: 'Cash', created: 1, paise: 4321 },
  )
  await start(page)
  await tap(page, 'Remind me next month', 'Summary')
  await expect(page.locator('h1')).toHaveText('₹43.21')
  await tap(page, 'See all', 'Edit', 'Save ₹43.21')
  await expect(page.getByText('Expense updated')).toBeVisible()
})

test('uses the sampled colours on all three phone screens', async ({ page }) => {
  await start(page)
  await tap(page, 'Food')
  await expect(button(page, 'Food')).toHaveCSS('background-color', 'rgb(29, 64, 187)')
  await expect(button(page, 'Travel')).toHaveCSS('background-color', 'rgb(243, 245, 247)')
  await expect(button(page, 'Save ₹0')).toHaveCSS('background-color', 'rgb(20, 23, 31)')
  await tap(page, 'Double-tap a category to add its type', 'Lunch')
  await expect(button(page, 'Lunch')).toHaveCSS('background-color', 'rgb(29, 64, 187)')
  expect(
    await page
      .getByRole('dialog')
      .evaluate((el) => getComputedStyle(el, '::backdrop').backgroundColor),
  ).toBe('rgb(106, 111, 121)')
  await tap(page, 'Done', 'Summary')
  await expect(page.locator('h1').locator('..')).toHaveCSS('background-color', 'rgb(29, 64, 187)')
})
