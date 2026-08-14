// Every interface here mirrors a Java record in the backend's *Dtos.java
// files field-for-field. If a backend DTO gains/loses a field, this file
// is the only place that needs to change on the frontend to match.

// ---------------------------------------------------------------------
// user domain
// ---------------------------------------------------------------------
export type UserRole = 'CLIENT' | 'COACH' | 'GYM_MANAGER' | 'ADMIN'
export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface UserResponse {
  id: number
  email: string
  fullName: string
  role: UserRole
  status: 'ACTIVE' | 'SUSPENDED'
  dateOfBirth: string | null
  suspensionReason: string | null
  suspendedUntil: string | null
  autoSuspended: boolean | null
}

export interface SuspendUserRequest {
  reason: string
  durationDays: number | null
}

/** One trainer or gym the client named — a platform record by id, or free text. */
export interface TrainingBackgroundEntry {
  id: number | null
  name: string
}

export interface ClientProfileResponse {
  id: number
  userId: number
  gender: string | null
  creditBalance: number
  blockCoachInquiries: boolean
  fitnessGoalSpecialtyIds: number[]
  fitnessGoalNames: string[]
  city: string | null
  previousTrainers: TrainingBackgroundEntry[]
  trainingGyms: TrainingBackgroundEntry[]
}

/** Read-only client profile as seen by a coach/gym, looked up by clientProfileId. */
export interface ClientDetailResponse {
  id: number
  fullName: string
  gender: string | null
  dateOfBirth: string | null
  phoneNumber: string | null
  previousTrainers: TrainingBackgroundEntry[]
  trainingGyms: TrainingBackgroundEntry[]
}

/** One place a coach trained clients. `gymId` is set when they picked a gym off
 *  the platform list; `gymName` always carries the display name either way. */
export interface TrainingHistoryEntry {
  id: number | null
  gymId: number | null
  gymName: string
  startYear: number
  endYear: number
}

export interface CoachProfileResponse {
  id: number
  userId: number
  fullName: string
  bio: string | null
  /** Base64 data URL. Null until the coach uploads one — cards fall back to a
   *  branded gradient, see lib/venueImage.ts. */
  photoImage: string | null
  /** Derived from trainingHistory, never set directly. */
  experienceYears: number | null
  trainingHistory: TrainingHistoryEntry[]
  experienceDescription: string | null
  isIndependent: boolean
  offersOnline: boolean
  city: string | null
  approvalStatus: ApprovalStatus
  pendingRejectionReason: string | null
  specialtyNames: string[]
  gymRevenueSharePercentage: number | null
  certificationPdfStatus: string | null
  certificationPdfRejection: string | null
  dateOfBirth: string | null              // shown on client-facing coach profile
  affiliatedGymDisplay: string | null    // gym name (platform or "Other"), null if independent
  phoneNumber: string | null
  averageRating: number | null
  ratingCount: number
  isVerifiedTopCoach: boolean
  affiliatedGymId: number | null   // null unless affiliated with a platform gym (not free-text "Other")
  blockJobOffers: boolean
  minNoticeHours: number | null   // US-44 — null means no minimum notice required
}

// ---------------------------------------------------------------------
// coach portfolio (US-42a)
// ---------------------------------------------------------------------
export interface PortfolioPhotoResponse {
  id: number
  coachProfileId: number
  imageData: string
  caption: string | null
}

export interface RegisterClientRequest {
  googleId: string
  password: string
  email: string
  fullName: string
  phoneNumber: string | null
  profileImageUrl: string | null
  dateOfBirth: string
  gender: string
  fitnessGoalSpecialtyIds: number[]
  referralCode: string | null
}

export interface RegisterCoachRequest {
  googleId: string
  password: string
  email: string
  fullName: string
  phoneNumber: string | null
  profileImageUrl: string | null
  dateOfBirth: string
  gender: string
  bio: string | null
  /** Required: at least one entry. experienceYears is derived from these. */
  trainingHistory: TrainingHistoryEntry[]
  experienceDescription: string | null
  /** Required at signup. */
  certificationPdf: string
  isIndependent: boolean
  offersOnline: boolean
  city: string | null
  affiliatedGymId: number | null
  affiliatedGymName: string | null
  /** Required at signup — at least one. Search, recommendations and fitness-goal
   *  matching all rank on these, so a coach with none can't be found. */
  specialtyIds: number[]
}

export interface LoginRequest {
  googleId: string
}

export interface PasswordLoginRequest {
  email: string
  password: string
}

export interface UpdateBasicProfileRequest {
  dateOfBirth: string | null
}

export interface UpdateClientProfileRequest {
  gender: string | null
  blockCoachInquiries?: boolean | null
  city?: string | null
  /** Replace-all. Omit to leave existing entries untouched. */
  previousTrainers?: TrainingBackgroundEntry[]
  trainingGyms?: TrainingBackgroundEntry[]
}

export interface UpdateCoachSpecialtiesRequest {
  specialtyIds: number[]
}

export interface UpdateClientFitnessGoalsRequest {
  specialtyIds: number[]
}

// ---------------------------------------------------------------------
// specialty domain
// ---------------------------------------------------------------------
export interface Specialty {
  id: number
  name: string
  isActive: boolean
}

// ---------------------------------------------------------------------
// admin-editable session-count package options (Explore Refine "Packages")
// ---------------------------------------------------------------------
export interface SessionCountOption {
  id: number
  sessionCount: number
  isActive: boolean
}

export interface SessionTypeResponse {
  id: number
  name: string
  category: string
}

// ---------------------------------------------------------------------
// gym domain
// ---------------------------------------------------------------------
export interface GymResponse {
  id: number
  businessName: string
  buildingNumber: string | null
  streetName: string | null
  area: string | null
  address: string | null
  city: string
  governorate: string | null
  googleMapsUrl: string | null
  bio: string | null
  /** Base64 data URL. Null until the gym uploads one — venue cards fall back to
   *  a category image, see lib/venueImage.ts. */
  coverImage: string | null
  approvalStatus: ApprovalStatus
  pendingRejectionReason: string | null
  averageRating: number | null
  ratingCount: number
  autoAssignCoaches: boolean
}

export interface RegisterGymRequest {
  googleId: string
  password: string
  email: string
  fullName: string
  phoneNumber: string
  dateOfBirth: string
  gender: string
  businessName: string
  registrationNumber: string
  buildingNumber: string
  streetName: string
  area: string
  city: string
  governorate: string
  googleMapsUrl: string | null
  latitude: number | null
  longitude: number | null
}

export interface UpdateGymRequest {
  businessName: string
  buildingNumber: string
  streetName: string
  area: string
  city: string
  governorate: string
  googleMapsUrl: string | null
  bio?: string | null
  coverImage?: string | null
  autoAssignCoaches?: boolean | null
}

export type PositionStatus = 'OPEN' | 'CLOSED'
export type ApplicationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED'

export interface GymPositionResponse {
  id: number
  title: string
  gymId: number
  gymName: string
  gymCity: string | null
  gymAverageRating: number | null
  specialtyName: string | null
  status: PositionStatus
  requiredCount: number
  acceptedCount: number
}

export interface CreateGymPositionRequest {
  title: string
  specialtyId: number | null
  description: string | null
  requiredCount: number
}

export interface CoachApplicationResponse {
  id: number
  gymPositionId: number
  coachProfileId: number
  coachFullName: string
  coachPhoneNumber: string | null
  status: ApplicationStatus
}

export interface ReviewApplicationRequest {
  decision: 'ACCEPTED' | 'REJECTED'
}

// ---------------------------------------------------------------------
// booking domain
// ---------------------------------------------------------------------
export type SessionType = 'IN_PERSON' | 'ONLINE' | 'INDIVIDUAL' | 'ASSESSMENT_IN_PERSON' | 'ASSESSMENT_ONLINE'
export type BookingStatus = 'CONFIRMED' | 'CANCELLED' | 'COMPLETED'

export interface AvailabilitySlotResponse {
  id: number
  slotDate: string
  startTime: string
  endTime: string
  /** No seats left — not "somebody booked it". See maxClients/bookedCount. */
  isBooked: boolean | null
  maxClients: number
  bookedCount: number
  deliveryMode: 'IN_PERSON' | 'ONLINE'
}

// ---------------------------------------------------------------------
// reschedule (US-60a/US-60b)
// ---------------------------------------------------------------------
export type RescheduleRequester = 'CLIENT' | 'COACH'
export type RescheduleStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface ProposeRescheduleRequest {
  proposedSlotId: number
  requestedBy: RescheduleRequester
  requesterProfileId: number
}

export interface RescheduleRequestResponse {
  /** Delivery mode either side of the move — switching changes the price. */
  currentDeliveryMode: 'IN_PERSON' | 'ONLINE'
  proposedDeliveryMode: 'IN_PERSON' | 'ONLINE'
  /** Positive: the client owes this. Negative: it comes back as credit. */
  priceDifference: number
  id: number
  bookingId: number
  requestedBy: RescheduleRequester
  status: RescheduleStatus
  proposedSlotDate: string
  proposedStartTime: string
  proposedEndTime: string
  createdAt: string
  respondedAt: string | null
}

// ---------------------------------------------------------------------
// waitlist (US-43a/US-43b)
// ---------------------------------------------------------------------
export interface WaitlistEntryResponse {
  id: number
  targetType: 'COACH_SLOT' | 'GYM_CLASS'
  status: 'WAITING' | 'OFFERED' | 'CONFIRMED' | 'EXPIRED' | 'CANCELLED'
  offerExpiresAt: string | null
  coachProfileId: number | null
  coachName: string | null
  slotDate: string | null
  startTime: string | null
  endTime: string | null
  classScheduleId: number | null
  className: string | null
  gymName: string | null
  classDate: string | null
  classStartTime: string | null
}

export interface CreateAvailabilitySlotRequest {
  slotDate: string
  startTime: string
  endTime: string
  maxClients?: number
  /** Gym-affiliated coaches may only send ONLINE — the gym schedules their
   *  in-person hours. Omitted defaults to ONLINE for them, IN_PERSON otherwise. */
  deliveryMode?: 'IN_PERSON' | 'ONLINE'
}

/** Partial edit — omitted fields are left as they are. */
export interface UpdateAvailabilitySlotRequest {
  startTime?: string
  endTime?: string
  maxClients?: number
}

export interface BookingResponse {
  id: number
  clientProfileId: number
  clientFullName: string
  coachProfileId: number
  sessionType: SessionType
  status: BookingStatus
  scheduledStart: string
  scheduledEnd: string
  price: number
  googleCalendarEventId: string | null
  completedBy: 'COACH' | 'SYSTEM' | null
  clientPackageId: number | null
  coachAssignmentPending: boolean
  clientMembershipId: number | null
  /** Slot this booking sits in — lets a coach jump from a slot to its bookings. */
  availabilitySlotId: number | null
  /** Unconfirmed payments can't be rated. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED' | null
  /** Authoritative in-person/online flag, from the slot. */
  deliveryMode: 'IN_PERSON' | 'ONLINE' | null
  /** The coach's gym, when they have one. An in-person session with an
   *  affiliated coach happens on that gym's floor. Null if independent. */
  coachGymId: number | null
  coachGymName: string | null
}

export interface SessionNoteResponse {
  id: number
  bookingId: number
  noteText: string
  createdAt: string
  updatedAt: string | null
}

export interface CreateBookingRequest {
  clientProfileId: number
  availabilitySlotId: number
  sessionType: string
  price: number
  clientPackageId?: number | null
  clientMembershipId?: number | null
  promoCode?: string | null
  useCredit?: boolean | null
  randomCoach?: boolean | null
  /** "VISA" | "CASH" — decides what a coach cancellation refunds. Package,
   *  membership and credit are inferred server-side from the fields above. */
  paymentMethod?: 'VISA' | 'CASH'
}

export interface AttachCalendarEventRequest {
  googleCalendarEventId: string
}

// ---------------------------------------------------------------------
// payment domain
// ---------------------------------------------------------------------
export type PaymentStatus = 'PENDING' | 'COMPLETED' | 'FAILED' | 'REFUNDED'

export interface PaymentResponse {
  id: number
  bookingId: number
  amount: number
  gymPayoutAmount: number | null
  coachPayoutAmount: number
  status: PaymentStatus
}

export interface InitiatePaymentRequest {
  bookingId: number
  paymobTransactionId: string
  promoCode?: string | null
}

// ---------------------------------------------------------------------
// promo code domain
// ---------------------------------------------------------------------
export type DiscountType = 'PERCENTAGE' | 'FIXED_AMOUNT'
export type PromoScope = 'PLATFORM' | 'COACH' | 'GYM'

export interface CreatePromoCodeRequest {
  code: string
  discountType: DiscountType
  discountValue: number
  scope: PromoScope
  coachProfileId?: number | null
  gymId?: number | null
  expiresAt?: string | null
}

export interface PromoCodeResponse {
  id: number
  code: string
  discountType: DiscountType
  discountValue: number
  scope: PromoScope
  coachProfileId: number | null
  coachName: string | null
  gymId: number | null
  gymName: string | null
  expiresAt: string | null
  isActive: boolean
  createdAt: string
}

export interface ValidatePromoCodeRequest {
  code: string
  coachProfileId?: number | null
  gymId?: number | null
  amount: number
  clientProfileId?: number | null
}

export interface PromoCodeValidationResponse {
  valid: boolean
  discountAmount: number | null
  finalAmount: number | null
  message: string
}

export interface PromoUsageStatsResponse {
  promoCodeId: number
  code: string
  redemptionCount: number
  totalDiscountGiven: number
}

// ---------------------------------------------------------------------
// referral domain
// ---------------------------------------------------------------------
export interface PersonalPromoCodeResponse {
  id: number
  code: string
  discountType: DiscountType
  discountValue: number
  expiresAt: string | null
  redeemed: boolean
}

export interface ReferralSummaryResponse {
  referralCode: string
  loyaltyPoints: number
  promoCodes: PersonalPromoCodeResponse[]
}

// ---------------------------------------------------------------------
// loyalty domain
// ---------------------------------------------------------------------
export type LoyaltyPerkScope = 'PLATFORM' | 'COACH' | 'GYM'

export interface CreateLoyaltyPerkRequest {
  name: string
  description: string | null
  pointCost: number
  redemptionLimit: number | null
  scope: LoyaltyPerkScope
  coachProfileId?: number | null
  gymId?: number | null
}

export interface LoyaltyPerkResponse {
  id: number
  name: string
  description: string | null
  pointCost: number
  redemptionLimit: number | null
  scope: LoyaltyPerkScope
  coachProfileId: number | null
  coachName: string | null
  gymId: number | null
  gymName: string | null
  isActive: boolean
  redemptionCount: number
  createdAt: string
}

export interface LoyaltyPerkRedemptionResponse {
  id: number
  perkId: number
  perkName: string
  pointsSpent: number
  redeemedAt: string
}

export interface RedeemerResponse {
  clientProfileId: number
  clientFullName: string
  redeemedAt: string
}

export interface PerkAnalyticsResponse {
  perkId: number
  perkName: string
  pointCost: number
  redemptionLimit: number | null
  redemptionCount: number
  redeemers: RedeemerResponse[]
}

// ---------------------------------------------------------------------
// workout domain
// ---------------------------------------------------------------------
export interface ExerciseItem {
  name: string
  sets: number | null
  reps: number | null
  restSeconds: number | null
  notes: string | null
  orderIndex: number
}

export interface WorkoutPlanResponse {
  id: number
  bookingId: number
  name: string
  notes: string | null
  exercises: ExerciseItem[]
}

export interface CreateWorkoutPlanRequest {
  name: string
  notes: string | null
  exercises: ExerciseItem[]
}

export interface TemplateResponse {
  id: number
  name: string
  exercises: ExerciseItem[]
}

export interface CreateTemplateRequest {
  name: string
  exercises: ExerciseItem[]
}

export interface ApplyTemplateRequest {
  templateId: number
}

// US-56 — client's own log of what they actually did in a session.
export interface LoggedExerciseItem {
  name: string
  sets: number | null
  reps: number | null
  weight: number | null
  notes: string | null
  orderIndex: number
}

export interface SubmitWorkoutLogRequest {
  exercises: LoggedExerciseItem[]
}

export interface WorkoutLogResponse {
  id: number
  bookingId: number
  exercises: LoggedExerciseItem[]
  createdAt: string
  updatedAt: string | null
}

// ---------------------------------------------------------------------
// schedule domain
// ---------------------------------------------------------------------
export interface ClassScheduleResponse {
  id: number
  className: string
  classDate: string
  startTime: string
  endTime: string
  totalSlots: number
  availableSlots: number
  priceEgp: number | null        // ← added: set by gym when scheduling
  coachProfileId: number | null
  coachFullName: string | null
  isActive: boolean | null       // US-62a — false once the gym deactivates it
  /** US-57d — null when no coach is assigned; rejecting clears it back to null. */
  coachAssignmentStatus: 'PENDING' | 'ACCEPTED' | null
  gymName: string | null
  /** Null only for a class whose gym row is missing — a browse card needs it
   *  to link anywhere. */
  gymId: number | null
}

export interface CreateClassScheduleRequest {
  className: string
  classDate: string
  startTime: string
  endTime: string
  totalSlots: number
  coachProfileId: number | null
  priceEgp?: number              // ← added: optional, defaults to 0
}

export interface RegisterForClassRequest {
  clientProfileId: number
  promoCode?: string | null
  /** Omitted defaults to VISA server-side. */
  paymentMethod?: 'VISA' | 'CASH' | null
  /** Covers the place with a class-including membership instead of paying.
   *  Overrides paymentMethod when set. */
  clientMembershipId?: number | null
}

// ---------------------------------------------------------------------
// health domain
// ---------------------------------------------------------------------
export type ActivityLevel =
  | 'SEDENTARY'
  | 'LIGHTLY_ACTIVE'
  | 'MODERATELY_ACTIVE'
  | 'VERY_ACTIVE'
  | 'EXTRA_ACTIVE'

export type NoteType = 'INJURY' | 'MEDICAL'

export interface LogHealthMetricRequest {
  weightKg: number
  heightCm: number
  fitnessGoal: string | null
  activityLevel: ActivityLevel | null
  medicalInfo: string | null
}

export interface HealthMetricResponse {
  id: number
  weightKg: number
  heightCm: number
  bmr: number
  fitnessGoal: string | null
  activityLevel: ActivityLevel | null
  medicalInfo: string | null
  recordedAt: string
}

export interface AddHealthNoteRequest {
  noteType: NoteType
  description: string
  pdfAttachment?: string
}

export interface HealthNoteResponse {
  id: number
  noteType: NoteType
  description: string
  pdfAttachment: string | null
  pdfStatus: string | null
  pdfRejection: string | null
  recordedAt: string
}

// US-57b — coach's note on a client's specific health metric entry, only
// allowed for a client who currently holds an active package with them.
export interface AddHealthMetricAnnotationRequest {
  coachProfileId: number
  text: string
}

export interface HealthMetricAnnotationResponse {
  id: number
  healthMetricId: number
  coachProfileId: number
  coachFullName: string
  text: string
  createdAt: string
}

// ---------------------------------------------------------------------
// admin domain
// ---------------------------------------------------------------------
export interface RejectRequest {
  reason: string
}

export interface SetGymRevenueShareRequest {
  percentage: number
}

export interface RaiseDisputeRequest {
  bookingId: number
  raisedByUserId: number
  reason: string
}

export interface ResolveDisputeRequest {
  resolutionNotes: string
  refundIssued: boolean
}

export type DisputeStatus = 'OPEN' | 'RESOLVED' | 'REJECTED'

export interface DisputeResponse {
  id: number
  /** Exactly one of these four is set — it is also what says which kind of
   *  dispute this is. A session or package dispute is against a coach; a class
   *  or membership one is against a gym. */
  bookingId: number | null
  classRegistrationId: number | null
  clientPackageId: number | null
  clientMembershipId: number | null
  reason: string
  status: DisputeStatus
  resolutionNotes: string | null
  refundIssued: boolean
  redeemed: boolean
  resolvedAt: string | null
  coachName: string | null
  clientName: string | null
  gymName: string | null
}

// ---------------------------------------------------------------------
// rating domain
// ---------------------------------------------------------------------
export interface SubmitCoachRatingRequest {
  clientProfileId: number
  stars: number
  reviewText: string | null
}

export interface SubmitGymRatingRequest {
  clientProfileId: number
  stars: number
  reviewText: string | null
}

/** Stars are always allowed; only the written review is one-per-target. */
export interface ReviewEligibilityResponse {
  canReviewCoach: boolean
  canReviewGym: boolean
}

export interface CoachRatingResponse {
  id: number
  /** Set for a 1:1 session rating; null when the rating came from a gym class. */
  bookingId: number | null
  /** Set for a gym-class rating; null when the rating came from a booking. */
  classRegistrationId: number | null
  clientProfileId: number
  clientFullName: string
  coachProfileId: number
  stars: number
  reviewText: string | null
  createdAt: string
}

export interface GymRatingResponse {
  id: number
  /** Set for a class rating; null when the rating came from a membership. */
  classRegistrationId: number | null
  /** Set for a membership rating; null when it came from a class. */
  clientMembershipId: number | null
  clientProfileId: number
  clientFullName: string
  gymId: number
  stars: number
  reviewText: string | null
  createdAt: string
}

/**
 * Everything this client has already rated, keyed by the thing rated, so a
 * completed card can show the stars back read-only instead of offering the
 * input again. The popup's localStorage "rated" set can't stand in for this:
 * it's per-device, holds no star value, and counts a skip as an answer.
 */
export interface MyRatingsResponse {
  /** bookingId -> stars */
  sessionStars: Record<number, number>
  /** classRegistrationId -> stars */
  classStars: Record<number, number>
  /** clientPackageId -> stars */
  packageStars: Record<number, number>
  /** clientMembershipId -> stars */
  membershipStars: Record<number, number>
  /**
   * Coaches and gyms this client has already spent their one written review
   * on, so a card can hide its review box rather than take prose the server
   * will drop. Stars are never capped — these say nothing about rating.
   *
   * They don't apply to package or membership reviews, which are uncapped.
   */
  reviewedCoachIds: number[]
  reviewedGymIds: number[]
}

export interface SubmitPackageRatingRequest {
  clientProfileId: number
  stars: number
  reviewText: string | null
}

export interface PackageRatingResponse {
  id: number
  clientPackageId: number
  clientProfileId: number
  clientFullName: string
  coachProfileId: number
  stars: number
  reviewText: string | null
  createdAt: string
}

// US-34 — admin's flagged-review moderation queue
export type ReviewType = 'COACH' | 'GYM' | 'PACKAGE'

export interface ModeratedReviewResponse {
  id: number
  reviewType: ReviewType
  targetName: string
  clientFullName: string
  stars: number
  reviewText: string | null
  createdAt: string
}

// ---------------------------------------------------------------------
// appeal domain (US-36)
// ---------------------------------------------------------------------
export interface SubmitAppealRequest {
  reason: string
}

export interface RespondAppealRequest {
  decision: 'APPROVED' | 'REJECTED'
  adminNotes: string | null
}

export interface AppealResponse {
  id: number
  userId: number
  userFullName: string
  userEmail: string
  reason: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  adminNotes: string | null
  submittedAt: string
  respondedAt: string | null
}

// ---------------------------------------------------------------------
// penalty domain
// ---------------------------------------------------------------------
export interface PenaltyBalanceResponse {
  balance: number
}

export type PenaltyPayerType = 'CLIENT' | 'COACH' | 'GYM'

export interface PenaltyChargeResponse {
  id: number
  bookingId: number | null
  classRegistrationId: number | null
  classScheduleId: number | null
  className: string | null
  coachName: string | null
  gymName: string | null
  payerType: PenaltyPayerType
  amount: number
  reversedAmount: number
  paid: boolean
  createdAt: string
  paidAt: string | null
}

export type PenaltyAppealStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface SubmitPenaltyAppealRequest {
  userId: number
  reason: string
  evidence: string | null
}

export interface RespondPenaltyAppealRequest {
  decision: 'APPROVED' | 'REJECTED'
  adminNotes: string | null
  reversalAmount: number | null
}

export interface PenaltyAppealResponse {
  id: number
  penaltyChargeId: number
  chargeAmount: number
  chargeReversedAmount: number
  payerType: PenaltyPayerType
  className: string | null
  bookingId: number | null
  submittedByUserId: number
  submittedByName: string
  reason: string
  evidence: string | null
  status: PenaltyAppealStatus
  adminNotes: string | null
  reversedAmount: number | null
  submittedAt: string
  respondedAt: string | null
}

export interface CoachCancellationStatusResponse {
  creditBalance: number
  cancellationStrikes: number
  flaggedForReview: boolean
}

export interface FlaggedCoachResponse {
  coachProfileId: number
  fullName: string
  cancellationStrikes: number
  creditBalance: number
}

// ---------------------------------------------------------------------
// package domain
// ---------------------------------------------------------------------
export type PackageType = 'SESSION_COUNT' | 'TIME_BASED'

export interface CreateCoachPackageRequest {
  name: string
  packageType: PackageType
  sessionCount: number | null
  durationDays: number | null
  price: number
  isOnline: boolean
}

export interface CoachPackageResponse {
  id: number
  coachProfileId: number
  name: string
  packageType: PackageType
  sessionCount: number | null
  durationDays: number | null
  price: number
  isOnline: boolean
  isActive: boolean
}

export interface PurchasePackageRequest {
  clientProfileId: number
  coachPackageId: number
  promoCode?: string | null
  randomCoach?: boolean | null
  /** Defaults to VISA server-side when omitted. */
  paymentMethod?: 'VISA' | 'CASH'
}

export interface ClientPackageResponse {
  id: number
  coachPackageId: number
  packageName: string
  packageType: PackageType
  coachProfileId: number
  coachName: string
  sessionsRemaining: number | null
  expiresAt: string | null
  purchasedAt: string
  pricePaid: number
  isOnline: boolean
  coachAssignmentPending: boolean
  paymentMethod: 'VISA' | 'CASH' | null
  /** Cash purchases start PENDING until the coach/gym confirms they were paid. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED'
  clientProfileId: number
  clientName: string
}

export interface AssignPackageCoachRequest {
  coachPackageId: number
}

export interface CoachPackageClientResponse {
  id: number
  clientProfileId: number
  clientFullName: string
  coachPackageId: number
  packageName: string
  packageType: PackageType
  sessionsRemaining: number | null
  expiresAt: string | null
  purchasedAt: string
}

export interface PackageCancellationDecisionResponse {
  id: number
  bookingId: number
  clientPackageId: number
  clientName: string
  decision: 'RETURN' | 'CONSUME' | null
  createdAt: string
}

// ---------------------------------------------------------------------
// membership domain
// ---------------------------------------------------------------------
/** A membership is gym-wide — it is never bound to a single coach. */
export interface CreateMembershipTierRequest {
  name: string
  price: number
  durationDays: number
  description: string | null
  /** Whether the tier also covers the gym's classes. */
  includesClasses?: boolean
}

export interface MembershipTierResponse {
  id: number
  gymId: number
  name: string
  price: number
  durationDays: number
  description: string | null
  isActive: boolean
  includesClasses: boolean
}

export interface PurchaseMembershipRequest {
  clientProfileId: number
  membershipTierId: number
  promoCode?: string | null
  /** Defaults to VISA server-side when omitted. */
  paymentMethod?: 'VISA' | 'CASH'
}

export interface ClientMembershipResponse {
  id: number
  membershipTierId: number
  tierName: string
  gymId: number
  gymName: string
  startsAt: string
  expiresAt: string
  pricePaid: number
  purchasedAt: string
  paymentMethod: 'VISA' | 'CASH' | null
  /** Cash purchases start PENDING until the gym confirms they were paid. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED'
  /** Whether this membership also covers the gym's classes. */
  includesClasses: boolean
}

export interface GymMembershipPurchaseResponse {
  id: number
  clientProfileId: number
  clientFullName: string
  membershipTierId: number
  tierName: string
  startsAt: string
  expiresAt: string
  pricePaid: number
  purchasedAt: string
}

// ---------------------------------------------------------------------
// reporting domain (US-29a/29b/30a/30b/31/32a/32b)
// ---------------------------------------------------------------------
export type ReportPeriod = 'DAY' | 'WEEK' | 'MONTH' | 'YEAR' | 'ALL'

export interface TrendPoint {
  label: string
  amount: number
}

export interface CoachEarningsResponse {
  sessionEarnings: number
  packageEarnings: number
  totalEarnings: number
  sessionCount: number
  packageCount: number
  trend: TrendPoint[]
}

export interface CoachOperationalStatsResponse {
  totalBookings: number
  completedCount: number
  cancelledCount: number
  cancellationRatePercent: number
  clientRosterSize: number
  activeClientCount: number
}

export interface GymRevenueResponse {
  membershipRevenue: number
  classRevenue: number
  penaltyReceipts: number
  coachSessionRevenueShare: number
  totalRevenue: number
  trend: TrendPoint[]
}

export interface PopularClassResponse {
  className: string
  registrationCount: number
}

export interface GymAttendanceChurnResponse {
  classAttendanceRatePercent: number
  /** Registrants marked attended, for classes already held in the period. */
  classPlacesAttended: number
  /** Those plus the no-shows — the denominator behind the rate. */
  classPlacesBooked: number
  mostPopularClasses: PopularClassResponse[]
  /** Exact complements of each other (retention = 100 - churn). The gym screen
   *  shows neither: it shows the renewal counts they're derived from. */
  churnRatePercent: number
  retentionRatePercent: number
  membershipsExpiredInPeriod: number
  membershipsRenewedInPeriod: number
}

export interface AdminPlatformMetricsResponse {
  totalRevenue: number
  activeUserCount: number
  totalUserCount: number
  bookingVolume: number
  completedBookingVolume: number
  cancelledBookingVolume: number
}

export interface TopCoachResponse {
  coachProfileId: number
  fullName: string
  revenue: number
  averageRating: number | null
  ratingCount: number
}

export interface TopGymResponse {
  gymId: number
  businessName: string
  revenue: number
  averageRating: number | null
  ratingCount: number
}

export interface TopPerformersResponse {
  topCoachesByRevenue: TopCoachResponse[]
  topCoachesByRating: TopCoachResponse[]
  topGymsByRevenue: TopGymResponse[]
  topGymsByRating: TopGymResponse[]
}

// ---------------------------------------------------------------------
// 360 gym tour (US-28a/US-28b)
// ---------------------------------------------------------------------
export type TourDirection = 'FORWARD' | 'RIGHT' | 'BACK' | 'LEFT'

export interface GymAreaLinkResponse {
  id: number
  direction: TourDirection
  toAreaId: number
  toAreaName: string
}

export interface GymAreaResponse {
  id: number
  gymId: number
  areaName: string
  panoramaImage: string // data URL
  orderIndex: number
  links: GymAreaLinkResponse[]
}

export interface CreateGymAreaRequest {
  areaName: string
  panoramaImage: string
}

export interface CreateGymAreaLinkRequest {
  toAreaId: number
  direction: TourDirection
}
