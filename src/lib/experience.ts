import type { TrainingHistoryEntry } from '../types'

/**
 * Total years trained, counting overlapping stints once.
 *
 * Two gyms worked simultaneously from 2021 to 2023 is two years of experience,
 * not four — otherwise holding several jobs at once would inflate the number.
 * Both stints still show on the profile; only the total is merged.
 *
 * This deliberately mirrors CoachServiceImpl.computeExperienceYears on the
 * backend. The server owns the stored value; this exists so the form can show
 * the same figure as you type, instead of the number jumping on save.
 */
export function mergedYears(history: TrainingHistoryEntry[]): number {
  const spans = history
    .filter(h => Number.isFinite(h.startYear) && Number.isFinite(h.endYear) && h.endYear >= h.startYear)
    .map(h => [h.startYear, h.endYear] as const)
    .sort((a, b) => a[0] - b[0])

  if (spans.length === 0) return 0

  let total = 0
  let [currentStart, currentEnd] = spans[0]
  for (let i = 1; i < spans.length; i++) {
    const [start, end] = spans[i]
    if (start <= currentEnd) {
      currentEnd = Math.max(currentEnd, end)   // overlapping or touching
    } else {
      total += currentEnd - currentStart       // a genuine gap
      currentStart = start
      currentEnd = end
    }
  }
  return total + (currentEnd - currentStart)
}
