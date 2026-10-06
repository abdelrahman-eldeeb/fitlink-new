import { useTranslation } from 'react-i18next'

/**
 * The "Looking for…" picture behind sign-up: Welcome shows all of it as the
 * role picker, then zooms into the tapped panel, and that sign-up page opens
 * on the same zoomed frame as its background — so both screens draw it here,
 * from one set of numbers, and the hand-off between them can't drift.
 *
 * Everything is in the picture's own pixels (740×1600). `points` traces each
 * panel between the picture's two white dividers (the tap area); `frame` is
 * the part of that panel the zoom ends on — chosen to sit inside the panel and
 * off its headline as far as a phone-shaped crop allows.
 */
export const JOIN_ART = { src: '/img/join-roles.jpg', w: 740, h: 1600 }

/** Arabic's copy of the picture: the same photo with the three English
 *  headlines softened out (blurred and darkened in place), for the role picker
 *  to draw the translated ones over. A text-free original from the designer
 *  would replace it file for file. */
const JOIN_ART_AR_SRC = '/img/join-roles-ar.jpg'

export function joinArtSrc(language: string | undefined): string {
  return language?.startsWith('ar') ? JOIN_ART_AR_SRC : JOIN_ART.src
}

export type JoinRole = 'client' | 'coach' | 'gym'

export type Box = { x: number; y: number; w: number; h: number }

/**
 * Per panel, in picture pixels: where the headline sits (`textLeft`..
 * `textRight`, one baseline per line — the English one is in the photo, the
 * Arabic one is drawn over the softened patch), and where the small "this way"
 * arrow goes in the panel's bottom corner: bottom-right in English,
 * bottom-left in Arabic. The corners clear the diagonal dividers and stay
 * inside the crop of a short phone (iPhone SE).
 */
export const JOIN_PANELS: {
  role: JoinRole; to: string; points: string; frame: Box
  text: { left: number; right: number; baselines: [number, number] }
  arrow: { ltr: [number, number]; rtl: [number, number] }
}[] = [
  { role: 'client', to: '/register/client', points: '0,0 740,0 740,463 0,649',
    frame: { x: 410, y: 0, w: 300, h: 649 },
    text: { left: 62, right: 515, baselines: [264, 316] },
    arrow: { ltr: [662, 405], rtl: [38, 570] } },
  { role: 'coach', to: '/register/coach', points: '0,649 740,463 740,928 0,1113',
    frame: { x: 433, y: 508, w: 254, h: 552 },
    text: { left: 62, right: 300, baselines: [736, 788] },
    arrow: { ltr: [662, 870], rtl: [38, 1035] } },
  { role: 'gym', to: '/register/gym', points: '0,1113 740,928 740,1600 0,1600',
    frame: { x: 321, y: 1040, w: 258, h: 560 },
    text: { left: 62, right: 385, baselines: [1206, 1256] },
    arrow: { ltr: [662, 1350], rtl: [38, 1350] } },
]

export const FULL_FRAME: Box = { x: 0, y: 0, w: JOIN_ART.w, h: JOIN_ART.h }

/** How soft the background is once zoomed: the frame is a small, upscaled
 *  crop that still carries a little of its headline, and the form sits on it. */
export const JOIN_BLUR_PX = 8

export function panelFor(role: JoinRole) {
  return JOIN_PANELS.find(p => p.role === role)!
}

/** The picture, framed on `frame` and cropped (never letterboxed) to its box. */
export const JOIN_ARROW_PX = 40

export function JoinArt({
  frame,
  className,
  style,
  showImage = true,
  children,
}: {
  frame: Box
  className?: string
  style?: React.CSSProperties
  /** Off while the picture is still being assembled from slices. */
  showImage?: boolean
  children?: React.ReactNode
}) {
  const { i18n } = useTranslation()
  return (
    <svg
      viewBox={`${frame.x} ${frame.y} ${frame.w} ${frame.h}`}
      preserveAspectRatio="xMidYMid slice"
      className={className}
      style={style}
      aria-hidden={children ? undefined : true}
    >
      {showImage && <image href={joinArtSrc(i18n.resolvedLanguage)} width={JOIN_ART.w} height={JOIN_ART.h} />}
      {children}
    </svg>
  )
}
