import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ApiError } from '../api/client'
import { useToast } from '../components/Toast'
import { schedulesApi } from '../api/schedules'
import { classIssuesApi } from '../api/classIssues'
import type { ClassScheduleResponse } from '../types'

function isPast(str: string) { return new Date(str) < new Date() }

const DONE_KEY = 'fitlink_gym_class_done'

function getDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}
function markDone(id: number) {
  const s = getDone(); s.add(id)
  localStorage.setItem(DONE_KEY, JSON.stringify([...s]))
}

/**
 * Gym-side equivalent of usePostSessionPrompt: a class that's ended pops up
 * "How did this class go?" with "Report an issue" (flags the whole class for
 * admin review) — and, for a class with no coach, "Mark as completed", which
 * completes every place whose QR was scanned. A class with a coach is the
 * coach's to complete, place by place, after the scan (owner, 2026-09-24:
 * the session rules). Nothing completes a class by its end time any more.
 */
export function useGymClassPrompt(gymId: number | null) {
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [promptClass, setPromptClass] = useState<ClassScheduleResponse | null>(null)
  const [issueClass, setIssueClass] = useState<ClassScheduleResponse | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const { showToast } = useToast()
  const { t } = useTranslation()

  function reload() {
    if (!gymId) return
    schedulesApi.listUpcoming(gymId).then(setClasses).catch(() => {})
  }
  useEffect(reload, [gymId])

  useEffect(() => {
    const done = getDone()
    const needsPrompt = classes.find(c =>
      c.isActive !== false && isPast(`${c.classDate}T${c.endTime}`) && !done.has(c.id))
    setPromptClass(needsPrompt ?? null)
  }, [classes])

  async function handleMarkCompleted(classScheduleId: number) {
    if (!gymId) return
    setBusyId(`complete-${classScheduleId}`)
    try {
      await schedulesApi.markCompleted(gymId, classScheduleId)
      markDone(classScheduleId)
      setPromptClass(null)
      showToast(t('gym.classPrompt.completed'))
      reload()
    } catch (e: any) {
      // The gym marks attendance only once the class has ended (owner,
      // 2026-09-19); the prompt only appears after that, so this is a clock
      // disagreement between phone and server, said in the user's language.
      showToast(e instanceof ApiError && e.message
        ? e.message : t('gym.classPrompt.completeFailed'), 'error')
    } finally {
      setBusyId(null)
    }
  }

  /** "Got it" on a class the gym can't complete: don't ask again. */
  function dismiss(classScheduleId: number) {
    markDone(classScheduleId)
    setPromptClass(null)
  }

  async function handleReportIssue(reason: string) {
    if (!gymId || !issueClass) return
    const cls = issueClass
    setIssueClass(null)
    markDone(cls.id)
    try {
      await classIssuesApi.raise(gymId, cls.id, reason)
      showToast('Issue reported — admin will review it')
      reload()
    } catch {
      showToast('Could not submit issue.', 'error')
    }
  }

  return {
    promptClass, setPromptClass,
    issueClass, setIssueClass,
    busyId,
    handleMarkCompleted, handleReportIssue, dismiss,
  }
}
