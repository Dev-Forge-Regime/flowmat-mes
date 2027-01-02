import { useState, type FormEvent, type ReactNode } from 'react'
import { Dialog } from './Dialog'
import { messageOf } from './hooks'

/** What a field of the form holds, or null when it is empty. */
export const textOf = (form: FormData, name: string) => String(form.get(name) ?? '').trim() || null

/**
 * A dialog with one form. {@code onSend} gets the fields and a request id that stays the same until something is changed, so pressing
 * again after a lost answer does not record twice. It closes when {@code onSend} is done, and shows why when it is not.
 */
export function FormDialog({ title, action, danger, onClose, onSend, children }: {
  title: string; action: string; danger?: boolean; onClose: () => void; onSend: (form: FormData, requestId: string) => Promise<unknown>; children: ReactNode
}) {
  const [requestId, setRequestId] = useState(() => crypto.randomUUID())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setError(null)
    try {
      await onSend(form, requestId)
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form className="stack" onSubmit={submit} onChange={() => setRequestId(crypto.randomUUID())}>
        {children}
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className={danger ? 'danger' : 'primary'} disabled={busy}>{action}</button></div>
      </form>
    </Dialog>
  )
}
