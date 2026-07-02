import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import type { CoachProfileResponse, GymResponse, Specialty } from '../../types'

export function ClientExplore() {
  const [tab, setTab] = useState<'coaches' | 'gyms'>('coaches')
  const [city, setCity] = useState('')
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  // US-03a's third filter dimension ("session type") - this was always
  // supported by the backend (onlineOnly query param) but never had a
  // control in this form until now.
  const [onlineOnly, setOnlineOnly] = useState(false)
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [gyms, setGyms] = useState<GymResponse[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  async function runSearch() {
    setLoading(true)
    try {
      if (tab === 'coaches') {
        const result = await coachesApi.search({
          city: city || undefined,
          specialtyId: specialtyId ? Number(specialtyId) : undefined,
          onlineOnly,
        })
        setCoaches(result)
      } else if (city) {
        const result = await gymsApi.searchByCity(city)
        setGyms(result)
      }
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    runSearch()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab])

  return (
    <div>
      <TopHeader title="Explore" showBack={false} />
      <div className="px-5">
        <div className="flex gap-2 mb-4">
          <TabButton active={tab === 'coaches'} onClick={() => setTab('coaches')} label="Coaches" />
          <TabButton active={tab === 'gyms'} onClick={() => setTab('gyms')} label="Gyms" />
        </div>

        <div className="flex gap-2 mb-3">
          <input
            value={city}
            onChange={(e) => setCity(e.target.value)}
            placeholder="City (e.g. Alexandria)"
            className="flex-1 h-11 px-4 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500"
          />
          {tab === 'coaches' && (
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
          )}
          <button
            onClick={runSearch}
            className="h-11 px-4 rounded-pill bg-teal-600 text-white text-sm font-semibold"
          >
            Search
          </button>
        </div>

        {tab === 'coaches' && (
          <label className="flex items-center gap-2 text-sm text-ink-700 mb-4">
            <input
              type="checkbox"
              checked={onlineOnly}
              onChange={(e) => {
                setOnlineOnly(e.target.checked)
              }}
              className="w-4 h-4"
            />
            Online sessions only
          </label>
        )}

        {loading ? (
          <Spinner />
        ) : tab === 'coaches' ? (
          coaches.length === 0 ? (
            <EmptyState icon="🧑‍🏫" title="No coaches found" description="Try a different city or specialty." />
          ) : (
            <div className="space-y-3">
              {coaches.map((c) => (
                <Link key={c.id} to={`/client/coach/${c.id}`}>
                  <Card className="flex items-center gap-3">
                    <div className="w-12 h-12 rounded-full bg-ink-100 flex items-center justify-center text-lg font-bold text-ink-500">
                      {c.fullName.charAt(0)}
                    </div>
                    <div className="flex-1">
                      <p className="font-semibold text-ink-900">{c.fullName}</p>
                      <p className="text-xs text-ink-500">{c.specialtyNames.join(', ') || 'General Fitness'}</p>
                      <p className="text-xs text-ink-500">{c.city}{c.offersOnline ? ' · Online available' : ''}</p>
                    </div>
                  </Card>
                </Link>
              ))}
            </div>
          )
        ) : gyms.length === 0 ? (
          <EmptyState icon="🏢" title="Search a city to find gyms" />
        ) : (
          <div className="space-y-3">
            {gyms.map((g) => (
              <Link key={g.id} to={`/client/gym/${g.id}`}>
                <Card>
                  <p className="font-semibold text-ink-900">{g.businessName}</p>
                  <p className="text-xs text-ink-500">{g.city}</p>
                </Card>
              </Link>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}

function TabButton({ active, onClick, label }: { active: boolean; onClick: () => void; label: string }) {
  return (
    <button
      onClick={onClick}
      className={`flex-1 h-10 rounded-pill text-sm font-semibold ${
        active ? 'bg-teal-600 text-white' : 'bg-ink-100 text-ink-500'
      }`}
    >
      {label}
    </button>
  )
}
