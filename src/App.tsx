import { useEffect, useRef, useState } from 'react'
import { Entry, blank, draftOf, type Draft } from './Entry'
import { Summary } from './Summary'
import { Backups } from './Backups'
import { useToday } from './hooks'
import { backupDue, markReminder, requestPersistence } from './storage'
import { Sheet } from './Sheet'
import type { Expense } from './ledger'
import s from './ui.module.css'

type Screen = 'new' | 'summary' | 'list' | 'edit'

export function App() {
  const today = useToday()
  const currentMonth = today.slice(0, 7)
  const [screen, setScreen] = useState<Screen>('new')
  const [month, setMonth] = useState<string>()
  const [draft, setDraft] = useState<Draft>(blank)
  const [editing, setEditing] = useState<Expense>()
  const [editDraft, setEditDraft] = useState<Draft>(blank)
  const [backups, setBackups] = useState(false)
  const [due, setDue] = useState(false)
  const [toast, setToast] = useState('')
  const timer = useRef<number>(undefined)
  function notify(message: string) {
    clearTimeout(timer.current)
    setToast(message)
    timer.current = window.setTimeout(() => setToast(''), 2600)
  }
  useEffect(() => {
    let active = true
    requestPersistence()
    backupDue(currentMonth)
      .then((value) => {
        if (active) setDue(value)
      })
      .catch(() => {
        if (active) notify('Storage unavailable. Check browser settings.')
      })
    return () => {
      active = false
    }
  }, [currentMonth])
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [screen, month])
  useEffect(() => {
    if (import.meta.env.MODE !== 'android') return
    function back(event: Event) {
      const dialogs = document.querySelectorAll('dialog[open]')
      const dialog = dialogs[dialogs.length - 1]
      if (dialog) {
        event.preventDefault()
        dialog.dispatchEvent(new Event('cancel', { cancelable: true }))
      } else if (screen !== 'new') {
        event.preventDefault()
        if (screen === 'edit') setScreen('list')
        else if (screen === 'list') setScreen('summary')
        else {
          setMonth(undefined)
          setScreen('new')
        }
      }
    }
    window.addEventListener('diaryback', back)
    return () => window.removeEventListener('diaryback', back)
  }, [screen])
  function saved(date: string) {
    setMonth(date.slice(0, 7) === currentMonth ? undefined : date.slice(0, 7))
    if (screen === 'edit') {
      setScreen('list')
      setEditing(undefined)
      notify('Expense updated')
    } else {
      setDraft(blank)
      notify('Expense saved')
    }
  }
  return (
    <>
      {screen === 'new' ? (
        <Entry
          today={today}
          draft={draft}
          change={setDraft}
          saved={saved}
          notify={notify}
          navigate={() => setScreen('summary')}
        />
      ) : screen === 'edit' ? (
        <Entry
          today={today}
          original={editing}
          draft={editDraft}
          change={setEditDraft}
          saved={saved}
          notify={notify}
          navigate={() => setScreen('list')}
        />
      ) : (
        <Summary
          key={month ?? currentMonth}
          today={today}
          month={month ?? currentMonth}
          all={screen === 'list'}
          move={(next) => setMonth(next === currentMonth ? undefined : next)}
          back={() => {
            if (screen === 'list') setScreen('summary')
            else {
              setMonth(undefined)
              setScreen('new')
            }
          }}
          seeAll={() => setScreen('list')}
          edit={(entry) => {
            setEditing(entry)
            setEditDraft(draftOf(entry))
            setScreen('edit')
          }}
          notify={notify}
          backup={() => setBackups(true)}
        />
      )}
      {due && !backups && (
        <Sheet title="Monthly backup" close={() => setDue(false)}>
          <div className={s.actions}>
            <p>Save a private copy of your expenses in case your phone or browser data is lost.</p>
            <button className={s.primary} onClick={() => setBackups(true)}>
              Backup &amp; restore
            </button>
            <button
              className={s.link}
              onClick={() => {
                setDue(false)
                void markReminder().catch(() => notify('Could not save reminder'))
              }}
            >
              Remind me next month
            </button>
          </div>
        </Sheet>
      )}
      {backups && (
        <Backups
          close={() => {
            setDue(false)
            setBackups(false)
          }}
          done={(message) => {
            setBackups(false)
            setDue(false)
            notify(message)
          }}
        />
      )}
      {toast && (
        <div className={s.toast} role="status">
          {toast}
        </div>
      )}
    </>
  )
}
