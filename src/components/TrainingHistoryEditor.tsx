import { TextField, SelectField } from './Fields'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import type { TrainingHistoryEntry, GymResponse } from '../types'

export const THIS_YEAR = new Date().getFullYear()
export const EARLIEST_YEAR = THIS_YEAR - 60

/**
 * Where a coach has trained clients — required, because it is now the only
 * source of their experience figure.
 *
 * A gym either exists on the platform (picked from the list, so the record
 * links to it) or it doesn't (typed by name). One row can't be both, which is
 * why choosing "Somewhere else" clears the gym id.
 *
 * Shared by the coach profile editor and coach signup so the two can't drift:
 * both write the same shape, and the server derives experienceYears from it.
 */
export function TrainingHistoryEditor({
  history,
  gyms,
  onChange,
}: {
  history: TrainingHistoryEntry[]
  /** Only id and name are read, so signed-out sign-up can pass the public
   *  gym directory while the profile editor passes full GymResponses. */
  gyms: Pick<GymResponse, 'id' | 'businessName'>[]
  onChange: (next: TrainingHistoryEntry[]) => void
}) {
  const { t } = useTranslation()
  function update(index: number, patch: Partial<TrainingHistoryEntry>) {
    onChange(history.map((h, i) => (i === index ? { ...h, ...patch } : h)))
  }

  function add() {
    onChange([...history, {
      id: null, gymId: null, gymName: '',
      startYear: THIS_YEAR - 1, endYear: THIS_YEAR,
    }])
  }

  return (
    <div>
      <span className="text-sm font-medium text-ink-700 mb-1.5 block">
        {t('training.whereTrained')}
        <span className="text-red-600 ms-0.5" aria-hidden>*</span>
      </span>

      {history.length === 0 && (
        <p className="text-xs text-red-600 mb-2">
          {t('training.needOnePlace')}
        </p>
      )}

      <div className="space-y-3">
        {history.map((entry, i) => {
          const invalidRange = entry.endYear < entry.startYear
          const missingPlace = entry.gymId == null && !entry.gymName.trim()

          return (
            <div key={i} className="rounded-card border border-line p-3 space-y-2.5">
              <SelectField
                label={t('training.gym')}
                value={entry.gymId != null ? String(entry.gymId) : 'OTHER'}
                onChange={e => {
                  const v = e.target.value
                  update(i, v === 'OTHER'
                    ? { gymId: null, gymName: '' }
                    : { gymId: Number(v), gymName: '' })
                }}
              >
                {gyms.map(g => (
                  <option key={g.id} value={g.id}>{g.businessName}</option>
                ))}
                <option value="OTHER">{t('training.somewhereElse')}</option>
              </SelectField>

              {entry.gymId == null && (
                <TextField
                  label={t('training.gymName')}
                  value={entry.gymName}
                  onChange={e => update(i, { gymName: e.target.value })}
                  error={missingPlace ? t('training.missingPlace') : undefined}
                />
              )}

              <div className="grid grid-cols-2 gap-3">
                <SelectField label={t('training.from')} value={entry.startYear}
                  onChange={e => update(i, { startYear: Number(e.target.value) })}>
                  {yearOptions()}
                </SelectField>
                <SelectField label={t('training.to')} value={entry.endYear}
                  onChange={e => update(i, { endYear: Number(e.target.value) })}
                  error={invalidRange ? t('training.invalidRange') : undefined}>
                  {yearOptions()}
                </SelectField>
              </div>

              <button
                type="button"
                onClick={() => onChange(history.filter((_, j) => j !== i))}
                className="h-11 text-xs font-semibold text-red-600"
              >
                {t('common.remove')}
              </button>
            </div>
          )
        })}
      </div>

      {/* type="button": inside the sign-up and profile forms a plain button submits. */}
      <Button type="button" variant="outline" fullWidth className="h-11 mt-3" onClick={add}>
        {t('training.addPlace')}
      </Button>
    </div>
  )
}

/** True when every row names a place and has a sane year range. */
export function trainingHistoryComplete(history: TrainingHistoryEntry[]): boolean {
  return history.length > 0 && history.every(h =>
    (h.gymId != null || h.gymName.trim().length > 0) && h.endYear >= h.startYear)
}

function yearOptions() {
  const years = []
  for (let y = THIS_YEAR; y >= EARLIEST_YEAR; y--) years.push(y)
  return years.map(y => <option key={y} value={y}>{y}</option>)
}
