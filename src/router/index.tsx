import { createBrowserRouter, RouterProvider } from 'react-router-dom'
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
import { ClientHealth } from '../pages/client/Health'
import { ClientCredit } from '../pages/client/Credit'
import { ClientMyPackages } from '../pages/client/MyPackages'
import { ClientMyMemberships } from '../pages/client/MyMemberships'
import { ClientProfile } from '../pages/client/Profile'
import { ClientEditProfile } from '../pages/client/EditProfile'

import { CoachLayout } from '../layouts/CoachLayout'
import { CoachHome } from '../pages/coach/Home'
import { CoachAvailability } from '../pages/coach/Availability'
import { CoachMyBookings } from '../pages/coach/MyBookings'
import { CoachBookingWorkoutPlan } from '../pages/coach/BookingWorkoutPlan'
import { CoachClientDetail } from '../pages/coach/ClientDetail'
import { CoachClients } from '../pages/coach/Clients'
import { CoachGymDetail } from '../pages/coach/GymDetail'
import { CoachTemplates } from '../pages/coach/Templates'
import { CoachPackages } from '../pages/coach/Packages'
import { CoachJobBoard } from '../pages/coach/JobBoard'
import { CoachInvitations } from '../pages/coach/Invitations'
import { CoachProfile } from '../pages/coach/Profile'

import { GymLayout } from '../layouts/GymLayout'
import { GymHome } from '../pages/gym/Home'
import { GymMemberships } from '../pages/gym/Memberships'
import { GymPackages } from '../pages/gym/Packages'
import { GymSessions } from '../pages/gym/Sessions'
import { GymPendingAssignments } from '../pages/gym/PendingAssignments'
import { GymPositions } from '../pages/gym/Positions'
import { GymClasses } from '../pages/gym/Classes'
import { GymBrowseCoaches } from '../pages/gym/BrowseCoaches'
import { GymCoaches } from '../pages/gym/Coaches'
import { GymCoachDetail } from '../pages/gym/CoachDetail'
import { GymClientDetail } from '../pages/gym/ClientDetail'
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

const router = createBrowserRouter([
  { path: '/', element: <Welcome /> },
  { path: '/welcome', element: <Welcome /> },
  { path: '/login', element: <Login /> },
  { path: '/forgot-password', element: <ForgotPassword /> },
  { path: '/reset-password', element: <ResetPassword /> },
  { path: '/register/client', element: <RegisterClient /> },
  { path: '/register/coach', element: <RegisterCoach /> },
  { path: '/register/gym', element: <RegisterGym /> },

  {
    path: '/client',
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
      { path: 'pay/:bookingId',                element: <ClientPay /> },
      { path: 'booking-confirmed/:bookingId',  element: <ClientBookingConfirmed /> },
      { path: 'class-pay/:classScheduleId',    element: <ClientClassPay /> },
      { path: 'package-pay/:coachProfileId/:coachPackageId', element: <ClientPackagePay /> },
      { path: 'bookings',                      element: <ClientMyBookings /> },
      { path: 'gym/:gymId',                    element: <ClientGymDetail /> },
      { path: 'health',                        element: <ClientHealth /> },
      { path: 'credit',                        element: <ClientCredit /> },
      { path: 'packages',                      element: <ClientMyPackages /> },
      { path: 'memberships',                   element: <ClientMyMemberships /> },
      { path: 'profile',                       element: <ClientProfile /> },
      { path: 'edit-profile',                  element: <ClientEditProfile /> },
    ],
  },

  {
    path: '/coach',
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
      { path: 'bookings/:bookingId/plan',         element: <CoachBookingWorkoutPlan /> },
      { path: 'clients/:clientProfileId/profile', element: <CoachClientDetail /> },
      { path: 'gyms/:gymId',                     element: <CoachGymDetail /> },
      { path: 'templates',                       element: <CoachTemplates /> },
      { path: 'packages',                        element: <CoachPackages /> },
      { path: 'jobs',                            element: <CoachJobBoard /> },
      { path: 'invitations',                     element: <CoachInvitations /> },
      { path: 'profile',                         element: <CoachProfile /> },
    ],
  },

  {
    path: '/gym',
    element: (
      <ProtectedRoute role="GYM_MANAGER">
        <GymLayout />
      </ProtectedRoute>
    ),
    children: [
      { path: 'home',           element: <GymHome /> },
      { path: 'positions',      element: <GymPositions /> },
      { path: 'classes',        element: <GymClasses /> },
      { path: 'browse-coaches', element: <GymBrowseCoaches /> },
      { path: 'coaches',        element: <GymCoaches /> },
      { path: 'coaches/:coachProfileId', element: <GymCoachDetail /> },
      { path: 'clients/:clientProfileId/profile', element: <GymClientDetail /> },
      { path: 'memberships',    element: <GymMemberships /> },
      { path: 'packages',       element: <GymPackages /> },
      { path: 'sessions',       element: <GymSessions /> },
      { path: 'pending-assignments', element: <GymPendingAssignments /> },
      { path: 'profile',        element: <GymProfile /> },
    ],
  },

  {
    path: '/admin',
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
      { path: 'promo-codes',  element: <AdminPromoCodes /> },
      { path: 'create-admin', element: <AdminCreateAdmin /> },
    ],
  },
])

export function AppRouter() {
  const { suspended } = useAuth()
  // Takes priority over every route - a disabled account shouldn't be able
  // to reach any page (including ones already open) until re-enabled.
  if (suspended) return <AccountSuspended />
  return <RouterProvider router={router} />
}
