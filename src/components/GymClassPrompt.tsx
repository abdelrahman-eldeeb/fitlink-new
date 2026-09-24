import { Check } from 'lucide-react'
import { useFormat } from '../lib/format'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { PromptModal } from './PromptModal'
import { useGymClassPrompt } from '../hooks/useGymClassPrompt'

type Hook = ReturnType<typeof useGymClassPrompt>

/** Renders the "How did this class go?" popup + its report-an-issue modal,
 *  driven by useGymClassPrompt. Lives at the GymLayout level so it stays
 *  visible across every gym page, mirroring PostSessionPrompt. Confirmation
 *  goes through the shared toast, which the hook fires directly. */
export function GymClassPrompt({
  promptClass, setPromptClass,
  issueClass, setIssueClass,
  busyId,
  handleMarkCompleted, handleReportIssue, dismiss,
}: Hook) {
  const { t } = useTranslation()
  const fmt = useFormat()
  return (
    <>
      {promptClass && (
        <Dialog label={t('gym.classPrompt.title')} onClose={() => setPromptClass(null)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">{t('gym.classPrompt.title')}</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {promptClass.className} · {fmt.date(promptClass.classDate, {
                weekday: 'long', month: 'short', day: 'numeric',
              })}
            </p>
            <div className="space-y-3">
              {/* A class with a coach is theirs to complete, place by place,
                  after each QR scan; the gym completes only a coachless one. */}
              {promptClass.coachProfileId == null ? (
                <Button fullWidth disabled={busyId === `complete-${promptClass.id}`}
                  onClick={() => handleMarkCompleted(promptClass.id)}>
                  {busyId === `complete-${promptClass.id}` ? t('common.saving') : (
                    <span className="inline-flex items-center justify-center gap-1.5">
                      <Check className="w-4 h-4" /> {t('coach.sessionPrompt.markCompleted')}
                    </span>
                  )}
                </Button>
              ) : (
                <>
                  <p className="text-sm text-ink-600 text-center">{t('gym.classPrompt.coachCompletes')}</p>
                  <Button fullWidth onClick={() => dismiss(promptClass.id)}>{t('gym.classPrompt.gotIt')}</Button>
                </>
              )}
              <Button fullWidth variant="outline" onClick={() => {
                setPromptClass(null)
                setIssueClass(promptClass)
              }}>
                {t('rating.reportIssue')}
              </Button>
              <button className="w-full text-xs text-ink-500 py-2" onClick={() => setPromptClass(null)}>
                {t('rating.remindLater')}
              </button>
            </div>
          </div>
        </Dialog>
      )}

      <PromptModal open={issueClass !== null} title={t('gym.classPrompt.reportIssue')}
        label={t('rating.whatWentWrong')} onCancel={() => setIssueClass(null)}
        onConfirm={handleReportIssue} />
    </>
  )
}
