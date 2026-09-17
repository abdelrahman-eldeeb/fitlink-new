import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { PromptModal } from './PromptModal'
import { ClassRatingPopup } from './ClassRatingPopup'
import { RatingSkipRow } from './RatingSkipRow'
import { useFormat } from '../lib/format'
import { StarRating } from './StarRating'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import { isLowRating } from '../lib/rating'
import type { BookingResponse } from '../types'

type Hook = ReturnType<typeof usePostSessionPrompt>

/** Renders the "How did your session go?" popup + its report-a-problem
 *  modal, driven by usePostSessionPrompt. Shared between ClientLayout and
 *  CoachLayout so it stays mounted (and visible) across every page in that
 *  role's section, not just Home/My Bookings. Confirmation goes through the
 *  shared toast, which the hook fires directly. */

export function PostSessionPrompt({
  promptBooking, setPromptBooking,
  disputeBookingId, setDisputeBookingId,
  ratingBooking,
  ratingPackage,
  ratingClass,
  ratingMembership,
  disputeClassReg, setDisputeClassReg,
  reviewEligibility,
  busyId, role,
  handleComplete, handleRaiseDispute, submitRating, submitRatingAndReport, skipRating,
  submitPackageRating, skipPackageRating,
  submitClassRating, submitClassRatingAndReport, skipClassRating, handleRaiseClassDispute,
  submitMembershipRating, skipMembershipRating,
  dontRemindAgain,
}: Hook) {
  const { t } = useTranslation()
  return (
    <>
      {promptBooking && (
        <PostSessionPopup
          promptBooking={promptBooking}
          busyId={busyId}
          onComplete={() => handleComplete(promptBooking.id)}
          onDismiss={() => setPromptBooking(null)}
          onReport={() => {
            setPromptBooking(null)
            setDisputeBookingId(promptBooking.id)
          }}
        />
      )}

      {ratingBooking && (
        <RatingPopup
          busyId={busyId}
          onSubmit={(stars, review) => submitRating(stars, review)}
          onSubmitAndReport={(stars, review) => submitRatingAndReport(stars, review)}
          onSkip={skipRating}
          onDontRemind={dontRemindAgain}
        />
      )}

      {ratingPackage && (
        <PurchaseRatingPopup
          title={t('rating.ratePackage')}
          name={ratingPackage.packageName}
          busyId={busyId}
          busyPrefix="rate-package-"
          onSubmit={(stars, review) => submitPackageRating(stars, review)}
          onSkip={skipPackageRating}
          onDontRemind={dontRemindAgain}
        />
      )}

      {/* Last in the hook's queue, so it can never open on top of a session or
          package rating — only ever instead of one. */}
      {ratingClass && (
        <ClassRatingPopup
          busy={busyId === `rate-class-${ratingClass.id}`}
          className={ratingClass.className}
          gymName={ratingClass.gymName}
          coachName={ratingClass.coachName}
          canReviewCoach={reviewEligibility?.canReviewCoach ?? true}
          canReviewGym={reviewEligibility?.canReviewGym ?? true}
          onSubmit={submitClassRating}
          onSubmitAndReport={submitClassRatingAndReport}
          onSkip={skipClassRating}
          onDontRemind={dontRemindAgain}
        />
      )}

      {/* Last in the queue — see the ordering note in usePostSessionPrompt. */}
      {ratingMembership && (
        <PurchaseRatingPopup
          title={t('rating.rateMembership')}
          name={ratingMembership.tierName}
          busyId={busyId}
          busyPrefix="rate-membership-"
          onSubmit={(stars, review) => submitMembershipRating(stars, review)}
          onSkip={skipMembershipRating}
          onDontRemind={dontRemindAgain}
        />
      )}

      <PromptModal open={disputeBookingId !== null} title={t('rating.reportProblem')}
        label={t('rating.whatWentWrong')} onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />

      <PromptModal open={disputeClassReg !== null} title={t('rating.reportClassProblem')}
        label={t('rating.whatWentWrongClass')}
        onCancel={() => setDisputeClassReg(null)}
        onConfirm={handleRaiseClassDispute} />
    </>
  )
}

function RatingPopup({
  busyId, onSubmit, onSubmitAndReport, onSkip, onDontRemind,
}: {
  busyId: string | null
  onSubmit: (stars: number, reviewText: string) => void
  onSubmitAndReport: (stars: number, reviewText: string) => void
  onSkip: () => void
  onDontRemind: () => void
}) {
  const { t } = useTranslation()
  const [stars, setStars] = useState(0)
  const [reviewText, setReviewText] = useState('')
  const submitting = busyId?.startsWith('rate-') ?? false
  const lowRating = isLowRating(stars)

  return (
    <Dialog label={t('rating.rateCoach')} onClose={submitting ? undefined : onSkip}
      className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-surface rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">{t('rating.rateCoach')}</p>
        <p className="text-sm text-ink-500 text-center mb-4">
          {t('rating.rateCoachBody')}
        </p>
        <div className="flex justify-center mb-4">
          <StarRating value={stars} onChange={setStars} size={32} />
        </div>
        <textarea
          value={reviewText}
          onChange={e => setReviewText(e.target.value)}
          placeholder={t('rating.reviewPlaceholder')}
          rows={3}
          className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                     focus:border-border-brand mb-4 resize-none"
        />
        <div className="space-y-3">
          <Button fullWidth loading={submitting} disabled={stars === 0}
            onClick={() => onSubmit(stars, reviewText)}>
            {submitting ? t('common.submitting') : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> {t('rating.submit')}
              </span>
            )}
          </Button>
          {lowRating && (
            <Button fullWidth variant="outline" disabled={submitting}
              onClick={() => onSubmitAndReport(stars, reviewText)}>
              {t('rating.submitAndReportIssue')}
            </Button>
          )}
          <RatingSkipRow onSkip={onSkip} onDontRemind={onDontRemind} />
        </div>
      </div>
    </Dialog>
  )
}

/** Shared by the package and membership steps — both are "a thing you bought
 *  that has now run out", and the only difference is the noun. */
function PurchaseRatingPopup({
  title, name, busyId, busyPrefix, onSubmit, onSkip, onDontRemind,
}: {
  title: string
  name: string
  busyId: string | null
  busyPrefix: string
  onSubmit: (stars: number, reviewText: string) => void
  onSkip: () => void
  onDontRemind: () => void
}) {
  const { t } = useTranslation()
  const [stars, setStars] = useState(0)
  const [reviewText, setReviewText] = useState('')
  const submitting = busyId?.startsWith(busyPrefix) ?? false

  return (
    <Dialog label={title} onClose={submitting ? undefined : onSkip}
      className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-surface rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">{title}</p>
        <p className="text-sm text-ink-500 text-center mb-4">
          {t('rating.purchaseEnded', { name })}
        </p>
        <div className="flex justify-center mb-4">
          <StarRating value={stars} onChange={setStars} size={32} />
        </div>
        <textarea
          value={reviewText}
          onChange={e => setReviewText(e.target.value)}
          placeholder={t('rating.reviewPlaceholder')}
          rows={3}
          className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                     focus:border-border-brand mb-4 resize-none"
        />
        <div className="space-y-3">
          <Button fullWidth loading={submitting} disabled={stars === 0}
            onClick={() => onSubmit(stars, reviewText)}>
            {submitting ? t('common.submitting') : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> {t('rating.submit')}
              </span>
            )}
          </Button>
          <RatingSkipRow onSkip={onSkip} onDontRemind={onDontRemind} />
        </div>
      </div>
    </Dialog>
  )
}

function PostSessionPopup({
  promptBooking, busyId, onComplete, onDismiss, onReport,
}: {
  promptBooking: BookingResponse
  busyId: string | null
  onComplete: () => void
  onDismiss: () => void
  onReport: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  return (
    <Dialog label={t('coach.sessionPrompt.title')} onClose={onDismiss}
      className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-surface rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">{t('coach.sessionPrompt.title')}</p>
        <p className="text-sm text-ink-500 text-center mb-5">
          {fmt.date(promptBooking.scheduledStart, { weekday: 'long', month: 'short', day: 'numeric' })}
        </p>
        <div className="space-y-3">
          <Button fullWidth loading={busyId === `complete-${promptBooking.id}`} onClick={onComplete}>
            {busyId === `complete-${promptBooking.id}` ? t('common.saving') : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> {t('coach.sessionPrompt.markCompleted')}
              </span>
            )}
          </Button>
          <Button fullWidth variant="outline" onClick={onReport}>
            {t('rating.reportProblem')}
          </Button>
          <button className="w-full text-xs text-ink-500 py-2" onClick={onDismiss}>
            {t('rating.remindLater')}
          </button>
        </div>
      </div>
    </Dialog>
  )
}
