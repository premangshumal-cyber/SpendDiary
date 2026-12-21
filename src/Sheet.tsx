import { useEffect, useRef, useState, type ReactNode } from 'react'
import { types, type Category } from './ledger'
import s from './ui.module.css'

export function Sheet({
  title,
  close,
  children,
}: {
  title: string
  close: () => void
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return (
    <dialog
      ref={ref}
      className={s.sheet}
      aria-label={title}
      onCancel={(event) => {
        event.preventDefault()
        close()
      }}
      onClick={(event) => {
        if (event.target === ref.current && event.clientY < ref.current.getBoundingClientRect().top)
          close()
      }}
    >
      <h2>{title}</h2>
      {children}
    </dialog>
  )
}
export function TypeSheet({
  category,
  current,
  close,
  choose,
}: {
  category: Category
  current: string
  close: () => void
  choose: (value: string) => void
}) {
  const choices = types[category]
  const [selected, setSelected] = useState(choices.includes(current) ? current : '')
  const [custom, setCustom] = useState(selected ? '' : current)
  function done() {
    choose(custom.trim() || selected)
  }
  return (
    <Sheet title={'What kind of ' + category.toLowerCase() + '?'} close={close}>
      <p className={s.optional}>Optional</p>
      <div className={s.types}>
        {choices.map((item) => (
          <button
            key={item}
            aria-pressed={selected === item}
            onClick={() => {
              setSelected(item)
              setCustom('')
            }}
          >
            {item}
          </button>
        ))}
      </div>
      <input
        className={s.custom}
        placeholder="Or type your own"
        aria-label="Or type your own"
        maxLength={60}
        value={custom}
        onKeyDown={(e) => {
          if (e.key === 'Enter') done()
        }}
        onChange={(e) => {
          setCustom(e.target.value)
          setSelected('')
        }}
      />
      <button className={s.primary} onClick={done}>
        Done
      </button>
      <button className={s.skip} onClick={() => choose('')}>
        Skip, keep just {category}
      </button>
    </Sheet>
  )
}
