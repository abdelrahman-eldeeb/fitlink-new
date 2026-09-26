import type { BannerAudience, BannerResponse } from '../api/banners'

/**
 * Where each banner destination leads, and what admin calls it.
 *
 * The server stores intent (BannerDestination.java), never a URL; this file is
 * the one place that turns intent into a route. Every destination belongs to
 * one audience — the server refuses a coach banner that points at the client
 * coach search — except NONE, which has no button.
 */
interface Destination {
  audience: BannerAudience | null
  label: string
  /** What the entity picker searches, for destinations that open one record. */
  target?: 'coach' | 'gym' | 'class'
  to: (b: Pick<BannerResponse, 'destinationId' | 'gymId'>) => string | null
}

export const BANNER_DESTINATIONS: Record<string, Destination> = {
  NONE: { audience: null, label: 'No button (announcement)', to: () => null },

  COACH_LIST:    { audience: 'CLIENT', label: 'Coach search', to: () => '/client/explore?tab=coaches' },
  COACH_PROFILE: { audience: 'CLIENT', label: "A coach's profile", target: 'coach',
                   to: b => (b.destinationId ? `/client/coach/${b.destinationId}` : null) },
  GYM_LIST:      { audience: 'CLIENT', label: 'Gym search', to: () => '/client/explore?tab=gyms' },
  GYM_PROFILE:   { audience: 'CLIENT', label: "A gym's page", target: 'gym',
                   to: b => (b.destinationId ? `/client/gym/${b.destinationId}` : null) },
  CLASS_LIST:    { audience: 'CLIENT', label: 'Class search (gyms with classes)',
                   to: () => '/client/explore?tab=gyms&withClasses=1' },
  CLASS_DETAILS: { audience: 'CLIENT', label: 'A class', target: 'class',
                   to: b => (b.gymId ? `/client/gym/${b.gymId}?panel=classes` : null) },

  MY_PACKAGES:     { audience: 'COACH', label: 'My packages', to: () => '/coach/packages' },
  MY_AVAILABILITY: { audience: 'COACH', label: 'Availability', to: () => '/coach/availability' },
  MY_CLASSES:      { audience: 'COACH', label: 'My classes', to: () => '/coach/classes' },
  HIRING:          { audience: 'COACH', label: 'Gym jobs & invitations', to: () => '/coach/hiring' },
  EARNINGS:        { audience: 'COACH', label: 'Earnings', to: () => '/coach/earnings' },
  FIND_CLIENTS:    { audience: 'COACH', label: 'Find clients', to: () => '/coach/browse-clients' },
  TEMPLATES:       { audience: 'COACH', label: 'Workout templates', to: () => '/coach/templates' },

  GYM_CLASSES:     { audience: 'GYM', label: 'Classes', to: () => '/gym/classes' },
  GYM_MEMBERSHIPS: { audience: 'GYM', label: 'Memberships', to: () => '/gym/memberships' },
  GYM_PACKAGES:    { audience: 'GYM', label: 'Packages', to: () => '/gym/packages' },
  GYM_COACHES:     { audience: 'GYM', label: 'Coaches', to: () => '/gym/coaches' },
  FIND_COACHES:    { audience: 'GYM', label: 'Find coaches', to: () => '/gym/browse-coaches' },
  GYM_REVENUE:     { audience: 'GYM', label: 'Revenue', to: () => '/gym/revenue' },
  GYM_TOUR:        { audience: 'GYM', label: '360° tour', to: () => '/gym/tour' },
}

/** The destinations admin may pick for one home page, NONE first. */
export function destinationsFor(audience: BannerAudience): [string, Destination][] {
  return Object.entries(BANNER_DESTINATIONS)
    .filter(([, d]) => d.audience === null || d.audience === audience)
}

/** The route a banner opens, or null for no button / a destination this
 *  build does not know (a newer server) — the banner then shows without one. */
export function bannerHref(b: Pick<BannerResponse, 'destinationType' | 'destinationId' | 'gymId'>): string | null {
  return BANNER_DESTINATIONS[b.destinationType]?.to(b) ?? null
}
