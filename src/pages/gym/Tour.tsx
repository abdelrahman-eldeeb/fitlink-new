import { useEffect, useRef, useState } from 'react'
import { Trash2 } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PanoramaViewer } from '../../components/PanoramaViewer'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { GymAreaResponse, TourDirection } from '../../types'

const DIRECTIONS: TourDirection[] = ['FORWARD', 'RIGHT', 'BACK', 'LEFT']
const DIRECTION_LABEL: Record<TourDirection, string> = {
  FORWARD: 'Forward', RIGHT: 'Right', BACK: 'Back', LEFT: 'Left',
}

/** US-28a/US-28b — gym uploads 360° panoramas, one per named area. A gym
 *  with a single area gets a single-panorama tour for free; adding more
 *  areas turns it into a multi-area tour, all on the same model. */
export function GymTour() {
  const { profileId } = useAuth()
  const [areas, setAreas] = useState<GymAreaResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [areaName, setAreaName] = useState('')
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [previewingId, setPreviewingId] = useState<number | null>(null)
  const [linkDirection, setLinkDirection] = useState<TourDirection | ''>('')
  const [linkTargetId, setLinkTargetId] = useState<number | ''>('')
  const [linkSaving, setLinkSaving] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const previewing = areas.find(a => a.id === previewingId) ?? null

  function load() {
    if (!profileId) return
    setLoading(true)
    gymsApi.listAreas(profileId).then(setAreas).finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function handleUpload() {
    if (!profileId || !fileRef.current?.files?.[0]) return
    if (!areaName.trim()) { setError('Give this area a name first.'); return }
    const file = fileRef.current.files[0]
    setUploading(true)
    setError(null)
    try {
      const dataUrl = await new Promise<string>((res, rej) => {
        const r = new FileReader()
        r.onload = () => res(r.result as string)
        r.onerror = rej
        r.readAsDataURL(file)
      })
      await gymsApi.addArea(profileId, { areaName: areaName.trim(), panoramaImage: dataUrl })
      setAreaName('')
      if (fileRef.current) fileRef.current.value = ''
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload panorama.')
    } finally {
      setUploading(false)
    }
  }

  async function handleDelete(areaId: number) {
    if (!profileId) return
    try {
      await gymsApi.deleteArea(profileId, areaId)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not delete area.')
    }
  }

  async function handleAddLink() {
    if (!profileId || !previewing || !linkDirection || linkTargetId === '') return
    setLinkSaving(true)
    setError(null)
    try {
      await gymsApi.addAreaLink(profileId, previewing.id, { toAreaId: Number(linkTargetId), direction: linkDirection })
      setLinkDirection('')
      setLinkTargetId('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add link.')
    } finally {
      setLinkSaving(false)
    }
  }

  async function handleDeleteLink(linkId: number) {
    if (!profileId || !previewing) return
    try {
      await gymsApi.deleteAreaLink(profileId, previewing.id, linkId)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not remove link.')
    }
  }

  return (
    <div>
      <TopHeader title="360° Tour" subtitle="Upload panoramas for clients to explore" showBack={false} />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Add an area</p>
          <div className="space-y-3">
            <TextField label="Area name" placeholder="e.g. Weights Room, Pool, Cardio"
              value={areaName} onChange={e => setAreaName(e.target.value)} />
            <div>
              <label className="text-xs font-medium text-ink-500 mb-1 block">360° image</label>
              <input ref={fileRef} type="file" accept="image/*"
                className="text-sm text-ink-700 w-full" />
              <p className="text-[11px] text-ink-400 mt-1">
                Use an equirectangular (360°) JPG or PNG for the best result.
              </p>
            </div>
            <Button fullWidth disabled={uploading} onClick={handleUpload}>
              {uploading ? 'Uploading…' : 'Upload panorama'}
            </Button>
          </div>
        </Card>

        <p className="font-bold text-ink-900 pt-2">
          {areas.length === 0 ? 'No areas yet' : areas.length === 1 ? 'Tour (1 area)' : `Tour (${areas.length} areas)`}
        </p>

        {loading ? <Spinner /> : areas.length === 0 ? (
          <EmptyState icon="🌐" title="No panoramas yet"
            description="Upload your first panorama to give clients a 360° preview of your gym." />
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
                ? 'Tap an arrow to walk into that area, just like a client would.'
                : 'No walkthrough links yet — add one below.'}
            </p>

            <Card>
              <p className="font-semibold text-ink-900 mb-3 text-sm">Walkthrough links from "{previewing.areaName}"</p>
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
                const usedDirections = new Set(previewing.links.map(l => l.direction))
                const remainingDirections = DIRECTIONS.filter(d => !usedDirections.has(d))
                const otherAreas = areas.filter(a => a.id !== previewing.id)
                if (remainingDirections.length === 0)
                  return <p className="text-xs text-ink-500">All four directions are linked from this area.</p>
                if (otherAreas.length === 0)
                  return <p className="text-xs text-ink-500">Add another area first to link one here.</p>
                return (
                  <div className="space-y-3">
                    <div className="grid grid-cols-2 gap-3">
                      <SelectField label="Direction" value={linkDirection}
                        onChange={e => setLinkDirection(e.target.value as TourDirection)}>
                        <option value="">Choose…</option>
                        {remainingDirections.map(d => <option key={d} value={d}>{DIRECTION_LABEL[d]}</option>)}
                      </SelectField>
                      <SelectField label="Leads to" value={linkTargetId}
                        onChange={e => setLinkTargetId(e.target.value ? Number(e.target.value) : '')}>
                        <option value="">Choose…</option>
                        {otherAreas.map(a => <option key={a.id} value={a.id}>{a.areaName}</option>)}
                      </SelectField>
                    </div>
                    <Button fullWidth disabled={linkSaving || !linkDirection || linkTargetId === ''} onClick={handleAddLink}>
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
                <button className="text-left flex-1" onClick={() => setPreviewingId(a.id)}>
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
      </div>
    </div>
  )
}
