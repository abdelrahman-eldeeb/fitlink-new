import { useEffect, useState } from 'react'
import { Check, X, Dumbbell } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { useToast } from '../../components/Toast'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { adminApi } from '../../api/admin'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { usersApi } from '../../api/users'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, UserResponse } from '../../types'
import { fileSrc, isImageDoc } from '../../lib/storedFile'

// ── helpers ───────────────────────────────────────────────────────────────────

// `raw` is typed as string, but it arrives from an API response that omits null
// fields entirely (spring.jackson.default-property-inclusion=non_null), so a
// missing document reaches here as undefined at runtime. Guard rather than let
// it throw — this renders inside a route with no error boundary, so an
// exception here white-screens the entire admin page — fileSrc handles it.
function DocumentViewer({ title, raw, contentType, onClose }: {
  title: string; raw: string; contentType?: string; onClose: () => void
}) {
  const url = fileSrc(raw)
  return (
    <Dialog label={title} onClose={onClose} className="fixed inset-0 z-50 flex flex-col bg-surface">
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button onClick={onClose} className="flex items-center gap-1 text-sm font-semibold text-brand">
          ← Back
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{title}</p>
      </div>
      <div className="flex-1 overflow-auto bg-ink-100 flex items-start justify-center">
        {!url ? (
          <p className="text-sm text-ink-500 p-8">This document could not be loaded.</p>
        ) : isImageDoc(url, contentType) ? (
          <img src={url} alt={title} className="max-w-full h-auto" />
        ) : (
          <iframe src={url} title={title} className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        )}
      </div>
    </Dialog>
  )
}

function Field({ label, value }: { label: string; value: string | number | boolean | null | undefined }) {
  if (value === null || value === undefined || value === '') return null
  const display = typeof value === 'boolean' ? (value ? 'Yes' : 'No') : String(value)
  return (
    <div className="flex justify-between py-1.5 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[60%]">{display}</span>
    </div>
  )
}

// ── Coach card with expandable full profile ───────────────────────────────────

/**
 * The coach's national ID, fetched only when the admin asks — it is in no list
 * or profile response, and each reveal is logged server-side. Hidden again
 * when the card goes.
 */
function NationalIdRow({ coachProfileId }: { coachProfileId: number }) {
  const [value, setValue] = useState<string | null | undefined>(undefined)
  const [loading, setLoading] = useState(false)
  const [failed, setFailed] = useState(false)
  async function reveal() {
    setLoading(true); setFailed(false)
    try {
      const r = await adminApi.coachNationalId(coachProfileId)
      setValue(r.nationalId ?? null)
    } catch { setFailed(true) } finally { setLoading(false) }
  }
  return (
    <div className="flex justify-between items-center py-1.5 border-b border-ink-100 last:border-0 gap-3">
      <span className="text-xs text-ink-500">National ID</span>
      {value !== undefined ? (
        <span className="text-xs font-medium text-ink-900 tabular-nums" dir="ltr">{value ?? 'Not given (signed up before it was asked)'}</span>
      ) : (
        <button type="button" onClick={reveal} disabled={loading}
          className="text-xs font-semibold text-brand disabled:opacity-60">
          {loading ? 'Loading…' : failed ? 'Could not load. Try again' : 'Show'}
        </button>
      )}
    </div>
  )
}

function CoachCard({
  coach,
  onApprove,
  onReject,
  busy,
}: {
  coach: CoachProfileResponse
  onApprove: () => void
  onReject: () => void
  busy: boolean
}) {
  const [expanded, setExpanded] = useState(false)
  const [user, setUser]         = useState<UserResponse | null>(null)
  const [certs, setCerts]       = useState<CertificationResponse[]>([])
  const [loadingCerts, setLoadingCerts] = useState(false)
  const [viewingCert, setViewingCert] = useState<{ title: string; raw: string; contentType?: string } | null>(null)
  const { showToast } = useToast()

  async function loadProfile() {
    if (expanded) { setExpanded(false); return }
    setExpanded(true)
    // Fetch user details (email, DOB) if not loaded yet
    if (!user) {
      usersApi.getById(coach.userId).then(setUser).catch(() => {})
    }
    // Fetch certifications
    if (certs.length === 0) {
      setLoadingCerts(true)
      certificationsApi.list(coach.id)
        .then(setCerts)
        .catch(() => {})
        .finally(() => setLoadingCerts(false))
    }
  }

  // GET /api/coaches/{id}/certifications already returns pdfData on every row,
  // so the cert is fully loaded by the time its row is clickable — no second
  // fetch is needed.
  function viewCert(certId: number) {
    const cert = certs.find(c => c.id === certId)
    if (cert?.pdfData) {
      setViewingCert({ title: cert.title, raw: cert.pdfData, contentType: cert.contentType })
    } else {
      showToast('Preview unavailable — open it from the Documents tab.', 'error')
    }
  }

  return (
    <>
      {viewingCert && (
        <DocumentViewer title={viewingCert.title} raw={viewingCert.raw}
          contentType={viewingCert.contentType} onClose={() => setViewingCert(null)} />
      )}
      <Card>
      {/* Header row */}
      <div className="flex justify-between items-start mb-2">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-full bg-surface-tint-2 flex items-center justify-center
                          text-sm font-bold text-brand flex-shrink-0">
            {coach.fullName.charAt(0)}
          </div>
          <div>
            <p className="font-semibold text-ink-900">{coach.fullName}</p>
            <p className="text-xs text-ink-500">{coach.city || 'No city'}</p>
          </div>
        </div>
        <Badge tone={statusTone(coach.approvalStatus)}>{coach.approvalStatus}</Badge>
      </div>

      {/* Expand / collapse toggle */}
      <button
        onClick={loadProfile}
        className="text-xs font-semibold text-brand mb-3"
      >
        {expanded ? '▲ Hide profile' : '▼ View full profile'}
      </button>

      {/* Expanded profile section */}
      {expanded && (
        <div className="mb-3 space-y-3">
          {/* Registration fields */}
          <div className="bg-ink-100 rounded-2xl p-3">
            <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">
              Registration Details
            </p>
            <Field label="Full name"             value={coach.fullName} />
            <Field label="Email"                 value={user?.email} />
            <Field label="Date of birth"         value={user?.dateOfBirth ?? undefined} />
            <NationalIdRow coachProfileId={coach.id} />
            <Field label="City"                  value={coach.city} />
            <Field label="Experience"            value={coach.experienceYears != null ? `${coach.experienceYears} yr${coach.experienceYears !== 1 ? 's' : ''}` : null} />
            <Field label="Independent"           value={coach.isIndependent} />
            {/* The gym a coach claims is part of what the admin is approving,
                so it belongs on the review card next to the independence flag.
                affiliatedGymDisplay covers both cases — a platform gym's name
                and a free-text one the coach typed. */}
            <Field label="Gym affiliation"
                   value={coach.isIndependent
                     ? 'Independent'
                     : coach.affiliatedGymDisplay ?? '—'} />
            <Field label="Offers online sessions" value={coach.offersOnline} />
          </div>

          {/* Bio */}
          {coach.bio && (
            <div className="bg-ink-100 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-1">Bio</p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.bio}</p>
            </div>
          )}

          {/* Experience description */}
          {coach.experienceDescription && (
            <div className="bg-ink-100 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-1">
                Experience
              </p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.experienceDescription}</p>
            </div>
          )}

          {/* Specialties */}
          {coach.specialtyNames.length > 0 && (
            <div className="bg-ink-100 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">
                Specialties
              </p>
              <div className="flex flex-wrap gap-1.5">
                {coach.specialtyNames.map(s => (
                  <span key={s}
                    className="text-xs bg-surface-tint-1 text-brand px-2 py-0.5 rounded-pill font-medium">
                    {s}
                  </span>
                ))}
              </div>
            </div>
          )}

          {/* Certifications */}
          <div className="bg-ink-100 rounded-2xl p-3">
            <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">
              Certifications
            </p>
            {loadingCerts ? (
              <p className="text-xs text-ink-500">Loading…</p>
            ) : certs.length === 0 ? (
              <p className="text-xs text-ink-500">No certifications uploaded.</p>
            ) : (
              <div className="space-y-2">
                {certs.map(cert => (
                  <div key={cert.id}
                    className="flex items-center justify-between bg-surface rounded-xl p-2 border border-ink-100">
                    <div className="flex-1 min-w-0">
                      <p className="text-xs font-medium text-ink-900 truncate">{cert.title}</p>
                      <p className="text-[10px] text-ink-500">
                        {new Date(cert.uploadedAt).toLocaleDateString()}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 ms-2 flex-shrink-0">
                      <Badge tone={
                        cert.status === 'APPROVED' ? 'teal'
                          : cert.status === 'REJECTED' ? 'red' : 'amber'
                      }>
                        {cert.status}
                      </Badge>
                      <button onClick={() => viewCert(cert.id)}
                        className="text-[10px] font-semibold text-brand underline">
                        View
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Action buttons — always visible */}
      {coach.approvalStatus === 'PENDING' && (
        <div className="flex gap-2">
          <Button className="flex-1 h-11" loading={busy} onClick={onApprove}>
            Approve
          </Button>
          <Button variant="outline" className="flex-1 h-11" loading={busy} onClick={onReject}>
            Reject
          </Button>
        </div>
      )}
      {coach.approvalStatus !== 'PENDING' && (
        <p className={`text-xs font-medium text-center py-1 inline-flex items-center justify-center gap-1 w-full ${
          coach.approvalStatus === 'APPROVED' ? 'text-brand' : 'text-red-600'
        }`}>
          {coach.approvalStatus === 'APPROVED'
            ? <><Check className="w-3.5 h-3.5" /> Approved</>
            : <><X className="w-3.5 h-3.5" /> Rejected</>}
        </p>
      )}
    </Card>
    </>
  )
}

// ── Page ──────────────────────────────────────────────────────────────────────

export function AdminCoaches() {
  const [coaches, setCoaches]         = useState<CoachProfileResponse[]>([])
  const [loading, setLoading]         = useState(true)
  const [error, setError]             = useState<string | null>(null)
  const { showToast }                 = useToast()
  const [busyId, setBusyId]           = useState<number | null>(null)
  const [rejectingCoach, setRejectingCoach] = useState<CoachProfileResponse | null>(null)

  function load() {
    setLoading(true)
    adminApi.listPendingCoaches()
      .then(setCoaches).catch(() => setError('Could not load coaches.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  async function handleApprove(coachProfileId: number) {
    setBusyId(coachProfileId); setError(null)
    try {
      const updated = await adminApi.approveCoach(coachProfileId)
      showToast('Coach approved')
      setCoaches(prev => prev.map(c => c.id === coachProfileId ? updated : c))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve.')
    } finally { setBusyId(null) }
  }

  async function handleReject(reason: string) {
    if (!rejectingCoach) return
    const id = rejectingCoach.id
    setRejectingCoach(null); setBusyId(id); setError(null)
    try {
      const updated = await adminApi.rejectCoach(id, { reason })
      showToast('Coach rejected')
      setCoaches(prev => prev.map(c => c.id === id ? updated : c))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject.')
    } finally { setBusyId(null) }
  }

  const pendingCount = coaches.filter(c => c.approvalStatus === 'PENDING').length

  return (
    <div>
      <TopHeader
        title="Coaches"
        subtitle={pendingCount > 0 ? `${pendingCount} pending` : 'Up to date'}
        showBack={false}
      />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}

        {loading ? <SkeletonList rows={3} /> : coaches.length === 0 ? (
          <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title="No coaches pending" />
        ) : (
          <div className="space-y-3">
            {coaches.map(c => (
              <CoachCard
                key={c.id}
                coach={c}
                busy={busyId === c.id}
                onApprove={() => handleApprove(c.id)}
                onReject={() => setRejectingCoach(c)}
              />
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={rejectingCoach !== null}
        title="Reject coach application"
        label="Reason (shown to the coach)"
        onCancel={() => setRejectingCoach(null)}
        onConfirm={handleReject}
      />
    </div>
  )
}
