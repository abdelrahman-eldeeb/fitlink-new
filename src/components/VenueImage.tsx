import { useState } from 'react'
import { venueImage } from '../lib/venueImage'

/**
 * The image on a venue or coach card. Renders the record's own photo when it
 * has one and a branded gradient carrying its initial when it doesn't — the
 * gradient being the intended treatment, not a stand-in for missing artwork.
 * `onError` falls back to it too, so a dead image URL never leaves a
 * broken-image icon.
 *
 * The wrapper reserves its own aspect ratio so the surrounding list never
 * reflows as pictures arrive (CLS).
 */
export function VenueImage({
  name,
  image,
  aspect = '16/9',
  className = '',
  rounded = 'rounded-card',
  fallbackIcon,
  children,
}: {
  name: string
  image?: string | null
  aspect?: '16/9' | '4/3' | '1/1'
  className?: string
  rounded?: string
  /** Drawn on the gradient instead of the initial — for the home screen's
   *  photo-led rails, where a giant letter would be the card's whole face. */
  fallbackIcon?: React.ReactNode
  /** Overlaid content — a rating chip, a favourite toggle. */
  children?: React.ReactNode
}) {
  const resolved = venueImage(name, image)
  const [failed, setFailed] = useState(false)
  const showImage = resolved.src && !failed

  return (
    <div
      className={`relative overflow-hidden bg-ink-100 ${rounded} ${className}`}
      style={{ aspectRatio: aspect.replace('/', ' / ') }}
    >
      {showImage ? (
        <img
          src={resolved.src}
          alt=""
          loading="lazy"
          decoding="async"
          onError={() => setFailed(true)}
          className="absolute inset-0 w-full h-full object-cover"
        />
      ) : (
        <div
          className="absolute inset-0 flex items-center justify-center"
          style={{ background: resolved.gradient }}
        >
          {fallbackIcon ? (
            <span className="text-white/55">{fallbackIcon}</span>
          ) : (
            <span className="text-white/90 text-3xl font-bold tracking-tight rtl:tracking-normal">
              {resolved.initial}
            </span>
          )}
        </div>
      )}

      {/* Bottom scrim: white overlay text stays legible whatever the photo does. */}
      <div className="absolute inset-x-0 bottom-0 h-2/5 bg-gradient-to-t from-black/55 to-transparent" />
      {children}
    </div>
  )
}
