import { useEffect, useState } from 'react'
import { Hash } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { focusField } from '../../lib/form'
import { sessionCountOptionsApi } from '../../api/sessionCountOptions'
import { ApiError } from '../../api/client'
import type { SessionCountOption } from '../../types'

/** Admin CRUD for the session-count package options offered in the client
 *  Explore "Refine" package search. Mirrors AdminSpecialties' create form +
 *  list pattern. */
export function AdminSessionCountOptions() {
  const [options, setOptions] = useState<SessionCountOption[]>([])
  const { showToast } = useToast()
  const [count, setCount] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [editCount, setEditCount] = useState('')

  function load() {
    sessionCountOptionsApi.listAll().then(setOptions).catch(() => {})
  }
  useEffect(load, [])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true); setError(null)
    try {
      await sessionCountOptionsApi.create(Number(count))
      showToast('Option added')
      setCount('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create option.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleToggleActive(o: SessionCountOption) {
    setBusyId(o.id); setError(null)
    try {
      await sessionCountOptionsApi.update(o.id, { isActive: !o.isActive })
      showToast('Option updated')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update option.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleSaveEdit(o: SessionCountOption) {
    const next = Number(editCount)
    if (!next || next === o.sessionCount) { setEditingId(null); return }
    setBusyId(o.id); setError(null)
    try {
      await sessionCountOptionsApi.update(o.id, { sessionCount: next })
      showToast('Option updated')
      setEditingId(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update option.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title="Session-Count Options" subtitle="Manage the package sizes clients can search by" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New option</p>
          <form onSubmit={handleCreate} className="flex gap-2 items-end">
            <div className="flex-1">
              <TextField id="session-count" label="Session count" type="number" min={1} required value={count}
                onChange={e => setCount(e.target.value)} placeholder="e.g. 14" />
            </div>
            <Button type="submit" loading={submitting} className="h-11 px-4">
              {submitting ? 'Adding…' : 'Add'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">All options</p>
          {options.length === 0 ? (
            <EmptyState icon={<Hash className="w-6 h-6 text-brand" />} title="No options yet"
              action={{ label: 'Add an option', onClick: () => focusField('session-count') }} />
          ) : (
            <div className="space-y-2">
              {options.map(o => (
                <Card key={o.id} className="flex justify-between items-center gap-3">
                  {editingId === o.id ? (
                    <input
                      type="number" min={1}
                      value={editCount}
                      onChange={e => setEditCount(e.target.value)}
                      aria-label="Session count"
                      autoFocus
                      className="flex-1 h-9 px-3 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
                    />
                  ) : (
                    <p className={`font-medium ${o.isActive ? 'text-ink-900' : 'text-ink-500'}`}>
                      {o.sessionCount} sessions
                    </p>
                  )}

                  <div className="flex items-center gap-3 flex-shrink-0">
                    {editingId === o.id ? (
                      <>
                        <button onClick={() => handleSaveEdit(o)} disabled={busyId === o.id}
                          className="py-2 -my-2 text-xs text-brand font-semibold">
                          Save
                        </button>
                        <button onClick={() => setEditingId(null)} className="py-2 -my-2 text-xs text-ink-500 font-semibold">
                          Cancel
                        </button>
                      </>
                    ) : (
                      <button onClick={() => { setEditingId(o.id); setEditCount(String(o.sessionCount)) }}
                        className="px-1 -mx-1 py-2 -my-2 text-xs text-brand font-semibold">
                        Edit
                      </button>
                    )}
                    <span className={`text-xs font-semibold ${o.isActive ? 'text-brand' : 'text-ink-500'}`}>
                      {o.isActive ? 'Active' : 'Inactive'}
                    </span>
                    <button onClick={() => handleToggleActive(o)} disabled={busyId === o.id}
                      className="py-2 -my-2 text-xs text-ink-500 font-semibold underline">
                      {busyId === o.id ? 'Saving…' : o.isActive ? 'Deactivate' : 'Reactivate'}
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
