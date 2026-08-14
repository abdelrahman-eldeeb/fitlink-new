import { useEffect, useState } from 'react'
import { Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { TrainingBackgroundEntry, CoachProfileResponse, GymResponse, Specialty } from '../../types'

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
  const { showToast } = useToast()
  const [dateOfBirth, setDateOfBirth] = useState<string | null>(null)
  const [city, setCity] = useState('')
  const [savingCity, setSavingCity] = useState(false)
  const [savedCity, setSavedCity] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [savingCoach, setSavingCoach] = useState(false)
  const [savedCoach, setSavedCoach] = useState(false)
  const [savingGym, setSavingGym] = useState(false)
  const [savedGym, setSavedGym] = useState(false)

  // Block coach inquiries
  const [blockCoachInquiries, setBlockCoachInquiries] = useState(false)
  const [savingBlock, setSavingBlock] = useState(false)

  // Fitness goals
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [fitnessGoals, setFitnessGoals] = useState<Set<number>>(new Set())
  const [savingGoals, setSavingGoals] = useState(false)
  const [savedGoals, setSavedGoals] = useState(false)

  // Trained previously with
  const [coachMode, setCoachMode] = useState<PickerMode>('app')
  const [selectedCoach, setSelectedCoach] = useState<{ id: number; name: string } | null>(null)
  const [coachSearch, setCoachSearch] = useState('')
  const [coachResults, setCoachResults] = useState<CoachProfileResponse[]>([])
  const [previousTrainerOther, setPreviousTrainerOther] = useState('')
  const [trainers, setTrainers] = useState<TrainingBackgroundEntry[]>([])

  // Trains in
  const [gymMode, setGymMode] = useState<PickerMode>('app')
  const [selectedGym, setSelectedGym] = useState<{ id: number; name: string } | null>(null)
  const [gymSearch, setGymSearch] = useState('')
  const [gymResults, setGymResults] = useState<GymResponse[]>([])
  const [trainsAtGymOther, setTrainsAtGymOther] = useState('')
  const [trainingGyms, setTrainingGyms] = useState<TrainingBackgroundEntry[]>([])

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then((p) => {
      setGender(p.gender)
      setDateOfBirth(user.dateOfBirth)
      setTrainers(p.previousTrainers ?? [])
      setTrainingGyms(p.trainingGyms ?? [])
      setBlockCoachInquiries(p.blockCoachInquiries)
      setFitnessGoals(new Set(p.fitnessGoalSpecialtyIds))
      setCity(p.city ?? '')
    }).catch((err) => {
      setError(err instanceof ApiError ? err.message : 'Could not load your profile.')
    }).finally(() => setLoading(false))
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [user])

  /** The picker adds one entry at a time; the list below is what gets saved. */
  /* Both add buttons used to return silently when there was nothing to add or
     the entry was already listed, which read as a dead button — the list is
     the only feedback they have, and it doesn't change in either case. */
  function addTrainer() {
    const entry: TrainingBackgroundEntry | null =
      coachMode === 'app' && selectedCoach ? { id: selectedCoach.id, name: selectedCoach.name }
      : coachMode === 'other' && previousTrainerOther.trim() ? { id: null, name: previousTrainerOther.trim() }
      : null
    if (!entry) {
      showToast(coachMode === 'app'
        ? 'Pick a coach from the list first.'
        : 'Type a coach name first.', 'error')
      return
    }
    if (trainers.some(t => t.id === entry.id && t.name === entry.name)) {
      showToast(`${entry.name} is already in your list.`, 'error')
      return
    }
    setTrainers(prev => [...prev, entry])
    setSelectedCoach(null); setCoachSearch(''); setPreviousTrainerOther('')
    showToast(`Added ${entry.name}`)
  }

  function addGym() {
    const entry: TrainingBackgroundEntry | null =
      gymMode === 'app' && selectedGym ? { id: selectedGym.id, name: selectedGym.name }
      : gymMode === 'other' && trainsAtGymOther.trim() ? { id: null, name: trainsAtGymOther.trim() }
      : null
    if (!entry) {
      showToast(gymMode === 'app'
        ? 'Pick a gym from the list first.'
        : 'Type a gym name first.', 'error')
      return
    }
    if (trainingGyms.some(g => g.id === entry.id && g.name === entry.name)) {
      showToast(`${entry.name} is already in your list.`, 'error')
      return
    }
    setTrainingGyms(prev => [...prev, entry])
    setSelectedGym(null); setGymSearch(''); setTrainsAtGymOther('')
    showToast(`Added ${entry.name}`)
  }

  function toggleGoal(id: number) {
    setFitnessGoals(prev => {
      const next = new Set(prev)
      next.has(id) ? next.delete(id) : next.add(id)
      return next
    })
  }

  async function handleSaveCity() {
    if (!user) return
    setSavingCity(true)
    setError(null)
    try {
      await usersApi.updateClientProfile(user.id, {
        gender,
        previousTrainers: trainers,
        trainingGyms,
        blockCoachInquiries,
        city: city.trim() || null,
      })
      showToast('Profile saved')
      setSavedCity(true)
      setTimeout(() => setSavedCity(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save city.')
    } finally {
      setSavingCity(false)
    }
  }

  async function handleSaveFitnessGoals() {
    if (!user) return
    setSavingGoals(true)
    setError(null)
    try {
      await usersApi.updateClientFitnessGoals(user.id, { specialtyIds: Array.from(fitnessGoals) })
      showToast('Goals saved')
      setSavedGoals(true)
      setTimeout(() => setSavedGoals(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save fitness goals.')
    } finally {
      setSavingGoals(false)
    }
  }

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
      gymsApi.search({ search: gymSearch }).then(setGymResults)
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
        previousTrainers: trainers,
        trainingGyms,
        blockCoachInquiries,
        city: city.trim() || null,
      })
      showToast('Profile saved')
      setDone(true)
      setTimeout(() => setDone(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setBusy(false)
    }
  }

  async function handleSetBlockCoachInquiries(value: boolean) {
    if (!user) return
    setSavingBlock(true)
    setError(null)
    try {
      await usersApi.updateClientProfile(user.id, {
        gender,
        blockCoachInquiries: value,
        city: city.trim() || null,
      })
      showToast('Profile saved')
      setBlockCoachInquiries(value)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this setting.')
    } finally {
      setSavingBlock(false)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="My Profile" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="My Profile" />
      <div className="px-5 space-y-4 pb-6">
        <Card className="flex items-center gap-4">
          <div className="w-14 h-14 rounded-full bg-surface-tint-2 flex items-center justify-center text-xl font-bold text-brand flex-shrink-0">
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
          <div className="pt-3 mt-1 border-t border-ink-100">
            <TextField label="City" value={city} onChange={e => setCity(e.target.value)}
              placeholder="Alexandria" />
            <p className="text-xs text-ink-400 mt-1 mb-2">Used to recommend coaches near you.</p>
            <Button fullWidth className="h-11" loading={savingCity} onClick={handleSaveCity}>
              {savedCity
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                : savingCity ? 'Saving…' : 'Save City'}
            </Button>
          </div>
        </Card>

        {/* Fitness goals */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Fitness Goals</p>
          <p className="text-xs text-ink-500 mb-3">
            Used to recommend coaches who specialize in your areas of interest.
          </p>
          <div className="flex flex-wrap gap-2 mb-3">
            {specialties.map(s => (
              <button
                key={s.id}
                type="button"
                onClick={() => toggleGoal(s.id)}
                className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                  fitnessGoals.has(s.id)
                    ? 'bg-brand-fill text-on-fill border-border-brand'
                    : 'border-ink-300 text-ink-700'
                }`}
              >
                {s.name}
              </button>
            ))}
          </div>
          <Button fullWidth loading={savingGoals} onClick={handleSaveFitnessGoals}>
            {savedGoals
              ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
              : savingGoals ? 'Saving…' : 'Save Fitness Goals'}
          </Button>
        </Card>

        {/* Block coach inquiries */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Coach Inquiries</p>
          <p className="text-xs text-ink-500 mb-3">
            Control whether coaches can reach out to you directly with an inquiry.
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetBlockCoachInquiries(false)} disabled={savingBlock}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !blockCoachInquiries ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              Open to inquiries
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Coaches can contact you</span>
            </button>
            <button onClick={() => handleSetBlockCoachInquiries(true)} disabled={savingBlock}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                blockCoachInquiries ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              Blocked
              <span className="block text-xs font-normal text-ink-500 mt-0.5">No new inquiries</span>
            </button>
          </div>
        </Card>

        {/* Trained previously with */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Trained previously with</p>
          <p className="text-xs text-ink-500 mb-3">Add as many as you like.</p>
          {trainers.length > 0 && (
            <div className="flex flex-wrap gap-2 mb-3">
              {trainers.map((e, i) => (
                <span key={`${e.id ?? 'other'}-${i}`}
                  className="inline-flex items-center gap-1.5 text-xs font-medium bg-surface-tint-1
                             text-brand border border-border-brand-subtle rounded-pill px-3 py-1.5">
                  {e.name}
                  <button onClick={() => setTrainers(prev => prev.filter((_, j) => j !== i))}
                    aria-label={`Remove ${e.name}`} className="text-teal-700/70">×</button>
                </span>
              ))}
            </div>
          )}
          <div className="flex gap-2 mb-3">
            {(['app', 'other'] as PickerMode[]).map((m) => (
              <button key={m}
                onClick={() => { setCoachMode(m); setSelectedCoach(null); setCoachSearch('') }}
                className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                  coachMode === m ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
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
                  className="w-full h-10 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand mb-2"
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

          <Button variant="outline" fullWidth className="mt-3"
            disabled={coachMode === 'app' ? !selectedCoach : !previousTrainerOther.trim()}
            onClick={addTrainer}>
            + Add trainer
          </Button>

          <Button fullWidth className="mt-2" loading={savingCoach}
            onClick={() => saveProfile(setSavingCoach, setSavedCoach)}>
            {savedCoach
              ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
              : savingCoach ? 'Saving…' : 'Save'}
          </Button>
        </Card>

        {/* Trains in */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Trains in</p>
          <p className="text-xs text-ink-500 mb-3">Add as many as you like.</p>
          {trainingGyms.length > 0 && (
            <div className="flex flex-wrap gap-2 mb-3">
              {trainingGyms.map((e, i) => (
                <span key={`${e.id ?? 'other'}-${i}`}
                  className="inline-flex items-center gap-1.5 text-xs font-medium bg-surface-tint-1
                             text-brand border border-border-brand-subtle rounded-pill px-3 py-1.5">
                  {e.name}
                  <button onClick={() => setTrainingGyms(prev => prev.filter((_, j) => j !== i))}
                    aria-label={`Remove ${e.name}`} className="text-teal-700/70">×</button>
                </span>
              ))}
            </div>
          )}
          <div className="flex gap-2 mb-3">
            {(['app', 'other'] as PickerMode[]).map((m) => (
              <button key={m}
                onClick={() => { setGymMode(m); setSelectedGym(null); setGymSearch('') }}
                className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                  gymMode === m ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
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
                  className="w-full h-10 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand mb-2"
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

          <Button variant="outline" fullWidth className="mt-3"
            disabled={gymMode === 'app' ? !selectedGym : !trainsAtGymOther.trim()}
            onClick={addGym}>
            + Add gym
          </Button>

          <Button fullWidth className="mt-2" loading={savingGym}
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
