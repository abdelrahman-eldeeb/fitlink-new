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
}

export interface ClientProfileResponse {
  id: number
  userId: number
  gender: string | null
  creditBalance: number
  previousCoachId: number | null
  previousCoachName: string | null
  previousTrainerOther: string | null
  trainsAtGymId: number | null
  trainsAtGymName: string | null
  trainsAtGymOther: string | null
}

/** Read-only client profile as seen by a coach/gym, looked up by clientProfileId. */
export interface ClientDetailResponse {
  id: number
  fullName: string
  gender: string | null
  dateOfBirth: string | null
  phoneNumber: string | null
  previousCoachName: string | null
  previousTrainerOther: string | null
  trainsAtGymName: string | null
  trainsAtGymOther: string | null
}

export interface CoachProfileResponse {
  id: number
  userId: number
  fullName: string
  bio: string | null
  experienceYears: number | null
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
  experienceYears: number | null
  experienceDescription: string | null
  certificationPdf: string | null
  isIndependent: boolean
  offersOnline: boolean
  city: string | null
  affiliatedGymId: number | null
  affiliatedGymName: string | null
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
  previousCoachId: number | null
  previousTrainerOther: string | null
  trainsAtGymId: number | null
  trainsAtGymOther: string | null
}

export interface UpdateCoachSpecialtiesRequest {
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
  autoAssignCoaches?: boolean | null
}

export type PositionStatus = 'OPEN' | 'CLOSED'
export type ApplicationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED'

export interface GymPositionResponse {
  id: number
  title: string
  gymId: number
  gymName: string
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
}

export interface CreateAvailabilitySlotRequest {
  slotDate: string
  startTime: string
  endTime: string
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
  bookingId: number | null
  classRegistrationId: number | null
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

export interface CoachRatingResponse {
  id: number
  bookingId: number
  clientProfileId: number
  clientFullName: string
  coachProfileId: number
  stars: number
  reviewText: string | null
  createdAt: string
}

export interface GymRatingResponse {
  id: number
  classRegistrationId: number
  clientProfileId: number
  clientFullName: string
  gymId: number
  stars: number
  reviewText: string | null
  createdAt: string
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

// ---------------------------------------------------------------------
// penalty domain
// ---------------------------------------------------------------------
export interface PenaltyBalanceResponse {
  balance: number
}

export interface PenaltyChargeResponse {
  id: number
  bookingId: number | null
  classRegistrationId: number | null
  coachName: string | null
  gymName: string | null
  amount: number
  paid: boolean
  createdAt: string
  paidAt: string | null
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
export interface CreateMembershipTierRequest {
  name: string
  price: number
  durationDays: number
  description: string | null
}

export interface MembershipTierResponse {
  id: number
  gymId: number
  name: string
  price: number
  durationDays: number
  description: string | null
  isActive: boolean
}

export interface PurchaseMembershipRequest {
  clientProfileId: number
  membershipTierId: number
  promoCode?: string | null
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
