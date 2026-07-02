export function EmptyState({ icon, title, description }: { icon: string; title: string; description?: string }) {
  return (
    <div className="flex flex-col items-center text-center py-12 px-6">
      <div className="text-4xl mb-3">{icon}</div>
      <p className="font-semibold text-ink-900">{title}</p>
      {description && <p className="text-sm text-ink-500 mt-1">{description}</p>}
    </div>
  )
}
