import { useEffect, useState } from 'react'
import { Tag } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { focusField } from '../../lib/form'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { Specialty } from '../../types'

/** US-24 — admin CRUD for the specialty tag list coaches are tagged with
 *  and clients pick fitness goals from. Mirrors AdminPromoCodes' create
 *  form + list pattern. */
export function AdminSpecialties() {
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const { showToast } = useToast()
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [editName, setEditName] = useState('')

  function load() {
    specialtiesApi.listAll().then(setSpecialties).catch(() => {})
  }
  useEffect(load, [])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true); setError(null)
    try {
      await specialtiesApi.create(name.trim())
      showToast('Specialty added')
      setName('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create specialty.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleToggleActive(s: Specialty) {
    setBusyId(s.id); setError(null)
    try {
      await specialtiesApi.update(s.id, { isActive: !s.isActive })
      showToast('Specialty updated')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update specialty.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleSaveRename(s: Specialty) {
    if (!editName.trim() || editName.trim() === s.name) { setEditingId(null); return }
    setBusyId(s.id); setError(null)
    try {
      await specialtiesApi.update(s.id, { name: editName.trim() })
      showToast('Specialty renamed')
      setEditingId(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not rename specialty.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title="Specialties" subtitle="Manage the coach specialty / fitness goal list" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New specialty</p>
          <form onSubmit={handleCreate} className="flex gap-2 items-end">
            <div className="flex-1">
              <TextField id="specialty-name" label="Name" required value={name}
                onChange={e => setName(e.target.value)} placeholder="e.g. Boxing" />
            </div>
            <Button type="submit" loading={submitting} className="h-11 px-4">
              {submitting ? 'Adding…' : 'Add'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">All specialties</p>
          {specialties.length === 0 ? (
            <EmptyState icon={<Tag className="w-6 h-6 text-brand" />} title="No specialties yet"
              action={{ label: 'Add a specialty', onClick: () => focusField('specialty-name') }} />
          ) : (
            <div className="space-y-2">
              {specialties.map(s => (
                <Card key={s.id} className="flex justify-between items-center gap-3">
                  {editingId === s.id ? (
                    <input
                      value={editName}
                      onChange={e => setEditName(e.target.value)}
                      aria-label="Specialty name"
                      autoFocus
                      className="flex-1 h-9 px-3 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
                    />
                  ) : (
                    <p className={`font-medium ${s.isActive ? 'text-ink-900' : 'text-ink-500'}`}>{s.name}</p>
                  )}

                  <div className="flex items-center gap-3 flex-shrink-0">
                    {editingId === s.id ? (
                      <>
                        <button onClick={() => handleSaveRename(s)} disabled={busyId === s.id}
                          className="py-2 -my-2 text-xs text-brand font-semibold">
                          Save
                        </button>
                        <button onClick={() => setEditingId(null)} className="py-2 -my-2 text-xs text-ink-500 font-semibold">
                          Cancel
                        </button>
                      </>
                    ) : (
                      <button onClick={() => { setEditingId(s.id); setEditName(s.name) }}
                        className="py-2 -my-2 text-xs text-brand font-semibold">
                        Rename
                      </button>
                    )}
                    <span className={`text-xs font-semibold ${s.isActive ? 'text-brand' : 'text-ink-500'}`}>
                      {s.isActive ? 'Active' : 'Inactive'}
                    </span>
                    <button onClick={() => handleToggleActive(s)} disabled={busyId === s.id}
                      className="py-2 -my-2 text-xs text-ink-500 font-semibold underline">
                      {busyId === s.id ? 'Saving…' : s.isActive ? 'Deactivate' : 'Reactivate'}
                    </button>
                  </div>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
