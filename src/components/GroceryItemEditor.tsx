import { useTranslation } from 'react-i18next'
import { Check, Plus, X } from 'lucide-react'
import { SelectField, TextField } from './Fields'
import type { GroceryCategory, PortionUnit, ShoppingItem } from '../types'
import { PORTION_UNITS } from './DietFoodEditor'

/** Ordered the way a shop is walked, not alphabetically — the list is grouped
 *  by this, and the group order is the route round the aisles. */
export const GROCERY_CATEGORIES: GroceryCategory[] = [
  'PRODUCE', 'PROTEIN', 'DAIRY', 'BAKERY', 'GRAINS',
  'PANTRY', 'FROZEN', 'BEVERAGES', 'SUPPLEMENTS', 'OTHER',
]

export function emptyShoppingItem(
  orderIndex: number, category: GroceryCategory = 'PRODUCE',
): ShoppingItem {
  return {
    id: null, category, name: '', brand: null, quantity: null, unit: null,
    notes: null, purchased: false, orderIndex,
  }
}

/**
 * The item list, shared by the client's own list and the coach's — the two
 * write the same rows, so they edit them through the same control.
 *
 * <p>Deliberately fewer fields per row than the diet editor: a shopping list is
 * written standing in a kitchen with a cupboard open, and every field that
 * isn't "what" and "how much" is a field that stops it getting written. Macros
 * belong to the plan, not the trolley.
 */
export function GroceryItemEditor({
  items, onChange,
}: {
  items: ShoppingItem[]
  onChange: (next: ShoppingItem[]) => void
}) {
  const { t } = useTranslation()

  function updateRow(i: number, patch: Partial<ShoppingItem>) {
    onChange(items.map((item, j) => (j === i ? { ...item, ...patch } : item)))
  }
  function addRow() {
    // New rows inherit the last row's category: a list is written an aisle at a
    // time, so repeating "produce" four times beats re-picking it four times.
    const last = items.length > 0 ? items[items.length - 1].category : 'PRODUCE'
    onChange([...items, emptyShoppingItem(items.length, last)])
  }
  function removeRow(i: number) {
    onChange(items.filter((_, j) => j !== i).map((item, j) => ({ ...item, orderIndex: j })))
  }

  /** Empty string clears the field rather than storing 0 — a blank quantity
   *  means "however much", which is not the same as none. */
  const num = (v: string) => (v === '' ? null : Number(v))

  return (
    <div>
      <div className="space-y-3">
        {items.map((item, i) => (
          <div key={i} className="border border-ink-100 rounded-xl p-3 space-y-2">
            <div className="flex items-center gap-2">
              <div className="flex-1">
                <TextField label={t('grocery.item')} value={item.name}
                  onChange={e => updateRow(i, { name: e.target.value })}
                  placeholder={t('grocery.itemPlaceholder')} />
              </div>
              <button type="button" onClick={() => removeRow(i)}
                aria-label={t('common.remove')}
                className="mt-6 p-2 text-ink-500 hover:text-red-600">
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <SelectField label={t('grocery.category')} value={item.category}
                onChange={e => updateRow(i, { category: e.target.value as GroceryCategory })}>
                {GROCERY_CATEGORIES.map(c => (
                  <option key={c} value={c}>{t(`grocery.categoryName.${c}`)}</option>
                ))}
              </SelectField>
              <TextField label={t('grocery.brand')} value={item.brand ?? ''}
                onChange={e => updateRow(i, { brand: e.target.value || null })}
                placeholder={t('grocery.brandPlaceholder')} />
            </div>

            <div className="grid grid-cols-2 gap-2">
              <TextField label={t('grocery.quantity')} type="number" min={0} step="0.1"
                value={item.quantity ?? ''}
                onChange={e => updateRow(i, { quantity: num(e.target.value) })} />
              <SelectField label={t('grocery.unit')} value={item.unit ?? ''}
                onChange={e => updateRow(i, {
                  unit: (e.target.value || null) as PortionUnit | null,
                })}>
                <option value="">–</option>
                {PORTION_UNITS.map(u => (
                  <option key={u} value={u}>{t(`diet.unit.${u}`)}</option>
                ))}
              </SelectField>
            </div>

            <TextField label={t('grocery.notesOptional')} value={item.notes ?? ''}
              onChange={e => updateRow(i, { notes: e.target.value || null })}
              placeholder={t('grocery.notesPlaceholder')} />
          </div>
        ))}
      </div>

      <button type="button" onClick={addRow}
        className="w-full h-10 mt-3 rounded-card border-2 border-dashed border-line text-sm
                   font-semibold text-brand flex items-center justify-center gap-1.5">
        <Plus className="w-4 h-4" /> {t('grocery.addItem')}
      </button>
    </div>
  )
}

/** How an item reads once saved: "2 kg · Juhayna", or nothing at all when
 *  neither was filled in. */
function itemDetail(item: ShoppingItem, unitLabel: (u: PortionUnit) => string) {
  const amount = item.quantity != null
    ? `${item.quantity}${item.unit ? ` ${unitLabel(item.unit)}` : ''}`
    : ''
  return [amount, item.brand].filter(Boolean).join(' · ')
}

/**
 * The saved list, grouped by aisle.
 *
 * <p>`onToggle` is what turns it from a document into a shopping list. Passed
 * by the client's screen and left off by the coach's: the coach chose what goes
 * on the list, but only the person in the shop can say what came back.
 */
export function GroceryItemList({
  items, onToggle, busy = false,
}: {
  items: ShoppingItem[]
  onToggle?: (item: ShoppingItem) => void
  busy?: boolean
}) {
  const { t } = useTranslation()
  const unitLabel = (u: PortionUnit) => t(`diet.unit.${u}`)

  const byCategory = GROCERY_CATEGORIES
    .map(category => ({ category, rows: items.filter(i => i.category === category) }))
    .filter(g => g.rows.length > 0)

  if (byCategory.length === 0) return null

  return (
    <div className="mt-2 pt-2 border-t border-ink-100 space-y-2.5">
      {byCategory.map(({ category, rows }) => (
        <div key={category}>
          <p className="text-[11px] font-semibold uppercase tracking-wide rtl:tracking-normal text-ink-500 mb-1">
            {t(`grocery.categoryName.${category}`)}
          </p>
          <div className="space-y-1">
            {rows.map((item, i) => {
              const detail = itemDetail(item, unitLabel)
              const body = (
                <>
                  {/* The checkbox is drawn rather than an <input>: it has to sit
                      flush with the row on both LTR and RTL, and a native one
                      brings its own platform sizing to fight with. */}
                  <span className={`w-5 h-5 rounded-md border flex items-center justify-center
                    flex-shrink-0 mt-0.5 ${item.purchased
                      ? 'bg-brand-fill border-border-brand text-on-fill'
                      : 'border-line'}`}>
                    {item.purchased && <Check className="w-3.5 h-3.5" />}
                  </span>
                  <span className="flex-1 min-w-0 flex justify-between gap-3 text-sm">
                    <span className={`font-medium ${item.purchased
                      ? 'text-ink-500 line-through' : 'text-ink-900'}`}>
                      {item.name}
                    </span>
                    {detail && (
                      <span className="text-ink-500 whitespace-nowrap">{detail}</span>
                    )}
                  </span>
                </>
              )

              return onToggle ? (
                <button key={item.id ?? i} type="button" disabled={busy}
                  onClick={() => onToggle(item)}
                  aria-pressed={item.purchased}
                  className="w-full flex items-start gap-2.5 text-start py-0.5
                             disabled:opacity-60">
                  {body}
                </button>
              ) : (
                <div key={item.id ?? i} className="flex items-start gap-2.5 py-0.5">
                  {body}
                </div>
              )
            })}
          </div>
        </div>
      ))}
    </div>
  )
}
