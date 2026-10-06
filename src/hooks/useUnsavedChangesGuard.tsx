import { useCallback, useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { useBlocker, type BlockerFunction } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ConfirmModal } from '../components/ConfirmModal'

/**
 * Asks before leaving a screen with input that has not been saved.
 *
 * Catches every in-app way out — the Back button, the tab bar, a link, the
 * browser's or phone's Back (React Router's blocker sees history pops too) —
 * and, while `dirty`, a reload or tab close through `beforeunload`.
 *
 * `dirty` should compare the form with what was last saved, not merely record
 * that something was typed: an edit undone by hand, a search box, or a toggle
 * that saves itself is nothing to lose, and a prompt for it teaches people to
 * dismiss the prompt.
 *
 * Call `allowLeave()` right before a navigation the screen makes itself after
 * saving (a sign-up that goes on to home): the `dirty` a save clears is only
 * seen on the next render, after that navigation has already been checked.
 *
 * Render the returned `prompt` anywhere in the screen. It is portalled to
 * <body>, so it lands above an editor dialog that is itself fixed at z-50 —
 * the case on the diet and grocery screens, where the draft is in a dialog.
 */
export function useUnsavedChangesGuard(dirty: boolean, { samePathFree = false }: {
  /** Moves that stay on this path (a multi-step form's steps, kept as history
   *  entries) are not leaving; only a different path is. Off by default:
   *  sub-screens such as the coach profile's want the prompt between views. */
  samePathFree?: boolean
} = {}) {
  const { t } = useTranslation()
  const dirtyRef = useRef(dirty)
  dirtyRef.current = dirty
  const allowRef = useRef(false)
  const samePathFreeRef = useRef(samePathFree)
  samePathFreeRef.current = samePathFree

  const blocker = useBlocker(useCallback<BlockerFunction>(({ currentLocation, nextLocation }) => {
    if (allowRef.current) { allowRef.current = false; return false }
    if (samePathFreeRef.current && currentLocation.pathname === nextLocation.pathname) return false
    return dirtyRef.current
  }, []))

  useEffect(() => {
    if (!dirty) return
    const warn = (e: BeforeUnloadEvent) => { e.preventDefault(); e.returnValue = '' }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  const allowLeave = useCallback(() => { allowRef.current = true }, [])

  const prompt = blocker.state !== 'blocked' ? null : createPortal(
    <ConfirmModal
      open={blocker.state === 'blocked'}
      title={t('common.unsaved.title')}
      message={t('common.unsaved.message')}
      confirmLabel={t('common.unsaved.leave')}
      cancelLabel={t('common.unsaved.stay')}
      destructive
      onCancel={() => blocker.reset?.()}
      onConfirm={() => blocker.proceed?.()}
    />,
    document.body,
  )

  return { prompt, allowLeave }
}

/**
 * For an editor that opens on a draft object (a plan or template dialog):
 * dirty once the open draft differs from how it opened. Opening a draft —
 * blank or filled from an existing plan — is not itself unsaved work.
 */
export function useDraftDirty<T>(draft: T | null): boolean {
  const opened = useRef<string | null>(null)
  if (draft === null) opened.current = null
  else if (opened.current === null) opened.current = JSON.stringify(draft)
  return draft !== null && JSON.stringify(draft) !== opened.current
}
