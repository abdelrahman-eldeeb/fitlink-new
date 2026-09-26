import { api } from './client'

/** Whose home page a banner is on. Each role reads only its own. */
export type BannerAudience = 'CLIENT' | 'COACH' | 'GYM'
export type BannerStatus = 'ACTIVE' | 'INACTIVE'
/** Which app language shows a banner: an Arabic app shows only AR banners,
 *  an English one only EN. Admin writes each language's banners separately. */
export type BannerLanguage = 'EN' | 'AR'
/** Where the banner's button goes — see lib/bannerDestinations.ts. */
export type BannerDestinationType = string
/** The admin table's one-word state. */
export type BannerVisibility = 'LIVE' | 'SCHEDULED' | 'EXPIRED' | 'INACTIVE' | 'TARGET_UNAVAILABLE'

/** What a home page renders — everything comes from the server; the app
 *  hard-codes no banner content. */
export interface BannerResponse {
  id: number
  audience: BannerAudience
  language: BannerLanguage
  title: string
  description?: string | null
  /** Base64 data URL. */
  image: string
  ctaText?: string | null
  destinationType: BannerDestinationType
  destinationId?: number | null
  /** Set for CLASS_DETAILS: a class opens on its gym's timetable. */
  gymId?: number | null
  displayOrder: number
}

export interface AdminBannerResponse extends BannerResponse {
  destinationLabel?: string | null
  status: BannerStatus
  visibility: BannerVisibility
  startsAt?: string | null
  endsAt?: string | null
  createdAt: string
  updatedAt: string
}

export interface SaveBannerRequest {
  audience: BannerAudience
  language: BannerLanguage
  title: string
  description: string | null
  /** null on edit = keep the current image. */
  image: string | null
  ctaText: string | null
  destinationType: BannerDestinationType
  destinationId: number | null
  status: BannerStatus
  startsAt: string | null
  endsAt: string | null
}

export interface BannerTargetOption {
  id: number
  label: string
  detail?: string | null
}

export const bannersApi = {
  /** The signed-in account's own home-page banners in the app's language
   *  ("ar…" → Arabic, anything else English); the server picks the audience
   *  from the session. */
  home: (lang: string) => api.get<BannerResponse[]>(`/api/banners/home?lang=${encodeURIComponent(lang)}`),

  adminList: (audience: BannerAudience, language: BannerLanguage) =>
    api.get<AdminBannerResponse[]>(`/api/admin/banners?audience=${audience}&language=${language}`),
  create: (body: SaveBannerRequest) => api.post<AdminBannerResponse>('/api/admin/banners', body),
  update: (id: number, body: SaveBannerRequest) =>
    api.patch<AdminBannerResponse>(`/api/admin/banners/${id}`, body),
  setStatus: (id: number, status: BannerStatus) =>
    api.patch<AdminBannerResponse>(`/api/admin/banners/${id}/status`, { status }),
  reorder: (audience: BannerAudience, language: BannerLanguage, bannerIds: number[]) =>
    api.post<AdminBannerResponse[]>('/api/admin/banners/reorder', { audience, language, bannerIds }),
  remove: (id: number) => api.delete<void>(`/api/admin/banners/${id}`),
  targets: (destinationType: BannerDestinationType, q: string) =>
    api.get<BannerTargetOption[]>(
      `/api/admin/banners/targets?destinationType=${destinationType}&q=${encodeURIComponent(q)}`),
}
