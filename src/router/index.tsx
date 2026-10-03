import { createBrowserRouter, RouterProvider, Navigate } from 'react-router-dom'
import { NotFound, RouteError } from '../pages/RouteFallback'
import { ProtectedRoute } from '../components/ProtectedRoute'
import { useMemo } from 'react'
import { keepsScanner, useAuth } from '../context/AuthContext'
import { createSuspendedStaffRouter } from './suspendedStaff'

/*
 * Only what a visitor can hit before anything else is imported up front: the
 * two front-door screens, the suspended screen (rendered outside the router),
 * and the four layouts that frame every role area.
 *
 * Every other screen is fetched the first time it is visited. The app used to
 * ship as one 1.8MB script, so a phone downloaded and parsed all ~90 screens —
 * and the 360° viewer library — before it could show the sign-in form.
 *
 * Route `lazy` rather than React.lazy + Suspense: the router resolves the
 * module before it commits the navigation, so the current screen stays up
 * while the next one loads instead of flashing a fallback, and a chunk that
 * fails to load lands in errorElement like any other route error.
 */
import { Welcome } from '../pages/auth/Welcome'
import { Login } from '../pages/auth/Login'
import { AccountSuspended } from '../pages/auth/AccountSuspended'
import { ClientLayout } from '../layouts/ClientLayout'
import { CoachLayout } from '../layouts/CoachLayout'
import { GymLayout } from '../layouts/GymLayout'
import { AdminLayout } from '../layouts/AdminLayout'

/* Every top-level branch gets the same errorElement, so a throw anywhere
   renders a page a person can read instead of React Router's developer panel.
   Attached per branch rather than once at the root because an error inside a
   role area should still be caught when that area's own element is what
   failed. */
const router = createBrowserRouter([
  { path: '/', element: <Welcome />, errorElement: <RouteError /> },
  { path: '/welcome', element: <Welcome />, errorElement: <RouteError /> },
  { path: '/login', element: <Login />, errorElement: <RouteError /> },
  { path: '/forgot-password', errorElement: <RouteError />,
    lazy: () => import('../pages/auth/ForgotPassword').then(m => ({ Component: m.ForgotPassword })) },
  { path: '/reset-password', errorElement: <RouteError />,
    lazy: () => import('../pages/auth/ResetPassword').then(m => ({ Component: m.ResetPassword })) },
  { path: '/register/client', errorElement: <RouteError />,
    lazy: () => import('../pages/auth/RegisterClient').then(m => ({ Component: m.RegisterClient })) },
  { path: '/register/coach', errorElement: <RouteError />,
    lazy: () => import('../pages/auth/RegisterCoach').then(m => ({ Component: m.RegisterCoach })) },
  { path: '/register/gym', errorElement: <RouteError />,
    lazy: () => import('../pages/auth/RegisterGym').then(m => ({ Component: m.RegisterGym })) },

  /*
   * No /qr route. A client's QR used to be a link to /qr/<token>, which any
   * phone camera opened in a browser and redeemed with whatever coach or gym
   * sign-in that browser held — a way in outside the app. The code is now plain
   * text (lib/qrPayload.ts) and the only place it is redeemed is Scan Client QR,
   * under /coach and /gym below. An old link lands on Not Found and redeems
   * nothing.
   */

  {
    path: '/client',
    errorElement: <RouteError />,
    element: (
      <ProtectedRoute role="CLIENT">
        <ClientLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'home',
        lazy: () => import('../pages/client/Home').then(m => ({ Component: m.ClientHome })) },
      { path: 'explore',
        lazy: () => import('../pages/client/Explore').then(m => ({ Component: m.ClientExplore })) },
      { path: 'coach/:coachProfileId',
        lazy: () => import('../pages/client/CoachDetail').then(m => ({ Component: m.ClientCoachDetail })) },
      { path: 'coach/:coachProfileId/book',
        lazy: () => import('../pages/client/BookSlot').then(m => ({ Component: m.ClientBookSlot })) },
      { path: 'coach/:coachProfileId/confirm',
        lazy: () => import('../pages/client/ConfirmBooking').then(m => ({ Component: m.ClientConfirmBooking })) },
      /* One payment screen for every card charge — a session, a class place, or
         a penalty balance. The segment says which; the state carries the rest. */
      { path: 'pay/:bookingId',
        lazy: () => import('../pages/client/Pay').then(m => ({ Component: m.ClientPay })) },
      { path: 'booking-confirmed/:bookingId',
        lazy: () => import('../pages/client/BookingConfirmed').then(m => ({ Component: m.ClientBookingConfirmed })) },
      { path: 'class-pay/:classScheduleId',
        lazy: () => import('../pages/client/ClassPay').then(m => ({ Component: m.ClientClassPay })) },
      { path: 'package-pay/:coachProfileId/:coachPackageId',
        lazy: () => import('../pages/client/PackagePay').then(m => ({ Component: m.ClientPackagePay })) },
      { path: 'bookings',
        lazy: () => import('../pages/client/MyBookings').then(m => ({ Component: m.ClientMyBookings })) },
      { path: 'gym/:gymId',
        lazy: () => import('../pages/client/GymDetail').then(m => ({ Component: m.ClientGymDetail })) },
      { path: 'gym/:gymId/tour',
        lazy: () => import('../pages/client/GymTour').then(m => ({ Component: m.ClientGymTour })) },
      { path: 'health',
        lazy: () => import('../pages/client/Health').then(m => ({ Component: m.ClientHealth })) },
      { path: 'diet',
        lazy: () => import('../pages/client/Diet').then(m => ({ Component: m.ClientDiet })) },
      /* Not a second screen — the diet screen opened on its groceries tab,
         so old links and notifications still land somewhere real. */
      { path: 'grocery',
        lazy: () => import('../pages/client/Diet').then(m => ({ element: <m.ClientDiet initialView="grocery" /> })) },
      { path: 'reports',
        lazy: () => import('../pages/client/Reports').then(m => ({ Component: m.ClientReports })) },
      { path: 'passes',
        lazy: () => import('../pages/client/MyPasses').then(m => ({ Component: m.MyPasses })) },
      { path: 'credit',
        lazy: () => import('../pages/client/Credit').then(m => ({ Component: m.ClientCredit })) },
      /* The Token wallet and store (phase_bu); also where the card form sends
         a Token purchase back to, as ?purchase=<id>. */
      { path: 'tokens',
        lazy: () => import('../pages/client/Tokens').then(m => ({ Component: m.ClientTokens })) },
      /* My bundles: packages and memberships as two tabs, the tab being the path. */
      { path: 'packages',
        lazy: () => import('../pages/client/Bundles').then(m => ({ Component: m.ClientBundles })) },
      /* Package conversations (phase_bv): the inbox, and one thread. Shared
         with the coach area — the screens work out which one they are in. */
      { path: 'messages',
        lazy: () => import('../pages/messages/Inbox').then(m => ({ Component: m.MessagesInbox })) },
      { path: 'messages/:conversationId',
        lazy: () => import('../pages/messages/Conversation').then(m => ({ Component: m.MessagesConversation })) },
      { path: 'memberships',
        lazy: () => import('../pages/client/Bundles').then(m => ({ Component: m.ClientBundles })) },
      /* Tokens, My Credit and loyalty points gathered in one place. */
      { path: 'wallet',
        lazy: () => import('../pages/client/Wallet').then(m => ({ Component: m.ClientWallet })) },
      { path: 'inquiries',
        lazy: () => import('../pages/client/Inquiries').then(m => ({ Component: m.ClientInquiries })) },
      // The waitlist is a tab of My Bookings now; old links land on it.
      { path: 'waitlist', element: <Navigate to="/client/bookings?tab=waitlist" replace /> },
      { path: 'referrals',
        lazy: () => import('../pages/client/Referrals').then(m => ({ Component: m.ClientReferrals })) },
      { path: 'perks',
        lazy: () => import('../pages/client/Perks').then(m => ({ Component: m.ClientPerks })) },
      { path: 'profile',
        lazy: () => import('../pages/client/Profile').then(m => ({ Component: m.ClientProfile })) },
      { path: 'edit-profile',
        lazy: () => import('../pages/client/EditProfile').then(m => ({ Component: m.ClientEditProfile })) },

      // Unknown path inside this area — rendered in the layout so the
      // person keeps their nav and is one tap from somewhere real.
      { path: '*', element: <NotFound /> },
    ],
  },

  {
    path: '/coach',
    errorElement: <RouteError />,
    element: (
      <ProtectedRoute role="COACH">
        <CoachLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'home',
        lazy: () => import('../pages/coach/Home').then(m => ({ Component: m.CoachHome })) },
      { path: 'scan',
        lazy: () => import('../pages/qr/ScanClientQr').then(m => ({ element: <m.ScanClientQr home="/coach/home" /> })) },
      { path: 'availability',
        lazy: () => import('../pages/coach/Availability').then(m => ({ Component: m.CoachAvailability })) },
      { path: 'bookings',
        lazy: () => import('../pages/coach/MyBookings').then(m => ({ Component: m.CoachMyBookings })) },
      { path: 'clients',
        lazy: () => import('../pages/coach/Clients').then(m => ({ Component: m.CoachClients })) },
      { path: 'browse-clients',
        lazy: () => import('../pages/coach/BrowseClients').then(m => ({ Component: m.CoachBrowseClients })) },
      { path: 'bookings/:bookingId/plan',
        lazy: () => import('../pages/coach/BookingWorkoutPlan').then(m => ({ Component: m.CoachBookingWorkoutPlan })) },
      { path: 'clients/:clientProfileId/profile',
        lazy: () => import('../pages/coach/ClientDetail').then(m => ({ Component: m.CoachClientDetail })) },
      { path: 'gyms/:gymId',
        lazy: () => import('../pages/coach/GymDetail').then(m => ({ Component: m.CoachGymDetail })) },
      { path: 'gyms/:gymId/tour',
        lazy: () => import('../pages/client/GymTour').then(m => ({ Component: m.ClientGymTour })) },
      { path: 'templates',
        lazy: () => import('../pages/coach/Templates').then(m => ({ Component: m.CoachTemplates })) },
      { path: 'diet-plans',
        lazy: () => import('../pages/coach/DietPlans').then(m => ({ Component: m.CoachDietPlans })) },
      { path: 'grocery-lists',
        lazy: () => import('../pages/coach/GroceryLists').then(m => ({ Component: m.CoachGroceryLists })) },
      /* Package conversations (phase_bv): the inbox, and one thread. Shared
         with the coach area — the screens work out which one they are in. */
      { path: 'messages',
        lazy: () => import('../pages/messages/Inbox').then(m => ({ Component: m.MessagesInbox })) },
      { path: 'messages/:conversationId',
        lazy: () => import('../pages/messages/Conversation').then(m => ({ Component: m.MessagesConversation })) },
      { path: 'packages',
        lazy: () => import('../pages/coach/Packages').then(m => ({ Component: m.CoachPackages })) },
      { path: 'hiring',
        lazy: () => import('../pages/coach/Hiring').then(m => ({ Component: m.CoachHiring })) },
      // Old destinations kept as redirects: bookmarks and the odd deep link
      // shouldn't 404 just because the two pages were merged.
      { path: 'jobs',                            element: <Navigate to="/coach/hiring" replace /> },
      { path: 'invitations',                     element: <Navigate to="/coach/hiring?tab=invites" replace /> },
      { path: 'classes',
        lazy: () => import('../pages/coach/MyClasses').then(m => ({ Component: m.CoachMyClasses })) },
      { path: 'earnings',
        lazy: () => import('../pages/coach/Earnings').then(m => ({ Component: m.CoachEarnings })) },
      { path: 'penalty-pay',
        lazy: () => import('../pages/PenaltyPay').then(m => ({ element: <m.PenaltyPay payer="COACH" /> })) },
      { path: 'profile',
        lazy: () => import('../pages/coach/Profile').then(m => ({ Component: m.CoachProfile })) },

      // Unknown path inside this area — rendered in the layout so the
      // person keeps their nav and is one tap from somewhere real.
      { path: '*', element: <NotFound /> },
    ],
  },

  {
    path: '/gym',
    errorElement: <RouteError />,
    element: (
      <ProtectedRoute role="GYM_MANAGER">
        <GymLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'home',
        lazy: () => import('../pages/gym/Home').then(m => ({ Component: m.GymHome })) },
      { path: 'scan',
        lazy: () => import('../pages/qr/ScanClientQr').then(m => ({ element: <m.ScanClientQr home="/gym/home" /> })) },
      { path: 'positions',      element: <Navigate to="/gym/coaches?tab=hiring" replace /> },
      { path: 'classes',
        lazy: () => import('../pages/gym/Classes').then(m => ({ Component: m.GymClasses })) },
      { path: 'browse-coaches',
        lazy: () => import('../pages/gym/BrowseCoaches').then(m => ({ Component: m.GymBrowseCoaches })) },
      { path: 'coaches',
        lazy: () => import('../pages/gym/Coaches').then(m => ({ Component: m.GymCoaches })) },
      { path: 'coaches/:coachProfileId',
        lazy: () => import('../pages/gym/CoachDetail').then(m => ({ Component: m.GymCoachDetail })) },
      { path: 'coaches/:coachProfileId/bookings',
        lazy: () => import('../pages/gym/CoachBookings').then(m => ({ Component: m.GymCoachBookings })) },
      { path: 'clients/:clientProfileId/profile',
        lazy: () => import('../pages/gym/ClientDetail').then(m => ({ Component: m.GymClientDetail })) },
      { path: 'memberships',
        lazy: () => import('../pages/gym/Memberships').then(m => ({ Component: m.GymMemberships })) },
      { path: 'packages',
        lazy: () => import('../pages/gym/Packages').then(m => ({ Component: m.GymPackages })) },
      { path: 'sessions',       element: <Navigate to="/gym/coaches" replace /> },
      { path: 'pending-assignments',
        lazy: () => import('../pages/gym/PendingAssignments').then(m => ({ Component: m.GymPendingAssignments })) },
      { path: 'pricing',
        lazy: () => import('../pages/gym/IndividualPricing').then(m => ({ Component: m.GymIndividualPricing })) },
      { path: 'payout',
        lazy: () => import('../pages/gym/Payout').then(m => ({ Component: m.GymPayout })) },
      { path: 'revenue',
        lazy: () => import('../pages/gym/Revenue').then(m => ({ Component: m.GymRevenue })) },
      { path: 'attendance',
        lazy: () => import('../pages/gym/Attendance').then(m => ({ Component: m.GymAttendance })) },
      { path: 'tour',
        lazy: () => import('../pages/gym/Tour').then(m => ({ Component: m.GymTour })) },
      { path: 'penalty-pay',
        lazy: () => import('../pages/PenaltyPay').then(m => ({ element: <m.PenaltyPay payer="GYM" /> })) },
      { path: 'profile',
        lazy: () => import('../pages/gym/Profile').then(m => ({ Component: m.GymProfile })) },

      // Unknown path inside this area — rendered in the layout so the
      // person keeps their nav and is one tap from somewhere real.
      { path: '*', element: <NotFound /> },
    ],
  },

  {
    path: '/admin',
    errorElement: <RouteError />,
    element: (
      <ProtectedRoute role="ADMIN">
        <AdminLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'dashboard',
        lazy: () => import('../pages/admin/Dashboard').then(m => ({ Component: m.AdminDashboard })) },
      { path: 'users',
        lazy: () => import('../pages/admin/Users').then(m => ({ Component: m.AdminUsers })) },
      { path: 'coaches',
        lazy: () => import('../pages/admin/Coaches').then(m => ({ Component: m.AdminCoaches })) },
      { path: 'gyms',
        lazy: () => import('../pages/admin/Gyms').then(m => ({ Component: m.AdminGyms })) },
      { path: 'documents',
        lazy: () => import('../pages/admin/Documents').then(m => ({ Component: m.AdminDocuments })) },
      { path: 'disputes',
        lazy: () => import('../pages/admin/Disputes').then(m => ({ Component: m.AdminDisputes })) },
      { path: 'qr-codes',
        lazy: () => import('../pages/admin/QrCodes').then(m => ({ Component: m.AdminQrCodes })) },
      { path: 'promo-codes',
        lazy: () => import('../pages/admin/PromoCodes').then(m => ({ Component: m.AdminPromoCodes })) },
      { path: 'loyalty-perks',
        lazy: () => import('../pages/admin/LoyaltyPerks').then(m => ({ Component: m.AdminLoyaltyPerks })) },
      { path: 'flagged-coaches',
        lazy: () => import('../pages/admin/FlaggedCoaches').then(m => ({ Component: m.AdminFlaggedCoaches })) },
      { path: 'specialties',
        lazy: () => import('../pages/admin/Specialties').then(m => ({ Component: m.AdminSpecialties })) },
      { path: 'session-count-options',
        lazy: () => import('../pages/admin/SessionCountOptions').then(m => ({ Component: m.AdminSessionCountOptions })) },
      { path: 'reviews',
        lazy: () => import('../pages/admin/Reviews').then(m => ({ Component: m.AdminReviews })) },
      { path: 'appeals',
        lazy: () => import('../pages/admin/Appeals').then(m => ({ Component: m.AdminAppeals })) },
      { path: 'penalty-appeals',
        lazy: () => import('../pages/admin/PenaltyAppeals').then(m => ({ Component: m.AdminPenaltyAppeals })) },
      { path: 'class-issues',
        lazy: () => import('../pages/admin/ClassIssues').then(m => ({ Component: m.AdminClassIssues })) },
      { path: 'bookings',
        lazy: () => import('../pages/admin/Bookings').then(m => ({ Component: m.AdminBookings })) },
      { path: 'finance',
        lazy: () => import('../pages/admin/Finance').then(m => ({ Component: m.AdminFinance })) },
      { path: 'tokens',
        lazy: () => import('../pages/admin/Tokens').then(m => ({ Component: m.AdminTokens })) },
      { path: 'no-coach-cancellations',
        lazy: () => import('../pages/admin/NoCoachCancellations').then(m => ({ Component: m.AdminNoCoachCancellations })) },
      { path: 'top-performers',
        lazy: () => import('../pages/admin/TopPerformers').then(m => ({ Component: m.AdminTopPerformers })) },
      { path: 'banners',
        lazy: () => import('../pages/admin/Banners').then(m => ({ Component: m.AdminBanners })) },
      { path: 'hero-slides',
        lazy: () => import('../pages/admin/HeroSlides').then(m => ({ Component: m.AdminHeroSlides })) },
      { path: 'gym-tours',
        lazy: () => import('../pages/admin/GymTours').then(m => ({ Component: m.AdminGymTours })) },
      { path: 'create-admin',
        lazy: () => import('../pages/admin/CreateAdmin').then(m => ({ Component: m.AdminCreateAdmin })) },

      // Unknown path inside this area — rendered in the layout so the
      // person keeps their nav and is one tap from somewhere real.
      { path: '*', element: <NotFound /> },
    ],
  },

  // Anything that matched no branch above — a bad URL outside every role area,
  // or one belonging to a role this person isn't signed in as.
  { path: '*', element: <NotFound />, errorElement: <RouteError /> },
])

export function AppRouter() {
  const { suspended, user } = useAuth()
  const scannerOnly = suspended && keepsScanner(user)
  // Built the first time it is needed, and only then.
  const suspendedStaffRouter = useMemo(() => scannerOnly ? createSuspendedStaffRouter() : null, [scannerOnly])
  // A suspended coach or gym keeps the QR scanner and nothing else (owner
  // decision 2026-09-19) — a router with just that in it.
  if (suspendedStaffRouter) return <RouterProvider router={suspendedStaffRouter} />
  // Takes priority over every route - a disabled account shouldn't be able
  // to reach any page (including ones already open) until re-enabled.
  if (suspended) return <AccountSuspended />
  // Shown only while the first screen's chunk loads on a cold start straight
  // into a split route. The bare shell, not a spinner: a local chunk lands well
  // under the one second UX_RULES.md §1 says should show nothing at all.
  return <RouterProvider router={router} fallbackElement={<div className="app-shell" />} />
}
