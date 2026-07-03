interface FLLogoProps {
  size?: number
  className?: string
}

/**
 * Recreates the FitLink brand mark: teal rounded-square background with
 * an overlapping "F" (white) and "L" (black) monogram. The F's middle
 * horizontal ends exactly where the L's vertical begins, creating the
 * visual connection between the two letterforms.
 */
export function FLLogo({ size = 40, className = '' }: FLLogoProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 100 100"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
    >
      {/* Teal rounded-square background */}
      <rect width="100" height="100" rx="24" fill="#00C4CC" />

      {/* L — black, rendered beneath the F */}
      <path
        d="M47 28 L47 74 L71 74"
        stroke="#111111"
        strokeWidth="9.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />

      {/* F — white, rendered on top */}
      <path
        d="M24 24 L24 76 M24 24 L56 24 M24 51 L47 51"
        stroke="white"
        strokeWidth="9.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}

/** Wordmark: logo mark + "FitLink" text side by side */
export function FLWordmark({ height = 32 }: { height?: number }) {
  const logoSize = height
  return (
    <div className="flex items-center gap-2.5">
      <FLLogo size={logoSize} />
      <span
        style={{ fontSize: height * 0.65, fontWeight: 800, letterSpacing: '-0.02em' }}
        className="text-ink-900"
      >
        FitLink
      </span>
    </div>
  )
}
