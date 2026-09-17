import { useEffect, useState } from 'react'

type Tone = 'tile' | 'light' | 'original' | 'brand'

interface FLLogoProps {
  size?: number
  /**
   * `tile` (default) is the app icon — white letters on the brand cyan. It's
   * the default because most screens here are white, and the bare letters are
   * white too, so they need the tile to show up at all.
   *
   * `light` and `brand` recolour the bare letters for surfaces that supply
   * their own contrast — the hero photography uses `light`.
   *
   * `original` paints the bare letters untouched: white on transparency, so
   * only for dark or photographic backgrounds.
   */
  tone?: Tone
  className?: string
}

/** The letters alone, white on transparency, cut by `scripts/trim-logo.py`. */
export const LOGO_MARK_SRC = '/img/logo-mark.png'
/** The same letters composited on the brand cyan, rounded-square. */
export const LOGO_TILE_SRC = '/img/logo-tile.png'

const TONE_COLOR: Record<'light' | 'brand', string> = {
  light: '#FFFFFF',
  // The token, not teal-500: bare letters are thin strokes, and #00C4CC is
  // 2.15:1 on white. The token is 5.64:1 and lightens in dark mode.
  brand: 'var(--color-brand)',
}

export function FLLogo({ size = 40, tone = 'tile', className = '' }: FLLogoProps) {
  if (tone === 'tile' || tone === 'original') {
    const tile = tone === 'tile'
    return (
      <img
        src={tile ? LOGO_TILE_SRC : LOGO_MARK_SRC}
        alt="FitLink"
        width={size}
        height={size}
        /* contain, not cover: the bare mark is wider than it is tall, and
           cropping it would clip the L. */
        className={`inline-block shrink-0 object-contain ${className}`}
        style={{ width: size, height: size }}
      />
    )
  }
  return <TintedMark size={size} color={TONE_COLOR[tone]} className={className} />
}

/**
 * Recoloured rendering, for surfaces where plain white letters would not read
 * or should take a different colour.
 *
 * Done as a CSS mask, so the alpha channel supplies the shape and the colour
 * comes from `backgroundColor`: the silhouette stays pixel-for-pixel the
 * artwork's, it just takes a single legible colour.
 */
function TintedMark({
  size,
  color,
  className,
}: {
  size: number
  color: string
  className: string
}) {
  // A mask whose image 404s resolves to `none`, which paints the element as a
  // solid coloured square — worse than showing nothing. So the asset is probed
  // first and the mask only applied once it is known to exist.
  const [ready, setReady] = useState(false)

  useEffect(() => {
    let cancelled = false
    const probe = new Image()
    probe.onload = () => { if (!cancelled) setReady(true) }
    probe.src = LOGO_MARK_SRC
    return () => { cancelled = true }
  }, [])

  const mask = `url(${LOGO_MARK_SRC}) center / contain no-repeat`

  return (
    <span
      role="img"
      aria-label="FitLink"
      className={`inline-block shrink-0 ${className}`}
      style={{
        width: size,
        height: size,
        ...(ready ? { backgroundColor: color, WebkitMask: mask, mask } : null),
      }}
    />
  )
}
