import { useState } from 'react'
import { Phone, Image, FileText } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { StarRating } from '../../components/StarRating'
import { ErrorBanner } from '../../components/Spinner'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { useSection } from '../../lib/useSection'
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
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)

  /* The coach is the page's subject; certifications, portfolio and reviews are
     supporting detail. Behind one Promise.all the name and photo waited on four
     extra round trips, so the identity card now lands on its own and the rest
     fill in behind it. */
  const coachSection = useSection(
    () => (coachProfileId ? coachesApi.getById(Number(coachProfileId)) : null),
    [coachProfileId], null as CoachProfileResponse | null, 'Could not load this coach.',
  )
  const certsSection = useSection(
    () => (coachProfileId ? certificationsApi.listApproved(Number(coachProfileId)) : null),
    [coachProfileId], [] as CertificationResponse[], 'Could not load certifications.',
  )
  const photosSection = useSection(
    () => (coachProfileId ? portfolioApi.list(Number(coachProfileId)) : null),
    [coachProfileId], [] as PortfolioPhotoResponse[], 'Could not load the portfolio.',
  )
  // Session and package ratings merge into one list, so they share a section.
  const reviewsSection = useSection(
    () => {
      if (!coachProfileId) return null
      const id = Number(coachProfileId)
      return Promise.all([
        ratingsApi.listCoachRatings(id),
        ratingsApi.listPackageRatingsForCoach(id),
      ]).then(([session, pkg]) => ({ session, pkg }))
    },
    [coachProfileId],
    { session: [] as CoachRatingResponse[], pkg: [] as PackageRatingResponse[] },
    'Could not load reviews.',
  )

  const coach = coachSection.data
  const certs = certsSection.data
  const photos = photosSection.data
  const reviews = reviewsSection.data.session
  const packageReviews = reviewsSection.data.pkg

  const writtenReviews = [
    ...reviews.map(r => ({ key: `session-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...packageReviews.map(r => ({ key: `package-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
  ]
    .filter(r => r.reviewText && r.reviewText.trim().length > 0)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (coachSection.loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (coachSection.error) return (
    <div>
      <TopHeader title="" showBack />
      <ErrorBanner message={coachSection.error} onRetry={coachSection.reload} />
    </div>
  )
  if (!coach) return null

  return (
    <>
      {viewingCert && <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />}

      <div>
        <TopHeader title={coach.fullName} showBack />
        <div className="px-5 space-y-4 pb-8">

          <Card className="flex items-center gap-4">
            <div className="w-16 h-16 rounded-full bg-teal-100 overflow-hidden flex items-center
                            justify-center text-2xl font-bold text-teal-700 flex-shrink-0">
              {coach.photoImage
                ? <img src={coach.photoImage} alt="" className="w-full h-full object-cover" />
                : coach.fullName.charAt(0)}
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
                <SectionBody section={reviewsSection} rows={2}>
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
                </SectionBody>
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

          <SectionBody section={certsSection} rows={1} skeleton={null}>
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

          </SectionBody>

          <SectionBody section={photosSection} rows={1} skeleton={null}>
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
          </SectionBody>

        </div>
      </div>
    </>
  )
}
