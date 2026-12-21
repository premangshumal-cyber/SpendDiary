import { useState, useRef } from 'react'
import { Sheet } from './Sheet'
import { allExpenses, markReminder, requestPersistence, restore } from './storage'
import { backupText, localDate, parseBackup, type Expense } from './ledger'
import { download } from './files'
import s from './ui.module.css'

export function Backups({ close, done }: { close: () => void; done: (message: string) => void }) {
  const [pending, setPending] = useState<Expense[]>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  async function backup() {
    setBusy(true)
    try {
      const entries = await allExpenses()
      const saved = await download(
        'SpendDiary_backup_' + localDate() + '.json',
        backupText(entries),
        'application/json',
      )
      if (!saved) return
      await markReminder()
      done(import.meta.env.MODE === 'android' ? 'Backup saved' : 'Backup download started')
    } catch {
      setError('Backup failed. Check device storage and retry.')
    } finally {
      setBusy(false)
    }
  }
  async function validate(file: File) {
    setBusy(true)
    setError('')
    try {
      if (file.size > 100 * 1024 * 1024) throw new Error()
      const entries = parseBackup(await file.text())
      if (!entries.length) setError('This backup is empty.')
      else setPending(entries)
    } catch {
      setError('Invalid or oversized SpendDiary backup. Nothing changed.')
    } finally {
      setBusy(false)
    }
  }
  async function confirm(entries: Expense[]) {
    setBusy(true)
    try {
      const count = await restore(entries)
      requestPersistence()
      done('Restored ' + count + ' · Skipped ' + (entries.length - count))
    } catch {
      setError('Restore failed. Nothing changed.')
    } finally {
      setBusy(false)
    }
  }
  return (
    <Sheet
      title={pending ? 'Restore backup?' : 'Backup & restore'}
      close={() => {
        if (!busy) close()
      }}
    >
      <div className={s.actions}>
        <img
          alt="SpendDiary"
          src={import.meta.env.BASE_URL + 'spenddiary.webp'}
          style={{
            width: 'min(65%, 208px)',
            height: 'auto',
            display: 'block',
            margin: '0 auto',
            background: 'white',
          }}
        />
        {pending ? (
          <>
            <p>
              Checked {pending.length} entries. Only missing entries will be added. Existing entries
              stay as they are. Previously deleted entries may return.
            </p>
            <button disabled={busy} className={s.primary} onClick={() => confirm(pending)}>
              Restore missing entries
            </button>
          </>
        ) : (
          <>
            <p>
              JSON and Excel files are unencrypted. Keep them private. JSON includes all months and
              notes.
            </p>
            <button disabled={busy} className={s.primary} onClick={backup}>
              Back up all expenses
            </button>
            <button disabled={busy} className={s.outline} onClick={() => input.current?.click()}>
              Restore from file
            </button>
            <input
              hidden
              ref={input}
              aria-label="Backup file"
              type="file"
              accept=".json,application/json"
              onChange={(e) => {
                const file = e.target.files?.[0]
                if (file) void validate(file)
                e.target.value = ''
              }}
            />
          </>
        )}
        {error && <p role="alert">{error}</p>}
        <button className={s.link} disabled={busy} onClick={close}>
          {pending ? 'Cancel' : 'Close'}
        </button>
      </div>
    </Sheet>
  )
}
