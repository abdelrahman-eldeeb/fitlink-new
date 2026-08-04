import { api } from './client'

/** The three audiences the sign-up slideshow introduces, in display order. */
export type HeroSlot = 'CLIENT' | 'COACH' | 'GYM'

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
