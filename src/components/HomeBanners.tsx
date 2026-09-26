import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { bannersApi } from '../api/banners'
import type { BannerResponse } from '../api/banners'
import { BannerCarousel } from './BannerCard'

/**
 * The signed-in account's own home-page banners (client, coach or gym — the
 * server decides which from the session), in the app's current language:
 * switching to Arabic swaps in the Arabic banners admin wrote, and back.
 *
 * Nothing renders until they arrive, and a failed load renders nothing: a
 * promotion is never worth an error box on someone's home screen.
 */
export function HomeBanners({ className }: { className?: string }) {
  const { i18n } = useTranslation()
  const lang = i18n.language
  const [banners, setBanners] = useState<BannerResponse[]>([])

  useEffect(() => {
    let live = true
    bannersApi.home(lang)
      .then(list => { if (live) setBanners(list) })
      .catch(() => { /* no banners is a fine home page */ })
    return () => { live = false }
  }, [lang])

  return <BannerCarousel banners={banners} className={className} />
}
