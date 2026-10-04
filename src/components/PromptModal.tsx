import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { TextField } from './Fields'

interface PromptModalProps {
  open: boolean
  title: string
  label: string
  inputType?: 'text' | 'number'
  onCancel: () => void
  onConfirm: (value: string) => void
}

/**
 * Replaces window.prompt() everywhere it was used for collecting a short
 * piece of text (rejection reason, dispute resolution notes, revenue
 * share %). window.prompt() can silently return null with no dialog ever
 * shown in some browser/embedded contexts - when that happens, code that
 * does `if (!value) return` exits with zero visible feedback, which looks
 * exactly like "the button does nothing." A real in-app modal can't fail
 * that way - it's just React state, not a native browser API that can be
 * blocked.
 */
export function PromptModal({ open, title, label, inputType = 'text', onCancel, onConfirm }: PromptModalProps) {
  const { t } = useTranslation()
  const [value, setValue] = useState('')

  if (!open) return null

  function handleConfirm() {
    if (!value.trim()) return
    onConfirm(value.trim())
    setValue('')
  }

  return (
    <Dialog
      label={title}
      onClose={onCancel}
      className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6"
    >
      <div className="bg-surface rounded-panel w-full max-w-sm p-6 fl-pop">
        <p className="font-semibold text-ink-900 mb-3">{title}</p>
        <TextField
          label={label}
          type={inputType}
          value={value}
          onChange={(e) => setValue(e.target.value)}
          autoFocus
        />
        <div className="flex gap-2 mt-4">
          <Button variant="ghost" className="flex-1 h-11" onClick={onCancel}>
            {t('common.cancel')}
          </Button>
          <Button className="flex-1 h-11" onClick={handleConfirm} disabled={!value.trim()}>
            {t('common.confirm')}
          </Button>
        </div>
      </div>
    </Dialog>
  )
}
