import { useLocation } from 'react-router-dom'

/** '/client' or '/coach' — the messages screens are shared by both areas and
 *  link within whichever one they were opened in. */
export function useMessagesArea(): '/client' | '/coach' {
  return useLocation().pathname.startsWith('/coach') ? '/coach' : '/client'
}
