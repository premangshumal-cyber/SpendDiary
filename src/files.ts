import type { Expense } from './ledger'

export function download(name: string, content: BlobPart, type: string) {
  const link = document.createElement('a')
  link.download = name
  link.href = URL.createObjectURL(new Blob([content], { type }))
  document.body.append(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(link.href), 60000)
}
export async function exportMonth(month: string, rows: Expense[]) {
  const worker = new Worker(new URL('./excel.worker.ts', import.meta.url), { type: 'module' })
  try {
    const file = await new Promise<ArrayBuffer>((resolve, reject) => {
      worker.onmessage = (e) => resolve(e.data)
      worker.onerror = worker.onmessageerror = reject
      worker.postMessage(rows)
    })
    download(
      'SpendDiary_' + month + '.xlsx',
      file,
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    )
  } finally {
    worker.terminate()
  }
}
