import { useEffect, useState } from 'react'
import { FileText, Check, X } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { api } from '../../api/client'
import { ApiError } from '../../api/client'

interface PendingDocument {
  id: number
  documentType: 'COACH_CERTIFICATION' | 'HEALTH_NOTE_PDF'
  entityId: number
  entityName: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
  /** Certifications only. NUTRITION is the one that grants a capability rather
   *  than just filing a document: approving it lets the coach sell packages
   *  with a diet plan and write those plans. */
  kind: 'TRAINING' | 'NUTRITION' | null
}

interface DocumentDetail extends PendingDocument {
  pdfBase64: string
}

const statusTone = (s: string) =>
  s === 'APPROVED' ? 'teal' : s === 'REJECTED' ? 'red' : 'amber'

const docApi = {
  list: (status?: string) =>
    api.get<PendingDocument[]>(`/api/admin/documents${status ? `?status=${status}` : ''}`),
  getDetail: (type: string, id: number) =>
    api.get<DocumentDetail>(
      type === 'COACH_CERTIFICATION'
        ? `/api/admin/documents/certification/${id}`
        : `/api/admin/documents/health-note/${id}`
    ),
  review: (type: string, id: number, decision: string, reason?: string) =>
    api.patch<PendingDocument>(
      type === 'COACH_CERTIFICATION'
        ? `/api/admin/documents/certification/${id}/review`
        : `/api/admin/documents/health-note/${id}/review`,
      { decision, reason: reason ?? '' }
    ),
}

// Builds a viewable data URL from whatever format is stored:
// - New format: full data URL already e.g. "data:image/jpeg;base64,..."
// - Legacy format: bare base64 → assume PDF
// Guarded: the API omits null fields entirely, so an absent document arrives as
// undefined despite the string type. Without this an exception white-screens the
// whole admin route — there is no error boundary above it.
function toDataUrl(raw: string): string {
  if (!raw) return ''
  return raw.startsWith('data:') ? raw : `data:application/pdf;base64,${raw}`
}

function isImage(raw: string): boolean {
  return !!raw && raw.startsWith('data:image/')
}

function DocumentViewer({ title, raw, onClose }: { title: string; raw: string; onClose: () => void }) {
  const url = toDataUrl(raw)
  return (
    <Dialog label={title} onClose={onClose} className="fixed inset-0 z-50 flex flex-col bg-surface">
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button onClick={onClose} className="flex items-center gap-1 text-sm font-semibold text-brand">
          ← Back
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{title}</p>
      </div>
      <div className="flex-1 overflow-auto bg-ink-50 flex items-start justify-center">
        {!url ? (
          <p className="text-sm text-ink-500 p-8">This document could not be loaded.</p>
        ) : isImage(url) ? (
          <img src={url} alt={title} className="max-w-full h-auto" />
        ) : (
          <iframe src={url} title={title} className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        )}
      </div>
    </Dialog>
  )
}

type FilterTab = 'PENDING' | 'ALL'

export function AdminDocuments() {
  const [docs, setDocs]           = useState<PendingDocument[]>([])
  const [loading, setLoading]     = useState(true)
  const [error, setError]         = useState<string | null>(null)
  const [busyId, setBusyId]       = useState<string | null>(null)
  const [filter, setFilter]       = useState<FilterTab>('PENDING')
  const [rejectingDoc, setRejectingDoc] = useState<PendingDocument | null>(null)
  const [viewingDoc, setViewingDoc] = useState<{ title: string; raw: string } | null>(null)

  function load() {
    setLoading(true)
    docApi.list(filter === 'PENDING' ? 'PENDING' : undefined)
      .then(setDocs)
      .catch(() => setError('Could not load documents.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [filter])

  async function viewDocument(doc: PendingDocument) {
    const key = `${doc.documentType}-${doc.entityId}`
    setBusyId(key)
    try {
      const detail = await docApi.getDetail(doc.documentType, doc.entityId)
      setViewingDoc({ title: doc.entityName, raw: detail.pdfBase64 })
    } catch (err) {
      setError('Could not load document.')
    } finally {
      setBusyId(null)
    }
  }

  async function approve(doc: PendingDocument) {
    const key = `${doc.documentType}-${doc.entityId}`
    setBusyId(key); setError(null)
    try {
      const updated = await docApi.review(doc.documentType, doc.entityId, 'APPROVED')
      setDocs(prev => prev.map(d =>
        d.documentType === doc.documentType && d.entityId === doc.entityId ? updated : d
      ))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve.')
    } finally { setBusyId(null) }
  }

  async function handleReject(reason: string) {
    if (!rejectingDoc) return
    const doc = rejectingDoc
    setRejectingDoc(null)
    const key = `${doc.documentType}-${doc.entityId}`
    setBusyId(key); setError(null)
    try {
      const updated = await docApi.review(doc.documentType, doc.entityId, 'REJECTED', reason)
      setDocs(prev => prev.map(d =>
        d.documentType === doc.documentType && d.entityId === doc.entityId ? updated : d
      ))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject.')
    } finally { setBusyId(null) }
  }

  const pending = docs.filter(d => d.status === 'PENDING').length

  return (
    <div>
      {viewingDoc && (
        <DocumentViewer title={viewingDoc.title} raw={viewingDoc.raw} onClose={() => setViewingDoc(null)} />
      )}
      <TopHeader
        title="Documents"
        subtitle={pending > 0 ? `${pending} pending review` : 'All reviewed'}
        showBack={false}
      />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}

        <div className="flex gap-2 mb-4">
          {(['PENDING', 'ALL'] as FilterTab[]).map(f => (
            <button key={f} onClick={() => setFilter(f)}
              className={`flex-1 h-11 rounded-pill text-sm font-semibold ${
                filter === f ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
              }`}>
              {f === 'PENDING' ? 'Pending' : 'All'}
            </button>
          ))}
        </div>

        {loading ? <SkeletonList rows={3} /> : docs.length === 0 ? (
          <EmptyState icon={<FileText className="w-6 h-6 text-brand" />}
            title={filter === 'PENDING' ? 'No documents pending' : 'No documents uploaded yet'} />
        ) : (
          <div className="space-y-3">
            {docs.map(doc => {
              const key    = `${doc.documentType}-${doc.entityId}`
              const isBusy = busyId === key
              return (
                <Card key={key}>
                  <div className="flex justify-between items-start mb-2">
                    <div>
                      <p className="font-semibold text-ink-900">{doc.entityName}</p>
                      <p className="text-xs text-ink-500">
                        {doc.documentType === 'COACH_CERTIFICATION'
                          ? doc.kind === 'NUTRITION'
                            ? 'Nutrition Certification — approving unlocks diet plans'
                            : 'Coach Certification (training)'
                          : 'Health Note Attachment'}
                      </p>
                    </div>
                    <Badge tone={statusTone(doc.status) as any}>{doc.status}</Badge>
                  </div>

                  {doc.status === 'REJECTED' && doc.rejectionReason && (
                    <div className="bg-red-50 rounded-xl p-2 mb-2">
                      <p className="text-xs text-red-700">Reason: {doc.rejectionReason}</p>
                    </div>
                  )}

                  <div className="flex gap-3 flex-wrap">
                    <button onClick={() => viewDocument(doc)} disabled={isBusy}
                      className="py-2 -my-2 text-xs font-semibold text-brand underline">
                      {isBusy ? 'Loading…' : 'View document'}
                    </button>

                    {doc.status !== 'APPROVED' && (
                      <button onClick={() => approve(doc)} disabled={isBusy}
                        className="py-2 -my-2 text-xs font-semibold text-brand inline-flex items-center gap-1">
                        <Check className="w-3.5 h-3.5" /> Approve
                      </button>
                    )}
                    {doc.status !== 'REJECTED' && (
                      <button onClick={() => setRejectingDoc(doc)} disabled={isBusy}
                        className="py-2 -my-2 text-xs font-semibold text-red-600 inline-flex items-center gap-1">
                        <X className="w-3.5 h-3.5" /> Reject
                      </button>
                    )}
                  </div>
                </Card>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal open={rejectingDoc !== null} title="Reject document"
        label="Reason (shown to the uploader)"
        onCancel={() => setRejectingDoc(null)}
        onConfirm={handleReject} />
    </div>
  )
}
