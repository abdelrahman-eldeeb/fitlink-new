import type { PackageDelivery } from '../lib/packageDelivery'

export type { PackageDelivery }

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
  /** phase_cc — key of the FitLink avatar the client picked (components/FitAvatar). */
  avatarKey?: string | null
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
  /** GET /api/clients/{id} only: the caller may read but not write — a coach
   *  whose tie is a class they teach (until it ends), or a prospect. Null on
   *  directory rows. */
  readOnly?: boolean | null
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
  /** The coach's gym is suspended, so their in-person slots and packages can't
   *  be booked or bought; online still can (owner decision 2026-09-19). */
  inPersonPaused?: boolean
  /** Registered location — fixed, set only by the provider's own pin.
   *  Omitted (API drops nulls) until one is set. */
  latitude?: number | null
  longitude?: number | null
  /** Km from the position the client searched from — only on discovery
   *  results that were sent one. */
  distanceKm?: number | null
  /** latitude/longitude are the employing gym's, not the coach's own pin. */
  locationFromGym?: boolean
  /** Cheapest one-to-one price the client can buy (lower of in-person and
   *  online). Only on the recommended list; omitted when nothing is priced. */
  startingPriceEgp?: number | null
  /** Has an open slot later today. Only on the recommended list. */
  availableToday?: boolean | null
  /** When the coach signed up — Explore's "New coaches" order. */
  joinedAt?: string | null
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
  /** Set instead of a password when signing up through Google. The
   *  backend re-verifies this token and links the identity. */
  googleIdToken?: string | null
  password: string | null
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
  /** See RegisterClientRequest.googleIdToken. */
  googleIdToken?: string | null
  password: string | null
  email: string
  fullName: string
  phoneNumber: string | null
  profileImageUrl: string | null
  dateOfBirth: string
  gender: string
  bio: string | null
  /** Required: at least one entry. experienceYears is derived from these. */
  trainingHistory: TrainingHistoryEntry[]
  /** Required at signup. */
  certificationPdf: string
  /** Optional. Reviewed separately from the training one and never blocks the
   *  coach's own approval; once admin clears it, diet plans unlock. Can also be
   *  uploaded later from the profile. */
  nutritionCertificationPdf?: string | null
  isIndependent: boolean
  offersOnline: boolean
  city: string | null
  affiliatedGymId: number | null
  affiliatedGymName: string | null
  /** Required at signup — at least one. Search, recommendations and fitness-goal
   *  matching all rank on these, so a coach with none can't be found. */
  specialtyIds: number[]
  /** Optional sign-up pin — where the coach trains. Both or neither. */
  latitude?: number | null
  longitude?: number | null
  /** Required: the Egyptian national ID, 14 digits. Stored encrypted; read
   *  back only by admin (adminApi.coachNationalId). */
  nationalId: string
}

/** Verified profile fields echoed back on REGISTRATION_REQUIRED, only to
 *  prefill the signup form. These came from Google via our backend, not
 *  from anything this app asserted. */
export interface GoogleProfile {
  email: string
  fullName: string | null
  pictureUrl: string | null
}

export type GoogleSignInOutcome =
  /** Verified and already linked - the user is signed in. */
  | 'SUCCESS'
  /** An account already uses this email but has no Google identity
   *  linked. Requires the account password before linking; the backend
   *  will not merge silently. */
  | 'LINK_REQUIRED'
  /** Token is good but nobody holds this identity or email - continue to
   *  registration, which re-verifies the same token. */
  | 'REGISTRATION_REQUIRED'

export interface GoogleSignInResponse {
  outcome: GoogleSignInOutcome
  /** Present only on SUCCESS. */
  user?: UserResponse
  /** Present only on REGISTRATION_REQUIRED. */
  profile?: GoogleProfile
  /** Present only on LINK_REQUIRED. */
  email?: string
}

export interface LinkGoogleRequest {
  idToken: string
  password: string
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
  /** phase_cc — omit to leave the avatar as it is. */
  avatarKey?: string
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
/** GET /api/gyms/directory — approved gyms, just enough to pick one. Public,
 *  because coach sign-up calls it before any account exists, which is exactly
 *  why it is not GymResponse: that carries approval and rejection fields. */
export interface GymDirectoryEntry {
  id: number
  businessName: string
  city: string | null
  /** The gym's pin, null until it sets one. A coach who picks this gym at
   *  sign-up is found here (derived server-side, not copied). */
  latitude: number | null
  longitude: number | null
}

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
  /** Registered location — fixed, set only by the provider's own pin.
   *  Omitted (API drops nulls) until one is set. */
  latitude?: number | null
  longitude?: number | null
  /** Km from the position the client searched from — only on discovery
   *  results that were sent one. */
  distanceKm?: number | null
  /** Cheapest gym-wide membership as a monthly price. Only on gym search;
   *  omitted when the gym sells no active gym-wide tier. */
  startingMonthlyPriceEgp?: number | null
}

export interface RegisterGymRequest {
  /** See RegisterClientRequest.googleIdToken. */
  googleIdToken?: string | null
  password: string | null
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

/** The client's position, sent as search input on discovery calls. Never
 *  stored; see lib/location.ts for where it comes from. */
export interface NearbyParams {
  latitude: number
  longitude: number
  radiusKm?: number | null
  /** 'distance' = nearest first. Without it the endpoint's own order stands. */
  sort?: 'distance' | null
}

/** A provider setting its own fixed location. Both null clears it. */
export interface LocationRequest {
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
export type BookingStatus = 'CONFIRMED' | 'CANCELLED' | 'COMPLETED' | 'NO_SHOW'

/** Where a booking is in its life, worked out by the server — never by the
 *  device clock. UPCOMING until the start time, ACTIVE from it, ATTENDED once
 *  the QR is scanned (a scan before the start skips ACTIVE), COMPLETED only
 *  when the coach marks it. CANCELLED and NO_SHOW reach the admin only. */
export type BookingLifecycleStatus =
  'UPCOMING' | 'ACTIVE' | 'ATTENDED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW'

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

/** Who a booking or class place is for (phase_bq). EXTERNAL: someone the coach
 *  or gym booked directly, outside FitLink — a name and a phone holding one
 *  place, with no account, payment, QR code or FitLink privileges. */
export type BookingSource = 'FITLINK' | 'EXTERNAL'

export interface BookingResponse {
  id: number
  /** Null for an EXTERNAL booking: there is no FitLink client behind it. */
  clientProfileId: number | null
  /** The FitLink client's name, or the name the coach typed. */
  clientFullName: string
  coachProfileId: number
  sessionType: SessionType
  status: BookingStatus
  scheduledStart: string
  scheduledEnd: string
  price: number
  googleCalendarEventId: string | null
  completedBy: 'COACH' | 'ADMIN' | 'SYSTEM' | null
  clientPackageId: number | null
  coachAssignmentPending: boolean
  clientMembershipId: number | null
  /** Slot this booking sits in — lets a coach jump from a slot to its bookings. */
  availabilitySlotId: number | null
  /** Unconfirmed payments can't be rated. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'NOT_APPLICABLE' | null
  /** Authoritative in-person/online flag, from the slot. */
  deliveryMode: 'IN_PERSON' | 'ONLINE' | null
  /** The coach's gym, when they have one. An in-person session with an
   *  affiliated coach happens on that gym's floor. Null if independent. */
  coachGymId: number | null
  coachGymName: string | null
  /** The client's phone — sent only to this booking's coach and the coach's
   *  gym, and only while it is CONFIRMED or COMPLETED. Null once cancelled. */
  clientPhoneNumber?: string | null
  /** Whether the caller's link to this client's profile will open. An
   *  upcoming booking alone does not open it; a completed one does. */
  clientProfileReachable?: boolean | null
  /** The coach's name, on the booking itself — so a client's history still
   *  names a coach whose profile is no longer on FitLink. */
  coachFullName?: string | null
  /** The server's lifecycle status — split Upcoming / Completed on this. */
  lifecycleStatus: BookingLifecycleStatus
  /** When the QR was scanned; null until then. */
  attendedAt?: string | null
  completedAt?: string | null
  /** FITLINK, or EXTERNAL: booked by the coach outside FitLink. */
  bookingSource?: BookingSource
  clientType?: BookingSource
  /** The coach's uploaded photo, for the client's "Next session" card; null
   *  when the coach has none. */
  coachPhotoUrl?: string | null
  /** The coach's specialty names, sorted. */
  coachSpecialtyNames?: string[]
}

/** An external booking's client: a name and an Egyptian mobile number — all
 *  a coach or gym enters (phase_bq). */
export interface ExternalClientRequest {
  clientName: string
  clientPhone: string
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
  randomCoach?: boolean | null
  /** "VISA" | "TOKENS" — how the session is paid, and so where a refund goes.
   *  Package and membership are inferred server-side from the fields above. */
  paymentMethod?: PayMethod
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

// ---------------------------------------------------------------------
// promo code domain
// ---------------------------------------------------------------------
export type DiscountType = 'PERCENTAGE' | 'FIXED_AMOUNT'
/** Who a code is for. CLIENT_LIST = only the listed clients (phase_ay).
 *  CLIENT = one client's own referral code: minted by the referral flow,
 *  shown in the admin list, never chosen in the create form. */
export type PromoScope = 'PLATFORM' | 'CLIENT_LIST' | 'COACH' | 'GYM' | 'CLIENT'

export interface CreatePromoCodeRequest {
  code: string
  discountType: DiscountType
  discountValue: number
  scope: PromoScope
  coachProfileId?: number | null
  gymId?: number | null
  expiresAt?: string | null
  /** How many times one client may use the code, at least 1. Omitted = 1. */
  maxPerClient?: number | null
  /** true = no per-client limit; then maxPerClient must be left out. */
  unlimitedPerClient?: boolean
  /** The clients a CLIENT_LIST code is for; required there, refused elsewhere. */
  clientProfileIds?: number[]
}

/** Exactly one of the two: a number, or unlimitedPerClient: true. */
export interface UpdateMaxPerClientRequest {
  maxPerClient?: number | null
  unlimitedPerClient?: boolean
}

/** One row of the admin's audience picker. `detail` is an email, or a gym's city. */
export interface PromoAudienceOption {
  id: number
  name: string
  detail: string | null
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
  /** Uses allowed per client. Null or absent = no limit. */
  maxPerClient?: number | null
  /** CLIENT_LIST: the listed clients, ids and names in the same order. */
  clientProfileIds?: number[]
  clientNames?: string[]
  /** CLIENT: whose referral code it is. */
  ownerClientName?: string | null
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
  /** A stable code to translate instead of showing `message` (English only).
   *  'PER_CLIENT_LIMIT' = this client has no uses of the code left;
   *  'NOT_FOR_CLIENT' = the code is for other clients;
   *  'WRONG_COACH' / 'WRONG_GYM' = the code is for a coach / gym this purchase is not. */
  reason?: 'PER_CLIENT_LIMIT' | 'NOT_FOR_CLIENT' | 'WRONG_COACH' | 'WRONG_GYM' | 'OUTSTANDING_DEBT' | 'CLIENT_SUSPENDED' | null
}

export interface PromoUsageStatsResponse {
  promoCodeId: number
  code: string
  /** Uses still spent — a use a cancellation gave back is not counted. */
  redemptionCount: number
  totalDiscountGiven: number
  usesReturned: number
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
  /** The signed-in client has already attended this class — it is shown as
   *  attended and not offered again (the server refuses it too). Always false
   *  for anyone but a client. */
  attendedByMe?: boolean
  /** Its coach was suspended and the gym has not assigned another yet. Only the
   *  gym (and admin) ever see one — it is hidden from clients until then. */
  needsNewCoach?: boolean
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
  paymentMethod?: PayMethod | null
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
  reason: string
}

export interface ResolveDisputeRequest {
  resolutionNotes: string
  refundIssued: boolean
  /** How much of what the client paid to give back, 0 < p <= 100. Omitted
   *  means the whole thing — a partly-valid complaint can be settled at 40%
   *  instead of all or nothing. Ignored when refundIssued is false. */
  refundPercentage?: number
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
  /** What the client actually handed over — the completed payment behind the
   *  disputed thing, not its list price. Null on the routes that read disputes
   *  straight from the repository (the client's own "my reports" list). */
  amountPaid: number | null
  /** Both null until an admin grants a refund, and on disputes resolved before
   *  partial refunds existed — those meant the whole amount. */
  refundPercentage: number | null
  refundAmount: number | null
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

/** A suspension appeal as the account that sent it sees it (owner decision
 *  2026-09-20). CLOSED: the suspension ended some other way while it was open. */
export type AppealStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CLOSED'

export interface AppealResponse {
  id: number
  /** What the account wrote. */
  text: string
  /** What it was appealing against, as recorded when it was sent. */
  suspensionReason: string | null
  status: AppealStatus
  /** The admin's reply. */
  adminNotes: string | null
  submittedAt: string
  respondedAt: string | null
}

/** A row of admin's suspension-appeal queue: the appeal, the account's
 *  suspension as it stands, and its earlier appeals (newest first). */
export interface AdminAppealResponse {
  id: number
  userId: number
  userFullName: string
  userEmail: string
  role: UserRole
  text: string
  suspensionReason: string | null
  suspendedAt: string | null
  suspendedUntil: string | null
  autoSuspended: boolean
  status: AppealStatus
  submittedAt: string
  history: AppealResponse[]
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
  /** BOTH is independent coaches only — the server refuses it otherwise. */
  deliveryMode: PackageDelivery
  /** @deprecated Superseded by deliveryMode, which the server reads first.
   *  Kept because it is still accepted, and it cannot express BOTH. */
  isOnline?: boolean
  /** Needs an approved nutrition certification; the server rejects it otherwise. */
  includesDietPlan?: boolean
}

export interface CoachPackageResponse {
  id: number
  coachProfileId: number
  name: string
  packageType: PackageType
  sessionCount: number | null
  durationDays: number | null
  price: number
  deliveryMode: PackageDelivery
  /** @deprecated Legacy: true only for ONLINE. A BOTH package reports false,
   *  so read deliveryMode. */
  isOnline: boolean
  isActive: boolean
  includesDietPlan: boolean
}

export interface PurchasePackageRequest {
  clientProfileId: number
  coachPackageId: number
  promoCode?: string | null
  randomCoach?: boolean | null
  /** Defaults to VISA server-side when omitted. */
  paymentMethod?: PayMethod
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
  deliveryMode: PackageDelivery
  /** @deprecated See CoachPackage.isOnline. */
  isOnline: boolean
  coachAssignmentPending: boolean
  /** 'CASH' only on purchases made before cash was removed. */
  paymentMethod: PayMethod | 'CASH' | null
  /** CONFIRMED for every new purchase; PENDING / REJECTED only on historical cash ones. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED'
  clientProfileId: number
  clientName: string
  /** Whether this purchase lets the client ask their coach for diet plans. */
  includesDietPlan: boolean
  /** Session-count only (null when time-based). sessionsRemaining above is
   *  "left to book" = sessionsLeft − sessionsReserved; a session is used when
   *  a scanned session is completed (phase_bs). */
  sessionsPurchased?: number | null
  sessionsUsed?: number | null
  sessionsReserved?: number | null
  sessionsLeft?: number | null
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
  /** What it started with — null on a time-based package. Paired with
   *  sessionsRemaining it gives how much of the bundle is spent. */
  sessionCount: number | null
  sessionsRemaining: number | null
  expiresAt: string | null
  purchasedAt: string
  /** Whether the coach's link to this client's profile will open. */
  clientProfileReachable?: boolean | null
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
  paymentMethod?: PayMethod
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
  /** 'CASH' only on purchases made before cash was removed. */
  paymentMethod: PayMethod | 'CASH' | null
  /** CONFIRMED for every new purchase; PENDING / REJECTED only on historical cash ones. */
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
  /** Whether the gym's link to this client's profile will open — not for a
   *  rejected cash sale or a membership refunded in full. */
  clientProfileReachable?: boolean | null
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
  /** The coach's agreed share of the gym classes they were staffed onto.
   *  Zero for an independent coach, who runs none. */
  classEarnings: number
  totalEarnings: number
  sessionCount: number
  packageCount: number
  classCount: number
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
  coachRevenueShare: number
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
// 360° gym tour (phase_cb). Angles are radians: yaw in [0, 2π) clockwise
// from the panorama's centre, pitch in [-π/2, π/2] (0 = horizon).

export type TourStatus = 'DRAFT' | 'PUBLISHED'

export interface TourLinkResponse {
  id: number
  toAreaId: number
  toAreaName: string
  yaw: number
  pitch: number
  label?: string | null
}

export interface TourAreaResponse {
  id: number
  areaName: string
  panoramaUrl: string
  thumbnailUrl?: string | null
  initialYaw: number
  initialPitch: number
  orderIndex: number
  links: TourLinkResponse[]
}

export interface GymTourResponse {
  /** null for a gym with no tour yet (admin's editor only). */
  id?: number | null
  gymId: number
  status: TourStatus
  startAreaId?: number | null
  publishedAt?: string | null
  areas: TourAreaResponse[]
}

export interface CreateTourAreaRequest {
  areaName: string
  panoramaImage: string
  thumbnailImage?: string
}

/** Every field optional; omitted fields stay as they are. */
export interface UpdateTourAreaRequest {
  areaName?: string
  panoramaImage?: string
  thumbnailImage?: string
  initialYaw?: number
  initialPitch?: number
}

export interface SaveTourLinkRequest {
  toAreaId: number
  yaw: number
  pitch: number
  label?: string
  /** New arrows only: also draw the way back in the destination, behind the
   *  visitor, unless it already leads back here. */
  withReturn?: boolean
}

// ---------------------------------------------------------------------
// nutrition / diet plans
// ---------------------------------------------------------------------

/** Which of the three lists a day sits in. Derived server-side from the day's
 *  date and whether it was marked complete — never sent up by the client. */
export type DietPlanBucket = 'UPCOMING' | 'COMPLETED' | 'UNUSED'

/** COACH once a nutrition-certified coach has written the day; CLIENT when the
 *  client logged their own food. A day is one or the other, never both. */
export type DietPlanSource = 'COACH' | 'CLIENT'

export type MealType = 'BREAKFAST' | 'LUNCH' | 'DINNER' | 'SNACK'

export type PortionUnit =
  'GRAM' | 'ML' | 'PIECE' | 'SERVING' | 'CUP' | 'TBSP' | 'TSP' | 'OZ'

export type DietPlanRequestStatus = 'PENDING' | 'FULFILLED' | 'DECLINED'

export interface DietFoodItem {
  mealType: MealType
  name: string
  brand: string | null
  portionAmount: number | null
  portionUnit: PortionUnit | null
  calories: number | null
  proteinGrams: number | null
  carbsGrams: number | null
  fatGrams: number | null
  notes: string | null
  orderIndex: number
}

export interface DietPlanResponse {
  id: number
  clientProfileId: number
  clientName: string
  coachProfileId: number | null
  coachName: string | null
  planDate: string          // ISO date, no time — a plan covers a whole day
  source: DietPlanSource
  bucket: DietPlanBucket
  title: string
  notes: string | null
  completedAt: string | null
  foodItems: DietFoodItem[]
  /** The server's own answer to "can this still be edited", so the screen
   *  doesn't re-derive a rule that lives in the service layer. */
  editable: boolean
  createdAt: string
  updatedAt: string | null
}

export interface DietPlanRequestResponse {
  id: number
  clientProfileId: number
  clientName: string
  coachProfileId: number
  coachName: string
  clientPackageId: number
  packageName: string
  planDate: string
  status: DietPlanRequestStatus
  note: string | null
  declineReason: string | null
  createdAt: string
  respondedAt: string | null
}

/** Everything one chosen day holds — the date-first flow reads this once
 *  instead of stitching together plans, requests and package eligibility. */
export interface DietDayResponse {
  planDate: string
  plan: DietPlanResponse | null
  pendingRequest: DietPlanRequestResponse | null
  eligibleClientPackageId: number | null
  eligibleCoachName: string | null
  eligibleCoachProfileId: number | null
  /** Why asking a coach isn't on offer for this day. Null when it is. */
  requestBlockedReason: string | null
  /** The same as a code to translate (DietPackageEligibility.Blocked); the
   *  reason above is its English fallback. */
  requestBlockedCode: string | null
}

export interface SaveOwnDietPlanRequest {
  title: string | null
  notes: string | null
  foodItems: DietFoodItem[]
}

export interface SaveCoachDietPlanRequest {
  clientProfileId: number
  planDate: string
  title: string | null
  notes: string | null
  foodItems: DietFoodItem[]
}

export interface CreateDietPlanRequestRequest {
  planDate: string
  note: string | null
  /** Which purchase to draw on. The diet screen leaves it out and lets the
   *  server pick; the packages screen sends the card that was tapped, because
   *  a client with diet packages from two coaches means the one they're
   *  looking at. */
  clientPackageId?: number | null
}

/** A coach's reusable day of food — no client, no date. Loaded into the plan
 *  editor as a starting point rather than applied whole, so the coach can
 *  adjust it for the client in front of them before sending. */
export interface DietTemplateResponse {
  id: number
  name: string
  notes: string | null
  foodItems: DietFoodItem[]
  createdAt: string
}

export interface CreateDietTemplateRequest {
  name: string
  notes: string | null
  foodItems: DietFoodItem[]
}

/** Whether a coach may sell and write diet plans, and if not, why not. */
export interface NutritionEligibilityResponse {
  canApplyDietPlans: boolean
  pendingReview: boolean
  rejectionReason: string | null
  neverSubmitted: boolean
}

// ---------------------------------------------------------------------
// nutrition / grocery lists
// ---------------------------------------------------------------------
// The shopping half of the same arrangement, so it reuses DietPlanBucket,
// DietPlanSource, DietPlanRequestStatus and PortionUnit rather than declaring
// four identical unions under new names.

export type GroceryCategory =
  'PRODUCE' | 'DAIRY' | 'PROTEIN' | 'BAKERY' | 'GRAINS'
  | 'PANTRY' | 'FROZEN' | 'BEVERAGES' | 'SUPPLEMENTS' | 'OTHER'

/** One thing to buy. Named for the wire rather than after the row it mirrors,
 *  matching the server's `ShoppingItem`. */
export interface ShoppingItem {
  /** Server-assigned, and the handle a tick is sent against. Null on rows the
   *  screen has just added — they have no server row yet. */
  id: number | null
  category: GroceryCategory
  name: string
  brand: string | null
  quantity: number | null
  unit: PortionUnit | null
  notes: string | null
  purchased: boolean
  orderIndex: number
}

export interface GroceryListResponse {
  id: number
  clientProfileId: number
  clientName: string
  coachProfileId: number | null
  coachName: string | null
  listDate: string          // ISO date, no time — a list covers a whole day
  source: DietPlanSource
  bucket: DietPlanBucket
  title: string
  notes: string | null
  completedAt: string | null
  items: ShoppingItem[]
  purchasedCount: number
  itemCount: number
  /** Whether the client may rewrite the list. False on a coach's list, and on
   *  any day that went by unshopped. */
  editable: boolean
  /** Whether items may still be ticked off — true on a coach's list too, which
   *  is the one thing the client may change about it. */
  tickable: boolean
  createdAt: string
  updatedAt: string | null
}

export interface GroceryListRequestResponse {
  id: number
  clientProfileId: number
  clientName: string
  coachProfileId: number
  coachName: string
  clientPackageId: number
  packageName: string
  listDate: string
  status: DietPlanRequestStatus
  note: string | null
  declineReason: string | null
  createdAt: string
  respondedAt: string | null
}

/** Everything one chosen day holds — the date-first flow reads this once
 *  instead of stitching together lists, requests and package eligibility. */
export interface GroceryDayResponse {
  listDate: string
  list: GroceryListResponse | null
  pendingRequest: GroceryListRequestResponse | null
  eligibleClientPackageId: number | null
  eligibleCoachName: string | null
  eligibleCoachProfileId: number | null
  /** Why asking a coach isn't on offer for this day. Null when it is. */
  requestBlockedReason: string | null
  /** The same as a code to translate (DietPackageEligibility.Blocked); the
   *  reason above is its English fallback. */
  requestBlockedCode: string | null
}

export interface SaveOwnGroceryListRequest {
  title: string | null
  notes: string | null
  items: ShoppingItem[]
}

export interface SaveCoachGroceryListRequest {
  clientProfileId: number
  listDate: string
  title: string | null
  notes: string | null
  items: ShoppingItem[]
}

export interface CreateGroceryListRequestRequest {
  listDate: string
  note: string | null
  /** Same as its diet counterpart — see CreateDietPlanRequestRequest. */
  clientPackageId?: number | null
}

/** A coach's reusable shopping list — no client, no date. Loaded into the list
 *  editor as a starting point rather than applied whole. */
export interface GroceryTemplateResponse {
  id: number
  name: string
  notes: string | null
  items: ShoppingItem[]
  createdAt: string
}

export interface CreateGroceryTemplateRequest {
  name: string
  notes: string | null
  items: ShoppingItem[]
}

// ---------------------------------------------------------------------
// workout plan requests
// ---------------------------------------------------------------------
// The third request. Keyed on a booked session rather than a day, and gated on
// the session being online rather than on a package — the client already paid
// for the session, however they paid.

export type WorkoutPlanRequestStatus = 'PENDING' | 'FULFILLED'

export interface WorkoutPlanRequestResponse {
  id: number
  bookingId: number
  clientProfileId: number
  clientName: string
  coachProfileId: number
  coachName: string
  status: WorkoutPlanRequestStatus
  note: string | null
  scheduledStart: string
  createdAt: string
  respondedAt: string | null
}

/** One of the client's online sessions as the picker sees it. The server
 *  decides eligibility so the button and the rule behind it can't drift. */
export interface RequestableSessionResponse {
  bookingId: number
  coachProfileId: number
  coachName: string
  scheduledStart: string
  sessionType: SessionType
  /** Null when the session can be asked about. */
  blockedReason: string | null
  hasPlan: boolean
  hasPendingRequest: boolean
}

export interface CreateWorkoutPlanRequestRequest {
  note: string | null
}

// ---------------------------------------------------------------------
// QR settlement credentials
// ---------------------------------------------------------------------

export type QrPurpose = 'SESSION' | 'CLASS' | 'PACKAGE' | 'MEMBERSHIP'

/** What a scan does, named for the effect rather than the payment method.
 *  RELEASE_HELD: money already collected (card or Tokens), held for admin to send.
 *  CONFIRM_CASH appears only on historical codes — cash was removed (phase_bu). */
export type QrSettlementMode = 'RELEASE_HELD' | 'CONFIRM_CASH'

/** The four refusals the brief specifies, plus rate limiting. Deliberately
 *  coarser than what the server knows — a revoked credential and one that never
 *  existed both come back INVALID. */
export type QrVerifyStatus =
  | 'VALID' | 'EXPIRED' | 'ALREADY_USED' | 'INVALID' | 'NOT_AUTHORIZED' | 'TOO_MANY_ATTEMPTS'
  /** The scanner's own account is suspended: only existing package (coach) or
   *  membership (gym) passes, or — with none left — nothing at all. */
  | 'SUSPENDED_PASSES_ONLY' | 'SCANNER_DISABLED'

/** The holder's own credential. Carries no token — `imageUrl` is the only way
 *  to see one, and it renders server-side. */
export interface MyQrResponse {
  publicId: string
  purpose: QrPurpose
  settlementMode: QrSettlementMode
  status: string
  expiresAt: string
  /** Drives the countdown and the auto-refresh. */
  secondsRemaining: number
  imageUrl: string
  subjectLabel: string
}

export interface QrVerifyResponse {
  status: QrVerifyStatus
  message: string
  /** Only on VALID, and only the minimum the scanner needs to act. */
  subjectName: string | null
  purpose: QrPurpose | null
  amountSettled: number | null
  pointsAwarded: string | null
  /** Server clock, VALID only. Absent from refusals (nulls are not sent). */
  redeemedAt?: string | null
}

export interface AdminQrResponse {
  publicId: string
  purpose: QrPurpose
  settlementMode: QrSettlementMode
  /** ACTIVE / EXPIRED / USED / REVOKED. EXPIRED is derived from the clock
   *  server-side, so it appears here without being a stored status. */
  status: string
  subjectName: string
  subjectLabel: string
  authorizedScannerName: string | null
  singleUse: boolean
  createdAt: string | null
  expiresAt: string
  usedAt: string | null
  usedByName: string | null
  revokedReason: string | null
  scanCount: number
  failedScanCount: number
}

export interface QrScanEventResponse {
  id: number
  outcome: string
  scannerName: string | null
  clientIp: string | null
  scannedAt: string | null
  suspicious: boolean
  suspicionReason: string | null
}

export interface QrDetailResponse {
  credential: AdminQrResponse
  scans: QrScanEventResponse[]
}

export interface QrStatsResponse {
  live: number
  used: number
  revoked: number
  scansLast24h: number
  suspiciousLast24h: number
  platformHeldBalance: number
}

/** Admin's My Credit — the escrow every card payment passes through. */
/** One row of admin's Send money queue — see QrPayoutService. */
export interface PayoutResponse {
  /** Which send endpoint `id` belongs to. */
  source: 'PAYMENT' | 'MEMBERSHIP'
  id: number
  purpose: QrPurpose
  clientName: string
  itemLabel: string
  coachName: string | null
  coachAmount: number
  gymName: string | null
  gymAmount: number
  total: number
  status: 'READY' | 'NOT_SCANNED' | 'SCANNER_NOT_BOOKED_ENTITY' | 'LATE_CANCELLATION' | 'PAYEE_SUSPENDED' | 'ON_HOLD' | 'PROCESSING' | 'FAILED' | 'SENT'
  readyToSend: boolean
  sent: boolean
  scannedAt: string | null
  scannedByName: string | null
  paidAt: string | null
  /** Each side's share on its own (owner decision 2026-09-19): with one side
   *  suspended, Send pays the other side's share and this one stays held.
   *  SENT = already paid on its own. Null when that side is owed nothing. */
  coachStatus: PayoutShareStatus | null
  gymStatus: PayoutShareStatus | null
  /** Where the thing paid for stands — a booking's / class place's lifecycle
   *  (UPCOMING … COMPLETED, CANCELLED, NO_SHOW) or a package's / membership's
   *  ACTIVE / EXPIRED. Shown for admin to follow; never a gate (2026-09-25). */
  sourceStatus: string | null
  /** ADMIN_DECIDES: booking/class, admin sends when due. ON_PAYMENT:
   *  package/membership, payable as soon as it is paid. */
  payoutModel: 'ADMIN_DECIDES' | 'ON_PAYMENT'
  // ── phase_bt: hold / override / send to client ──
  sourceType: 'BOOKING' | 'CLASS' | 'PACKAGE' | 'MEMBERSHIP'
  /** The booking, class registration, client package or membership. */
  sourceId: number
  /** What the client paid — the money FitLink received. */
  amountPaid: number
  paymentReference: string | null
  /** Set while admin holds that share; Send refuses it until released. */
  coachHeldAt: string | null
  coachHoldReason: string | null
  gymHeldAt: string | null
  gymHoldReason: string | null
  coachSentAt: string | null
  gymSentAt: string | null
  /** Sending now is before the normal lifecycle stage (booking/class not yet
   *  COMPLETED). Allowed — recorded as an override. */
  overrideNeeded: boolean
  /** The most Send to client can return: what FitLink still holds. */
  clientRefundable: number
  /** Why the share's last send FAILED (nothing moved) — set while FAILED. */
  coachPayoutError: string | null
  gymPayoutError: string | null
  /** Who each share is owed to (names are not unique). Absent with no share. */
  coachProfileId?: number | null
  gymId?: number | null
  /** Tokens the client paid with — absent when paid by card. Shares are EGP either way. */
  tokensPaid?: number | null
  /** Tokens handed back to the client since (a cancellation or refund). */
  tokensRefunded?: number | null
}

/** One admin payout action — payout_events (phase_bt), append-only. */
export interface PayoutEventRow {
  id: number
  action: 'HOLD' | 'RELEASE_HOLD' | 'SEND_TO_COACH' | 'SEND_TO_GYM' | 'SEND_TO_CLIENT'
  overridePayout: boolean
  sourceType: 'BOOKING' | 'CLASS' | 'PACKAGE' | 'MEMBERSHIP'
  sourceId: number | null
  paymentId: number | null
  clientMembershipId: number | null
  recipientType: 'CLIENT' | 'COACH' | 'GYM'
  clientProfileId: number | null
  coachProfileId: number | null
  gymId: number | null
  amount: number
  previousState: string | null
  newState: string | null
  sourceStatus: string | null
  reason: string | null
  /** Why a send FAILED — nothing moved. */
  failureReason: string | null
  adminUserId: number | null
  paymentReference: string | null
  payoutReference: string | null
  createdAt: string
}

export interface PayoutEventPage {
  items: PayoutEventRow[]
  page: number
  size: number
  total: number
}

/** Which share a Send pays. */
export type PayoutShare = 'COACH' | 'GYM' | 'ALL'

/** One movement of money — Admin → Finance (phase_br). */
export interface FinanceTransaction {
  id: number
  reference: string
  /** TOKEN_PURCHASE: a client buying FitLink Tokens by card (phase_bu). */
  type: 'CLIENT_PAYMENT' | 'COACH_PAYOUT' | 'GYM_PAYOUT' | 'CLIENT_REFUND' | 'TOKEN_PURCHASE'
  status: string
  sourceType: 'BOOKING' | 'CLASS' | 'PACKAGE' | 'MEMBERSHIP' | 'TOKENS'
  sourceId: number | null
  sourceLabel: string
  amount: number
  coachAmount: number | null
  gymAmount: number | null
  currency: string
  reason: string
  paymentMethod: string | null
  settlementStatus: string | null
  paymentId: number | null
  paymentReference: string | null
  clientProfileId: number | null
  clientName: string | null
  coachProfileId: number | null
  coachName: string | null
  gymId: number | null
  gymName: string | null
  initiatedByUserId: number | null
  initiatedByName: string | null
  createdAt: string
  completedAt: string | null
}

export interface FinanceTransactionPage {
  items: FinanceTransaction[]
  page: number
  size: number
  hasMore: boolean
  total: number
}

export interface FinanceSummary {
  clientPayments: number
  coachPayouts: number
  gymPayouts: number
  clientRefunds: number
  heldInAdminCredit: number
  pendingPayouts: number
  pendingPayoutCount: number
  /** Card money taken for Tokens in the period. */
  tokenSales: number
  /** Tokens clients hold now, and their value at the price they were bought at. */
  tokensOutstanding: number
  tokenLiability: number
}

/** PENDING = in admin credit, sendable now; DIRECT = historical cash, handed straight over. */
export type PurchasePayoutStatus = 'PENDING' | 'SENT' | 'DIRECT' | 'AWAITING_PAYMENT' | 'REFUNDED' | 'NONE'

export interface AdminPackagePurchase {
  id: number
  paymentId: number | null
  clientName: string
  packageName: string
  packageType: 'SESSION_COUNT' | 'TIME_BASED'
  pricePaid: number
  paymentMethod: string | null
  paymentStatus: string
  activationStatus: string
  purchasedAt: string
  expiresAt: string | null
  sessionsPurchased: number | null
  sessionsUsed: number | null
  sessionsLeft: number | null
  sessionsReserved: number | null
  coachName: string | null
  gymName: string | null
  gymSharePercentage: number | null
  coachPayout: number | null
  gymPayout: number | null
  coachPayoutStatus: PurchasePayoutStatus
  gymPayoutStatus: PurchasePayoutStatus
  visits: number
  pointsFromVisits: number
}

export interface AdminMembershipPurchase {
  id: number
  clientName: string
  tierName: string
  gymName: string
  coachName: string | null
  pricePaid: number
  paymentMethod: string | null
  paymentStatus: string
  activationStatus: string
  startsAt: string
  expiresAt: string
  gymPayout: number
  gymPayoutStatus: PurchasePayoutStatus
  entries: number
}

/** A walk-in on a package pass (phase_bs). */
export interface PackageVisit {
  id: number
  clientPackageId: number
  packageName: string
  packageType: string
  clientProfileId: number
  clientName: string
  status: 'ATTENDED' | 'COMPLETED' | 'CANCELLED'
  attendedAt: string
  completedAt: string | null
  sessionUsed: boolean
  pointsAwarded: number
  awaitingCompletion: boolean
}

export interface PackageUsageEntry {
  kind: 'BOOKING' | 'VISIT'
  id: number
  at: string | null
  status: string
  attended: boolean
  sessionUsed: boolean
  pointsAwarded: number | null
}

export interface PackageUsage {
  clientPackageId: number
  packageName: string
  packageType: 'SESSION_COUNT' | 'TIME_BASED'
  startsAt: string | null
  expiresAt: string | null
  daysLeft: number | null
  sessionsPurchased: number | null
  sessionsUsed: number | null
  sessionsLeft: number | null
  sessionsReserved: number | null
  sessionsAttended: number
  pointsFromVisits: number
  history: PackageUsageEntry[]
}

export type PayoutShareStatus =
  'READY' | 'NOT_SCANNED' | 'SCANNER_NOT_BOOKED_ENTITY' | 'LATE_CANCELLATION' | 'PAYEE_SUSPENDED' | 'ON_HOLD'
  | 'PROCESSING' | 'FAILED' | 'SENT'

/** A held payment as the coach or gym it is owed to sees it — their share
 *  only. READY = scanned, waiting for admin to send. */
export interface WaitingPayoutResponse {
  source: 'PAYMENT' | 'MEMBERSHIP'
  id: number
  purpose: QrPurpose
  clientName: string
  itemLabel: string
  amount: number
  status: 'READY' | 'NOT_SCANNED' | 'SCANNER_NOT_BOOKED_ENTITY' | 'LATE_CANCELLATION' | 'PAYEE_SUSPENDED' | 'ON_HOLD'
    | 'PROCESSING' | 'FAILED'
  scannedAt: string | null
  paidAt: string | null
}

export interface PlatformCreditResponse {
  balance: number
  heldPayments: number
  heldMemberships: number
}

/** What every sign-in returns: the bearer token, when it lapses, and who you
 *  are. The token is handed over exactly once — the server keeps only its hash
 *  and cannot reproduce it. */
export interface AuthenticatedResponse {
  token: string
  expiresAt: string
  user: UserResponse
}
// ── Fitness providers (Strava) ────────────────────────────────────────────

/**
 * One provider's status for the signed-in user. Every provider is listed
 * whether or not it is connected, so the app renders the whole set from one
 * call and never has to know the list itself.
 *
 * `needsReauth` is the case that is easy to miss: the connection row still
 * exists, but the provider rejected the refresh — the user revoked access, or
 * the refresh token expired. It is not the same as disconnected, and the fix
 * is "reconnect", not "connect".
 *
 * `available` is false when this *server* has no credentials for the provider.
 * A deployment without Strava keys should offer nothing rather than a button
 * that fails.
 */
export interface FitnessConnectionResponse {
  provider: string
  connected: boolean
  needsReauth: boolean
  /** False when this server has no Strava at all; stored runs still show. */
  available: boolean
  connectedAt: string | null
  scopes: string | null
  lastSyncAt: string | null
  lastSyncStatus: 'OK' | 'FAILED' | null
  /** The development stand-in for Strava. Never true in production. */
  mock: boolean
}

export interface ConnectStartResponse {
  authorizationUrl: string
}

export interface StravaSyncResponse {
  imported: number
  lastSyncAt: string
}

/**
 * My Runs (phase_cf). Runs are FitLink's own stored copies — read from our
 * API, never from Strava — so they stay after Strava is disconnected.
 *
 * Every measure is optional because a device may not record it: a treadmill
 * run has no route or elevation, a watch-less run has no heart rate.
 */
export type RunSource = 'STRAVA' | 'MANUAL'
export type RunRange = 'week' | 'month' | '30d' | 'all'

export interface RunSummary {
  id: number
  source: RunSource
  name: string | null
  sportType: string | null
  startTime: string
  distanceMeters: number | null
  movingTimeSeconds: number | null
  paceSecondsPerKm: number | null
}

export interface RunPage {
  items: RunSummary[]
  page: number
  size: number
  hasMore: boolean
  total: number
}

export interface RunDetail extends RunSummary {
  elapsedTimeSeconds: number | null
  averageSpeedMps: number | null
  maxSpeedMps: number | null
  totalElevationGainMeters: number | null
  averageHeartrate: number | null
  maxHeartrate: number | null
  calories: number | null
  startLatitude: number | null
  startLongitude: number | null
  endLatitude: number | null
  endLongitude: number | null
  /** Google encoded polyline. */
  routePolyline: string | null
  description: string | null
  importedAt: string
  updatedAt: string
}

export interface RunStats {
  range: RunRange
  from: string | null
  runs: number
  distanceMeters: number
  movingTimeSeconds: number
  averagePaceSecondsPerKm: number | null
  averageSpeedMps: number | null
  longestRunMeters: number
  elevationGainMeters: number
}

/** One week (Monday start) or one month; empty periods included. */
export interface RunPeriod {
  start: string
  runs: number
  distanceMeters: number
  movingTimeSeconds: number
}

/**
 * One place this account is signed in.
 *
 * Note what is absent: the token, and anything derived from it. The server's
 * `SessionSummary` has no field for one, so this list can never become a way to
 * read a credential out of another device.
 *
 * `current` marks the session making the request — the row a person must be
 * able to pick out before "sign out everywhere" means anything to them, since
 * it is the one that will end under their own hands.
 *
 * `userAgent` and `clientIp` are evidence, not identity. The IP is
 * client-influenced through `X-Forwarded-For` and the server records it without
 * deciding anything on it; both are here so an unfamiliar row looks unfamiliar,
 * and neither should ever be presented as proof of where someone was.
 */
/**
 * GET /api/auth/account-status — what a suspended coach's or gym's restricted
 * screen is drawn from (owner decision 2026-09-19). `scannerEnabled` is true
 * for a coach or gym in good standing, and for a suspended one only while a
 * client still has a live package (coach) or membership (gym).
 */
export interface AccountStatusResponse {
  suspended: boolean
  /** When the suspension began; null on suspensions recorded before this was. */
  suspendedAt: string | null
  suspendedUntil: string | null
  reason: string | null
  scannerEnabled: boolean
}

export interface SessionSummaryResponse {
  current: boolean
  issuedAt: string | null
  lastUsedAt: string | null
  expiresAt: string
  userAgent: string | null
  clientIp: string | null
}


// ── FitLink Tokens (phase_bu) ──────────────────────────────────────────────

/** How a client pays: by card or with FitLink Tokens. Cash was removed. */
export type PayMethod = 'VISA' | 'TOKENS'

export interface TokenWallet {
  balance: number
  /** What one Token bought now is worth, in EGP. */
  tokenValueEgp: number
  /** What the Tokens held are worth, at the values they were bought at. */
  valueHeldEgp: number
}

export type TokenTransactionType = 'PURCHASE' | 'PAYMENT' | 'REFUND' | 'ADMIN_CREDIT' | 'ADMIN_DEBIT' | 'ADJUSTMENT'

export interface TokenTransaction {
  id: number
  type: TokenTransactionType
  /** Signed: + into the wallet, − out of it. */
  amount: number
  balanceBefore: number
  balanceAfter: number
  egpAmount: number | null
  referenceType: 'BOOKING' | 'CLASS_REGISTRATION' | 'CLIENT_PACKAGE' | 'CLIENT_MEMBERSHIP' | 'TOKEN_PURCHASE' | null
  referenceId: number | null
  description: string | null
  createdAt: string
  /** Admin views only. */
  createdByUserId?: number | null
  createdByName?: string | null
}

export interface TokenTransactionPage {
  items: TokenTransaction[]
  page: number
  size: number
  hasNext: boolean
  total: number
}

export interface TokenPackage {
  id: number
  tokens: number
  priceEgp: number
  active: boolean
  sortOrder: number
  /** What the Tokens are worth at today's value — above the price is a discount. */
  valueEgp: number
}

export interface TokenStore {
  tokenValueEgp: number
  packages: TokenPackage[]
}

export interface TokenQuote {
  required: number
  available: number
  missing: number
  affordable: boolean
}

export interface TokenPurchase {
  id: number
  tokens: number
  priceEgp: number
  unitValueEgp: number
  status: 'PENDING' | 'PAID' | 'FAILED'
  failureReason: string | null
  createdAt: string
  paidAt: string | null
}

export interface TokenCheckout {
  redirectUrl: string
  purchase: TokenPurchase
}

export interface TokenSettings {
  tokenValueEgp: number
  updatedAt: string
  updatedByUserId: number | null
  tokensOutstanding: number
  valueOutstandingEgp: number
}

export interface TokenClientRow {
  clientProfileId: number
  name: string
  email: string
  balance: number
}

export interface AdminTokenWallet {
  client: TokenClientRow
  valueHeldEgp: number
  transactions: TokenTransactionPage
}

// ── My Health (phase_cg) ─────────────────────────────────────────────────────
// FitLink's own health model, filled from WHOOP by the server. No token, no
// provider id and no raw WHOOP JSON ever reaches the app. Absent = not measured.

export type MyHealthStatus =
  | 'NOT_CONNECTED' | 'CONNECTED' | 'SYNCING' | 'SYNCED' | 'NO_DATA'
  | 'TOKEN_EXPIRED' | 'REVOKED' | 'API_ERROR'

export interface HealthLastWorkout {
  sportName?: string
  startedAt?: string
  durationSeconds?: number
  strain?: number
  distanceMeters?: number
}

export interface HealthSnapshot {
  provider: string
  recoveryScore?: number
  hrvRmssdMs?: number
  restingHeartRate?: number
  recoveryFor?: string
  sleepDurationMs?: number
  sleepPerformancePercent?: number
  sleepEndedAt?: string
  dayStrain?: number
  strainFor?: string
  strainDayOngoing: boolean
  lastWorkout?: HealthLastWorkout
  dataTimestamp?: string
  /** The newest measure is more than two days old. */
  stale: boolean
}

export interface HealthDaySummary {
  dayStart: string
  recoveryScore?: number
  hrvRmssdMs?: number
  restingHeartRate?: number
  sleepDurationMs?: number
  sleepPerformancePercent?: number
  dayStrain?: number
}

export interface MyHealthResponse {
  provider: string
  status: MyHealthStatus
  /** False when this server has no WHOOP at all. */
  available: boolean
  /** DEV_ONLY data from the server's stand-in WHOOP. Never true in production. */
  mock: boolean
  shareWithCoaches: boolean
  connectedAt?: string
  lastSyncedAt?: string
  /** On API_ERROR: RATE_LIMITED or UNAVAILABLE. */
  lastSyncError?: string
  snapshot?: HealthSnapshot
  recentDays: HealthDaySummary[]
}

/** What a coach sees. NOT_AVAILABLE covers "not connected" and "not shared" alike. */
export interface CoachHealthResponse {
  status: 'AVAILABLE' | 'NO_DATA' | 'NOT_AVAILABLE'
  provider?: string
  lastSyncedAt?: string
  snapshot?: HealthSnapshot
}
