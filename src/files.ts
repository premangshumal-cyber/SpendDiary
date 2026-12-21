import type { Expense } from './ledger'

export async function download(name: string, content: BlobPart, type: string) {
  if (import.meta.env.MODE === 'android') {
    const { saveDocument } = await import('./android')
    return saveDocument(name, new Blob([content], { type }))
  }
  const link = document.createElement('a')
  link.download = name
  link.href = URL.createObjectURL(new Blob([content], { type }))
  document.body.append(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(link.href), 60000)
  return true
}
export async function exportMonth(month: string, rows: Expense[]) {
  const worker = new Worker(new URL('./excel.worker.ts', import.meta.url), { type: 'module' })
  try {
    const file = await new Promise<ArrayBuffer>((resolve, reject) => {
      worker.onmessage = (e) => resolve(e.data)
      worker.onerror = worker.onmessageerror = reject
      worker.postMessage(rows)
    })
    return await download(
      'SpendDiary_' + month + '.xlsx',
      file,
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    )
  } finally {
    worker.terminate()
  }
}
