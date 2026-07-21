import { useEffect, useState } from 'react'
import { Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, GymResponse } from '../../types'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{value || 'Not set'}</span>
    </div>
  )
}

type PickerMode = 'app' | 'other'

export function ClientEditProfile() {
  const { user } = useAuth()
  const [gender, setGender] = useState<string | null>(null)
  const [dateOfBirth, setDateOfBirth] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [savingCoach, setSavingCoach] = useState(false)
  const [savedCoach, setSavedCoach] = useState(false)
  const [savingGym, setSavingGym] = useState(false)
  const [savedGym, setSavedGym] = useState(false)

  // Trained previously with
  const [coachMode, setCoachMode] = useState<PickerMode>('app')
  const [selectedCoach, setSelectedCoach] = useState<{ id: number; name: string } | null>(null)
  const [coachSearch, setCoachSearch] = useState('')
  const [coachResults, setCoachResults] = useState<CoachProfileResponse[]>([])
  const [previousTrainerOther, setPreviousTrainerOther] = useState('')

  // Trains in
  const [gymMode, setGymMode] = useState<PickerMode>('app')
  const [selectedGym, setSelectedGym] = useState<{ id: number; name: string } | null>(null)
  const [gymSearch, setGymSearch] = useState('')
  const [gymResults, setGymResults] = useState<GymResponse[]>([])
  const [trainsAtGymOther, setTrainsAtGymOther] = useState('')

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then((p) => {
      setGender(p.gender)
      setDateOfBirth(user.dateOfBirth)
      if (p.previousCoachId) {
        setCoachMode('app')
        setSelectedCoach({ id: p.previousCoachId, name: p.previousCoachName ?? '' })
      } else if (p.previousTrainerOther) {
        setCoachMode('other')
        setPreviousTrainerOther(p.previousTrainerOther)
      }
      if (p.trainsAtGymId) {
        setGymMode('app')
        setSelectedGym({ id: p.trainsAtGymId, name: p.trainsAtGymName ?? '' })
      } else if (p.trainsAtGymOther) {
        setGymMode('other')
        setTrainsAtGymOther(p.trainsAtGymOther)
      }
    }).catch((err) => {
      setError(err instanceof ApiError ? err.message : 'Could not load your profile.')
    }).finally(() => setLoading(false))
  }, [user])

  // Live search — coaches
  useEffect(() => {
    if (coachMode !== 'app' || selectedCoach) return
    const id = setTimeout(() => {
      coachesApi.search({ search: coachSearch || undefined }).then(setCoachResults)
    }, 300)
    return () => clearTimeout(id)
  }, [coachMode, coachSearch, selectedCoach])

  // Live search — gyms
  useEffect(() => {
    if (gymMode !== 'app' || selectedGym) return
    const id = setTimeout(() => {
      gymsApi.search(gymSearch).then(setGymResults)
    }, 300)
    return () => clearTimeout(id)
  }, [gymMode, gymSearch, selectedGym])

  // Both sections save through the same PATCH (it replaces the whole set
  // of fields at once), so each save always sends the complete current
  // state - not just the section whose button was clicked - to avoid
  // wiping out the other section's saved value.
  async function saveProfile(setBusy: (v: boolean) => void, setDone: (v: boolean) => void) {
    if (!user) return
    setBusy(true)
    setError(null)
    try {
      await usersApi.updateClientProfile(user.id, {
        gender,
        previousCoachId: coachMode === 'app' ? selectedCoach?.id ?? null : null,
        previousTrainerOther: coachMode === 'other' ? previousTrainerOther || null : null,
        trainsAtGymId: gymMode === 'app' ? selectedGym?.id ?? null : null,
        trainsAtGymOther: gymMode === 'other' ? trainsAtGymOther || null : null,
      })
      setDone(true)
      setTimeout(() => setDone(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setBusy(false)
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="My Profile" />
      <div className="px-5 space-y-4 pb-6">
        <Card className="flex items-center gap-4">
          <div className="w-14 h-14 rounded-full bg-teal-100 flex items-center justify-center text-xl font-bold text-teal-700 flex-shrink-0">
            {user?.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-semibold text-ink-900 truncate">{user?.fullName}</p>
            <p className="text-sm text-ink-500 truncate">{user?.email}</p>
          </div>
        </Card>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-2">About</p>
          <InfoRow label="Date of birth" value={dateOfBirth
            ? new Date(dateOfBirth).toLocaleDateString(undefined, { year: 'numeric', month: 'long', day: 'numeric' })
            : null} />
          <InfoRow label="Gender" value={gender ? gender.charAt(0).toUpperCase() + gender.slice(1) : null} />
        </Card>

        {/* Trained previously with */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Trained previously with</p>
          <div className="flex gap-2 mb-3">
            {(['app', 'other'] as PickerMode[]).map((m) => (
              <button key={m}
                onClick={() => { setCoachMode(m); setSelectedCoach(null); setCoachSearch('') }}
                className={`flex-1 h-9 rounded-pill text-xs font-medium border ${
                  coachMode === m ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-600'
                }`}>
                {m === 'app' ? 'FitLink Coach' : 'Other'}
              </button>
            ))}
          </div>

          {coachMode === 'app' ? (
            selectedCoach ? (
              <div className="flex items-center justify-between p-3 rounded-xl border border-ink-100">
                <span className="text-sm font-medium text-ink-900">{selectedCoach.name}</span>
                <button onClick={() => setSelectedCoach(null)} className="text-xs text-red-600 font-semibold">
                  Change
                </button>
              </div>
            ) : (
              <>
                <input
                  value={coachSearch}
                  onChange={(e) => setCoachSearch(e.target.value)}
                  placeholder="Search coach by name"
                  className="w-full h-10 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500 mb-2"
                />
                <div className="space-y-1">
                  {coachResults.map((c) => (
                    <button key={c.id}
                      onClick={() => setSelectedCoach({ id: c.id, name: c.fullName })}
                      className="w-full text-left text-sm text-ink-900 p-2 rounded-xl hover:bg-ink-50">
                      {c.fullName} <span className="text-xs text-ink-500">· {c.city}</span>
                    </button>
                  ))}
                </div>
              </>
            )
          ) : (
            <TextField label="Trainer name" value={previousTrainerOther}
              onChange={(e) => setPreviousTrainerOther(e.target.value)}
              placeholder="e.g. Ahmed Samir" />
          )}

          <Button fullWidth className="mt-3" disabled={savingCoach}
            onClick={() => saveProfile(setSavingCoach, setSavedCoach)}>
            {savedCoach
              ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
              : savingCoach ? 'Saving…' : 'Save'}
          </Button>
        </Card>

        {/* Trains in */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Trains in</p>
          <div className="flex gap-2 mb-3">
            {(['app', 'other'] as PickerMode[]).map((m) => (
              <button key={m}
                onClick={() => { setGymMode(m); setSelectedGym(null); setGymSearch('') }}
                className={`flex-1 h-9 rounded-pill text-xs font-medium border ${
                  gymMode === m ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-600'
                }`}>
                {m === 'app' ? 'FitLink Gym' : 'Other'}
              </button>
            ))}
          </div>

          {gymMode === 'app' ? (
            selectedGym ? (
              <div className="flex items-center justify-between p-3 rounded-xl border border-ink-100">
                <span className="text-sm font-medium text-ink-900">{selectedGym.name}</span>
                <button onClick={() => setSelectedGym(null)} className="text-xs text-red-600 font-semibold">
                  Change
                </button>
              </div>
            ) : (
              <>
                <input
                  value={gymSearch}
                  onChange={(e) => setGymSearch(e.target.value)}
                  placeholder="Search gym by name"
                  className="w-full h-10 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500 mb-2"
                />
                <div className="space-y-1">
                  {gymResults.map((g) => (
                    <button key={g.id}
                      onClick={() => setSelectedGym({ id: g.id, name: g.businessName })}
                      className="w-full text-left text-sm text-ink-900 p-2 rounded-xl hover:bg-ink-50">
                      {g.businessName} <span className="text-xs text-ink-500">· {g.city}</span>
                    </button>
                  ))}
                </div>
              </>
            )
          ) : (
            <TextField label="Gym name" value={trainsAtGymOther}
              onChange={(e) => setTrainsAtGymOther(e.target.value)}
              placeholder="e.g. Downtown Fitness" />
          )}

          <Button fullWidth className="mt-3" disabled={savingGym}
            onClick={() => saveProfile(setSavingGym, setSavedGym)}>
            {savedGym
              ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
              : savingGym ? 'Saving…' : 'Save'}
          </Button>
        </Card>
      </div>
    </div>
  )
}
