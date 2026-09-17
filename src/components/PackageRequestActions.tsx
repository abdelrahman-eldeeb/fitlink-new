import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Apple, Dumbbell, ShoppingBasket } from 'lucide-react'
import { useFormat } from '../lib/format'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { TextField, TextArea } from './Fields'
import { useToast } from './Toast'
import { nutritionApi } from '../api/nutrition'
import { groceryApi } from '../api/grocery'
import { workoutRequestsApi } from '../api/workoutRequests'
import { ApiError } from '../api/client'
import type { ClientPackageResponse, RequestableSessionResponse } from '../types'

/** Which of the three the client is asking for. */
type Ask = 'diet' | 'grocery' | 'workout'

/**
 * The day the user means, in their own timezone — `toISOString()` would hand
 * back yesterday before 2am in Egypt. Same rule the diet screen uses.
 */
function isoDate(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/**
 * The three "ask my coach for something" actions, on a package card.
 *
 * <p>They are gated differently on purpose, because they are entitled
 * differently. Diet plans and grocery lists are what the package includes, so
 * they appear only when it includes a diet plan and they carry this package's
 * id — a client holding diet packages with two coaches means the coach whose
 * card they tapped, not whichever the server would have picked. A workout plan
 * is not part of any package: the client already paid for the session however
 * they paid, so it is offered whenever they have an online session to ask
 * about, and the package card is just a convenient door to it.
 */
export function PackageRequestActions({
  pkg, onDone,
}: {
  pkg: ClientPackageResponse
  onDone?: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { showToast } = useToast()

  const [ask, setAsk] = useState<Ask | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const [date, setDate] = useState(() => isoDate(new Date()))
  const [note, setNote] = useState('')

  const [sessions, setSessions] = useState<RequestableSessionResponse[] | null>(null)
  const [bookingId, setBookingId] = useState<number | null>(null)

  /* Loaded once, lazily, and shared by every card on the screen through the
     server's own answer — the picker has to know which sessions already carry
     a plan, and that isn't on the package. */
  useEffect(() => {
    if (ask !== 'workout' || sessions !== null) return
    workoutRequestsApi.listRequestableSessions(pkg.clientProfileId)
      .then(rows => {
        setSessions(rows)
        const first = rows.find(r => !r.blockedReason)
        setBookingId(first ? first.bookingId : null)
      })
      .catch(() => setSessions([]))
  }, [ask, sessions, pkg.clientProfileId])

  function open(next: Ask) {
    setAsk(next); setError(null); setNote('')
    setDate(isoDate(new Date()))
  }

  async function submit() {
    setBusy(true); setError(null)
    try {
      if (ask === 'diet') {
        await nutritionApi.requestCoachPlan(pkg.clientProfileId, {
          planDate: date, note: note.trim() || null, clientPackageId: pkg.id,
        })
      } else if (ask === 'grocery') {
        await groceryApi.requestCoachList(pkg.clientProfileId, {
          listDate: date, note: note.trim() || null, clientPackageId: pkg.id,
        })
      } else if (ask === 'workout') {
        if (bookingId == null) { setError(t('client.packages.request.pickSession')); return }
        await workoutRequestsApi.request(pkg.clientProfileId, bookingId, {
          note: note.trim() || null,
        })
        // The picker's answers are now stale — that session has a request on it.
        setSessions(null)
      }
      setAsk(null)
      showToast(t(`client.packages.request.sent.${ask}`))
      onDone?.()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.packages.request.failed'))
    } finally {
      setBusy(false)
    }
  }

  const sessionLabel = (s: RequestableSessionResponse) =>
    `${fmt.date(s.scheduledStart, { weekday: 'short', month: 'short', day: 'numeric' })}`
    + ` · ${fmt.time(s.scheduledStart, { hour: '2-digit', minute: '2-digit' })}`
    + ` · ${s.coachName}`

  const openSessions = (sessions ?? []).filter(s => !s.blockedReason)
  const today = isoDate(new Date())

  return (
    <>
      <div className="flex flex-wrap gap-2 mt-3 pt-3 border-t border-ink-100">
        {pkg.includesDietPlan && (
          <button type="button" onClick={() => open('diet')}
            className="inline-flex items-center gap-1.5 h-9 px-3 rounded-pill border border-ink-200
                       text-xs font-semibold text-ink-700">
            <Apple className="w-3.5 h-3.5 text-brand" /> {t('client.packages.request.diet')}
          </button>
        )}
        {pkg.includesDietPlan && (
          <button type="button" onClick={() => open('grocery')}
            className="inline-flex items-center gap-1.5 h-9 px-3 rounded-pill border border-ink-200
                       text-xs font-semibold text-ink-700">
            <ShoppingBasket className="w-3.5 h-3.5 text-brand" /> {t('client.packages.request.grocery')}
          </button>
        )}
        <button type="button" onClick={() => open('workout')}
          className="inline-flex items-center gap-1.5 h-9 px-3 rounded-pill border border-ink-200
                     text-xs font-semibold text-ink-700">
          <Dumbbell className="w-3.5 h-3.5 text-brand" /> {t('client.packages.request.workout')}
        </button>
      </div>

      {ask && (
        <Dialog label={t(`client.packages.request.title.${ask}`, { coach: pkg.coachName })}
          onClose={busy ? undefined : () => setAsk(null)}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">
              {t(`client.packages.request.title.${ask}`, { coach: pkg.coachName })}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {t(`client.packages.request.hint.${ask}`)}
            </p>

            {ask === 'workout' ? (
              sessions === null ? (
                <p className="text-sm text-ink-500">{t('common.loading')}</p>
              ) : openSessions.length === 0 ? (
                /* Nothing to ask about, and the reason is worth more than a
                   disabled dropdown: no online sessions at all reads very
                   differently from "you already asked for all of them". */
                <p className="text-sm text-ink-500">
                  {sessions.length === 0
                    ? t('client.packages.request.noOnlineSessions')
                    : t('client.packages.request.allSessionsCovered')}
                </p>
              ) : (
                <div>
                  <label className="block text-xs font-semibold text-ink-600 mb-1.5">
                    {t('client.packages.request.session')}
                  </label>
                  <div className="space-y-2">
                    {openSessions.map(s => (
                      <button key={s.bookingId} type="button"
                        onClick={() => setBookingId(s.bookingId)}
                        className={`w-full text-start px-3 py-2.5 rounded-xl border text-sm transition-colors ${
                          bookingId === s.bookingId
                            ? 'border-border-brand bg-surface-tint-1 text-ink-900 font-medium'
                            : 'border-ink-200 text-ink-600'
                        }`}>
                        {sessionLabel(s)}
                      </button>
                    ))}
                  </div>
                </div>
              )
            ) : (
              <TextField label={t('client.packages.request.day')} type="date" min={today}
                value={date} onChange={e => setDate(e.target.value)} />
            )}

            {(ask !== 'workout' || openSessions.length > 0) && (
              <div className="mt-3">
                <TextArea label={t('client.packages.request.note')} value={note}
                  onChange={e => setNote(e.target.value)}
                  placeholder={t(`client.packages.request.notePlaceholder.${ask}`)} />
              </div>
            )}

            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {error}
              </div>
            )}

            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setAsk(null)}>
                {t('common.cancel')}
              </Button>
              {(ask !== 'workout' || openSessions.length > 0) && (
                <Button className="flex-1 h-11" loading={busy} onClick={submit}>
                  {t('client.packages.request.send')}
                </Button>
              )}
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}
