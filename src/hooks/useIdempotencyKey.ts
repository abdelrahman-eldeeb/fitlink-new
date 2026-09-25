import { useCallback, useRef } from 'react'
import { newIdempotencyKey } from '../api/client'

/**
 * One key per attempt at an operation, held across re-renders.
 *
 * The server executes a given key once per user and replays the stored
 * response to any duplicate, so this is what turns a double-tapped Buy button
 * into one purchase. The key has to outlive the render that sends it — a key
 * generated inside the submit handler would be new on the second tap and
 * protect nothing.
 *
 * `next()` deliberately does *not* rotate the key: the whole point is that
 * repeated submits of the same attempt share one. Call `reset()` when the
 * attempt is genuinely over and a new one begins — which in practice means
 * after a failure, since a success navigates away from the screen.
 *
 * Resetting after a failure also sidesteps the one awkward case. A key that
 * has already completed and is then reused with a *different* body is refused
 * with 422, by design; a user who fails to pay by card and then picks Tokens is
 * sending a different body, and without the reset the second attempt would be
 * refused for a reason that has nothing to do with them. (The server releases
 * the claim on any non-2xx, so this is belt and braces — but it is one line,
 * and the alternative is reasoning about it at every call site.)
 */
export function useIdempotencyKey() {
  const key = useRef(newIdempotencyKey())

  const reset = useCallback(() => {
    key.current = newIdempotencyKey()
  }, [])

  const next = useCallback(() => key.current, [])

  return { next, reset }
}
