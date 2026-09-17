import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Download } from 'lucide-react'
import { useToast } from './Toast'
import { ApiError } from '../api/client'

/**
 * Downloads a PDF report.
 *
 * A button, not a link. The API authenticates with a bearer header, and a
 * browser never sends one on a plain navigation, so the old
 * `<a href="/api/…/export">` opened a new tab onto a 401 — gym Revenue and coach
 * Earnings both (gym click-through, 2026-09-16). This fetches the file with the
 * header and saves it.
 */
export function ExportPdfButton({ load, filename }: {
  load: () => Promise<Blob>
  filename: string
}) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const [busy, setBusy] = useState(false)

  async function handleClick() {
    setBusy(true)
    try {
      const url = URL.createObjectURL(await load())
      const link = document.createElement('a')
      link.href = url
      link.download = filename
      document.body.appendChild(link)
      link.click()
      link.remove()
      // Not revoked at once: some browsers start the save a moment later.
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    } catch (err) {
      showToast(err instanceof ApiError && err.status !== 500 ? err.message : t('reports.exportFailed'), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <button type="button" onClick={handleClick} disabled={busy} aria-busy={busy}
      className="w-full h-11 rounded-pill bg-ink-900 text-surface text-sm font-semibold
                 flex items-center justify-center gap-2 disabled:opacity-60">
      <Download className="w-4 h-4" aria-hidden="true" />
      {busy ? t('reports.exporting') : t('reports.exportPdf')}
    </button>
  )
}
