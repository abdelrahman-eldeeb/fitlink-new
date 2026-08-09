import { api } from './client'

/**
 * The sign-up slideshow's slots, in display order.
 *
 * Clients get two: they arrive looking for either a coach or a gym, and one
 * slide can only sell one of those. Coaches and gyms get one each.
 */
export type HeroSlot = 'CLIENT_COACH' | 'CLIENT_GYM' | 'COACH' | 'GYM'

export interface HeroSlideResponse {
  slot: HeroSlot
  /** Base64 data URL, or null where the admin hasn't uploaded one yet. */
  image: string | null
}

export const heroSlidesApi = {
  /** Called by the sign-up screen before any account exists, so it must stay
   *  reachable without a session. */
  list: () => api.get<HeroSlideResponse[]>('/api/hero-slides'),

  update: (slot: HeroSlot, image: string) =>
    api.put<HeroSlideResponse>(`/api/hero-slides/${slot}`, { image }),
}
