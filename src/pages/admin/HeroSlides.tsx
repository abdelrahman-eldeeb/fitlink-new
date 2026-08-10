import { useRef, useState } from 'react'
import { Camera } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { fileToScaledDataUrl, readImageSize } from '../../lib/image'
import { heroSlidesApi } from '../../api/heroSlides'
import type { HeroSlot, HeroSlideResponse } from '../../api/heroSlides'
import { ApiError } from '../../api/client'

/**
 * What a hero photo has to be to fill the screen without being butchered.
 *
 * The sign-up shell is roughly 9:19.5 and the image is `object-cover`, so a
 * squarer photo isn't refused for being ugly — it's refused because covering a
 * tall frame with a wide picture throws away its sides. At 3:4 that is ~38% of
 * the width gone, which the uploader can't predict and the app can't undo.
 *
 * The accepted band is wider than the ideal ratio on purpose: phones run from
 * about 0.45 (Pixel) to 0.56 (iPhone SE), so demanding one exact ratio would
 * reject photos that look right on most devices.
 */
const HERO = {
  minWidth: 1080,
  minHeight: 1920,
  minRatio: 0.40,   // narrower than this and the top and bottom get cut
  maxRatio: 0.60,   // wider than this and the sides get cut
  ideal: '1290 × 2796',
}

/** A human explanation of why this image won't work, or null if it will. */
function heroProblem(width: number, height: number): string | null {
  const ratio = width / height
  const dims = `${width} × ${height}`

  if (height <= width) {
    return `That photo is ${dims} — landscape. Hero slides fill a tall phone screen, `
      + `so they need to be portrait. Try ${HERO.ideal}.`
  }
  if (ratio > HERO.maxRatio) {
    const lost = Math.round((1 - HERO.maxRatio / ratio) * 100)
    return `That photo is ${dims}, too wide for a full-screen slide — roughly ${lost}% `
      + `of its width would be cropped away. Try ${HERO.ideal}.`
  }
  if (ratio < HERO.minRatio) {
    return `That photo is ${dims}, too tall and narrow — its top and bottom would be `
      + `cropped away. Try ${HERO.ideal}.`
  }
  if (width < HERO.minWidth || height < HERO.minHeight) {
    return `That photo is ${dims}, too small for a full-screen slide and would look `
      + `soft. It needs at least ${HERO.minWidth} × ${HERO.minHeight}; ${HERO.ideal} is ideal.`
  }
  return null
}

/** Mirrors the copy baked into the sign-up screen, so the admin can see which
 *  headline each image will sit behind before choosing it. */
const SLOT_COPY: Record<HeroSlot, { title: string; headline: string }> = {
  CLIENT_COACH: { title: 'Slide 1 — Clients looking for a coach', headline: '"Discover a great new coach"' },
  CLIENT_GYM:   { title: 'Slide 2 — Clients looking for a gym',   headline: '"Meet your next favorite gym"' },
  COACH:        { title: 'Slide 3 — Coaches',                     headline: '"Grow your client base"' },
  GYM:          { title: 'Slide 4 — Gyms',                        headline: '"Fill your gym and all its classes"' },
}

/** Display order, and the authoritative list of what this build can render. */
const SLOT_ORDER = Object.keys(SLOT_COPY) as HeroSlot[]

export function AdminHeroSlides() {
  const { showToast } = useToast()
  const [error, setError] = useState<string | null>(null)
  const [uploading, setUploading] = useState<HeroSlot | null>(null)
  const [rejected, setRejected] = useState<Partial<Record<HeroSlot, string>>>({})

  const slidesSection = useSection(
    () => heroSlidesApi.list(),
    [],
    [] as HeroSlideResponse[],
    'Could not load the sign-up slides.',
  )

  // A slot the server knows but this build doesn't means the two are out of
  // step — worth saying so plainly rather than quietly dropping the row.
  const unknownSlots = slidesSection.data
    .map(s => s.slot)
    .filter(slot => !SLOT_ORDER.includes(slot))
  const staleApi = unknownSlots.length > 0

  async function handleUpload(slot: HeroSlot, file: File) {
    setUploading(slot)
    setError(null)
    setRejected(prev => ({ ...prev, [slot]: undefined }))
    try {
      // Measured from the file's own pixels, before any downscaling, so the
      // message can quote what the admin actually picked.
      const { width, height } = await readImageSize(file)
      const problem = heroProblem(width, height)
      if (problem) {
        setRejected(prev => ({ ...prev, [slot]: problem }))
        return
      }

      // Downscaled first — see lib/image.ts. These are full-screen, so they get
      // the taller ceiling rather than the card-sized default.
      const image = await fileToScaledDataUrl(file, 1600)
      const updated = await heroSlidesApi.update(slot, image)
      // Append rather than only map: if the server's list didn't include this
      // slot (an older backend that predates it), `map` matches nothing and the
      // upload silently fails to appear even though it saved.
      slidesSection.setData(prev =>
        prev.some(s => s.slot === slot)
          ? prev.map(s => (s.slot === slot ? updated : s))
          : [...prev, updated])
      showToast('Slide updated')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload this slide.')
    } finally {
      setUploading(null)
    }
  }

  return (
    <div>
      <TopHeader title="Sign-up Slideshow" subtitle="The four photos new visitors see first" />
      {error && <ErrorBanner message={error} />}
      <div className="px-5 space-y-4 pb-8">
        <Card>
          <p className="text-sm text-ink-700">
            Each photo fills the whole screen behind its headline, so it has to be
            portrait — <strong>{HERO.ideal}</strong> loses nothing. Keep the subject
            in the middle: the top is covered by the logo and headline, the bottom
            by the button. Dark images read best, since a scrim is laid over them so
            white text stays legible. Anything too wide or too small is refused
            rather than silently cropped.
          </p>
        </Card>

        <SectionBody section={slidesSection} rows={4}>
          {staleApi && (
            <div role="alert" className="bg-amber-50 border border-amber-100 text-amber-800
                                         text-xs rounded-xl px-4 py-3 mb-4 leading-relaxed">
              The server is returning slide slots this build doesn't know
              ({unknownSlots.join(', ')}), which means the backend is running older
              code than the app. Restart it — until then the slides below may not
              match what visitors actually see.
            </div>
          )}

          {/* Driven off the slots this build knows, not off whatever the server
              sends. A server that is ahead or behind on the slot list then costs
              a missing row or an ignored one, rather than a crashed page. */}
          {SLOT_ORDER.map(slot => {
            const slide = slidesSection.data.find(s => s.slot === slot)
              ?? { slot, image: null }
            return (
              <SlideRow
                key={slot}
                slide={slide}
                busy={uploading === slot}
                rejected={rejected[slot]}
                onPick={file => handleUpload(slot, file)}
              />
            )
          })}
        </SectionBody>
      </div>
    </div>
  )
}

function SlideRow({
  slide,
  busy,
  rejected,
  onPick,
}: {
  slide: HeroSlideResponse
  busy: boolean
  /** Why the last pick was refused — shown against this slide, not page-top. */
  rejected?: string
  onPick: (file: File) => void
}) {
  const fileRef = useRef<HTMLInputElement>(null)
  const copy = SLOT_COPY[slide.slot]

  return (
    <div className="mb-4">
      <p className="font-semibold text-ink-900">{copy.title}</p>
      <p className="text-xs text-ink-500 mt-0.5 mb-2">{copy.headline}</p>

      <button
        type="button"
        onClick={() => fileRef.current?.click()}
        disabled={busy}
        aria-label={slide.image ? `Replace ${copy.title}` : `Add a photo for ${copy.title}`}
        /* 9:19.5 preview, the shape it actually renders in — a 16:9 thumbnail
           would hide how much of the photo gets cropped on a phone. */
        className="relative w-full max-w-[168px] rounded-card overflow-hidden bg-ink-100
                   flex items-center justify-center"
        style={{ aspectRatio: '9 / 19.5' }}
      >
        {slide.image
          ? <img src={slide.image} alt="" className="absolute inset-0 w-full h-full object-cover" />
          : <span className="text-xs text-ink-500 px-3 text-center">No photo yet</span>}

        <span className="absolute inset-x-0 bottom-0 py-2 bg-black/55 flex items-center
                         justify-center gap-1.5 text-white text-xs font-semibold">
          {busy ? <Spinner inline tone="light" /> : <Camera className="w-3.5 h-3.5" />}
          {busy ? 'Uploading…' : slide.image ? 'Replace' : 'Add photo'}
        </span>
      </button>

      {rejected && (
        <p role="alert" className="text-xs text-red-600 mt-2 max-w-[19rem] leading-relaxed">
          {rejected}
        </p>
      )}

      <input
        ref={fileRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={e => {
          const file = e.target.files?.[0]
          if (file) onPick(file)
          e.target.value = ''
        }}
      />
    </div>
  )
}
