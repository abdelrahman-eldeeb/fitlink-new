export function EmptyState({
  icon,
  title,
  description,
}: {
  icon: React.ReactNode   // accepts both emoji strings and SVG icon components
  title: string
  description?: string
}) {
  return (
    <div className="flex flex-col items-center text-center py-12 px-6">
      <div className="mb-3 flex items-center justify-center">
        {typeof icon === 'string' ? (
          <span className="text-4xl">{icon}</span>
        ) : (
          <div className="w-12 h-12 rounded-2xl bg-teal-50 flex items-center justify-center">
            {icon}
          </div>
        )}
      </div>
      <p className="font-semibold text-ink-900">{title}</p>
      {description && <p className="text-sm text-ink-500 mt-1">{description}</p>}
    </div>
  )
}
