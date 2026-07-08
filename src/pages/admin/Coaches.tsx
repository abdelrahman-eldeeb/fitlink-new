import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { adminApi } from '../../api/admin'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { usersApi } from '../../api/users'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, UserResponse } from '../../types'

// ── helpers ───────────────────────────────────────────────────────────────────

function toDataUrl(raw: string): string {
  return raw.startsWith('data:') ? raw : `data:application/pdf;base64,${raw}`
}

function isImage(raw: string) { return raw.startsWith('data:image/') }

function openDocument(raw: string) {
  const url = toDataUrl(raw)
  const win = window.open()
  if (!win) return
  if (isImage(url)) {
    win.document.write(
      `<body style="margin:0;background:#111;display:flex;justify-content:center">
         <img src="${url}" style="max-width:100%;height:auto">
       </body>`
    )
  } else {
    win.document.write(
      `<iframe src="${url}" style="width:100%;height:100vh;border:none"></iframe>`
    )
  }
}

function Field({ label, value }: { label: string; value: string | number | boolean | null | undefined }) {
  if (value === null || value === undefined || value === '') return null
  const display = typeof value === 'boolean' ? (value ? 'Yes' : 'No') : String(value)
  return (
    <div className="flex justify-between py-1.5 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[60%]">{display}</span>
    </div>
  )
}

// ── Coach card with expandable full profile ───────────────────────────────────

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

  async function viewCert(certId: number) {
    try {
      // Fetch the cert detail which includes pdfData
      const detail = await (certificationsApi as any).getDetail
        ? (certificationsApi as any).getDetail(coach.id, certId)
        : Promise.reject('no detail endpoint')

      openDocument(detail.pdfData)
    } catch {
      // Fallback: list already has the data URL if backend returns it
      const cert = certs.find(c => c.id === certId)
      if (cert && (cert as any).pdfData) {
        openDocument((cert as any).pdfData)
      } else {
        alert('Document preview not available — view from the Documents tab.')
      }
    }
  }

  return (
    <Card>
      {/* Header row */}
      <div className="flex justify-between items-start mb-2">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-full bg-teal-100 flex items-center justify-center
                          text-sm font-bold text-teal-700 flex-shrink-0">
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
        className="text-xs font-semibold text-teal-600 mb-3"
      >
        {expanded ? '▲ Hide profile' : '▼ View full profile'}
      </button>

      {/* Expanded profile section */}
      {expanded && (
        <div className="mb-3 space-y-3">
          {/* Registration fields */}
          <div className="bg-ink-50 rounded-2xl p-3">
            <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">
              Registration Details
            </p>
            <Field label="Full name"             value={coach.fullName} />
            <Field label="Email"                 value={user?.email} />
            <Field label="Date of birth"         value={user?.dateOfBirth ?? undefined} />
            <Field label="City"                  value={coach.city} />
            <Field label="Experience"            value={coach.experienceYears != null ? `${coach.experienceYears} yr${coach.experienceYears !== 1 ? 's' : ''}` : null} />
            <Field label="Independent"           value={coach.isIndependent} />
            <Field label="Offers online sessions" value={coach.offersOnline} />
          </div>

          {/* Bio */}
          {coach.bio && (
            <div className="bg-ink-50 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-1">Bio</p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.bio}</p>
            </div>
          )}

          {/* Experience description */}
          {coach.experienceDescription && (
            <div className="bg-ink-50 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-1">
                Experience
              </p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.experienceDescription}</p>
            </div>
          )}

          {/* Specialties */}
          {coach.specialtyNames.length > 0 && (
            <div className="bg-ink-50 rounded-2xl p-3">
              <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide mb-2">
                Specialties
              </p>
              <div className="flex flex-wrap gap-1.5">
                {coach.specialtyNames.map(s => (
                  <span key={s}
                    className="text-xs bg-teal-50 text-teal-700 px-2 py-0.5 rounded-pill font-medium">
                    {s}
                  </span>
                ))}
              </div>
            </div>
          )}

          {/* Certifications */}
          <div className="bg-ink-50 rounded-2xl p-3">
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
                    className="flex items-center justify-between bg-white rounded-xl p-2 border border-ink-100">
                    <div className="flex-1 min-w-0">
                      <p className="text-xs font-medium text-ink-900 truncate">{cert.title}</p>
                      <p className="text-[10px] text-ink-500">
                        {new Date(cert.uploadedAt).toLocaleDateString()}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 ml-2 flex-shrink-0">
                      <Badge tone={
                        cert.status === 'APPROVED' ? 'teal'
                          : cert.status === 'REJECTED' ? 'red' : 'amber'
                      }>
                        {cert.status}
                      </Badge>
                      <button onClick={() => viewCert(cert.id)}
                        className="text-[10px] font-semibold text-teal-700 underline">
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
          <Button className="flex-1 h-10" disabled={busy} onClick={onApprove}>
            Approve
          </Button>
          <Button variant="outline" className="flex-1 h-10" disabled={busy} onClick={onReject}>
            Reject
          </Button>
        </div>
      )}
      {coach.approvalStatus !== 'PENDING' && (
        <p className={`text-xs font-medium text-center py-1 ${
          coach.approvalStatus === 'APPROVED' ? 'text-teal-600' : 'text-red-600'
        }`}>
          {coach.approvalStatus === 'APPROVED' ? '✓ Approved' : '✗ Rejected'}
        </p>
      )}
    </Card>
  )
}

// ── Page ──────────────────────────────────────────────────────────────────────

export function AdminCoaches() {
  const [coaches, setCoaches]         = useState<CoachProfileResponse[]>([])
  const [loading, setLoading]         = useState(true)
  const [error, setError]             = useState<string | null>(null)
  const [busyId, setBusyId]           = useState<number | null>(null)
  const [rejectingCoach, setRejectingCoach] = useState<CoachProfileResponse | null>(null)
  const [filter, setFilter]           = useState<'PENDING' | 'ALL'>('PENDING')

  function load() {
    setLoading(true)
    const call = filter === 'PENDING'
      ? adminApi.listPendingCoaches()
      : adminApi.listPendingCoaches() // replace with listAllCoaches if backend has it
    call.then(setCoaches).catch(() => setError('Could not load coaches.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [filter])

  async function handleApprove(coachProfileId: number) {
    setBusyId(coachProfileId); setError(null)
    try {
      const updated = await adminApi.approveCoach(coachProfileId)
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

        <div className="flex gap-2 mb-4">
          {(['PENDING', 'ALL'] as const).map(f => (
            <button key={f} onClick={() => setFilter(f)}
              className={`flex-1 h-9 rounded-pill text-sm font-semibold ${
                filter === f ? 'bg-teal-600 text-white' : 'bg-ink-100 text-ink-500'
              }`}>
              {f === 'PENDING' ? 'Pending' : 'All coaches'}
            </button>
          ))}
        </div>

        {loading ? <Spinner /> : coaches.length === 0 ? (
          <EmptyState icon="🏋️" title="No coaches pending" />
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
