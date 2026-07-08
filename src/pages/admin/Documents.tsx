import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { api } from '../../api/client'
import { ApiError } from '../../api/client'

interface PendingDocument {
  id: number
  documentType: 'COACH_CERTIFICATION' | 'HEALTH_NOTE_PDF'
  entityId: number
  entityName: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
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
function toDataUrl(raw: string): string {
  return raw.startsWith('data:') ? raw : `data:application/pdf;base64,${raw}`
}

function isImage(raw: string): boolean {
  return raw.startsWith('data:image/')
}

type FilterTab = 'PENDING' | 'ALL'

export function AdminDocuments() {
  const [docs, setDocs]           = useState<PendingDocument[]>([])
  const [loading, setLoading]     = useState(true)
  const [error, setError]         = useState<string | null>(null)
  const [busyId, setBusyId]       = useState<string | null>(null)
  const [filter, setFilter]       = useState<FilterTab>('PENDING')
  const [rejectingDoc, setRejectingDoc] = useState<PendingDocument | null>(null)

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
      const url  = toDataUrl(detail.pdfBase64)
      const img  = isImage(url)
      const win  = window.open()
      if (win) {
        if (img) {
          // Image: render directly so admin can see the certificate photo
          win.document.write(
            `<body style="margin:0;background:#111;display:flex;justify-content:center;align-items:flex-start;min-height:100vh">
               <img src="${url}" style="max-width:100%;height:auto;display:block" />
             </body>`
          )
        } else {
          // PDF: embed in iframe
          win.document.write(
            `<iframe src="${url}" style="width:100%;height:100vh;border:none"></iframe>`
          )
        }
      }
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
              className={`flex-1 h-10 rounded-pill text-sm font-semibold ${
                filter === f ? 'bg-teal-600 text-white' : 'bg-ink-100 text-ink-500'
              }`}>
              {f === 'PENDING' ? 'Pending' : 'All'}
            </button>
          ))}
        </div>

        {loading ? <Spinner /> : docs.length === 0 ? (
          <EmptyState icon="📄"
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
                          ? 'Coach Certification'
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
                      className="text-xs font-semibold text-teal-700 underline">
                      {isBusy ? 'Loading…' : 'View document'}
                    </button>

                    {doc.status !== 'APPROVED' && (
                      <button onClick={() => approve(doc)} disabled={isBusy}
                        className="text-xs font-semibold text-teal-700">
                        ✓ Approve
                      </button>
                    )}
                    {doc.status !== 'REJECTED' && (
                      <button onClick={() => setRejectingDoc(doc)} disabled={isBusy}
                        className="text-xs font-semibold text-red-600">
                        ✗ Reject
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
