import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Phone } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { clientsApi } from '../../api/clients'
import { ApiError } from '../../api/client'
import type { ClientDetailResponse } from '../../types'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{value}</span>
    </div>
  )
}

export function GymClientDetail() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { clientProfileId } = useParams()
  const [client, setClient] = useState<ClientDetailResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!clientProfileId) return
    clientsApi.getById(Number(clientProfileId)).then(setClient)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('coach.clientDetail.loadFailed')))
      .finally(() => setLoading(false))
  }, [clientProfileId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (!client) return null

  return (
    <div>
      <TopHeader title={client.fullName} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-full bg-surface-tint-2 flex items-center justify-center
                          text-2xl font-bold text-brand flex-shrink-0">
            {client.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-bold text-ink-900 text-lg">{client.fullName}</p>
          </div>
        </Card>

        {client.phoneNumber && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('coach.clientDetail.contact')}</p>
            <a href={`tel:${client.phoneNumber}`} className="text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <Phone className="w-4 h-4" /> {client.phoneNumber}
            </a>
          </Card>
        )}

        <CollapsibleSection title={t('coach.clientDetail.about')}>
          <InfoRow label={t('auth.field.gender')} value={client.gender ? t(`gender.${client.gender}`, { defaultValue: client.gender }) : null} />
          <InfoRow label={t('auth.field.dateOfBirth')} value={client.dateOfBirth
            ? fmt.date(client.dateOfBirth, {
                year: 'numeric', month: 'long', day: 'numeric' })
            : null} />
          {/* Training background, shown here for the same reason the coach's
              view shows it: a gym taking someone on wants to know where they
              have trained before. The data was already on this response and
              only this screen was leaving it out. Lists, since a client can
              name several of each. */}
          <InfoRow label={t('coach.clientDetail.trainedWith')}
            value={client.previousTrainers?.map(t => t.name).join(', ') || null} />
          <InfoRow label={t('coach.clientDetail.trainsAt')}
            value={client.trainingGyms?.map(g => g.name).join(', ') || null} />
        </CollapsibleSection>
      </div>
    </div>
  )
}
