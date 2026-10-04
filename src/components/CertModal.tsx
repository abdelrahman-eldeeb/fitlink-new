import { lazy, Suspense, useCallback, useEffect, useRef } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import type { CertificationResponse } from '../api/certifications'
import { useTranslation } from 'react-i18next'
import { Dialog } from './Dialog'
import { ArrowLeftIcon } from './Icons'
import { Spinner } from './Spinner'
import { fileSrc, isImageDoc } from '../lib/storedFile'
import { isNativeApp } from '../lib/platform'

const PdfPages = lazy(() => import('./PdfPages').then(m => ({ default: m.PdfPages })))

/**
 * Full-screen viewer for a certification document — a screen of its own with
 * a Back button, laid out clear of the notch.
 *
 * Opening it pushes a history entry (the current location with
 * `certViewer: true` added to its state, so a sub-view held in state, like the
 * coach profile's Certifications, survives). Back — this button, the phone's
 * Back or an iOS edge swipe — pops that entry, which is what closes it, and
 * leaves the user on the screen they opened it from.
 *
 * Images render inline. A PDF goes in an iframe in a browser, but inside the
 * iOS app it is drawn page by page with pdf.js (see PdfPages for why).
 *
 * Its own component because three screens show the same document — a client
 * checking a coach out, a gym vetting one, and the coach looking at what they
 * submitted.
 */
export function CertModal({
  cert, onClose,
}: {
  cert: CertificationResponse
  onClose: () => void
}) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const location = useLocation()
  const isImage = isImageDoc(cert?.pdfData, cert?.contentType)
  const src = fileSrc(cert?.pdfData)

  const open = !!(location.state as { certViewer?: boolean } | null)?.certViewer
  const pushed = useRef(false)
  useEffect(() => {
    // The ref keeps StrictMode's double effect from pushing two entries.
    if (pushed.current) return
    pushed.current = true
    navigate(location.pathname + location.search,
      { state: { ...((location.state as object | null) ?? {}), certViewer: true } })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  // Our entry has been popped (any kind of Back): tell the screen to unmount us.
  const seenOpen = useRef(false)
  useEffect(() => {
    if (open) seenOpen.current = true
    else if (seenOpen.current) onClose()
  }, [open, onClose])

  const back = useCallback(() => navigate(-1), [navigate])

  return (
    <Dialog label={cert.title} onClose={back}
      className="fixed inset-0 z-[60] flex flex-col bg-surface max-w-[430px] mx-auto">
      <div className="flex items-center gap-3 px-4 pb-3 border-b border-ink-100 flex-shrink-0"
        style={{ paddingTop: 'max(0.75rem, env(safe-area-inset-top))' }}>
        <button type="button" onClick={back} aria-label={t('common.goBack')}
          className="w-11 h-11 shrink-0 flex items-center justify-center rounded-full bg-ink-100 hover:bg-ink-300 transition-colors">
          <ArrowLeftIcon size={18} />
        </button>
        <p className="text-base font-bold text-ink-900 truncate">{cert.title}</p>
      </div>
      <div className="flex-1 overflow-auto overscroll-contain bg-ink-100 flex items-start justify-center"
        style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
        {isImage && src ? (
          <img src={src} alt={cert.title} className="max-w-full h-auto" />
        ) : src && isNativeApp() ? (
          <Suspense fallback={<div className="pt-16"><Spinner /></div>}>
            <PdfPages src={src} />
          </Suspense>
        ) : src ? (
          <iframe src={src} title={cert.title}
            className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        ) : (
          <p className="text-sm text-ink-500 mt-8">{t('cert.notAvailable')}</p>
        )}
      </div>
    </Dialog>
  )
}
