import { useTranslation } from 'react-i18next'

export interface SetRow {
  name: string
  sets: number | null
  reps: number | null
  /** kg, for a client's logged sets. */
  weight?: number | null
  /** seconds, for a coach's prescribed sets. */
  restSeconds?: number | null
}

/**
 * Exercises as a fixed-column table: the name, then one tabular column per
 * figure, so sets, reps and load line up down the list and read at a glance
 * mid-workout. Columns mirror in Arabic with the layout; the numbers keep
 * their own direction. Empty values show an en dash.
 */
export function SetTable({ rows, show }: {
  rows: SetRow[]
  /** Which figure columns to draw, in order. */
  show: ('sets' | 'reps' | 'weight' | 'rest')[]
}) {
  const { t } = useTranslation()
  const label = { sets: t('setTable.sets'), reps: t('setTable.reps'), weight: t('setTable.kg'), rest: t('setTable.rest') }
  const cell = (r: SetRow, c: (typeof show)[number]) => {
    const v = c === 'sets' ? r.sets : c === 'reps' ? r.reps : c === 'weight' ? r.weight : r.restSeconds
    if (v == null) return '–'
    return c === 'rest' ? `${v}s` : String(v)
  }
  return (
    <table className="w-full text-sm border-separate border-spacing-0 rounded-card overflow-hidden bg-ink-100">
      <thead>
        <tr className="text-caption text-ink-500">
          <th scope="col" className="text-start font-medium px-3.5 pt-2.5 pb-2">{t('setTable.exercise')}</th>
          {show.map(c => (
            <th key={c} scope="col" className="text-end font-medium px-2 pt-2.5 pb-2 w-12 last:pe-3.5">{label[c]}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r, i) => (
          <tr key={i} className="bg-surface">
            <th scope="row" className="text-start font-semibold text-ink-900 px-3.5 py-3 border-t border-ink-100" dir="auto">
              {r.name}
            </th>
            {show.map(c => (
              <td key={c} className="text-end text-num-m text-ink-900 tabular-nums px-2 py-3 border-t border-ink-100 last:pe-3.5">
                <bdi>{cell(r, c)}</bdi>
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  )
}
