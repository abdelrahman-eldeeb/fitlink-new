import { useState } from 'react'
import { useTranslation } from 'react-i18next'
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
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { portfolioApi } from '../../api/portfolio'
import { ratingsApi } from '../../api/ratings'
import type { CoachProfileResponse, PortfolioPhotoResponse, CoachRatingResponse, PackageRatingResponse } from '../../types'
import { CertModal } from '../../components/CertModal'
import { isImageDoc } from '../../lib/storedFile'


function InfoRow({ label, value }: { label: string; value: string | number | null | undefined }) {
  if (!value && value !== 0) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{String(value)}</span>
    </div>
  )
}

export function GymCoachDetail() {
  const { t } = useTranslation()
  const { coachProfileId } = useParams()
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)

  /* The coach is the page's subject; certifications, portfolio and reviews are
     supporting detail. Behind one Promise.all the name and photo waited on four
     extra round trips, so the identity card now lands on its own and the rest
     fill in behind it. */
  const coachSection = useSection(
    // Another gym's coach who is suspended or unapproved is not found; the
    // gym's own coaches always open (Discoverability).
    () => (coachProfileId ? coachesApi.getById(Number(coachProfileId)).catch((err: unknown) => {
      const reason = unavailableMessage(err, 'coach', t)
      throw reason ? new ApiError(404, reason, null) : err
    }) : null),
    [coachProfileId], null as CoachProfileResponse | null, t('gym.coachBookings.loadFailed'),
  )
  const certsSection = useSection(
    () => (coachProfileId ? certificationsApi.listApproved(Number(coachProfileId)) : null),
    [coachProfileId], [] as CertificationResponse[], t('coachDetail.certsFailed'),
  )
  const photosSection = useSection(
    () => (coachProfileId ? portfolioApi.list(Number(coachProfileId)) : null),
    [coachProfileId], [] as PortfolioPhotoResponse[], t('coachDetail.portfolioFailed'),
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
    t('coachDetail.reviewsFailed'),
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
            <div className="w-16 h-16 rounded-full bg-surface-tint-2 overflow-hidden flex items-center
                            justify-center text-2xl font-bold text-brand flex-shrink-0">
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
                  <span className="text-xs bg-surface-tint-1 text-brand px-2 py-0.5 rounded-pill font-medium">
                    {t('client.coachDetail.onlineAvailable')}
                  </span>
                )}
                <span className="text-xs bg-ink-100 text-ink-600 px-2 py-0.5 rounded-pill">
                  {coach.isIndependent
                    ? t('coachDetail.independent')
                    : coach.affiliatedGymDisplay
                      ? t('coachDetail.worksAt', { name: coach.affiliatedGymDisplay })
                      : t('coachDetail.gymAffiliated')}
                </span>
              </div>
            </div>
          </Card>

          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('coach.clientDetail.contact')}</p>
            {coach.phoneNumber ? (
              <a href={`tel:${coach.phoneNumber}`} className="py-1 -my-1 text-sm font-semibold text-brand inline-flex items-center gap-1.5">
                <Phone className="w-4 h-4" /> {coach.phoneNumber}
              </a>
            ) : (
              <p className="text-sm text-ink-500">{t('coachDetail.noPhone')}</p>
            )}
          </Card>

          <CollapsibleSection title={t('coach.clientDetail.about')}>
            <InfoRow label={t('auth.field.city')} value={coach.city} />
            <InfoRow label={t('coachDetail.experience')} value={
              coach.experienceYears != null
                ? t('coachDetail.years', { count: coach.experienceYears })
                : null} />
            <InfoRow label={t('coachDetail.gymAffiliation')} value={coach.affiliatedGymDisplay} />
          </CollapsibleSection>

          {coach.ratingCount > 0 && (
            <CollapsibleSection title={t('coachDetail.reviews')}>
              <div className="pt-3">
                <SectionBody section={reviewsSection} rows={2}>
                {writtenReviews.length === 0 ? (
                  <p className="text-sm text-ink-500">{t('coachDetail.noReviews')}</p>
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
            <CollapsibleSection title={t('auth.field.bio')}>
              <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.bio}</p>
            </CollapsibleSection>
          )}

          {coach.experienceDescription && (
            <CollapsibleSection title={t('coachDetail.experience')}>
              <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.experienceDescription}</p>
            </CollapsibleSection>
          )}

          {coach.specialtyNames.length > 0 && (
            <CollapsibleSection title={t('coachDetail.specialties')}>
              <div className="flex flex-wrap gap-2 pt-3">
                {coach.specialtyNames.map(s => (
                  <span key={s} className="text-xs bg-surface-tint-1 text-brand px-3 py-1 rounded-pill font-medium">
                    {s}
                  </span>
                ))}
              </div>
            </CollapsibleSection>
          )}

          <SectionBody section={certsSection} rows={1} skeleton={null}>
          {certs.length > 0 && (
            <CollapsibleSection title={t('coachDetail.certifications')}>
              <div className="space-y-2 pt-3">
                {certs.map(cert => (
                  <button key={cert.id} onClick={() => setViewingCert(cert)}
                    className="w-full flex items-center justify-between p-3 rounded-xl
                               border border-ink-100 hover:border-border-brand-subtle hover:bg-surface-tint-1
                               transition-colors text-start">
                    <div className="flex items-center gap-2">
                      {isImageDoc(cert?.pdfData, cert?.contentType)
                        ? <Image className="w-4 h-4 text-brand flex-shrink-0" />
                        : <FileText className="w-4 h-4 text-brand flex-shrink-0" />}
                      <p className="text-sm font-medium text-ink-900">{cert.title}</p>
                    </div>
                    <span className="text-xs text-brand font-semibold flex-shrink-0 ms-2">
                      {t('coachDetail.view')}
                    </span>
                  </button>
                ))}
              </div>
              <p className="text-xs text-ink-400 mt-2">{t('coachDetail.certsVerified')}</p>
            </CollapsibleSection>
          )}

          </SectionBody>

          <SectionBody section={photosSection} rows={1} skeleton={null}>
          {photos.length > 0 && (
            <CollapsibleSection title={t('coachDetail.portfolio')}>
              <div className="grid grid-cols-2 gap-2 pt-3">
                {photos.map(photo => (
                  <div key={photo.id} className="rounded-xl overflow-hidden border border-ink-100">
                    <img src={photo.imageData} alt={photo.caption ?? t('coachDetail.portfolioPhoto')} loading="lazy" decoding="async" className="w-full h-32 object-cover" />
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
