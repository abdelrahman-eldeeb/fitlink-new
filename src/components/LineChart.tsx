import { useTranslation } from 'react-i18next'
interface LineChartProps {
  points: { label: string; value: number }[]
  unit?: string
  /** Wraps each gridline number, e.g. into the translated currency pattern. Takes precedence over unit. */
  format?: (value: string) => string
  color?: string
}

/**
 * US-09b needs "a chart," not a charting library - this draws a simple
 * SVG line chart with no dependencies at all. Deliberately avoiding
 * adding recharts/chart.js here: the project just went through a painful
 * round of npm dependency-resolution issues (Vite/plugin-react), and a
 * few dozen lines of plain SVG math fully covers what this story asks
 * for without introducing another package that could break the same way.
 */
export function LineChart({ points, unit = '', format, color = 'var(--color-brand)' }: LineChartProps) {
  const { t } = useTranslation()
  if (points.length === 0) {
    return <p className="text-sm text-ink-500 text-center py-8">{t('chart.noData')}</p>
  }

  const width = 320
  const height = 160
  const padding = 32

  const values = points.map((p) => p.value)
  const min = Math.min(...values)
  const max = Math.max(...values)
  // Avoid a degenerate 0-height range when every point is identical -
  // pad the range so the line still renders as a flat line, not crash
  // on a divide-by-zero.
  const range = max - min === 0 ? 1 : max - min

  function toX(index: number) {
    if (points.length === 1) return width / 2
    return padding + (index / (points.length - 1)) * (width - padding * 2)
  }
  function toY(value: number) {
    return height - padding - ((value - min) / range) * (height - padding * 2)
  }

  const pathD = points.map((p, i) => `${i === 0 ? 'M' : 'L'} ${toX(i)} ${toY(p.value)}`).join(' ')

  const gridlineValues = [min, (min + max) / 2, max]

  // Pick the smallest number of decimal places (0-3) at which the three
  // gridlines print as distinct labels. A fixed "always 1 decimal" still
  // let close-together values (e.g. 77.24/77.25/77.26) round to the same
  // string; truly-identical values (a flat line) are left alone since
  // there's nothing to distinguish.
  let decimals = 0
  for (; decimals <= 3; decimals++) {
    const labels = gridlineValues.map((v) => v.toFixed(decimals))
    const distinctValues = new Set(gridlineValues.map((v) => v.toFixed(10))).size
    if (new Set(labels).size >= distinctValues) break
  }
  function formatValue(v: number) {
    return v.toFixed(decimals)
  }

  return (
    <svg viewBox={`0 0 ${width} ${height}`} className="w-full h-40">
      {/* Horizontal gridlines at min/mid/max for a sense of scale */}
      {gridlineValues.map((v, i) => (
        <g key={i}>
          <line x1={padding} y1={toY(v)} x2={width - padding} y2={toY(v)} className="stroke-ink-100" strokeWidth={1} />
          <text x={2} y={toY(v) + 3} fontSize={9} className="fill-ink-500">
            {format ? format(formatValue(v)) : formatValue(v) + unit}
          </text>
        </g>
      ))}

      <path d={pathD} fill="none" stroke={color} strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" />

      {points.map((p, i) => (
        <circle key={i} cx={toX(i)} cy={toY(p.value)} r={3} fill={color} />
      ))}

      {/* First and last x-axis labels only - showing every label on a
          small mobile chart gets cramped and unreadable. */}
      <text x={toX(0)} y={height - 4} fontSize={9} className="fill-ink-500" textAnchor="start">
        {points[0].label}
      </text>
      <text x={toX(points.length - 1)} y={height - 4} fontSize={9} className="fill-ink-500" textAnchor="end">
        {points[points.length - 1].label}
      </text>
    </svg>
  )
}
