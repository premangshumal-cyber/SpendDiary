import '@fontsource/ibm-plex-sans-devanagari/devanagari-500.css'
import '@fontsource/ibm-plex-sans-devanagari/devanagari-600.css'
import { StrictMode, useState } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource/ibm-plex-sans/latin-400.css'
import '@fontsource/ibm-plex-sans/latin-500.css'
import '@fontsource/ibm-plex-sans/latin-600.css'
import { App } from './App'
import { registerUpdates } from './pwa'
import { Sheet } from './Sheet'
import s from './ui.module.css'

function Update({ apply }: { apply?: () => void }) {
  const [visible, setVisible] = useState(true)
  if (!visible) return null
  const close = () => setVisible(false)
  return (
    <Sheet title={apply ? 'Update ready' : 'Offline setup failed'} close={close}>
      <div className={s.actions}>
        <p>
          {apply
            ? 'Reload SpendDiary now? Unsaved changes will be lost.'
            : 'Open SpendDiary again while online to enable offline use.'}
        </p>
        {apply && (
          <button className={s.primary} onClick={apply}>
            Reload
          </button>
        )}
        <button className={s.link} onClick={close}>
          {apply ? 'Later' : 'Close'}
        </button>
      </div>
    </Sheet>
  )
}
const root = createRoot(document.getElementById('root')!)
function render(update?: () => void, failed = false) {
  root.render(
    <StrictMode>
      <App />
      {(update || failed) && <Update apply={update} />}
    </StrictMode>,
  )
}
render()
void registerUpdates(
  (apply) => render(apply),
  () => render(undefined, true),
)
