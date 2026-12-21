import type { Category } from './ledger'
const paths = {
  Food: 'M3.5 1v5a3 3 0 0 0 6 0V1M6.5 1v18M16.5 19V1Q13 3 13 11h3.5',
  Travel: 'M3 15V4Q3 2 5 2H15Q17 2 17 4V15ZM3 9H17M6 15V18M14 15V18',
  Shopping: 'M3 6h14l-1 13H4ZM7 6a3 3 0 0 1 6 0',
  Bills: 'M4 1h12v18l-3-2-3 2-3-2-3 2ZM7 6h6M7 10h6',
  Recharge: 'M11 1 3 12h6l-1 7 8-11h-6Z',
  Health: 'M3 10h14M10 3v14',
  Education: 'M0 7 10 2 20 7 10 12ZM4 9v5q6 5 12 0V9',
  Other: 'M3 10h.01M10 10h.01M17 10h.01',
  Back: 'M17 10H3m6-6-6 6 6 6',
  Prev: 'M12 5l-5 5 5 5',
  Next: 'M8 5l5 5-5 5',
  Delete: 'M1 10 7 4h13v12H7ZM8 4l12 12M8 16 20 4',
}
export function Icon({ name }: { name: Category | 'Back' | 'Prev' | 'Next' | 'Delete' }) {
  return (
    <svg
      aria-hidden="true"
      width={name === 'Delete' ? 24 : 18}
      height={name === 'Delete' ? 24 : 18}
      viewBox="0 0 20 20"
      fill="none"
      stroke="currentColor"
      strokeWidth={name === 'Delete' ? 1.25 : 1.55}
      strokeLinecap="round"
      strokeLinejoin={name === 'Delete' ? 'miter' : 'round'}
      style={{ overflow: 'visible' }}
    >
      <path d={paths[name]} />
    </svg>
  )
}
