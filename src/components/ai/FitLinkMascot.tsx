import { useId } from 'react'

/**
 * How the companion looks right now. Each mood is a set of parts shown or
 * animated (index.css, `.fl-ai-*`), not a different picture:
 *  - idle: floats, sways, blinks
 *  - happy: the tap reaction — a squash-and-hop, a wave, smiling eyes
 *  - chat: the chat is open — still, eyes turned to the conversation
 *  - thinking: a real request is pending — head tilted, dots (never faked)
 *  - listening: reserved for voice input (not built yet)
 *  - settle: a small landing when the chat closes, then idle
 */
export type MascotMood = 'idle' | 'happy' | 'chat' | 'thinking' | 'listening' | 'settle'

/**
 * The FitLink AI companion: a white, rounded robot with teal headphones, a
 * navy visor face, the FL tile on its chest and a small dumbbell in each hand.
 *
 * Drawn as layered SVG so each part (body, head, eyes, arms, leaf) moves on
 * its own and the face can change expression — no image to load, no 3D
 * engine. To replace the art later, keep the part classes (`ai-body`,
 * `ai-head`, `ai-arm-r`, `ai-eyes-*`) or swap this component for another one
 * taking the same `mood`; the chat does not depend on the drawing.
 */
export function FitLinkMascot({ mood = 'idle', size = 84, className = '' }: {
  mood?: MascotMood
  size?: number
  className?: string
}) {
  // Gradient ids must be unique: the floating companion and the chat header
  // draw the mascot at the same time.
  const uid = useId().replace(/:/g, '')
  const shell = `ai-shell-${uid}`
  const teal = `ai-teal-${uid}`
  const visor = `ai-visor-${uid}`
  const eye = '#45EAF2'

  return (
    <svg
      viewBox="0 0 120 132"
      width={size}
      height={size * 132 / 120}
      className={`fl-ai-mascot ${className}`}
      data-mood={mood}
      aria-hidden="true"
      focusable="false"
    >
      <defs>
        {/* Soft top-left light: enough shading to read as a rounded 3D toy. */}
        <radialGradient id={shell} cx="35%" cy="28%" r="80%">
          <stop offset="0" stopColor="#FFFFFF" />
          <stop offset="0.6" stopColor="#F3F7F9" />
          <stop offset="1" stopColor="#D5E0E6" />
        </radialGradient>
        <radialGradient id={teal} cx="35%" cy="30%" r="75%">
          <stop offset="0" stopColor="#4DE3EA" />
          <stop offset="1" stopColor="#0097A0" />
        </radialGradient>
        <radialGradient id={visor} cx="40%" cy="30%" r="85%">
          <stop offset="0" stopColor="#1F3150" />
          <stop offset="1" stopColor="#0A1426" />
        </radialGradient>
      </defs>

      <ellipse className="ai-shadow" cx="60" cy="126" rx="27" ry="4.5" fill="#0F172A" opacity="0.16" />

      <g className="ai-body">
        {/* Torso */}
        <ellipse cx="60" cy="100" rx="23" ry="19" fill={`url(#${shell})`} stroke="#0F172A" strokeOpacity="0.08" />
        <rect x="52.5" y="93" width="15" height="15" rx="4" fill="#00C4CC" />
        <text x="60" y="103.6" textAnchor="middle" fontSize="8" fontWeight="700" fill="#FFFFFF"
          fontFamily="IBM Plex Sans, system-ui, sans-serif">FL</text>

        {/* Arms, each with a dumbbell; the right one waves. */}
        <g className="ai-arm ai-arm-l">
          <ellipse cx="32" cy="96" rx="6" ry="10.5" transform="rotate(62 32 96)" fill={`url(#${shell})`}
            stroke="#0F172A" strokeOpacity="0.08" />
          <g transform="translate(20 92) rotate(78)">
            <rect x="-9" y="-1.6" width="18" height="3.2" rx="1.6" fill="#16233B" />
            <rect x="-12" y="-6.5" width="5.5" height="13" rx="2.2" fill="#16233B" stroke="#00C4CC" strokeWidth="1.4" />
            <rect x="6.5" y="-6.5" width="5.5" height="13" rx="2.2" fill="#16233B" stroke="#00C4CC" strokeWidth="1.4" />
          </g>
        </g>
        <g className="ai-arm ai-arm-r">
          <ellipse cx="88" cy="96" rx="6" ry="10.5" transform="rotate(-62 88 96)" fill={`url(#${shell})`}
            stroke="#0F172A" strokeOpacity="0.08" />
          <g transform="translate(100 92) rotate(-78)">
            <rect x="-9" y="-1.6" width="18" height="3.2" rx="1.6" fill="#16233B" />
            <rect x="-12" y="-6.5" width="5.5" height="13" rx="2.2" fill="#16233B" stroke="#00C4CC" strokeWidth="1.4" />
            <rect x="6.5" y="-6.5" width="5.5" height="13" rx="2.2" fill="#16233B" stroke="#00C4CC" strokeWidth="1.4" />
          </g>
        </g>

        <g className="ai-head">
          {/* Leaf sprout on top */}
          <g className="ai-leaf">
            <path d="M64 21 C 64 14, 68 9, 72 7" stroke="#0097A0" strokeWidth="2.4" fill="none" strokeLinecap="round" />
            <path d="M71 8 C 78 1, 90 3, 92 9 C 85 14, 76 14, 71 8 Z" fill={`url(#${teal})`} />
          </g>
          {/* Headphone band */}
          <path d="M23 52 C 23 20, 97 20, 97 52" stroke={`url(#${teal})`} strokeWidth="5" fill="none" strokeLinecap="round" />
          {/* Head */}
          <rect x="24" y="20" width="72" height="62" rx="29" fill={`url(#${shell})`} stroke="#0F172A" strokeOpacity="0.08" />
          {/* Ear cups */}
          <circle cx="24" cy="54" r="10.5" fill={`url(#${teal})`} />
          <circle cx="24" cy="54" r="5" fill="#16233B" />
          <circle cx="96" cy="54" r="10.5" fill={`url(#${teal})`} />
          <circle cx="96" cy="54" r="5" fill="#16233B" />
          {/* Visor face */}
          <rect x="33" y="33" width="54" height="40" rx="18" fill={`url(#${visor})`} />
          <rect x="39" y="36.5" width="16" height="4" rx="2" fill="#FFFFFF" opacity="0.14" />

          <g className="ai-eyes">
            <g className="ai-eyes-open">
              <rect x="44.5" y="45" width="9" height="13.5" rx="4.5" fill={eye} />
              <rect x="66.5" y="45" width="9" height="13.5" rx="4.5" fill={eye} />
            </g>
            <g className="ai-eyes-happy" fill="none" stroke={eye} strokeWidth="3.6" strokeLinecap="round">
              <path d="M44 55 Q 49 47 54 55" />
              <path d="M66 55 Q 71 47 76 55" />
            </g>
            <g className="ai-eyes-think" fill="none" stroke={eye} strokeWidth="3.4" strokeLinecap="round">
              <path d="M44.5 53 H 53.5" />
              <path d="M66 51 Q 71 45 76 51" />
            </g>
          </g>
          <path className="ai-mouth" d="M55 64.5 Q 60 67.5 65 64.5" stroke={eye} strokeWidth="2" fill="none"
            strokeLinecap="round" opacity="0.85" />

          {/* Thinking dots and listening waves — shown only in those moods. */}
          <g className="ai-dots" fill="#00ACB3">
            <circle cx="98" cy="22" r="2.6" />
            <circle cx="105" cy="16" r="3.2" />
            <circle cx="113" cy="9" r="3.8" />
          </g>
          <g className="ai-waves" fill="none" stroke="#00ACB3" strokeWidth="2.2" strokeLinecap="round">
            <path d="M109 46 Q 113 54 109 62" />
            <path d="M114 42 Q 120 54 114 66" />
          </g>
        </g>
      </g>
    </svg>
  )
}
