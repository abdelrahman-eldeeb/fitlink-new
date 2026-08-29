import { createBrowserRouter, RouterProvider, Navigate } from 'react-router-dom'
import { NotFound, RouteError } from '../pages/RouteFallback'
import { ProtectedRoute } from '../components/ProtectedRoute'
import { useAuth } from '../context/AuthContext'

import { Welcome } from '../pages/auth/Welcome'
import { Login } from '../pages/auth/Login'
import { ForgotPassword } from '../pages/auth/ForgotPassword'
import { ResetPassword } from '../pages/auth/ResetPassword'
import { RegisterClient } from '../pages/auth/RegisterClient'
import { RegisterCoach } from '../pages/auth/RegisterCoach'
import { RegisterGym } from '../pages/auth/RegisterGym'
import { AccountSuspended } from '../pages/auth/AccountSuspended'

import { ClientLayout } from '../layouts/ClientLayout'
import { ClientHome } from '../pages/client/Home'
import { ClientWaitlist } from '../pages/client/Waitlist'
import { ClientExplore } from '../pages/client/Explore'
import { ClientCoachDetail } from '../pages/client/CoachDetail'
import { ClientBookSlot } from '../pages/client/BookSlot'
import { ClientConfirmBooking } from '../pages/client/ConfirmBooking'
import { ClientPay } from '../pages/client/Pay'
import { ClientBookingConfirmed } from '../pages/client/BookingConfirmed'
import { ClientClassPay } from '../pages/client/ClassPay'
import { ClientPackagePay } from '../pages/client/PackagePay'
import { ClientMyBookings } from '../pages/client/MyBookings'
import { ClientGymDetail } from '../pages/client/GymDetail'
import { ClientGymTour } from '../pages/client/GymTour'
import { ClientHealth } from '../pages/client/Health'
import { ClientDiet } from '../pages/client/Diet'
import { ClientReports } from '../pages/client/Reports'
import { MyPasses } from '../pages/client/MyPasses'
import { VerifyScan } from '../pages/qr/VerifyScan'
import { AdminQrCodes } from '../pages/admin/QrCodes'
import { ClientCredit } from '../pages/client/Credit'
import { ClientMyPackages } from '../pages/client/MyPackages'
import { ClientMyMemberships } from '../pages/client/MyMemberships'
import { ClientProfile } from '../pages/client/Profile'
import { ClientEditProfile } from '../pages/client/EditProfile'
import { ClientInquiries } from '../pages/client/Inquiries'
import { ClientReferrals } from '../pages/client/Referrals'
import { ClientPerks } from '../pages/client/Perks'

import { CoachLayout } from '../layouts/CoachLayout'
import { CoachHome } from '../pages/coach/Home'
import { CoachAvailability } from '../pages/coach/Availability'
import { CoachMyBookings } from '../pages/coach/MyBookings'
import { CoachBookingWorkoutPlan } from '../pages/coach/BookingWorkoutPlan'
import { CoachClientDetail } from '../pages/coach/ClientDetail'
import { CoachClients } from '../pages/coach/Clients'
import { CoachBrowseClients } from '../pages/coach/BrowseClients'
import { CoachGymDetail } from '../pages/coach/GymDetail'
import { CoachTemplates } from '../pages/coach/Templates'
import { CoachDietPlans } from '../pages/coach/DietPlans'
import { CoachGroceryLists } from '../pages/coach/GroceryLists'
import { CoachPackages } from '../pages/coach/Packages'
import { CoachJobBoard } from '../pages/coach/JobBoard'
import { CoachInvitations } from '../pages/coach/Invitations'
import { CoachHiring } from '../pages/coach/Hiring'
import { CoachMyClasses } from '../pages/coach/MyClasses'
import { CoachEarnings } from '../pages/coach/Earnings'
import { CoachProfile } from '../pages/coach/Profile'

import { GymLayout } from '../layouts/GymLayout'
import { GymHome } from '../pages/gym/Home'
import { GymMemberships } from '../pages/gym/Memberships'
import { GymPackages } from '../pages/gym/Packages'
import { GymPendingAssignments } from '../pages/gym/PendingAssignments'
import { GymClasses } from '../pages/gym/Classes'
import { GymBrowseCoaches } from '../pages/gym/BrowseCoaches'
import { GymCoaches } from '../pages/gym/Coaches'
import { GymCoachDetail } from '../pages/gym/CoachDetail'
import { GymCoachBookings } from '../pages/gym/CoachBookings'
import { PenaltyPay } from '../pages/PenaltyPay'
import { GymClientDetail } from '../pages/gym/ClientDetail'
import { GymRevenue } from '../pages/gym/Revenue'
import { GymTour } from '../pages/gym/Tour'
import { GymAttendance } from '../pages/gym/Attendance'
import { GymProfile } from '../pages/gym/Profile'

import { AdminLayout } from '../layouts/AdminLayout'
import { AdminDashboard } from '../pages/admin/Dashboard'
import { AdminUsers } from '../pages/admin/Users'
import { AdminCoaches } from '../pages/admin/Coaches'
import { AdminGyms } from '../pages/admin/Gyms'
import { AdminDocuments } from '../pages/admin/Documents'
import { AdminDisputes } from '../pages/admin/Disputes'
import { AdminCreateAdmin } from '../pages/admin/CreateAdmin'
import { AdminPromoCodes } from '../pages/admin/PromoCodes'
import { AdminLoyaltyPerks } from '../pages/admin/LoyaltyPerks'
import { AdminFlaggedCoaches } from '../pages/admin/FlaggedCoaches'
import { AdminSpecialties } from '../pages/admin/Specialties'
import { AdminSessionCountOptions } from '../pages/admin/SessionCountOptions'
import { AdminReviews } from '../pages/admin/Reviews'
import { AdminAppeals } from '../pages/admin/Appeals'
import { AdminPenaltyAppeals } from '../pages/admin/PenaltyAppeals'
import { AdminClassIssues } from '../pages/admin/ClassIssues'
import { AdminTopPerformers } from '../pages/admin/TopPerformers'
import { AdminHeroSlides } from '../pages/admin/HeroSlides'
import { AdminGymTours } from '../pages/admin/GymTours'

/* Every top-level branch gets the same errorElement, so a throw anywhere
   renders a page a person can read instead of React Router's developer panel.
   Attached per branch rather than once at the root because an error inside a
   role area should still be caught when that area's own element is what
   failed. */
const router = createBrowserRouter([
  { path: '/', element: <Welcome />, errorElement: <RouteError /> },
  { path: '/welcome', element: <Welcome />, errorElement: <RouteError /> },
  { path: '/login', element: <Login />, errorElement: <RouteError /> },
  { path: '/forgot-password', element: <ForgotPassword />, errorElement: <RouteError /> },
  { path: '/reset-password', element: <ResetPassword />, errorElement: <RouteError /> },
  { path: '/register/client', element: <RegisterClient />, errorElement: <RouteError /> },
  { path: '/register/coach', element: <RegisterCoach />, errorElement: <RouteError /> },
  { path: '/register/gym', element: <RegisterGym />, errorElement: <RouteError /> },

  /*
   * Where a scanned QR lands. Top-level and outside every role layout on
   * purpose: whoever is holding the camera is a coach, a gym manager, or
   * somebody who should be told no, and the page itself decides which. Routing
   * it inside a role shell would 404 the very case worth handling well.
   *
   * The token sits in the path only long enough for the page to read it — it is
   * stripped from the address bar before the request goes out, so it never
   * reaches an access log or browser history.
   */
  { path: '/qr/:token', element: <VerifyScan />, errorElement: <RouteError /> },
  { path: '/qr', element: <VerifyScan />, errorElement: <RouteError /> },

  {
    path: '/client',
    errorElement: <RouteError />,
    element: (
      <ProtectedRoute role="CLIENT">
        <ClientLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'home',                          element: <ClientHome /> },
      { path: 'explore',                       element: <ClientExplore /> },
      { path: 'coach/:coachProfileId',         element: <ClientCoachDetail /> },
      { path: 'coach/:coachProfileId/book',    element: <ClientBookSlot /> },
      { path: 'coach/:coachProfileId/confirm', element: <ClientConfirmBooking /> },
      /* One payment screen for every card charge — a session, a class place, or
         a penalty balance. The segment says which; the state carries the rest. */
      { path: 'pay/:bookingId',                element: <ClientPay /> },
      { path: 'booking-confirmed/:bookingId',  element: <ClientBookingConfirmed /> },
      { path: 'class-pay/:classScheduleId',    element: <ClientClassPay /> },
      { path: 'package-pay/:coachProfileId/:coachPackageId', element: <ClientPackagePay /> },
      { path: 'bookings',                      element: <ClientMyBookings /> },
      { path: 'gym/:gymId',                    element: <ClientGymDetail /> },
      { path: 'gym/:gymId/tour',               element: <ClientGymTour /> },
      { path: 'health',                        element: <ClientHealth /> },
      { path: 'diet',                          element: <ClientDiet /> },
      /* Not a second screen — the diet screen opened on its groceries tab,
         so old links and notifications still land somewhere real. */
      { path: 'grocery',                       element: <ClientDiet initialView="grocery" /> },
      { path: 'reports',                       element: <ClientReports /> },
      { path: 'passes',                        element: <MyPasses /> },
      { path: 'credit',                        element: <ClientCredit /> },
      { path: 'packages',                      element: <ClientMyPackages /> },
      { path: 'memberships',                   element: <ClientMyMemberships /> },
      { path: 'inquiries',                     element: <ClientInquiries /> },
      { path: 'waitlist',                      element: <ClientWaitlist /> },
      { path: 'referrals',                     element: <ClientReferrals /> },
      { path: 'perks',                         element: <ClientPerks /> },
      { path: 'profile',                       element: <ClientProfile /> },
      { path: 'edit-profile',                  element: <ClientEditProfile /> },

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
      { path: 'home',                            element: <CoachHome /> },
      { path: 'availability',                    element: <CoachAvailability /> },
      { path: 'bookings',                        element: <CoachMyBookings /> },
      { path: 'clients',                          element: <CoachClients /> },
      { path: 'browse-clients',                   element: <CoachBrowseClients /> },
      { path: 'bookings/:bookingId/plan',         element: <CoachBookingWorkoutPlan /> },
      { path: 'clients/:clientProfileId/profile', element: <CoachClientDetail /> },
      { path: 'gyms/:gymId',                     element: <CoachGymDetail /> },
      { path: 'gyms/:gymId/tour',                element: <ClientGymTour /> },
      { path: 'templates',                       element: <CoachTemplates /> },
      { path: 'diet-plans',                      element: <CoachDietPlans /> },
      { path: 'grocery-lists',                   element: <CoachGroceryLists /> },
      { path: 'packages',                        element: <CoachPackages /> },
      { path: 'hiring',                          element: <CoachHiring /> },
      // Old destinations kept as redirects: bookmarks and the odd deep link
      // shouldn't 404 just because the two pages were merged.
      { path: 'jobs',                            element: <Navigate to="/coach/hiring" replace /> },
      { path: 'invitations',                     element: <Navigate to="/coach/hiring?tab=invites" replace /> },
      { path: 'classes',                         element: <CoachMyClasses /> },
      { path: 'earnings',                        element: <CoachEarnings /> },
      { path: 'penalty-pay',                     element: <PenaltyPay payer="COACH" /> },
      { path: 'profile',                         element: <CoachProfile /> },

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
      { path: 'home',           element: <GymHome /> },
      { path: 'positions',      element: <Navigate to="/gym/coaches?tab=hiring" replace /> },
      { path: 'classes',        element: <GymClasses /> },
      { path: 'browse-coaches', element: <GymBrowseCoaches /> },
      { path: 'coaches',        element: <GymCoaches /> },
      { path: 'coaches/:coachProfileId', element: <GymCoachDetail /> },
      { path: 'coaches/:coachProfileId/bookings', element: <GymCoachBookings /> },
      { path: 'clients/:clientProfileId/profile', element: <GymClientDetail /> },
      { path: 'memberships',    element: <GymMemberships /> },
      { path: 'packages',       element: <GymPackages /> },
      { path: 'sessions',       element: <Navigate to="/gym/coaches?tab=sessions" replace /> },
      { path: 'pending-assignments', element: <GymPendingAssignments /> },
      { path: 'revenue',        element: <GymRevenue /> },
      { path: 'attendance',     element: <GymAttendance /> },
      { path: 'tour',           element: <GymTour /> },
      { path: 'penalty-pay',    element: <PenaltyPay payer="GYM" /> },
      { path: 'profile',        element: <GymProfile /> },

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
      { path: 'dashboard',    element: <AdminDashboard /> },
      { path: 'users',        element: <AdminUsers /> },
      { path: 'coaches',      element: <AdminCoaches /> },
      { path: 'gyms',         element: <AdminGyms /> },
      { path: 'documents',    element: <AdminDocuments /> },
      { path: 'disputes',     element: <AdminDisputes /> },
      { path: 'qr-codes',     element: <AdminQrCodes /> },
      { path: 'promo-codes',  element: <AdminPromoCodes /> },
      { path: 'loyalty-perks', element: <AdminLoyaltyPerks /> },
      { path: 'flagged-coaches', element: <AdminFlaggedCoaches /> },
      { path: 'specialties',  element: <AdminSpecialties /> },
      { path: 'session-count-options', element: <AdminSessionCountOptions /> },
      { path: 'reviews',      element: <AdminReviews /> },
      { path: 'appeals',      element: <AdminAppeals /> },
      { path: 'penalty-appeals', element: <AdminPenaltyAppeals /> },
      { path: 'class-issues', element: <AdminClassIssues /> },
      { path: 'top-performers', element: <AdminTopPerformers /> },
      { path: 'hero-slides',  element: <AdminHeroSlides /> },
      { path: 'gym-tours',    element: <AdminGymTours /> },
      { path: 'create-admin', element: <AdminCreateAdmin /> },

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
  const { suspended } = useAuth()
  // Takes priority over every route - a disabled account shouldn't be able
  // to reach any page (including ones already open) until re-enabled.
  if (suspended) return <AccountSuspended />
  return <RouterProvider router={router} />
}
