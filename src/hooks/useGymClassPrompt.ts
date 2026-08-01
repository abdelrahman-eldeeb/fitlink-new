import { useEffect, useState } from 'react'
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
 * Gym-side equivalent of usePostSessionPrompt: a class that's ended but
 * hasn't been marked completed yet pops up "How did this class go?" with
 * "Mark as completed" (bulk-attends every REGISTERED registrant) or
 * "Report an issue" (flags the whole class for admin review) - same shape
 * as the coach's session popup, just at the class level instead of one
 * booking. A class left untouched still auto-completes via the same
 * 30-minute-after-end scheduler used for sessions, so this popup is a
 * convenience, not the only path to completion.
 */
export function useGymClassPrompt(gymId: number | null) {
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [promptClass, setPromptClass] = useState<ClassScheduleResponse | null>(null)
  const [issueClass, setIssueClass] = useState<ClassScheduleResponse | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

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
      showToast('Class marked as completed.')
      reload()
    } catch (e: any) {
      showToast(e?.message || 'Could not mark as completed.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleReportIssue(reason: string) {
    if (!gymId || !issueClass) return
    const cls = issueClass
    setIssueClass(null)
    markDone(cls.id)
    try {
      await classIssuesApi.raise(gymId, cls.id, reason)
      showToast('Issue reported — admin will review it.')
      reload()
    } catch {
      showToast('Could not submit issue.')
    }
  }

  return {
    promptClass, setPromptClass,
    issueClass, setIssueClass,
    busyId, toast,
    handleMarkCompleted, handleReportIssue,
  }
}
