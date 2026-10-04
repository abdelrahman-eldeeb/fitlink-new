import { useTranslation } from 'react-i18next'
import { Plus, X } from 'lucide-react'
import { SelectField, TextField } from './Fields'
import type { DietFoodItem, MealType, PortionUnit } from '../types'

export const MEAL_TYPES: MealType[] = ['BREAKFAST', 'LUNCH', 'DINNER', 'SNACK']

export const PORTION_UNITS: PortionUnit[] =
  ['GRAM', 'ML', 'PIECE', 'SERVING', 'CUP', 'TBSP', 'TSP', 'OZ']

export function emptyFoodItem(orderIndex: number, mealType: MealType = 'BREAKFAST'): DietFoodItem {
  return {
    mealType, name: '', brand: null, portionAmount: null, portionUnit: null,
    calories: null, proteinGrams: null, carbsGrams: null, fatGrams: null,
    notes: null, orderIndex,
  }
}

/**
 * The food list, shared by the client's own log and the coach's plan — the two
 * write the same rows, so they edit them through the same control.
 *
 * <p>`showMacros` is the only difference between the two callers. A coach
 * prescribing a day is working to protein and carb targets; a client logging
 * yesterday's lunch mostly can't fill those in, and four extra number fields
 * per row is the difference between a log they keep and one they abandon.
 * Macros a coach has set still render on the read-only view either way.
 */
export function DietFoodEditor({
  items, onChange, showMacros = false,
}: {
  items: DietFoodItem[]
  onChange: (next: DietFoodItem[]) => void
  showMacros?: boolean
}) {
  const { t } = useTranslation()

  function updateRow(i: number, patch: Partial<DietFoodItem>) {
    onChange(items.map((item, j) => (j === i ? { ...item, ...patch } : item)))
  }
  function addRow() {
    // New rows inherit the last row's meal: foods are entered a meal at a time,
    // so repeating breakfast four times beats re-picking it four times.
    const lastMeal = items.length > 0 ? items[items.length - 1].mealType : 'BREAKFAST'
    onChange([...items, emptyFoodItem(items.length, lastMeal)])
  }
  function removeRow(i: number) {
    onChange(items.filter((_, j) => j !== i).map((item, j) => ({ ...item, orderIndex: j })))
  }

  /** Empty string clears the field rather than storing 0 — a blank calorie box
   *  means "I don't know", which is not the same as a zero-calorie food. */
  const num = (v: string) => (v === '' ? null : Number(v))

  return (
    <div>
      <div className="space-y-3">
        {items.map((item, i) => (
          <div key={i} className="border border-ink-100 rounded-xl p-3 space-y-2">
            <div className="flex items-center gap-2">
              <div className="flex-1">
                <TextField label={t('client.diet.food')} value={item.name}
                  onChange={e => updateRow(i, { name: e.target.value })}
                  placeholder={t('client.diet.foodPlaceholder')} />
              </div>
              <button type="button" onClick={() => removeRow(i)}
                aria-label={t('common.remove')}
                className="mt-6 p-2 text-ink-500 hover:text-red-600">
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <SelectField label={t('client.diet.meal')} value={item.mealType}
                onChange={e => updateRow(i, { mealType: e.target.value as MealType })}>
                {MEAL_TYPES.map(m => (
                  <option key={m} value={m}>{t(`diet.meal.${m}`)}</option>
                ))}
              </SelectField>
              <TextField label={t('client.diet.brand')} value={item.brand ?? ''}
                onChange={e => updateRow(i, { brand: e.target.value || null })}
                placeholder={t('client.diet.brandPlaceholder')} />
            </div>

            <div className="grid grid-cols-3 gap-2">
              <TextField label={t('client.diet.amount')} type="number" min={0} step="0.1"
                value={item.portionAmount ?? ''}
                onChange={e => updateRow(i, { portionAmount: num(e.target.value) })} />
              <SelectField label={t('client.diet.unit')} value={item.portionUnit ?? ''}
                onChange={e => updateRow(i, {
                  portionUnit: (e.target.value || null) as PortionUnit | null,
                })}>
                <option value="">–</option>
                {PORTION_UNITS.map(u => (
                  <option key={u} value={u}>{t(`diet.unit.${u}`)}</option>
                ))}
              </SelectField>
              <TextField label={t('client.diet.calories')} type="number" min={0}
                value={item.calories ?? ''}
                onChange={e => updateRow(i, { calories: num(e.target.value) })} />
            </div>

            {showMacros && (
              <div className="grid grid-cols-3 gap-2">
                <TextField label={t('client.diet.protein')} type="number" min={0} step="0.1"
                  value={item.proteinGrams ?? ''}
                  onChange={e => updateRow(i, { proteinGrams: num(e.target.value) })} />
                <TextField label={t('client.diet.carbs')} type="number" min={0} step="0.1"
                  value={item.carbsGrams ?? ''}
                  onChange={e => updateRow(i, { carbsGrams: num(e.target.value) })} />
                <TextField label={t('client.diet.fat')} type="number" min={0} step="0.1"
                  value={item.fatGrams ?? ''}
                  onChange={e => updateRow(i, { fatGrams: num(e.target.value) })} />
              </div>
            )}

            <TextField label={t('client.diet.notesOptional')} value={item.notes ?? ''}
              onChange={e => updateRow(i, { notes: e.target.value || null })}
              placeholder={t('client.diet.notesPlaceholder')} />
          </div>
        ))}
      </div>

      <button type="button" onClick={addRow}
        className="w-full h-10 mt-3 rounded-card border-2 border-dashed border-line text-sm
                   font-semibold text-brand flex items-center justify-center gap-1.5">
        <Plus className="w-4 h-4" /> {t('client.diet.addFood')}
      </button>
    </div>
  )
}

/** Read-only rendering of a saved day, grouped by meal in eating order. */
export function DietFoodList({ items }: { items: DietFoodItem[] }) {
  const { t } = useTranslation()
  const byMeal = MEAL_TYPES
    .map(meal => ({ meal, rows: items.filter(i => i.mealType === meal) }))
    .filter(g => g.rows.length > 0)

  if (byMeal.length === 0) return null

  return (
    <div className="mt-2 pt-2 border-t border-ink-100 space-y-2.5">
      {byMeal.map(({ meal, rows }) => (
        <div key={meal}>
          <p className="text-[11px] font-semibold uppercase tracking-wide rtl:tracking-normal text-ink-500 mb-1">
            {t(`diet.meal.${meal}`)}
          </p>
          <div className="space-y-1">
            {rows.map((item, i) => (
              <div key={i} className="flex justify-between gap-3 text-sm">
                <span className="text-ink-900 font-medium">
                  {item.name}
                  {item.brand && <span className="text-ink-500 font-normal"> · {item.brand}</span>}
                </span>
                <span className="text-ink-500 whitespace-nowrap">
                  {item.portionAmount != null
                    ? `${item.portionAmount}${item.portionUnit ? ` ${t(`diet.unit.${item.portionUnit}`)}` : ''}`
                    : ''}
                  {item.calories != null ? ` · ${t('client.diet.kcal', { count: item.calories })}` : ''}
                </span>
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  )
}
