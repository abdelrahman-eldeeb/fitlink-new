import { useCallback, useRef, useState } from 'react'
import { Trash2, Eye, Flag, Plus, Move, Compass, ImageUp, Dumbbell, Globe } from 'lucide-react'
import { useLocation, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { ConfirmModal } from '../../components/ConfirmModal'
import { PanoramaViewer, type PanoramaHandle } from '../../components/PanoramaViewer'
import { TourViewer, useTourViewerLabels } from '../../components/TourViewer'
import { SectionBody } from '../../components/SectionBody'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { readImageSize, fileToScaledDataUrl, isImageFile } from '../../lib/image'
import { PANORAMA, panoramaProblem, startAreaOf, unreachableAreas, linkLabel } from '../../lib/tour'
import { gymsApi } from '../../api/gyms'
import { gymToursApi } from '../../api/gymTours'
import { ApiError } from '../../api/client'
import type { GymResponse, GymTourResponse, TourAreaResponse } from '../../types'

/** What the history entry says is open: the gym list, a gym's tour, one of
 *  its areas, or the visitor preview. Back steps out one level. */
interface TourNavState { gym?: GymResponse; areaId?: number; preview?: boolean }

/**
 * Checks the file is a real equirectangular panorama, then makes the two
 * images the server stores: the panorama at up to 4096 px wide and a small
 * thumbnail for lists and the area picker.
 */
async function preparePanorama(file: File): Promise<{ panoramaImage: string; thumbnailImage: string } | { problem: string }> {
  if (!isImageFile(file)) return { problem: 'Choose a JPEG, PNG or WebP picture.' }
  const { width, height } = await readImageSize(file)
  const problem = panoramaProblem(width, height)
  if (problem) return { problem }
  const [panoramaImage, thumbnailImage] = await Promise.all([
    fileToScaledDataUrl(file, PANORAMA.maxEdge, 0.85),
    fileToScaledDataUrl(file, PANORAMA.thumbEdge, 0.75),
  ])
  return { panoramaImage, thumbnailImage }
}

const errorText = (err: unknown, fallback: string) => (err instanceof ApiError ? err.message : fallback)

/** US-28a/US-28b — the tour is curated centrally: an admin uploads panoramas on
 *  a gym's behalf, places the arrows between them and publishes it; all three
 *  roles view the result. Gyms see their own tour read-only at Gym → 360° Tour. */
export function AdminGymTours() {
  const location = useLocation()
  const navigate = useNavigate()
  const nav = (location.state as TourNavState | null) ?? {}
  const [search, setSearch] = useState('')

  const gymsSection = useSection(
    () => gymsApi.search({}),
    [],
    [] as GymResponse[],
    'Could not load gyms.',
  )

  if (nav.gym) {
    return <GymTourEditor gym={nav.gym} areaId={nav.areaId ?? null} preview={!!nav.preview} />
  }

  const term = search.trim().toLowerCase()
  const filtered = term
    ? gymsSection.data.filter(g => g.businessName.toLowerCase().includes(term))
    : gymsSection.data

  return (
    <div>
      <TopHeader title="360° Tours" subtitle="Build and publish a gym's virtual tour" />
      <div className="px-5 space-y-3 pb-8">
        <TextField label="Find a gym" value={search} onChange={e => setSearch(e.target.value)}
          placeholder="Gym name…" />

        <SectionBody section={gymsSection} rows={4}>
          {filtered.length === 0 ? (
            <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title="No gyms found"
              description="Try a different name."
              action={{ label: 'Clear search', onClick: () => setSearch('') }} />
          ) : (
            <div className="space-y-2">
              {filtered.map(g => (
                <Card key={g.id} className="flex items-center justify-between gap-3">
                  <button className="text-start flex-1 min-w-0" onClick={() => navigate('/admin/gym-tours', { state: { gym: g } })}>
                    <p className="font-medium text-ink-900 text-sm truncate">{g.businessName}</p>
                    <p className="text-xs text-ink-500 truncate">{g.area ?? g.city}</p>
                  </button>
                  <span className="text-xs font-semibold text-brand shrink-0">Manage →</span>
                </Card>
              ))}
            </div>
          )}
        </SectionBody>
      </div>
    </div>
  )
}

function GymTourEditor({ gym, areaId, preview }: { gym: GymResponse; areaId: number | null; preview: boolean }) {
  const navigate = useNavigate()
  const { showToast } = useToast()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)

  const tourSection = useSection(
    () => gymToursApi.get(gym.id),
    [gym.id],
    null as GymTourResponse | null,
    'Could not load this tour.',
  )
  const tour = tourSection.data

  /** Runs one write; the answer is the whole tour, so the screen redraws from it. */
  const run = useCallback(async (work: () => Promise<GymTourResponse | void>, done?: string) => {
    setBusy(true)
    setError(null)
    try {
      const next = await work()
      if (next) tourSection.setData(next)
      if (done) showToast(done)
      return true
    } catch (err) {
      setError(errorText(err, 'That did not save. Try again.'))
      return false
    } finally {
      setBusy(false)
    }
  }, [tourSection, showToast])

  const openArea = (id: number) => navigate('/admin/gym-tours', { state: { gym, areaId: id } })
  const openPreview = () => navigate('/admin/gym-tours', { state: { gym, preview: true } })

  const area = tour?.areas.find(a => a.id === areaId) ?? null

  if (tour && preview) {
    return <TourPreview gym={gym} tour={tour} />
  }
  if (tour && area) {
    return <AreaEditor gym={gym} tour={tour} area={area} run={run} busy={busy} error={error} />
  }

  const unreachable = tour ? unreachableAreas(tour) : []
  const published = tour?.status === 'PUBLISHED'

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle="360° tour" backFallback="/admin/gym-tours" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <SectionBody section={tourSection} rows={3}>
          {tour && (
            <>
              <Card className="space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="font-semibold text-ink-900">Tour status</p>
                    <p className="text-xs text-ink-500">
                      {published
                        ? 'Clients and coaches can open it. Edits go live straight away; one that would cut an area off is refused.'
                        : 'Only admin and the gym can see it. Publish when it is ready.'}
                    </p>
                  </div>
                  <Badge tone={published ? 'teal' : 'gray'}>{published ? 'Published' : 'Draft'}</Badge>
                </div>
                <div className="grid grid-cols-2 gap-2">
                  <Button variant="outline" disabled={tour.areas.length === 0} onClick={openPreview}>
                    <span className="inline-flex items-center gap-1.5"><Eye className="w-4 h-4" /> Preview</span>
                  </Button>
                  {published ? (
                    <Button variant="outline" loading={busy}
                      onClick={() => run(() => gymToursApi.unpublish(gym.id), 'Tour unpublished')}>Unpublish</Button>
                  ) : (
                    <Button loading={busy} disabled={tour.areas.length === 0 || unreachable.length > 0}
                      onClick={() => run(() => gymToursApi.publish(gym.id), 'Tour published')}>Publish</Button>
                  )}
                </div>
                {unreachable.length > 0 && (
                  <p className="text-xs text-amber-700 leading-relaxed">
                    Visitors can't reach {unreachable.map(a => `"${a.areaName}"`).join(', ')} from the start area.
                    {published
                      ? ` Add an arrow into ${unreachable.length === 1 ? 'it' : 'them'} so visitors can walk there.`
                      : ` Publishing is blocked until an arrow leads into ${unreachable.length === 1 ? 'it' : 'each one'}.`}
                  </p>
                )}
              </Card>

              <AddAreaCard gym={gym} run={run} busy={busy} />

              <p className="font-bold text-ink-900 pt-2">
                {tour.areas.length === 0 ? 'No areas yet' : `Areas (${tour.areas.length})`}
              </p>
              {tour.areas.length === 0 ? (
                <EmptyState icon={<Globe className="w-6 h-6 text-brand" />} title="No panoramas yet"
                  description="Upload the first panorama — it becomes where visitors start." />
              ) : (
                <div className="space-y-2">
                  {tour.areas.map(a => (
                    <Card key={a.id} className="flex items-center gap-3">
                      <button className="flex items-center gap-3 text-start flex-1 min-w-0" onClick={() => openArea(a.id)}>
                        {a.thumbnailUrl
                          ? <img src={a.thumbnailUrl} alt="" loading="lazy" className="w-20 h-10 rounded-lg object-cover shrink-0" />
                          : <span className="w-20 h-10 rounded-lg bg-ink-100 shrink-0" />}
                        <span className="min-w-0">
                          <span className="block font-medium text-ink-900 text-sm truncate">{a.areaName}</span>
                          <span className="block text-xs text-ink-500">
                            {a.id === tour.startAreaId ? 'Start · ' : ''}
                            {a.links.length === 0 ? 'No arrows yet' : `${a.links.length} arrow${a.links.length === 1 ? '' : 's'}`}
                          </span>
                        </span>
                      </button>
                      <span className="text-xs font-semibold text-brand shrink-0">Edit →</span>
                    </Card>
                  ))}
                </div>
              )}

              {tour.id != null && (
                <Button variant="ghost" fullWidth className="text-red-600" onClick={() => setConfirmDelete(true)}>
                  <span className="inline-flex items-center gap-1.5"><Trash2 className="w-4 h-4" /> Delete the whole tour</span>
                </Button>
              )}
            </>
          )}
        </SectionBody>
      </div>

      <ConfirmModal open={confirmDelete} destructive busy={busy}
        title="Delete this tour?"
        message={`Every panorama and arrow in ${gym.businessName}'s tour is removed for good. Visitors lose it at once.`}
        confirmLabel="Delete tour"
        onCancel={() => setConfirmDelete(false)}
        onConfirm={async () => {
          const ok = await run(async () => {
            await gymToursApi.deleteTour(gym.id)
            return gymToursApi.get(gym.id)
          }, 'Tour deleted')
          if (ok) setConfirmDelete(false)
        }} />
    </div>
  )
}

type Run = (work: () => Promise<GymTourResponse | void>, done?: string) => Promise<boolean>

function AddAreaCard({ gym, run, busy }: { gym: GymResponse; run: Run; busy: boolean }) {
  const [areaName, setAreaName] = useState('')
  const [problem, setProblem] = useState<string | null>(null)
  const [preparing, setPreparing] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  async function upload() {
    const file = fileRef.current?.files?.[0]
    setProblem(null)
    if (!areaName.trim()) { setProblem('Give this area a name first.'); return }
    if (!file) { setProblem('Choose a 360° panorama image.'); return }
    setPreparing(true)
    try {
      const prepared = await preparePanorama(file)
      if ('problem' in prepared) { setProblem(prepared.problem); return }
      const ok = await run(() => gymToursApi.addArea(gym.id, { areaName: areaName.trim(), ...prepared }), 'Area added')
      if (ok) {
        setAreaName('')
        if (fileRef.current) fileRef.current.value = ''
      }
    } catch {
      setProblem('That picture could not be read. Save it again as a JPEG and retry.')
    } finally {
      setPreparing(false)
    }
  }

  return (
    <Card>
      <p className="font-semibold text-ink-900 mb-3">Add an area</p>
      <div className="space-y-3">
        <TextField id="area-name" label="Area name" placeholder="e.g. Entrance, Reception, Free Weights"
          maxLength={200} value={areaName} onChange={e => setAreaName(e.target.value)} />
        <div>
          <label htmlFor="area-panorama" className="text-xs font-medium text-ink-500 mb-1 block">360° image</label>
          <input id="area-panorama" ref={fileRef} type="file" accept="image/jpeg,image/png,image/webp"
            className="text-sm text-ink-700 w-full" />
          <p className="text-[11px] text-ink-500 mt-1">
            Equirectangular only — twice as wide as it is tall. {PANORAMA.ideal} is ideal.
          </p>
          {problem && <p role="alert" className="text-xs text-red-600 mt-2 leading-relaxed">{problem}</p>}
        </div>
        <Button fullWidth loading={preparing || busy} onClick={upload}>
          {preparing ? 'Preparing…' : 'Upload panorama'}
        </Button>
      </div>
    </Card>
  )
}

/** What the panorama is being clicked for. */
type Picking = null | { mode: 'add' } | { mode: 'move'; linkId: number }

function AreaEditor({ gym, tour, area, run, busy, error }: {
  gym: GymResponse; tour: GymTourResponse; area: TourAreaResponse; run: Run; busy: boolean; error: string | null
}) {
  const navigate = useNavigate()
  const handleRef = useRef<PanoramaHandle | null>(null)
  const replaceRef = useRef<HTMLInputElement>(null)
  const [picking, setPicking] = useState<Picking>(null)
  const [pending, setPending] = useState<{ yaw: number; pitch: number } | null>(null)
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [newTarget, setNewTarget] = useState<number | ''>('')
  const [newLabel, setNewLabel] = useState('')
  const [withReturn, setWithReturn] = useState(true)
  const [editTarget, setEditTarget] = useState<number | ''>('')
  const [editLabel, setEditLabel] = useState('')
  const [name, setName] = useState(area.areaName)
  const [problem, setProblem] = useState<string | null>(null)
  const [confirmDelete, setConfirmDelete] = useState(false)

  const selected = area.links.find(l => l.id === selectedId) ?? null
  const others = tour.areas.filter(a => a.id !== area.id)
  const linkedTargets = new Set(area.links.map(l => l.toAreaId))
  const freeTargets = others.filter(a => !linkedTargets.has(a.id))
  const newTargetArea = newTarget === '' ? null : tour.areas.find(a => a.id === newTarget) ?? null
  const targetLeadsBack = !!newTargetArea?.links.some(l => l.toAreaId === area.id)
  const hotspots = area.links.map(l => ({ id: l.id, yaw: l.yaw, pitch: l.pitch, label: linkLabel(l) }))

  const onReady = useCallback((h: PanoramaHandle) => { handleRef.current = h }, [])
  const onPick = useCallback((pos: { yaw: number; pitch: number }) => setPending(pos), [])
  const onSelect = useCallback((id: number) => {
    const link = area.links.find(l => l.id === id)
    if (!link) return
    setPicking(null)
    setPending(null)
    setSelectedId(id)
    setEditTarget(link.toAreaId)
    setEditLabel(link.label ?? '')
  }, [area.links])

  function cancelPicking() {
    setPicking(null)
    setPending(null)
  }

  async function saveNew() {
    if (!pending || newTarget === '') return
    const addBack = withReturn && !targetLeadsBack
    const ok = await run(() => gymToursApi.addLink(gym.id, area.id, {
      toAreaId: Number(newTarget), yaw: pending.yaw, pitch: pending.pitch, label: newLabel.trim() || undefined,
      withReturn: addBack,
    }), addBack ? 'Arrows added both ways' : 'Arrow added')
    if (ok) { cancelPicking(); setNewTarget(''); setNewLabel('') }
  }

  async function saveSelected() {
    if (!selected || editTarget === '') return
    const pos = pending ?? { yaw: selected.yaw, pitch: selected.pitch }
    const ok = await run(() => gymToursApi.updateLink(gym.id, area.id, selected.id, {
      toAreaId: Number(editTarget), yaw: pos.yaw, pitch: pos.pitch, label: editLabel.trim() || undefined,
    }), 'Arrow saved')
    if (ok) cancelPicking()
  }

  async function deleteSelected() {
    if (!selected) return
    const ok = await run(() => gymToursApi.deleteLink(gym.id, area.id, selected.id), 'Arrow removed')
    if (ok) { setSelectedId(null); cancelPicking() }
  }

  async function replacePanorama() {
    const file = replaceRef.current?.files?.[0]
    if (!file) return
    setProblem(null)
    try {
      const prepared = await preparePanorama(file)
      if ('problem' in prepared) { setProblem(prepared.problem); return }
      await run(() => gymToursApi.updateArea(gym.id, area.id, prepared), 'Panorama replaced')
    } catch {
      setProblem('That picture could not be read. Save it again as a JPEG and retry.')
    } finally {
      if (replaceRef.current) replaceRef.current.value = ''
    }
  }

  const isStart = tour.startAreaId === area.id || (!tour.startAreaId && startAreaOf(tour)?.id === area.id)

  return (
    <div>
      <TopHeader title={area.areaName} subtitle={`${gym.businessName} · 360° tour`} backFallback="/admin/gym-tours" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <PanoramaViewer
          panorama={area.panoramaUrl}
          initialView={{ yaw: area.initialYaw, pitch: area.initialPitch }}
          hotspots={hotspots}
          selectedId={selectedId}
          pending={pending}
          picking={picking != null}
          onPick={onPick}
          onSelect={onSelect}
          onReady={onReady}
          className="w-full h-[55vh] min-h-72 rounded-card overflow-hidden"
        />

        {picking && !pending && (
          <Card className="flex items-center justify-between gap-3 border border-border-brand">
            <p className="text-sm text-ink-700">
              {picking.mode === 'add'
                ? 'Turn to the doorway or path, then tap where the arrow should sit.'
                : 'Tap the new spot for this arrow.'}
            </p>
            <Button variant="ghost" onClick={cancelPicking}>Cancel</Button>
          </Card>
        )}

        {picking?.mode === 'add' && pending && (
          <Card className="space-y-3">
            <p className="font-semibold text-ink-900 text-sm">New arrow</p>
            <SelectField label="Leads to" value={newTarget}
              onChange={e => setNewTarget(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Choose an area…</option>
              {freeTargets.map(a => <option key={a.id} value={a.id}>{a.areaName}</option>)}
            </SelectField>
            <TextField label="Label (optional)" placeholder="Shown under the arrow; defaults to the area name"
              maxLength={60} value={newLabel} onChange={e => setNewLabel(e.target.value)} />
            {newTargetArea && (targetLeadsBack ? (
              <p className="text-xs text-ink-500">
                “{newTargetArea.areaName}” already has an arrow back here.
              </p>
            ) : (
              <label className="flex items-start gap-2 text-sm text-ink-700">
                <input type="checkbox" className="mt-0.5 accent-[var(--color-brand-fill)]"
                  checked={withReturn} onChange={e => setWithReturn(e.target.checked)} disabled={busy} />
                <span>
                  Also add the way back from “{newTargetArea.areaName}” to “{area.areaName}”
                  <span className="block text-xs text-ink-500">
                    Placed behind the visitor as they arrive. Open “{newTargetArea.areaName}” to move it
                    onto the real doorway if it lands in the wrong spot.
                  </span>
                </span>
              </label>
            ))}
            <div className="grid grid-cols-2 gap-2">
              <Button variant="ghost" onClick={() => setPending(null)}>Place again</Button>
              <Button loading={busy} disabled={newTarget === ''} onClick={saveNew}>Save arrow</Button>
            </div>
            <Button variant="ghost" fullWidth onClick={cancelPicking}>Cancel</Button>
          </Card>
        )}

        {selected && !(picking?.mode === 'add') && (
          <Card className="space-y-3">
            <div className="flex items-center justify-between">
              <p className="font-semibold text-ink-900 text-sm">Arrow to {selected.toAreaName}</p>
              <button className="text-xs text-ink-500" onClick={() => { setSelectedId(null); cancelPicking() }}>Close</button>
            </div>
            <SelectField label="Leads to" value={editTarget}
              onChange={e => setEditTarget(e.target.value ? Number(e.target.value) : '')}>
              {others.filter(a => a.id === selected.toAreaId || !linkedTargets.has(a.id))
                .map(a => <option key={a.id} value={a.id}>{a.areaName}</option>)}
            </SelectField>
            <TextField label="Label (optional)" maxLength={60} value={editLabel}
              onChange={e => setEditLabel(e.target.value)} />
            {picking?.mode === 'move'
              ? <p className="text-xs text-ink-500">{pending ? 'New spot chosen — save to move it.' : 'Tap the panorama where it should go.'}</p>
              : (
                <Button variant="outline" fullWidth onClick={() => { setPending(null); setPicking({ mode: 'move', linkId: selected.id }) }}>
                  <span className="inline-flex items-center gap-1.5"><Move className="w-4 h-4" /> Move on the panorama</span>
                </Button>
              )}
            <div className="grid grid-cols-2 gap-2">
              <Button variant="ghost" className="text-red-600" loading={busy} onClick={deleteSelected}>
                <span className="inline-flex items-center gap-1.5"><Trash2 className="w-4 h-4" /> Delete</span>
              </Button>
              <Button loading={busy} onClick={saveSelected}>Save</Button>
            </div>
          </Card>
        )}

        {!picking && !selected && (
          <Card className="space-y-2">
            <p className="font-semibold text-ink-900 text-sm">Arrows from here</p>
            {area.links.length === 0 && <p className="text-xs text-ink-500">None yet — add one to link this area to the next.</p>}
            {area.links.map(l => (
              <button key={l.id} onClick={() => onSelect(l.id)}
                className="w-full flex items-center justify-between border border-ink-100 rounded-xl px-3 py-2 text-start">
                <span className="text-sm text-ink-700">→ {l.toAreaName}{l.label ? ` · “${l.label}”` : ''}</span>
                <span className="text-xs text-brand font-semibold">Edit</span>
              </button>
            ))}
            {others.length === 0
              ? <p className="text-xs text-ink-500">Add another area first to link one here.</p>
              : freeTargets.length === 0
                ? <p className="text-xs text-ink-500">Every other area already has an arrow from here.</p>
                : (
                  <Button fullWidth onClick={() => { setSelectedId(null); setPending(null); setPicking({ mode: 'add' }) }}>
                    <span className="inline-flex items-center gap-1.5"><Plus className="w-4 h-4" /> Add navigation point</span>
                  </Button>
                )}
          </Card>
        )}

        <Card className="space-y-3">
          <p className="font-semibold text-ink-900 text-sm">This area</p>
          <div className="grid grid-cols-2 gap-2">
            <Button variant="outline" loading={busy} onClick={() => {
              const pos = handleRef.current?.getPosition()
              if (pos) run(() => gymToursApi.updateArea(gym.id, area.id, { initialYaw: pos.yaw, initialPitch: pos.pitch }),
                'Opening view saved')
            }}>
              <span className="inline-flex items-center gap-1.5"><Compass className="w-4 h-4" /> Opening view</span>
            </Button>
            <Button variant="outline" loading={busy} disabled={isStart}
              onClick={() => run(() => gymToursApi.setStart(gym.id, area.id), 'Start area set')}>
              <span className="inline-flex items-center gap-1.5"><Flag className="w-4 h-4" /> {isStart ? 'Start area' : 'Make start'}</span>
            </Button>
          </div>
          <p className="text-[11px] text-ink-500">
            Opening view: turn the panorama to face what visitors should see first, then tap it.
          </p>
          <div className="flex items-end gap-2">
            <div className="flex-1">
              <TextField label="Name" maxLength={200} value={name} onChange={e => setName(e.target.value)} />
            </div>
            <Button variant="outline" loading={busy} disabled={!name.trim() || name.trim() === area.areaName}
              onClick={() => run(() => gymToursApi.updateArea(gym.id, area.id, { areaName: name.trim() }), 'Renamed')}>
              Rename
            </Button>
          </div>
          <div>
            <label htmlFor="replace-panorama" className="text-xs font-medium text-ink-500 mb-1 inline-flex items-center gap-1">
              <ImageUp className="w-3.5 h-3.5" /> Replace panorama (arrows stay where they are)
            </label>
            <input id="replace-panorama" ref={replaceRef} type="file" accept="image/jpeg,image/png,image/webp"
              className="text-sm text-ink-700 w-full" onChange={replacePanorama} />
            {problem && <p role="alert" className="text-xs text-red-600 mt-2 leading-relaxed">{problem}</p>}
          </div>
          <Button variant="ghost" fullWidth className="text-red-600" onClick={() => setConfirmDelete(true)}>
            <span className="inline-flex items-center gap-1.5"><Trash2 className="w-4 h-4" /> Delete this area</span>
          </Button>
        </Card>
      </div>

      <ConfirmModal open={confirmDelete} destructive busy={busy}
        title={`Delete "${area.areaName}"?`}
        message="Its panorama and every arrow into or out of it are removed."
        confirmLabel="Delete area"
        onCancel={() => setConfirmDelete(false)}
        onConfirm={async () => {
          const ok = await run(() => gymToursApi.deleteArea(gym.id, area.id), 'Area deleted')
          if (ok) {
            setConfirmDelete(false)
            navigate(-1)
          }
        }} />
    </div>
  )
}

/** The tour exactly as a visitor walks it — a draft included. */
function TourPreview({ gym, tour }: { gym: GymResponse; tour: GymTourResponse }) {
  const labels = useTourViewerLabels()
  const [areaId, setAreaId] = useState<number | null>(startAreaOf(tour)?.id ?? null)
  const current = tour.areas.find(a => a.id === areaId)
  const unreachable = unreachableAreas(tour)
  return (
    <div>
      <TopHeader title={`Preview · ${gym.businessName}`} subtitle={current?.areaName ?? '360° tour'} backFallback="/admin/gym-tours" />
      <div className="px-5 space-y-3 pb-8">
        {tour.status !== 'PUBLISHED' && <Badge tone="amber">Draft — visitors can't see this yet</Badge>}
        <TourViewer tour={tour} areaId={areaId} onAreaChange={setAreaId} labels={labels}
          className="w-full h-[calc(100dvh-15rem)] min-h-80 rounded-card overflow-hidden" />
        {unreachable.length > 0 && (
          <p className="text-xs text-amber-700 leading-relaxed">
            Visitors can't reach {unreachable.map(a => `"${a.areaName}"`).join(', ')}: no arrow leads there from the start area.
          </p>
        )}
      </div>
    </div>
  )
}
