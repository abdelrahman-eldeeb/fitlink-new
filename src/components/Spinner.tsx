export function Spinner() {
  return (
    <div className="flex justify-center py-10">
      <div className="w-7 h-7 border-2 border-teal-200 border-t-teal-600 rounded-full animate-spin" />
    </div>
  )
}

export function ErrorBanner({ message }: { message: string }) {
  return (
    <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl px-4 py-3 mx-5">
      {message}
    </div>
  )
}
