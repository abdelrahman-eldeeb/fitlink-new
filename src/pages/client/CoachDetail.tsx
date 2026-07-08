import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { bookingsApi } from '../../api/bookings'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

// ── Document viewer modal ─────────────────────────────────────────────────────

function CertModal({ cert, onClose }: { cert: CertificationResponse; onClose: () => void }) {
  const isImage = cert.pdfData.startsWith('data:image/')

  return (
    <div className="fixed inset-0 z-50 flex flex-col bg-white">
      {/* Header with back button */}
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button
          onClick={onClose}
          className="flex items-center gap-1 text-sm font-semibold text-teal-600"
        >
          ← Back
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{cert.title}</p>
      </div>

      {/* Document */}
      <div className="flex-1 overflow-auto bg-ink-50 flex items-start justify-center">
        {isImage ? (
          <img
            src={cert.pdfData}
            alt={cert.title}
            className="max-w-full h-auto"
          />
        ) : (
          <iframe
            src={cert.pdfData}
            title={cert.title}
            className="w-full h-full border-none"
            style={{ minHeight: '80vh' }}
          />
        )}
      </div>
    </div>
  )
}

// ── Section helpers ───────────────────────────────────────────────────────────

function InfoRow({ label, value }: { label: string; value: string | number | null | undefined }) {
  if (!value && value !== 0) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{String(value)}</span>
    </div>
  )
}

// ── Page ──────────────────────────────────────────────────────────────────────

export function ClientCoachDetail() {
  const { coachProfileId } = useParams()
  const navigate           = useNavigate()
  const { profileId }      = useAuth()

  const [coach, setCoach]   = useState<CoachProfileResponse | null>(null)
  const [slots, setSlots]   = useState<AvailabilitySlotResponse[]>([])
  const [certs, setCerts]   = useState<CertificationResponse[]>([])
  const [loading, setLoading] = useState(true)

  // Which cert is open in the modal
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)

  useEffect(() => {
    if (!coachProfileId) return
    const id = Number(coachProfileId)
    Promise.all([
      coachesApi.getById(id),
      bookingsApi.listOpenSlots(id),
      certificationsApi.listApproved(id).catch(() => [] as CertificationResponse[]),
    ]).then(([c, s, cv]) => {
      setCoach(c); setSlots(s); setCerts(cv)
    }).finally(() => setLoading(false))
  }, [coachProfileId])

  if (loading) return <Spinner />
  if (!coach)  return null

  const id = Number(coachProfileId)

  function handleBookSlot(slot: AvailabilitySlotResponse) {
    navigate(`/client/coach/${id}/confirm`, { state: { slot } })
  }

  return (
    <>
      {/* Cert modal (full-screen overlay with back button) */}
      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}

      <div>
        <TopHeader title={coach.fullName} showBack />
        <div className="px-5 space-y-4 pb-8">

          {/* Avatar + name + city */}
          <Card className="flex items-center gap-4">
            <div className="w-16 h-16 rounded-full bg-teal-100 flex items-center justify-center
                            text-2xl font-bold text-teal-700 flex-shrink-0">
              {coach.fullName.charAt(0)}
            </div>
            <div className="flex-1 min-w-0">
              <p className="font-bold text-ink-900 text-lg">{coach.fullName}</p>
              {coach.city && <p className="text-sm text-ink-500">{coach.city}</p>}
              <div className="flex flex-wrap gap-1 mt-1">
                {coach.offersOnline && (
                  <span className="text-xs bg-teal-50 text-teal-700 px-2 py-0.5 rounded-pill font-medium">
                    Online available
                  </span>
                )}
                {coach.isIndependent
                  ? (
                    <span className="text-xs bg-ink-100 text-ink-600 px-2 py-0.5 rounded-pill">
                      Independent
                    </span>
                  ) : (
                    <span className="text-xs bg-ink-100 text-ink-600 px-2 py-0.5 rounded-pill">
                      Gym affiliated
                    </span>
                  )
                }
              </div>
            </div>
          </Card>

          {/* Profile details */}
          <Card>
            <p className="font-semibold text-ink-900 mb-2">About</p>
            <InfoRow label="Date of birth"      value={coach.dateOfBirth
              ? new Date(coach.dateOfBirth).toLocaleDateString(undefined, {
                  year: 'numeric', month: 'long', day: 'numeric'
                })
              : null}
            />
            <InfoRow label="City"               value={coach.city} />
            <InfoRow label="Experience"         value={
              coach.experienceYears != null
                ? `${coach.experienceYears} year${coach.experienceYears !== 1 ? 's' : ''}`
                : null
            } />
            <InfoRow label="Gym affiliation"    value={coach.affiliatedGymDisplay} />
          </Card>

          {/* Bio */}
          {coach.bio && (
            <Card>
              <p className="font-semibold text-ink-900 mb-2">Bio</p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.bio}</p>
            </Card>
          )}

          {/* Experience description */}
          {coach.experienceDescription && (
            <Card>
              <p className="font-semibold text-ink-900 mb-2">Experience</p>
              <p className="text-sm text-ink-700 leading-relaxed">{coach.experienceDescription}</p>
            </Card>
          )}

          {/* Specialties */}
          {coach.specialtyNames.length > 0 && (
            <Card>
              <p className="font-semibold text-ink-900 mb-2">Specialties</p>
              <div className="flex flex-wrap gap-2">
                {coach.specialtyNames.map(s => (
                  <span key={s}
                    className="text-xs bg-teal-50 text-teal-700 px-3 py-1 rounded-pill font-medium">
                    {s}
                  </span>
                ))}
              </div>
            </Card>
          )}

          {/* Certifications — clickable, open in-app modal */}
          {certs.length > 0 && (
            <Card>
              <p className="font-semibold text-ink-900 mb-3">Certifications</p>
              <div className="space-y-2">
                {certs.map(cert => (
                  <button
                    key={cert.id}
                    onClick={() => setViewingCert(cert)}
                    className="w-full flex items-center justify-between p-3 rounded-xl
                               border border-ink-100 hover:border-teal-300 hover:bg-teal-50
                               transition-colors text-left"
                  >
                    <div className="flex items-center gap-2">
                      <span className="text-base">
                        {cert.pdfData.startsWith('data:image/') ? '🖼️' : '📄'}
                      </span>
                      <p className="text-sm font-medium text-ink-900">{cert.title}</p>
                    </div>
                    <span className="text-xs text-teal-600 font-semibold flex-shrink-0 ml-2">
                      View →
                    </span>
                  </button>
                ))}
              </div>
              <p className="text-xs text-ink-400 mt-2">All certifications verified by FitLink admin.</p>
            </Card>
          )}

          {/* Available slots */}
          <div>
            <p className="font-semibold text-ink-900 mb-3">
              Available Slots {slots.length > 0 && `(${slots.length})`}
            </p>
            {slots.length === 0 ? (
              <p className="text-sm text-ink-500">No open slots at the moment.</p>
            ) : (
              <div className="space-y-2">
                {slots.map(slot => (
                  <Card key={slot.id} className="flex justify-between items-center">
                    <div>
                      <p className="text-sm font-medium text-ink-900">
                        {new Date(slot.slotDate).toLocaleDateString(undefined, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })}
                      </p>
                      <p className="text-xs text-ink-500">
                        {String(slot.startTime).slice(0, 5)} – {String(slot.endTime).slice(0, 5)}
                      </p>
                    </div>
                    <Button
                      className="h-9 px-4 text-sm"
                      onClick={() => handleBookSlot(slot)}
                    >
                      Book
                    </Button>
                  </Card>
                ))}
              </div>
            )}
          </div>

        </div>
      </div>
    </>
  )
}
