import { useEffect, useState } from 'react'
import { UserSearch } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import type { CoachProfileResponse, Specialty } from '../../types'

/** US-03c's other half - "browse coach profiles" - which previously had
 *  no gym-side entry point at all. Gyms could only react to applications
 *  that came to them, never proactively look for a coach to invite/post
 *  a position toward. Reuses the same search the client side already has. */
export function GymBrowseCoaches() {
  const [searchTerm, setSearchTerm] = useState('')
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  // Live search — re-runs as you type, 300ms debounce
  useEffect(() => {
    const id = setTimeout(runSearch, 300)
    return () => clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchTerm, specialtyId])

  async function runSearch() {
    setLoading(true)
    try {
      const result = await coachesApi.search({
        search: searchTerm || undefined,
        specialtyId: specialtyId ? Number(specialtyId) : undefined,
      })
      setCoaches(result)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div>
      <TopHeader title="Browse Coaches" subtitle="Find coaches to invite or contact" />
      <div className="px-5">
        <div className="flex gap-2 mb-4">
          <input
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            placeholder="Name or city"
            className="flex-1 h-11 px-4 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500"
          />
          <select
            value={specialtyId}
            onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}
            className="h-11 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500"
          >
            <option value="">Any specialty</option>
            {specialties.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>

        {loading ? (
          <Spinner />
        ) : coaches.length === 0 ? (
          <EmptyState icon={<UserSearch className="w-6 h-6 text-teal-600" />} title="No coaches found" description="Try a different name, city, or specialty." />
        ) : (
          <div className="space-y-3">
            {coaches.map((c) => (
              <Link key={c.id} to={`/gym/coaches/${c.id}`}>
                <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
                  <div className="w-12 h-12 rounded-full bg-ink-100 flex items-center justify-center text-lg font-bold text-ink-500">
                    {c.fullName.charAt(0)}
                  </div>
                  <div className="flex-1">
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    <p className="text-xs text-ink-500">{c.specialtyNames.join(', ') || 'General Fitness'}</p>
                    <p className="text-xs text-ink-500">
                      {c.city}
                      {c.offersOnline ? ' · Online available' : ''}
                    </p>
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
