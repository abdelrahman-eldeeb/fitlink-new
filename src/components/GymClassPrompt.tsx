import { Check } from 'lucide-react'
import { Button } from './Button'
import { PromptModal } from './PromptModal'
import { useGymClassPrompt } from '../hooks/useGymClassPrompt'

type Hook = ReturnType<typeof useGymClassPrompt>

/** Renders the "How did this class go?" popup + its report-an-issue modal
 *  + toast, driven by useGymClassPrompt. Lives at the GymLayout level so it
 *  stays visible across every gym page, mirroring PostSessionPrompt. */
export function GymClassPrompt({
  promptClass, setPromptClass,
  issueClass, setIssueClass,
  busyId, toast,
  handleMarkCompleted, handleReportIssue,
}: Hook) {
  return (
    <>
      {toast && (
        <div className="fixed top-3 left-1/2 -translate-x-1/2 z-[60] bg-teal-50 border border-teal-100
                        text-teal-700 text-sm rounded-xl px-4 py-3 shadow-lg max-w-[90%]">
          {toast}
        </div>
      )}

      {promptClass && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How did this class go?</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {promptClass.className} · {new Date(promptClass.classDate).toLocaleDateString(undefined, {
                weekday: 'long', month: 'short', day: 'numeric',
              })}
            </p>
            <div className="space-y-3">
              <Button fullWidth disabled={busyId === `complete-${promptClass.id}`}
                onClick={() => handleMarkCompleted(promptClass.id)}>
                {busyId === `complete-${promptClass.id}` ? 'Saving…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> Mark as completed
                  </span>
                )}
              </Button>
              <Button fullWidth variant="outline" onClick={() => {
                setPromptClass(null)
                setIssueClass(promptClass)
              }}>
                Report an issue
              </Button>
              <button className="w-full text-xs text-ink-500 py-2" onClick={() => setPromptClass(null)}>
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      <PromptModal open={issueClass !== null} title="Report a class issue"
        label="What went wrong?" onCancel={() => setIssueClass(null)}
        onConfirm={handleReportIssue} />
    </>
  )
}
