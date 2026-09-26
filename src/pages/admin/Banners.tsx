import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { ArrowDown, ArrowUp, Camera, Plus } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { Button } from '../../components/Button'
import { ConfirmModal } from '../../components/ConfirmModal'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { SelectField, TextArea, TextField } from '../../components/Fields'
import { BannerCard } from '../../components/BannerCard'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import { fileToScaledDataUrl, isImageFile, readImageSize } from '../../lib/image'
import { BANNER_DESTINATIONS, destinationsFor } from '../../lib/bannerDestinations'
import { bannersApi } from '../../api/banners'
import type {
  AdminBannerResponse, BannerAudience, BannerLanguage, BannerStatus, BannerTargetOption, BannerVisibility,
} from '../../api/banners'
import { ApiError } from '../../api/client'

/**
 * Admin → Banners: the promotions on each role's home page.
 *
 * Client, coach and gym home pages each have their own list, and each list
 * has an English and an Arabic version, ordered independently: an app in
 * Arabic shows only the Arabic banners. Inactive hides a banner and keeps it; Delete removes it for
 * good, behind a confirmation. The form is a sub-view held in the history
 * entry's state, so the phone's Back, the header Back and a refresh agree.
 */

const AUDIENCES: { value: BannerAudience; label: string }[] = [
  { value: 'CLIENT', label: 'Client home' },
  { value: 'COACH', label: 'Coach home' },
  { value: 'GYM', label: 'Gym home' },
]

const LANGUAGES: { value: BannerLanguage; label: string }[] = [
  { value: 'EN', label: 'English' },
  { value: 'AR', label: 'Arabic' },
]

const LIMITS = { title: 80, description: 200, cta: 30 }

/** An Arabic banner previews right-to-left, as an Arabic app draws it. */
const dirOf = (language: BannerLanguage) => (language === 'AR' ? 'rtl' : 'ltr')

/**
 * What a banner photo has to be. The card is 2.6 : 1 and the photo covers it,
 * so a much squarer or much wider picture loses a band the admin cannot see
 * coming — refused with the reason rather than silently cropped.
 */
const PHOTO = { minWidth: 780, minRatio: 1.7, maxRatio: 3.6, ideal: '1560 × 600' }

function photoProblem(width: number, height: number): string | null {
  const ratio = width / height
  const dims = `${width} × ${height}`
  if (ratio < PHOTO.minRatio) {
    return `That photo is ${dims} — too tall for a 2.6 : 1 banner; its top and bottom would be cut. Try ${PHOTO.ideal}.`
  }
  if (ratio > PHOTO.maxRatio) {
    return `That photo is ${dims} — too wide; its sides would be cut. Try ${PHOTO.ideal}.`
  }
  if (width < PHOTO.minWidth) {
    return `That photo is ${dims}, too small and would look soft. It needs at least ${PHOTO.minWidth}px wide; ${PHOTO.ideal} is ideal.`
  }
  return null
}

const VISIBILITY: Record<BannerVisibility, { label: string; tone: 'teal' | 'amber' | 'red' | 'gray' }> = {
  LIVE: { label: 'Live', tone: 'teal' },
  SCHEDULED: { label: 'Scheduled', tone: 'amber' },
  EXPIRED: { label: 'Expired', tone: 'gray' },
  INACTIVE: { label: 'Inactive', tone: 'gray' },
  TARGET_UNAVAILABLE: { label: 'Hidden — its target is unavailable', tone: 'red' },
}

/** LocalDateTime from the server ⇄ a datetime-local input (Cairo wall time
 *  both sides, no zone arithmetic). */
const toInput = (v?: string | null) => (v ? v.slice(0, 16) : '')
const fromInput = (v: string) => (v ? `${v}:00` : null)
const when = (v?: string | null) => (v ? new Date(v).toLocaleString(undefined, {
  day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
}) : '—')

type Editing = number | 'new'

export function AdminBanners() {
  const navigate = useNavigate()
  const location = useLocation()
  const [params] = useSearchParams()
  const { showToast } = useToast()

  const audience = (AUDIENCES.find(a => a.value === params.get('audience'))?.value ?? 'CLIENT')
  const language = (LANGUAGES.find(l => l.value === params.get('lang'))?.value ?? 'EN')
  const editing = (location.state as { editing?: Editing } | null)?.editing ?? null

  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [deleting, setDeleting] = useState<AdminBannerResponse | null>(null)

  const list = useSection(
    () => bannersApi.adminList(audience, language),
    [audience, language],
    [] as AdminBannerResponse[],
    'Could not load the banners.',
  )

  const listUrl = `/admin/banners?audience=${audience}&lang=${language}`
  const urlFor = (a: BannerAudience, l: BannerLanguage) => `/admin/banners?audience=${a}&lang=${l}`

  async function run(id: number, work: () => Promise<void>) {
    setBusyId(id)
    setError(null)
    try {
      await work()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'That did not work. Try again.')
    } finally {
      setBusyId(null)
    }
  }

  const toggle = (b: AdminBannerResponse) => run(b.id, async () => {
    const updated = await bannersApi.setStatus(b.id, b.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE')
    list.setData(prev => prev.map(x => (x.id === b.id ? updated : x)))
    showToast(updated.status === 'ACTIVE' ? 'Banner activated' : 'Banner deactivated')
  })

  const move = (b: AdminBannerResponse, by: -1 | 1) => run(b.id, async () => {
    const ids = list.data.map(x => x.id)
    const i = ids.indexOf(b.id)
    const j = i + by
    if (j < 0 || j >= ids.length) return
    ;[ids[i], ids[j]] = [ids[j], ids[i]]
    list.setData(await bannersApi.reorder(audience, language, ids))
  })

  async function confirmDelete() {
    if (!deleting) return
    const target = deleting
    await run(target.id, async () => {
      await bannersApi.remove(target.id)
      list.setData(prev => prev.filter(x => x.id !== target.id))
      showToast('Banner deleted')
    })
    setDeleting(null)
  }

  if (editing !== null) {
    const existing = editing === 'new' ? null : list.data.find(b => b.id === editing) ?? null
    if (editing !== 'new' && list.loading) {
      return <div><TopHeader title="Edit banner" /><div className="py-10"><Spinner /></div></div>
    }
    if (editing !== 'new' && !existing) {
      return (
        <div>
          <TopHeader title="Edit banner" />
          <p className="text-sm text-ink-500 text-center px-5 py-10">
            This banner no longer exists — it may have been deleted.
          </p>
        </div>
      )
    }
    return (
      <BannerEditor
        key={String(editing)}
        audience={audience}
        language={language}
        existing={existing}
        onSaved={(saved, allowLeave) => {
          list.setData(prev => {
            const others = prev.filter(x => x.id !== saved.id)
            return saved.audience === audience && saved.language === language
              ? [...others, saved].sort((a, b) => a.displayOrder - b.displayOrder || a.id - b.id)
              : others
          })
          showToast(existing ? 'Banner saved' : 'Banner created')
          allowLeave()
          // Moved to another home page or language: show that list.
          if (saved.audience !== audience || saved.language !== language) {
            navigate(urlFor(saved.audience, saved.language), { replace: true })
          }
          else navigate(-1)
        }}
      />
    )
  }

  return (
    <div>
      <TopHeader title="Banners" subtitle="Promotions on the client, coach and gym home pages" />
      {error && <ErrorBanner message={error} />}

      <div className="px-5 pb-8">
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-4" role="tablist" aria-label="Home page">
          {AUDIENCES.map(a => (
            <button key={a.value} role="tab" aria-selected={audience === a.value}
              onClick={() => navigate(urlFor(a.value, language), { replace: true })}
              className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                audience === a.value ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-700'
              }`}>
              {a.label}
            </button>
          ))}
        </div>

        <div className="flex gap-2 mb-4" role="tablist" aria-label="Language">
          {LANGUAGES.map(l => (
            <button key={l.value} role="tab" aria-selected={language === l.value}
              onClick={() => navigate(urlFor(audience, l.value), { replace: true })}
              className={`px-4 h-9 rounded-full text-sm font-semibold border transition-colors ${
                language === l.value
                  ? 'bg-brand-fill text-on-fill border-transparent'
                  : 'bg-surface text-ink-700 border-ink-300'
              }`}>
              {l.label}
            </button>
          ))}
          <p className="text-[11px] text-ink-500 self-center ms-1 leading-tight">
            Shown when the app is in {language === 'AR' ? 'Arabic' : 'English'}
          </p>
        </div>

        <Button fullWidth className="mb-4 inline-flex items-center justify-center gap-1.5"
          onClick={() => navigate(listUrl, { state: { editing: 'new' } })}>
          <Plus className="w-4 h-4" /> New banner
        </Button>

        <SectionBody section={list} rows={3}>
          {list.data.length === 0 ? (
            <p className="text-sm text-ink-500 text-center py-8">
              No {language === 'AR' ? 'Arabic' : 'English'} banners on this home page yet — in
              {language === 'AR' ? ' Arabic' : ' English'} it shows none until you add one.
            </p>
          ) : (
            <div className="space-y-4">
              {list.data.map((b, i) => (
                <BannerRow
                  key={b.id}
                  banner={b}
                  position={i + 1}
                  first={i === 0}
                  last={i === list.data.length - 1}
                  busy={busyId === b.id}
                  onEdit={() => navigate(listUrl, { state: { editing: b.id } })}
                  onToggle={() => toggle(b)}
                  onMove={by => move(b, by)}
                  onDelete={() => setDeleting(b)}
                />
              ))}
            </div>
          )}
        </SectionBody>
      </div>

      <ConfirmModal
        open={deleting !== null}
        title="Delete banner?"
        message="This banner will be permanently deleted and cannot be restored. To hide it and keep it, deactivate it instead."
        confirmLabel="Delete permanently"
        destructive
        busy={deleting !== null && busyId === deleting.id}
        onCancel={() => setDeleting(null)}
        onConfirm={confirmDelete}
      />
    </div>
  )
}

function BannerRow({ banner: b, position, first, last, busy, onEdit, onToggle, onMove, onDelete }: {
  banner: AdminBannerResponse
  position: number
  first: boolean
  last: boolean
  busy: boolean
  onEdit: () => void
  onToggle: () => void
  onMove: (by: -1 | 1) => void
  onDelete: () => void
}) {
  const vis = VISIBILITY[b.visibility] ?? { label: b.visibility, tone: 'gray' as const }
  const dest = BANNER_DESTINATIONS[b.destinationType]?.label ?? b.destinationType
  return (
    <Card className="!p-3">
      <div dir={dirOf(b.language)}><BannerCard banner={b} interactive={false} /></div>

      <div className="flex items-start justify-between gap-2 mt-3">
        <div className="min-w-0">
          <p className="font-semibold text-ink-900 text-sm truncate">
            <span className="text-ink-500 font-normal">#{position}</span> {b.title}
          </p>
          <p className="text-xs text-ink-500 mt-0.5">
            {dest}{b.destinationLabel ? ` · ${b.destinationLabel}` : ''}
          </p>
        </div>
        <Badge tone={vis.tone}>{vis.label}</Badge>
      </div>

      <dl className="grid grid-cols-3 gap-2 text-[11px] mt-2">
        <div><dt className="text-ink-500">Starts</dt><dd className="text-ink-700">{when(b.startsAt)}</dd></div>
        <div><dt className="text-ink-500">Ends</dt><dd className="text-ink-700">{when(b.endsAt)}</dd></div>
        <div><dt className="text-ink-500">Created</dt><dd className="text-ink-700">{when(b.createdAt)}</dd></div>
      </dl>

      <div className="flex flex-wrap items-center gap-2 mt-3">
        <Button variant="outline" className="!h-9 !px-4" onClick={onEdit} disabled={busy}>Edit</Button>
        <Button variant="outline" className="!h-9 !px-4" onClick={onToggle} disabled={busy}>
          {b.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
        </Button>
        <button type="button" onClick={() => onMove(-1)} disabled={busy || first}
          aria-label={`Move "${b.title}" up`}
          className="w-9 h-9 rounded-full border border-ink-300 flex items-center justify-center disabled:opacity-40">
          <ArrowUp className="w-4 h-4 text-ink-700" />
        </button>
        <button type="button" onClick={() => onMove(1)} disabled={busy || last}
          aria-label={`Move "${b.title}" down`}
          className="w-9 h-9 rounded-full border border-ink-300 flex items-center justify-center disabled:opacity-40">
          <ArrowDown className="w-4 h-4 text-ink-700" />
        </button>
        <button type="button" onClick={onDelete} disabled={busy}
          className="ms-auto text-sm font-semibold text-red-600 px-2 h-9 disabled:opacity-40">
          Delete
        </button>
        {busy && <Spinner inline />}
      </div>
    </Card>
  )
}

// ── the create / edit form ─────────────────────────────────────────────────

interface Draft {
  audience: BannerAudience
  language: BannerLanguage
  title: string
  description: string
  image: string | null
  imageChanged: boolean
  ctaText: string
  destinationType: string
  destinationId: number | null
  destinationLabel: string | null
  status: BannerStatus
  startsAt: string
  endsAt: string
}

function draftOf(audience: BannerAudience, language: BannerLanguage, b: AdminBannerResponse | null): Draft {
  return {
    audience: b?.audience ?? audience,
    language: b?.language ?? language,
    title: b?.title ?? '',
    description: b?.description ?? '',
    image: b?.image ?? null,
    imageChanged: false,
    ctaText: b?.ctaText ?? '',
    destinationType: b?.destinationType ?? destinationsFor(audience)[1]?.[0] ?? 'NONE',
    destinationId: b?.destinationId ?? null,
    destinationLabel: b?.destinationLabel ?? null,
    status: b?.status ?? 'ACTIVE',
    startsAt: toInput(b?.startsAt),
    endsAt: toInput(b?.endsAt),
  }
}

function BannerEditor({ audience, language, existing, onSaved }: {
  audience: BannerAudience
  language: BannerLanguage
  existing: AdminBannerResponse | null
  onSaved: (saved: AdminBannerResponse, allowLeave: () => void) => void
}) {
  const [saved, setSaved] = useState(() => draftOf(audience, language, existing))
  const [d, setD] = useState(saved)
  const [errors, setErrors] = useState<Partial<Record<keyof Draft, string>>>({})
  const [serverError, setServerError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [processing, setProcessing] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const dirty = JSON.stringify(d) !== JSON.stringify(saved)
  const { prompt, allowLeave } = useUnsavedChangesGuard(dirty && !saving)

  const destination = BANNER_DESTINATIONS[d.destinationType]
  const hasButton = d.destinationType !== 'NONE'

  function set<K extends keyof Draft>(key: K, value: Draft[K]) {
    setD(prev => ({ ...prev, [key]: value }))
    setErrors(prev => ({ ...prev, [key]: undefined }))
  }

  function changeAudience(next: BannerAudience) {
    setD(prev => {
      const stillValid = destinationsFor(next).some(([k]) => k === prev.destinationType)
      return stillValid ? { ...prev, audience: next } : {
        ...prev, audience: next,
        destinationType: destinationsFor(next)[1]?.[0] ?? 'NONE',
        destinationId: null, destinationLabel: null,
      }
    })
  }

  async function pickImage(file: File) {
    setErrors(prev => ({ ...prev, image: undefined }))
    if (!isImageFile(file)) {
      setErrors(prev => ({ ...prev, image: 'That file is not a picture. Choose a JPEG, PNG or WebP.' }))
      return
    }
    setProcessing(true)
    try {
      const { width, height } = await readImageSize(file)
      const problem = photoProblem(width, height)
      if (problem) {
        setErrors(prev => ({ ...prev, image: problem }))
        return
      }
      const image = await fileToScaledDataUrl(file, 1600)
      setD(prev => ({ ...prev, image, imageChanged: true }))
    } catch {
      setErrors(prev => ({ ...prev, image: 'Could not read that picture. Try a JPEG or PNG.' }))
    } finally {
      setProcessing(false)
    }
  }

  function validate(): boolean {
    const e: Partial<Record<keyof Draft, string>> = {}
    if (!d.title.trim()) e.title = 'Enter a title.'
    if (!d.image) e.image = 'Upload a banner image.'
    if (hasButton && !d.ctaText.trim()) e.ctaText = 'Enter the button text.'
    if (destination?.target && d.destinationId == null) e.destinationId = `Choose the ${destination.target} it opens.`
    if (d.startsAt && d.endsAt && d.endsAt < d.startsAt) e.endsAt = 'The end cannot be before the start.'
    setErrors(e)
    return Object.keys(e).length === 0
  }

  async function save() {
    setServerError(null)
    if (!validate()) return
    setSaving(true)
    try {
      const body = {
        audience: d.audience,
        language: d.language,
        title: d.title.trim(),
        description: d.description.trim() || null,
        // On edit, send the picture only when it was replaced.
        image: existing && !d.imageChanged ? null : d.image,
        ctaText: hasButton ? d.ctaText.trim() : null,
        destinationType: d.destinationType,
        destinationId: destination?.target ? d.destinationId : null,
        status: d.status,
        startsAt: fromInput(d.startsAt),
        endsAt: fromInput(d.endsAt),
      }
      const result = existing ? await bannersApi.update(existing.id, body) : await bannersApi.create(body)
      setSaved(d)
      onSaved(result, allowLeave)
    } catch (err) {
      setServerError(err instanceof ApiError ? err.message : 'Could not save this banner.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <TopHeader title={existing ? 'Edit banner' : 'New banner'}
        subtitle="Preview is exactly what the home page shows" />
      {serverError && <ErrorBanner message={serverError} />}

      <div className="px-5 pb-10 space-y-4">
        {/* Live preview — the home page's own component. */}
        <div>
          <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">Preview</p>
          {d.image ? (
            <div dir={dirOf(d.language)}><BannerCard interactive={false} eager banner={{
              title: d.title || 'Your title',
              description: d.description || null,
              image: d.image,
              ctaText: hasButton ? (d.ctaText || 'BUTTON') : null,
              destinationType: d.destinationType,
              destinationId: d.destinationId,
              gymId: null,
            }} /></div>
          ) : (
            <div className="w-full rounded-[20px] border-2 border-dashed border-ink-300 flex items-center
                            justify-center text-sm text-ink-500" style={{ aspectRatio: '2.6 / 1' }}>
              Upload a photo to see the preview
            </div>
          )}
        </div>

        <SelectField label="Home page" required value={d.audience}
          onChange={e => changeAudience(e.target.value as BannerAudience)}>
          {AUDIENCES.map(a => <option key={a.value} value={a.value}>{a.label}</option>)}
        </SelectField>

        <SelectField label="Language" required value={d.language}
          hint="English banners show when the app is in English, Arabic ones when it is in Arabic."
          onChange={e => set('language', e.target.value as BannerLanguage)}>
          {LANGUAGES.map(l => <option key={l.value} value={l.value}>{l.label}</option>)}
        </SelectField>

        <div>
          <p className="text-sm font-medium text-ink-700 mb-1.5">
            Banner image<span className="text-red-600 ms-0.5" aria-hidden>*</span>
          </p>
          <Button variant="outline" type="button" disabled={processing}
            className="inline-flex items-center gap-1.5 !h-10"
            onClick={() => fileRef.current?.click()}>
            {processing ? <Spinner inline /> : <Camera className="w-4 h-4" />}
            {d.image ? 'Replace image' : 'Upload image'}
          </Button>
          {errors.image
            ? <p role="alert" className="text-xs text-red-600 mt-1.5">{errors.image}</p>
            : <p className="text-xs text-ink-500 mt-1.5">
                Landscape, about 2.6 : 1 — {PHOTO.ideal} is ideal. Keep the subject on the
                far side: the title and button sit on the near side, over a dark fade.
              </p>}
          <input ref={fileRef} type="file" accept="image/jpeg,image/png,image/webp" className="hidden"
            onChange={e => {
              const file = e.target.files?.[0]
              if (file) pickImage(file)
              e.target.value = ''
            }} />
        </div>

        <TextField label="Title" required dir={dirOf(d.language)} maxLength={LIMITS.title} value={d.title}
          error={errors.title} hint={`One line on the banner — about 22 characters fit · ${d.title.length}/${LIMITS.title}`}
          onChange={e => set('title', e.target.value)} />

        <TextArea label="Description" dir={dirOf(d.language)} maxLength={LIMITS.description} value={d.description}
          hint={`Optional · ${d.description.length}/${LIMITS.description}`}
          onChange={e => set('description', e.target.value)} />

        <SelectField label="Button opens" required value={d.destinationType}
          onChange={e => setD(prev => ({ ...prev, destinationType: e.target.value, destinationId: null, destinationLabel: null }))}>
          {destinationsFor(d.audience).map(([key, dest]) => (
            <option key={key} value={key}>{dest.label}</option>
          ))}
        </SelectField>

        {destination?.target && (
          <TargetPicker
            destinationType={d.destinationType}
            noun={destination.target}
            selected={d.destinationId != null ? { id: d.destinationId, label: d.destinationLabel ?? `#${d.destinationId}` } : null}
            error={errors.destinationId}
            onPick={o => {
              setD(prev => ({ ...prev, destinationId: o?.id ?? null, destinationLabel: o?.label ?? null }))
              setErrors(prev => ({ ...prev, destinationId: undefined }))
            }}
          />
        )}

        {hasButton && (
          <TextField label="Button text" required dir={dirOf(d.language)} maxLength={LIMITS.cta} value={d.ctaText}
            error={errors.ctaText} hint={`Shown in capitals · ${d.ctaText.length}/${LIMITS.cta}`}
            onChange={e => set('ctaText', e.target.value)} />
        )}

        <SelectField label="Status" required value={d.status}
          hint="Inactive hides the banner and keeps it."
          onChange={e => set('status', e.target.value as BannerStatus)}>
          <option value="ACTIVE">Active</option>
          <option value="INACTIVE">Inactive</option>
        </SelectField>

        <div className="grid grid-cols-2 gap-3">
          <TextField label="Starts" type="datetime-local" value={d.startsAt}
            hint="Optional · Cairo time" onChange={e => set('startsAt', e.target.value)} />
          <TextField label="Ends" type="datetime-local" value={d.endsAt} error={errors.endsAt}
            hint="Optional" min={d.startsAt || undefined} onChange={e => set('endsAt', e.target.value)} />
        </div>

        <p className="text-xs text-ink-500">
          {existing
            ? 'Its place in the order stays the same; use the arrows on the list to move it.'
            : 'New banners go to the end of this home page’s order in their language; use the arrows on the list to move them.'}
        </p>

        <Button fullWidth loading={saving} disabled={saving || processing} onClick={save}>
          {saving ? 'Saving…' : existing ? 'Save banner' : 'Create banner'}
        </Button>
      </div>
      {prompt}
    </div>
  )
}

/** Search-as-you-type for the one coach / gym / upcoming class a banner opens.
 *  Only records open to clients are offered; the server checks again on save. */
function TargetPicker({ destinationType, noun, selected, error, onPick }: {
  destinationType: string
  noun: string
  selected: { id: number; label: string } | null
  error?: string
  onPick: (o: BannerTargetOption | null) => void
}) {
  const [q, setQ] = useState('')
  const [results, setResults] = useState<BannerTargetOption[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    if (selected) return
    let live = true
    setLoading(true)
    const timer = setTimeout(() => {
      bannersApi.targets(destinationType, q)
        .then(list => { if (live) setResults(list) })
        .catch(() => { if (live) setResults([]) })
        .finally(() => { if (live) setLoading(false) })
    }, 250)
    return () => { live = false; clearTimeout(timer) }
  }, [destinationType, q, selected])

  if (selected) {
    return (
      <div>
        <p className="text-sm font-medium text-ink-700 mb-1.5">Which {noun}</p>
        <div className="flex items-center justify-between gap-2 rounded-xl border border-ink-300 px-4 h-12">
          <span className="text-sm text-ink-900 truncate">{selected.label}</span>
          <button type="button" className="text-sm font-semibold text-brand" onClick={() => onPick(null)}>
            Change
          </button>
        </div>
      </div>
    )
  }

  return (
    <div>
      <TextField label={`Which ${noun}`} required value={q} error={error}
        placeholder={`Search by ${noun === 'class' ? 'class or gym' : noun} name`}
        onChange={e => setQ(e.target.value)} />
      <div className="mt-2 rounded-xl border border-ink-200 divide-y divide-ink-100 max-h-56 overflow-y-auto">
        {loading && results.length === 0 ? (
          <div className="py-4"><Spinner /></div>
        ) : results.length === 0 ? (
          <p className="text-xs text-ink-500 px-4 py-3">No open {noun} matches.</p>
        ) : results.map(o => (
          <button key={o.id} type="button" onClick={() => onPick(o)}
            className="w-full text-start px-4 py-2.5 hover:bg-ink-100">
            <p className="text-sm text-ink-900">{o.label}</p>
            {o.detail && <p className="text-xs text-ink-500">{o.detail}</p>}
          </button>
        ))}
      </div>
    </div>
  )
}
