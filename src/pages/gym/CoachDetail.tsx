import { useEffect, useState } from 'react'
import { Phone, Image, FileText } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { Spinner } from '../../components/Spinner'
import { StarRating } from '../../components/StarRating'
import { coachesApi } from '../../api/coaches'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { portfolioApi } from '../../api/portfolio'
import { ratingsApi } from '../../api/ratings'
import type { CoachProfileResponse, PortfolioPhotoResponse, CoachRatingResponse, PackageRatingResponse } from '../../types'

function CertModal({ cert, onClose }: { cert: CertificationResponse; onClose: () => void }) {
  const isImage = cert?.pdfData?.startsWith('data:image/') ?? false
  return (
    <div className="fixed inset-0 z-50 flex flex-col bg-white">
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button onClick={onClose} className="flex items-center gap-1 text-sm font-semibold text-teal-600">
          ← Back
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{cert.title}</p>
      </div>
      <div className="flex-1 overflow-auto bg-ink-50 flex items-start justify-center">
        {isImage && cert.pdfData ? (
          <img src={cert.pdfData} alt={cert.title} className="max-w-full h-auto" />
        ) : cert.pdfData ? (
          <iframe src={cert.pdfData} title={cert.title} className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        ) : (
          <p className="text-sm text-ink-500 mt-8">Document not available.</p>
        )}
      </div>
    </div>
  )
}

function InfoRow({ label, value }: { label: string; value: string | number | null | undefined }) {
  if (!value && value !== 0) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{String(value)}</span>
    </div>
  )
}

export function GymCoachDetail() {
  const { coachProfileId } = useParams()
  const [coach, setCoach] = useState<CoachProfileResponse | null>(null)
  const [certs, setCerts] = useState<CertificationResponse[]>([])
  const [photos, setPhotos] = useState<PortfolioPhotoResponse[]>([])
  const [reviews, setReviews] = useState<CoachRatingResponse[]>([])
  const [packageReviews, setPackageReviews] = useState<PackageRatingResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)

  useEffect(() => {
    if (!coachProfileId) return
    const id = Number(coachProfileId)
    Promise.all([
      coachesApi.getById(id),
      certificationsApi.listApproved(id).catch(() => [] as CertificationResponse[]),
      portfolioApi.list(id).catch(() => [] as PortfolioPhotoResponse[]),
      ratingsApi.listCoachRatings(id).catch(() => [] as CoachRatingResponse[]),
      ratingsApi.listPackageRatingsForCoach(id).catch(() => [] as PackageRatingResponse[]),
    ]).then(([c, cv, photoList, ratings, pkgRatings]) => {
      setCoach(c); setCerts(cv); setPhotos(photoList); setReviews(ratings); setPackageReviews(pkgRatings)
    }).finally(() => setLoading(false))
  }, [coachProfileId])

  const writtenReviews = [
    ...reviews.map(r => ({ key: `session-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...packageReviews.map(r => ({ key: `package-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
  ]
    .filter(r => r.reviewText && r.reviewText.trim().length > 0)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())

  if (loading) return <Spinner />
  if (!coach) return null

  return (
    <>
      {viewingCert && <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />}

      <div>
        <TopHeader title={coach.fullName} showBack />
        <div className="px-5 space-y-4 pb-8">

          <Card className="flex items-center gap-4">
            <div className="w-16 h-16 rounded-full bg-teal-100 flex items-center justify-center
                            text-2xl font-bold text-teal-700 flex-shrink-0">
              {coach.fullName.charAt(0)}
            </div>
            <div className="flex-1 min-w-0">
              <p className="font-bold text-ink-900 text-lg">{coach.fullName}</p>
              {coach.city && <p className="text-sm text-ink-500">{coach.city}</p>}
              {coach.ratingCount > 0 && (
                <div className="flex items-center gap-1.5 mt-1">
                  <StarRating value={coach.averageRating ?? 0} size={13} />
                  <span className="text-xs text-ink-400">
                    {coach.averageRating?.toFixed(1)} ({coach.ratingCount})
                  </span>
                </div>
              )}
              <div className="flex flex-wrap gap-1 mt-1">
                {coach.offersOnline && (
                  <span className="text-xs bg-teal-50 text-teal-700 px-2 py-0.5 rounded-pill font-medium">
                    Online available
                  </span>
                )}
                <span className="text-xs bg-ink-100 text-ink-600 px-2 py-0.5 rounded-pill">
                  {coach.isIndependent
                    ? 'Independent'
                    : coach.affiliatedGymDisplay ? `Works at ${coach.affiliatedGymDisplay}` : 'Gym affiliated'}
                </span>
              </div>
            </div>
          </Card>

          <Card>
            <p className="font-semibold text-ink-900 mb-2">Contact</p>
            {coach.phoneNumber ? (
              <a href={`tel:${coach.phoneNumber}`} className="text-sm font-semibold text-teal-700 inline-flex items-center gap-1.5">
                <Phone className="w-4 h-4" /> {coach.phoneNumber}
              </a>
            ) : (
              <p className="text-sm text-ink-500">No phone number on file.</p>
            )}
          </Card>

          <CollapsibleSection title="About">
            <InfoRow label="City" value={coach.city} />
            <InfoRow label="Experience" value={
              coach.experienceYears != null
                ? `${coach.experienceYears} year${coach.experienceYears !== 1 ? 's' : ''}`
                : null} />
            <InfoRow label="Gym affiliation" value={coach.affiliatedGymDisplay} />
          </CollapsibleSection>

          {coach.ratingCount > 0 && (
            <CollapsibleSection title="Reviews">
              <div className="pt-3">
                {writtenReviews.length === 0 ? (
                  <p className="text-sm text-ink-500">No written reviews yet.</p>
                ) : (
                  <div className="space-y-3">
                    {writtenReviews.map(r => (
                      <div key={r.key} className="border-b border-ink-100 last:border-0 pb-3 last:pb-0">
                        <div className="flex items-center justify-between mb-1">
                          <p className="text-sm font-medium text-ink-900">{r.clientFullName}</p>
                          <StarRating value={r.stars} size={14} />
                        </div>
                        <p className="text-sm text-ink-700">{r.reviewText}</p>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </CollapsibleSection>
          )}

          {coach.bio && (
            <CollapsibleSection title="Bio">
              <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.bio}</p>
            </CollapsibleSection>
          )}

          {coach.experienceDescription && (
            <CollapsibleSection title="Experience">
              <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.experienceDescription}</p>
            </CollapsibleSection>
          )}

          {coach.specialtyNames.length > 0 && (
            <CollapsibleSection title="Specialties">
              <div className="flex flex-wrap gap-2 pt-3">
                {coach.specialtyNames.map(s => (
                  <span key={s} className="text-xs bg-teal-50 text-teal-700 px-3 py-1 rounded-pill font-medium">
                    {s}
                  </span>
                ))}
              </div>
            </CollapsibleSection>
          )}

          {certs.length > 0 && (
            <CollapsibleSection title="Certifications">
              <div className="space-y-2 pt-3">
                {certs.map(cert => (
                  <button key={cert.id} onClick={() => setViewingCert(cert)}
                    className="w-full flex items-center justify-between p-3 rounded-xl
                               border border-ink-100 hover:border-teal-300 hover:bg-teal-50
                               transition-colors text-left">
                    <div className="flex items-center gap-2">
                      {cert?.pdfData?.startsWith('data:image/') ?? false
                        ? <Image className="w-4 h-4 text-teal-600 flex-shrink-0" />
                        : <FileText className="w-4 h-4 text-teal-600 flex-shrink-0" />}
                      <p className="text-sm font-medium text-ink-900">{cert.title}</p>
                    </div>
                    <span className="text-xs text-teal-600 font-semibold flex-shrink-0 ml-2">
                      View →
                    </span>
                  </button>
                ))}
              </div>
              <p className="text-xs text-ink-400 mt-2">All certifications verified by FitLink admin.</p>
            </CollapsibleSection>
          )}

          {photos.length > 0 && (
            <CollapsibleSection title="Portfolio">
              <div className="grid grid-cols-2 gap-2 pt-3">
                {photos.map(photo => (
                  <div key={photo.id} className="rounded-xl overflow-hidden border border-ink-100">
                    <img src={photo.imageData} alt={photo.caption ?? 'Portfolio photo'} className="w-full h-32 object-cover" />
                    {photo.caption && (
                      <p className="text-[11px] text-ink-600 px-2 py-1 truncate">{photo.caption}</p>
                    )}
                  </div>
                ))}
              </div>
            </CollapsibleSection>
          )}

        </div>
      </div>
    </>
  )
}
