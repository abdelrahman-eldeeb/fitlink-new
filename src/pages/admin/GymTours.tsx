import { useRef, useState } from 'react'
import { Trash2 } from 'lucide-react'
import { useLocation, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PanoramaViewer } from '../../components/PanoramaViewer'
import { SectionBody } from '../../components/SectionBody'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { readImageSize, fileToScaledDataUrl } from '../../lib/image'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { GymAreaResponse, GymResponse, TourDirection } from '../../types'

const DIRECTIONS: TourDirection[] = ['FORWARD', 'RIGHT', 'BACK', 'LEFT']
const DIRECTION_LABEL: Record<TourDirection, string> = {
  FORWARD: 'Forward', RIGHT: 'Right', BACK: 'Back', LEFT: 'Left',
}

/**
 * A 360° panorama has to be equirectangular — the whole sphere flattened into a
 * 2:1 rectangle. The viewer wraps whatever it is given onto a sphere regardless,
 * so an ordinary photo doesn't fail, it just renders as a smeared, unnavigable
 * mess with no clue as to why. Cheaper to refuse it here.
 */
const PANO = { minRatio: 1.9, maxRatio: 2.1, minWidth: 2048, ideal: '4096 × 2048' }

function panoramaProblem(width: number, height: number): string | null {
  const ratio = width / height
  const dims = `${width} × ${height}`

  if (ratio < PANO.minRatio || ratio > PANO.maxRatio) {
    return `That image is ${dims} (${ratio.toFixed(2)}:1). A 360° panorama has to be `
      + `equirectangular — exactly twice as wide as it is tall. Try ${PANO.ideal}.`
  }
  if (width < PANO.minWidth) {
    return `That panorama is ${dims}, too small to look sharp once wrapped around the `
      + `viewer. It needs at least ${PANO.minWidth}px wide; ${PANO.ideal} is ideal.`
  }
  return null
}

/** US-28a/US-28b — the tour is curated centrally: an admin uploads panoramas on
 *  a gym's behalf, and all three roles view the result. Gyms see their own tour
 *  read-only at Gym → 360° Tour. */
export function AdminGymTours() {
  const location = useLocation()
  const navigate = useNavigate()
  // The open gym lives in the history entry: picking one pushes, and Back —
  // the header's or the browser's — returns to the gym list.
  const selected = (location.state as { gym?: GymResponse } | null)?.gym ?? null
  const [search, setSearch] = useState('')

  const gymsSection = useSection(
    () => gymsApi.search({}),
    [],
    [] as GymResponse[],
    'Could not load gyms.',
  )

  if (selected) {
    return <GymTourEditor gym={selected} />
  }

  const term = search.trim().toLowerCase()
  const filtered = term
    ? gymsSection.data.filter(g => g.businessName.toLowerCase().includes(term))
    : gymsSection.data

  return (
    <div>
      <TopHeader title="360° Tours" subtitle="Upload panoramas on a gym's behalf" />
      <div className="px-5 space-y-3 pb-8">
        <TextField label="Find a gym" value={search} onChange={e => setSearch(e.target.value)}
          placeholder="Gym name…" />

        <SectionBody section={gymsSection} rows={4}>
          {filtered.length === 0 ? (
            <EmptyState icon="🏋️" title="No gyms found"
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

function GymTourEditor({ gym }: { gym: GymResponse }) {
  const { showToast } = useToast()
  const [areaName, setAreaName] = useState('')
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [rejected, setRejected] = useState<string | null>(null)
  const [previewingId, setPreviewingId] = useState<number | null>(null)
  const [linkDirection, setLinkDirection] = useState<TourDirection | ''>('')
  const [linkTargetId, setLinkTargetId] = useState<number | ''>('')
  const [linkSaving, setLinkSaving] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const areasSection = useSection(
    () => gymsApi.listAreas(gym.id),
    [gym.id],
    [] as GymAreaResponse[],
    'Could not load this tour.',
  )
  const areas = areasSection.data
  const previewing = areas.find(a => a.id === previewingId) ?? null

  async function handleUpload() {
    const file = fileRef.current?.files?.[0]
    if (!file) { setError('Choose a panorama image first.'); return }
    if (!areaName.trim()) { setError('Give this area a name first.'); return }
    setUploading(true)
    setError(null)
    setRejected(null)
    try {
      // Measured from the file's own pixels, before any downscaling.
      const { width, height } = await readImageSize(file)
      const problem = panoramaProblem(width, height)
      if (problem) { setRejected(problem); return }

      // Panoramas get a wider ceiling than cards: they are stretched around a
      // sphere, so detail that would be excessive on a flat card is not here.
      const panoramaImage = await fileToScaledDataUrl(file, 4096)
      await gymsApi.addArea(gym.id, { areaName: areaName.trim(), panoramaImage })
      showToast('Area added')
      setAreaName('')
      if (fileRef.current) fileRef.current.value = ''
      areasSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload panorama.')
    } finally {
      setUploading(false)
    }
  }

  async function handleDelete(areaId: number) {
    try {
      await gymsApi.deleteArea(gym.id, areaId)
      showToast('Area deleted')
      if (previewingId === areaId) setPreviewingId(null)
      areasSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not delete area.')
    }
  }

  async function handleAddLink() {
    if (!previewing || !linkDirection || linkTargetId === '') return
    setLinkSaving(true)
    setError(null)
    try {
      await gymsApi.addAreaLink(gym.id, previewing.id, {
        toAreaId: Number(linkTargetId), direction: linkDirection,
      })
      showToast('Link added')
      setLinkDirection('')
      setLinkTargetId('')
      areasSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add link.')
    } finally {
      setLinkSaving(false)
    }
  }

  async function handleDeleteLink(linkId: number) {
    if (!previewing) return
    try {
      await gymsApi.deleteAreaLink(gym.id, previewing.id, linkId)
      showToast('Link removed')
      areasSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not remove link.')
    }
  }

  return (
    <div>
      {/* One Back, to the gym list — it replaces a separate "All gyms" link
          that the browser's Back button skipped past. */}
      <TopHeader title={gym.businessName} subtitle="360° tour" backFallback="/admin/gym-tours" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Add an area</p>
          <div className="space-y-3">
            <TextField id="area-name" label="Area name" placeholder="e.g. Weights Room, Pool, Cardio"
              value={areaName} onChange={e => setAreaName(e.target.value)} />
            <div>
              <label className="text-xs font-medium text-ink-500 mb-1 block">360° image</label>
              <input ref={fileRef} type="file" accept="image/*"
                className="text-sm text-ink-700 w-full" />
              <p className="text-[11px] text-ink-400 mt-1">
                Equirectangular only — twice as wide as it is tall. {PANO.ideal} is ideal.
              </p>
              {rejected && (
                <p role="alert" className="text-xs text-red-600 mt-2 leading-relaxed">{rejected}</p>
              )}
            </div>
            <Button fullWidth loading={uploading} onClick={handleUpload}>
              {uploading ? 'Uploading…' : 'Upload panorama'}
            </Button>
          </div>
        </Card>

        <p className="font-bold text-ink-900 pt-2">
          {areas.length === 0 ? 'No areas yet' : areas.length === 1 ? 'Tour (1 area)' : `Tour (${areas.length} areas)`}
        </p>

        <SectionBody section={areasSection} rows={2}>
          {areas.length === 0 ? (
            <EmptyState icon="🌐" title="No panoramas yet"
              description="Upload the first panorama to give this gym a 360° tour." />
          ) : previewing ? (
            <div className="space-y-3">
              <PanoramaViewer
                panorama={previewing.panoramaImage}
                className="w-full h-80 rounded-card overflow-hidden"
                links={previewing.links.map(l => ({ id: l.id, direction: l.direction, label: l.toAreaName }))}
                onNavigate={linkId => {
                  const link = previewing.links.find(l => l.id === linkId)
                  if (link) setPreviewingId(link.toAreaId)
                }}
              />
              <p className="text-xs text-ink-400 -mt-1">
                {previewing.links.length > 0
                  ? 'Tap an arrow to walk into that area, just like a visitor would.'
                  : 'No walkthrough links yet — add one below.'}
              </p>

              <Card>
                <p className="font-semibold text-ink-900 mb-3 text-sm">
                  Walkthrough links from "{previewing.areaName}"
                </p>
                {previewing.links.length > 0 && (
                  <div className="space-y-2 mb-3">
                    {previewing.links.map(l => (
                      <div key={l.id} className="flex items-center justify-between border border-ink-100 rounded-xl px-3 py-2">
                        <p className="text-sm text-ink-700">
                          <span className="font-semibold">{DIRECTION_LABEL[l.direction]}</span>
                          {' → '}{l.toAreaName}
                        </p>
                        <button onClick={() => handleDeleteLink(l.id)} className="p-1 text-ink-400 hover:text-red-600">
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    ))}
                  </div>
                )}

                {(() => {
                  const used = new Set(previewing.links.map(l => l.direction))
                  const remaining = DIRECTIONS.filter(d => !used.has(d))
                  const others = areas.filter(a => a.id !== previewing.id)
                  if (remaining.length === 0)
                    return <p className="text-xs text-ink-500">All four directions are linked from this area.</p>
                  if (others.length === 0)
                    return <p className="text-xs text-ink-500">Add another area first to link one here.</p>
                  return (
                    <div className="space-y-3">
                      <div className="grid grid-cols-2 gap-3">
                        <SelectField label="Direction" value={linkDirection}
                          onChange={e => setLinkDirection(e.target.value as TourDirection)}>
                          <option value="">Choose…</option>
                          {remaining.map(d => <option key={d} value={d}>{DIRECTION_LABEL[d]}</option>)}
                        </SelectField>
                        <SelectField label="Leads to" value={linkTargetId}
                          onChange={e => setLinkTargetId(e.target.value ? Number(e.target.value) : '')}>
                          <option value="">Choose…</option>
                          {others.map(a => <option key={a.id} value={a.id}>{a.areaName}</option>)}
                        </SelectField>
                      </div>
                      <Button fullWidth loading={linkSaving}
                        disabled={!linkDirection || linkTargetId === ''} onClick={handleAddLink}>
                        {linkSaving ? 'Adding…' : 'Add link'}
                      </Button>
                    </div>
                  )
                })()}
              </Card>

              <Button variant="outline" fullWidth onClick={() => setPreviewingId(null)}>Close preview</Button>
            </div>
          ) : (
            <div className="space-y-2">
              {areas.map(a => (
                <Card key={a.id} className="flex items-center justify-between">
                  <button className="text-start flex-1" onClick={() => setPreviewingId(a.id)}>
                    <p className="font-medium text-ink-900 text-sm">{a.areaName}</p>
                    <p className="text-xs text-ink-500">
                      Tap to preview{a.links.length > 0 ? ` · ${a.links.length} link${a.links.length !== 1 ? 's' : ''}` : ''}
                    </p>
                  </button>
                  <button onClick={() => handleDelete(a.id)} className="p-2 text-ink-400 hover:text-red-600">
                    <Trash2 className="w-4 h-4" />
                  </button>
                </Card>
              ))}
            </div>
          )}
        </SectionBody>
      </div>
    </div>
  )
}
