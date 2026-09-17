import type { CertificationResponse } from '../api/certifications'
import { useTranslation } from 'react-i18next'
import { Dialog } from './Dialog'

/**
 * Full-screen viewer for a certification document.
 *
 * Images render inline; anything else (in practice a PDF) goes in an iframe,
 * since pdfData is a data URL either way and the browser picks the renderer.
 *
 * Its own component because three screens show the same document — a client
 * checking a coach out, a gym vetting one, and the coach looking at what they
 * submitted — and the first two had already grown identical private copies.
 */
export function CertModal({
  cert, onClose,
}: {
  cert: CertificationResponse
  onClose: () => void
}) {
  const { t } = useTranslation()
  const isImage = cert?.pdfData?.startsWith('data:image/') ?? false

  return (
    <Dialog label={cert.title} onClose={onClose} className="fixed inset-0 z-50 flex flex-col bg-surface">
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button type="button" onClick={onClose} className="flex items-center gap-1 text-sm font-semibold text-brand">
          <span aria-hidden="true" className="rtl:rotate-180">←</span> {t('common.back')}
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{cert.title}</p>
      </div>
      <div className="flex-1 overflow-auto bg-ink-50 flex items-start justify-center">
        {isImage && cert.pdfData ? (
          <img src={cert.pdfData} alt={cert.title} className="max-w-full h-auto" />
        ) : cert.pdfData ? (
          <iframe src={cert.pdfData} title={cert.title}
            className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        ) : (
          <p className="text-sm text-ink-500 mt-8">{t('cert.notAvailable')}</p>
        )}
      </div>
    </Dialog>
  )
}
