import { useEffect, useState } from 'react'
import { UserSearch, SlidersHorizontal } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { clientsApi } from '../../api/clients'
import type { ClientDetailResponse } from '../../types'

const GENDERS = ['male', 'female']

/** Coach-side "browse client profiles" — mirrors GymBrowseCoaches, so a
 *  coach can find a client to send an inquiry to before ever having a
 *  booking with them. */
export function CoachBrowseClients() {
  const [searchTerm, setSearchTerm] = useState('')
  const [showRefine, setShowRefine] = useState(false)
  const [gender, setGender] = useState<string | null>(null)
  const [clients, setClients] = useState<ClientDetailResponse[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    const id = setTimeout(runSearch, 300)
    return () => clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchTerm, gender])

  async function runSearch() {
    setLoading(true)
    try {
      const result = await clientsApi.search(searchTerm, gender)
      setClients(result)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div>
      <TopHeader title="Browse Clients" subtitle="Find clients to introduce your services to" />
      <div className="px-5">
        <input
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          placeholder="Search by name"
          className="w-full h-11 px-4 mb-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand"
        />

        <button onClick={() => setShowRefine(v => !v)}
          className="mb-3 text-xs text-brand font-semibold inline-flex items-center gap-1">
          <SlidersHorizontal className="w-3.5 h-3.5" /> Refine
        </button>

        {showRefine && (
          <Card className="mb-4">
            <p className="text-xs font-medium text-ink-600 mb-1">Gender</p>
            <div className="flex gap-2">
              <button onClick={() => setGender(null)}
                className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                  gender === null ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                }`}>
                Any
              </button>
              {GENDERS.map(g => (
                <button key={g} onClick={() => setGender(g)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border capitalize ${
                    gender === g ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                  }`}>
                  {g.charAt(0).toUpperCase() + g.slice(1)}
                </button>
              ))}
            </div>
          </Card>
        )}

        {loading ? (
          <SkeletonList rows={3} />
        ) : clients.length === 0 ? (
          <EmptyState icon={<UserSearch className="w-6 h-6 text-brand" />} title="No clients found"
            description="Try a different name or filter."
            action={{ label: 'Clear filters', onClick: () => { setSearchTerm(''); setGender(null) } }} />
        ) : (
          <div className="space-y-3">
            {clients.map((c) => (
              <Link key={c.id} to={`/coach/clients/${c.id}/profile`}>
                <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
                  <div className="w-12 h-12 rounded-full bg-ink-100 flex items-center justify-center text-lg font-bold text-ink-500">
                    {c.fullName.charAt(0)}
                  </div>
                  <div className="flex-1">
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.gender && <p className="text-xs text-ink-500">{c.gender.charAt(0).toUpperCase() + c.gender.slice(1)}</p>}
                  </div>
                </Card>
              </Link>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
