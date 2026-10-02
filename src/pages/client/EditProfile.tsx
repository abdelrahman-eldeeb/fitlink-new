import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import {
  Building2, CalendarDays, Check, ChevronRight, Dumbbell, Lock, LockOpen, MapPin, Pencil, Search, UserRound, X,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { VenueImage } from '../../components/VenueImage'
import { AvatarPicker, CoachAvatar, FitAvatar } from '../../components/FitAvatar'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import { fitnessIcon } from '../../lib/fitnessIcons'
import type { TrainingBackgroundEntry, CoachProfileResponse, GymResponse, Specialty } from '../../types'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'

type PickerMode = 'app' | 'other'

/** The profile's sub-screens. Each is a history entry (location.state.view),
 *  so the header Back, the phone's Back and a refresh all agree. */
type View = 'main' | 'about' | 'goals' | 'inquiries' | 'coaches' | 'gyms'

interface Saved {
  city: string
  trainers: TrainingBackgroundEntry[]
  gyms: TrainingBackgroundEntry[]
  goals: Set<number>
}

export function ClientEditProfile() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const view: View = (location.state as { view?: View } | null)?.view ?? 'main'
  const open = (v: View) => navigate(location.pathname, { state: { view: v } })
  // Each sub-screen opens at its top, like a screen of its own.
  useEffect(() => { document.querySelector('.app-scroll')?.scrollTo(0, 0) }, [view])

  const [gender, setGender] = useState<string | null>(null)
  const { showToast } = useToast()
  const [dateOfBirth, setDateOfBirth] = useState<string | null>(null)
  const [city, setCity] = useState('')
  const [savingCity, setSavingCity] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [savingCoach, setSavingCoach] = useState(false)
  const [savingGym, setSavingGym] = useState(false)

  // Avatar (phase_cc) — saved the moment it is confirmed in the sheet.
  const [avatarKey, setAvatarKey] = useState<string | null>(null)
  const [pickingAvatar, setPickingAvatar] = useState(false)
  const [savingAvatar, setSavingAvatar] = useState(false)

  // Block coach inquiries — closed until the profile says otherwise, which is
  // also where every new client starts (backend phase_au).
  const [blockCoachInquiries, setBlockCoachInquiries] = useState(true)
  const [savingBlock, setSavingBlock] = useState(false)

  // Fitness goals
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [fitnessGoals, setFitnessGoals] = useState<Set<number>>(new Set())
  const [savingGoals, setSavingGoals] = useState(false)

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

  /* What was last saved. The page saves in sections, so "unsaved" means the
     city / coaches / gyms differ from the last profile save, or the goals from
     the last goals save — or text is typed into an "other" box but not added
     yet. Searches, the inquiry choice and the avatar (saved on tap) are not
     unsaved work. */
  const [saved, setSaved] = useState<Saved | null>(null)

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
      setAvatarKey(p.avatarKey ?? null)
      setSaved({
        city: p.city ?? '', trainers: p.previousTrainers ?? [], gyms: p.trainingGyms ?? [],
        goals: new Set(p.fitnessGoalSpecialtyIds),
      })
    }).catch((err) => {
      setError(err instanceof ApiError ? err.message : t('coach.home.profileFailed'))
    }).finally(() => setLoading(false))
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [user])

  const dirty = saved !== null && (
    profileSnapshot(city, trainers, trainingGyms) !== profileSnapshot(saved.city, saved.trainers, saved.gyms)
    || goalsSnapshot(fitnessGoals) !== goalsSnapshot(saved.goals)
    || previousTrainerOther.trim() !== '' || trainsAtGymOther.trim() !== '')
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(dirty)

  /* Leaving a sub-screen only happens when nothing is unsaved or the client
     chose "Leave" in the guard — so whatever is still a draft then is
     abandoned, and the overview must show what is actually saved. */
  useEffect(() => {
    if (!saved) return
    setCity(saved.city); setTrainers(saved.trainers); setTrainingGyms(saved.gyms)
    setFitnessGoals(new Set(saved.goals))
    setPreviousTrainerOther(''); setTrainsAtGymOther('')
    setSelectedCoach(null); setSelectedGym(null); setCoachSearch(''); setGymSearch('')
    setError(null)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view])

  /** The picker adds one entry at a time; the list above it is what gets saved. */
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
        ? t('client.editProfile.pickCoachFirst')
        : t('client.editProfile.typeCoachFirst'), 'error')
      return
    }
    if (trainers.some(t => t.id === entry.id && t.name === entry.name)) {
      showToast(t('client.editProfile.alreadyInList', { name: entry.name }), 'error')
      return
    }
    setTrainers(prev => [...prev, entry])
    setSelectedCoach(null); setCoachSearch(''); setPreviousTrainerOther('')
    showToast(t('client.editProfile.added', { name: entry.name }))
  }

  function addGym() {
    const entry: TrainingBackgroundEntry | null =
      gymMode === 'app' && selectedGym ? { id: selectedGym.id, name: selectedGym.name }
      : gymMode === 'other' && trainsAtGymOther.trim() ? { id: null, name: trainsAtGymOther.trim() }
      : null
    if (!entry) {
      showToast(gymMode === 'app'
        ? t('client.editProfile.pickGymFirst')
        : t('client.editProfile.typeGymFirst'), 'error')
      return
    }
    if (trainingGyms.some(g => g.id === entry.id && g.name === entry.name)) {
      showToast(t('client.editProfile.alreadyInList', { name: entry.name }), 'error')
      return
    }
    setTrainingGyms(prev => [...prev, entry])
    setSelectedGym(null); setGymSearch(''); setTrainsAtGymOther('')
    showToast(t('client.editProfile.added', { name: entry.name }))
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
      showToast(t('gym.profile.saved'))
      setSaved(s => s && { ...s, city, trainers, gyms: trainingGyms })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.editProfile.cityFailed'))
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
      showToast(t('client.editProfile.goalsSaved'))
      setSaved(s => s && { ...s, goals: new Set(fitnessGoals) })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.editProfile.goalsFailed'))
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
  async function saveProfile(setBusy: (v: boolean) => void) {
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
      showToast(t('gym.profile.saved'))
      setSaved(s => s && { ...s, city, trainers, gyms: trainingGyms })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleSetBlockCoachInquiries(value: boolean) {
    if (!user || value === blockCoachInquiries) return
    setSavingBlock(true)
    setError(null)
    try {
      await usersApi.updateClientProfile(user.id, {
        gender,
        blockCoachInquiries: value,
        city: (saved?.city ?? city).trim() || null,
      })
      showToast(t('gym.profile.saved'))
      setBlockCoachInquiries(value)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.settingFailed'))
    } finally {
      setSavingBlock(false)
    }
  }

  async function handleSaveAvatar(key: string) {
    if (!user) return
    setSavingAvatar(true)
    setError(null)
    try {
      // Training background left out on purpose: null leaves it untouched.
      await usersApi.updateClientProfile(user.id, {
        gender,
        city: (saved?.city ?? city).trim() || null,
        avatarKey: key,
      })
      setAvatarKey(key)
      setPickingAvatar(false)
      showToast(t('client.avatar.saved'))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('client.avatar.failed'), 'error')
    } finally {
      setSavingAvatar(false)
    }
  }

  const titles: Record<View, string> = {
    main: t('client.profile.myProfile.title'),
    about: t('trainee.profile.aboutYou'),
    goals: t('client.editProfile.fitnessGoals'),
    inquiries: t('client.editProfile.coachInquiries'),
    coaches: t('client.editProfile.trainedWith'),
    gyms: t('client.editProfile.trainsIn'),
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title={titles[view]} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  const savedGoals = specialties.filter(s => saved?.goals.has(s.id))
  const age = ageFrom(dateOfBirth)
  const genderLabel = gender ? t(`gender.${gender}`, { defaultValue: gender }) : null

  return (
    <div>
      {unsavedPrompt}
      <TopHeader title={titles[view]} backFallback={view === 'main' ? undefined : location.pathname} />

      <div key={view} className="fl-view-in">
        {error && <div className="px-5 mb-3"><ErrorBanner message={error} /></div>}

        {/* ── Overview: "this is me on FitLink" ───────────────────────────── */}
        {view === 'main' && (
          <div className="pb-8">
            <div className="px-5 flex flex-col items-center text-center">
              <button type="button" onClick={() => setPickingAvatar(true)}
                aria-label={t('client.avatar.change')}
                className="relative rounded-[36px] transition-transform duration-150 active:scale-[0.97]">
                <FitAvatar avatarKey={avatarKey} size={112} rounded="squircle" />
                <span className="absolute -bottom-1 -end-1 w-9 h-9 rounded-full bg-brand-fill text-on-fill
                                 flex items-center justify-center border-[3px] border-[var(--color-surface)] shadow-card">
                  <Pencil className="w-4 h-4" />
                </span>
              </button>
              {!avatarKey && (
                <button type="button" onClick={() => setPickingAvatar(true)}
                  className="mt-3 text-xs font-semibold text-brand">{t('client.avatar.choose')}</button>
              )}
              <h2 className="mt-4 text-2xl font-bold tracking-tight text-ink-900">{user?.fullName}</h2>
              <p className="mt-1 text-sm text-ink-700 inline-flex items-center gap-1">
                <MapPin className="w-3.5 h-3.5 text-brand" aria-hidden />
                {saved?.city || <button type="button" onClick={() => open('about')} className="text-brand font-medium">{t('trainee.profile.addCity')}</button>}
              </p>
              <p className="mt-0.5 text-xs text-ink-500 truncate max-w-full">{user?.email}</p>
            </div>

            {/* Three facts, hairline-separated — not a card. */}
            <dl className="mx-5 mt-6 grid grid-cols-3 border-y border-ink-100 divide-x divide-ink-100 rtl:divide-x-reverse">
              <Fact label={t('trainee.profile.age')} value={age != null ? t('trainee.profile.years', { count: age }) : null} />
              <Fact label={t('auth.field.gender')} value={genderLabel} />
              <Fact label={t('trainee.profile.born')} value={dateOfBirth
                ? fmt.date(dateOfBirth, { day: 'numeric', month: 'short', year: 'numeric' }) : null} />
            </dl>

            <SectionHead title={t('trainee.profile.focus')} action={t('trainee.profile.edit')} onAction={() => open('goals')} />
            <div className="px-5">
              {savedGoals.length > 0 ? (
                <ul className="grid grid-cols-3 gap-2.5">
                  {savedGoals.map(s => {
                    const Icon = fitnessIcon(s.name)
                    return (
                      <li key={s.id} className="rounded-2xl bg-surface-tint-1 px-3 pt-3 pb-3.5 flex flex-col gap-2 min-h-[92px]">
                        <span className="w-9 h-9 rounded-xl bg-surface flex items-center justify-center">
                          <Icon className="w-[18px] h-[18px] text-brand" aria-hidden />
                        </span>
                        <span className="text-xs font-semibold text-ink-900 leading-snug">{s.name}</span>
                      </li>
                    )
                  })}
                </ul>
              ) : (
                <button type="button" onClick={() => open('goals')}
                  className="w-full text-start rounded-2xl border border-dashed border-ink-300 px-4 py-4">
                  <p className="text-sm font-semibold text-ink-900">{t('trainee.goals.heading')}</p>
                  <p className="text-xs text-ink-500 mt-0.5">{t('trainee.profile.focusEmpty')}</p>
                  <p className="text-xs font-semibold text-brand mt-2">{t('trainee.profile.chooseGoals')}</p>
                </button>
              )}
            </div>

            <SectionHead title={t('trainee.profile.aboutYou')} action={t('trainee.profile.edit')} onAction={() => open('about')} />
            <div className="px-5">
              <Row icon={CalendarDays} label={t('auth.field.dateOfBirth')} value={dateOfBirth
                ? fmt.date(dateOfBirth, { year: 'numeric', month: 'long', day: 'numeric' }) : null} />
              <Row icon={UserRound} label={t('auth.field.gender')} value={genderLabel} />
              <Row icon={MapPin} label={t('auth.field.city')} value={saved?.city || null} onClick={() => open('about')} />
            </div>

            <SectionHead title={t('trainee.profile.training')} />
            <div className="px-5">
              <Row icon={blockCoachInquiries ? Lock : LockOpen} label={t('client.editProfile.coachInquiries')}
                value={t(blockCoachInquiries ? 'trainee.inquiries.private' : 'client.editProfile.openToInquiries')}
                accent={!blockCoachInquiries} onClick={() => open('inquiries')} />
              <Row icon={Dumbbell} label={t('client.editProfile.trainedWith')}
                value={namesPreview(saved?.trainers ?? [], t)} onClick={() => open('coaches')} />
              <Row icon={Building2} label={t('client.editProfile.trainsIn')}
                value={namesPreview(saved?.gyms ?? [], t)} onClick={() => open('gyms')} />
            </div>
          </div>
        )}

        {/* ── About you ───────────────────────────────────────────────────── */}
        {view === 'about' && (
          <div className="px-5 pb-8">
            <Row icon={CalendarDays} label={t('auth.field.dateOfBirth')} value={dateOfBirth
              ? fmt.date(dateOfBirth, { year: 'numeric', month: 'long', day: 'numeric' }) : null} />
            <Row icon={UserRound} label={t('auth.field.gender')} value={genderLabel} />
            <div className="pt-5">
              <TextField label={t('auth.field.city')} value={city} onChange={e => setCity(e.target.value)}
                placeholder={t('governorate.Alexandria')} />
              <p className="text-xs text-ink-500 mt-1.5">{t('client.editProfile.cityHint')}</p>
            </div>
            <Button fullWidth className="mt-6" loading={savingCity} onClick={handleSaveCity}
              disabled={saved != null && city.trim() === saved.city.trim()}>
              {savingCity ? t('common.saving') : t('client.editProfile.saveCity')}
            </Button>
          </div>
        )}

        {/* ── Fitness goals ───────────────────────────────────────────────── */}
        {view === 'goals' && (
          <div>
            <div className="px-5 pb-4">
              <h2 className="text-2xl font-bold tracking-tight text-ink-900">{t('trainee.goals.heading')}</h2>
              <p className="text-sm text-ink-500 mt-1 mb-5">{t('trainee.goals.sub')}</p>
              <div className="grid grid-cols-2 gap-2.5">
                {specialties.map(s => {
                  const on = fitnessGoals.has(s.id)
                  const Icon = fitnessIcon(s.name)
                  return (
                    <button key={s.id} type="button" aria-pressed={on} onClick={() => toggleGoal(s.id)}
                      className={`relative flex items-center gap-2.5 min-h-[60px] ps-2.5 pe-8 py-2.5 rounded-2xl border text-start
                                  transition-colors duration-150 active:scale-[0.98] ${
                        on ? 'border-border-brand bg-surface-tint-1' : 'border-ink-100 bg-surface'
                      }`}>
                      <span className={`w-9 h-9 shrink-0 rounded-xl flex items-center justify-center transition-colors ${
                        on ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
                      }`}>
                        <Icon className="w-[18px] h-[18px]" aria-hidden />
                      </span>
                      <span className={`text-[13px] leading-snug ${on ? 'font-semibold text-ink-900' : 'font-medium text-ink-700'}`}>
                        {s.name}
                      </span>
                      {on && (
                        <span className="absolute top-2 end-2 w-5 h-5 rounded-full bg-brand-fill text-on-fill flex items-center justify-center fl-pop">
                          <Check className="w-3 h-3" strokeWidth={3} />
                        </span>
                      )}
                    </button>
                  )
                })}
              </div>
            </div>
            <StickyBar>
              <Button fullWidth loading={savingGoals} onClick={handleSaveFitnessGoals}>
                {savingGoals ? t('common.saving') : t('trainee.goals.save', { count: fitnessGoals.size })}
              </Button>
            </StickyBar>
          </div>
        )}

        {/* ── Coach inquiries: a privacy preference ───────────────────────── */}
        {view === 'inquiries' && (
          <div className="px-5 pb-8">
            <p className="text-sm text-ink-500 mb-5">{t('trainee.inquiries.sub')}</p>
            <div role="radiogroup" aria-label={t('client.editProfile.coachInquiries')} className="space-y-2.5">
              <Choice on={!blockCoachInquiries} disabled={savingBlock} icon={LockOpen}
                title={t('client.editProfile.openToInquiries')} hint={t('client.editProfile.openToInquiriesHint')}
                onClick={() => handleSetBlockCoachInquiries(false)} />
              <Choice on={blockCoachInquiries} disabled={savingBlock} icon={Lock}
                title={t('trainee.inquiries.private')} hint={t('client.editProfile.blockedHint')}
                onClick={() => handleSetBlockCoachInquiries(true)} />
            </div>
            <p className="text-xs text-ink-500 mt-4">{t('trainee.inquiries.note')}</p>
          </div>
        )}

        {/* ── Trained previously with ─────────────────────────────────────── */}
        {view === 'coaches' && (
          <div>
            <div className="px-5 pb-6">
              <ChosenList entries={trainers} emptyText={t('trainee.background.noCoaches')}
                render={e => <CoachAvatar size={40} image={coachResults.find(c => c.id === e.id)?.photoImage} />}
                onRemove={i => setTrainers(prev => prev.filter((_, j) => j !== i))} />

              <p className="text-xs font-semibold uppercase tracking-wide text-ink-500 mt-6 mb-2.5">{t('trainee.background.addCoach')}</p>
              <ModeSwitch mode={coachMode} appLabel={t('client.editProfile.fitlinkCoach')}
                onChange={m => { setCoachMode(m); setSelectedCoach(null); setCoachSearch('') }} />

              {coachMode === 'app' ? (
                <>
                  <SearchBox value={coachSearch} label={t('client.editProfile.searchCoach')}
                    onChange={v => { setCoachSearch(v); setSelectedCoach(null) }} />
                  <ul className="mt-1">
                    {coachResults.map(c => {
                      const on = selectedCoach?.id === c.id
                      return (
                        <li key={c.id}>
                          <PickRow on={on}
                            onClick={() => setSelectedCoach(on ? null : { id: c.id, name: c.fullName })}
                            media={<CoachAvatar size={44} image={c.photoImage} />}
                            title={c.fullName}
                            sub={[c.specialtyNames?.[0], c.city].filter(Boolean).join(' · ')} />
                        </li>
                      )
                    })}
                  </ul>
                </>
              ) : (
                <div className="mt-3">
                  <TextField label={t('client.editProfile.trainerName')} value={previousTrainerOther}
                    onChange={(e) => setPreviousTrainerOther(e.target.value)}
                    placeholder={t('client.editProfile.trainerNamePlaceholder')} />
                </div>
              )}
            </div>
            <StickyBar>
              <div className="flex gap-2">
                <Button variant="outline" className="flex-1 px-3"
                  disabled={coachMode === 'app' ? !selectedCoach : !previousTrainerOther.trim()}
                  onClick={addTrainer}>
                  {t('client.editProfile.addTrainer')}
                </Button>
                <Button className="flex-1 px-3" loading={savingCoach} onClick={() => saveProfile(setSavingCoach)}>
                  {savingCoach ? t('common.saving') : t('common.save')}
                </Button>
              </div>
            </StickyBar>
          </div>
        )}

        {/* ── Trains in ───────────────────────────────────────────────────── */}
        {view === 'gyms' && (
          <div>
            <div className="px-5 pb-6">
              <ChosenList entries={trainingGyms} emptyText={t('trainee.background.noGyms')}
                render={e => {
                  const g = gymResults.find(r => r.id === e.id)
                  return <VenueImage name={e.name} image={g?.coverImage} aspect="1/1" rounded="rounded-xl" className="w-10"
                    fallbackIcon={<Building2 className="w-4 h-4 text-white" />} />
                }}
                onRemove={i => setTrainingGyms(prev => prev.filter((_, j) => j !== i))} />

              <p className="text-xs font-semibold uppercase tracking-wide text-ink-500 mt-6 mb-2.5">{t('trainee.background.addGym')}</p>
              <ModeSwitch mode={gymMode} appLabel={t('client.editProfile.fitlinkGym')}
                onChange={m => { setGymMode(m); setSelectedGym(null); setGymSearch('') }} />

              {gymMode === 'app' ? (
                <>
                  <SearchBox value={gymSearch} label={t('client.editProfile.searchGym')}
                    onChange={v => { setGymSearch(v); setSelectedGym(null) }} />
                  <ul className="mt-1">
                    {gymResults.map(g => {
                      const on = selectedGym?.id === g.id
                      return (
                        <li key={g.id}>
                          <PickRow on={on}
                            onClick={() => setSelectedGym(on ? null : { id: g.id, name: g.businessName })}
                            media={<VenueImage name={g.businessName} image={g.coverImage} aspect="1/1" rounded="rounded-xl"
                              className="w-11" fallbackIcon={<Building2 className="w-4 h-4 text-white" />} />}
                            title={g.businessName}
                            sub={[g.area, g.city].filter(Boolean).join(' · ')} />
                        </li>
                      )
                    })}
                  </ul>
                </>
              ) : (
                <div className="mt-3">
                  <TextField label={t('training.gymName')} value={trainsAtGymOther}
                    onChange={(e) => setTrainsAtGymOther(e.target.value)}
                    placeholder={t('client.editProfile.gymNamePlaceholder')} />
                </div>
              )}
            </div>
            <StickyBar>
              <div className="flex gap-2">
                <Button variant="outline" className="flex-1 px-3"
                  disabled={gymMode === 'app' ? !selectedGym : !trainsAtGymOther.trim()}
                  onClick={addGym}>
                  {t('client.editProfile.addGym')}
                </Button>
                <Button className="flex-1 px-3" loading={savingGym} onClick={() => saveProfile(setSavingGym)}>
                  {savingGym ? t('common.saving') : t('common.save')}
                </Button>
              </div>
            </StickyBar>
          </div>
        )}
      </div>

      {pickingAvatar && (
        <AvatarPicker current={avatarKey} saving={savingAvatar}
          onSave={handleSaveAvatar} onClose={() => setPickingAvatar(false)} />
      )}
    </div>
  )
}

/* ── Pieces ─────────────────────────────────────────────────────────────── */

function Fact({ label, value }: { label: string; value: string | null }) {
  const { t } = useTranslation()
  return (
    <div className="py-3.5 px-2 text-center">
      <dd className="text-sm font-semibold text-ink-900 leading-tight">{value ?? t('client.editProfile.notSet')}</dd>
      <dt className="text-[11px] text-ink-500 mt-0.5">{label}</dt>
    </div>
  )
}

function SectionHead({ title, action, onAction }: { title: string; action?: string; onAction?: () => void }) {
  return (
    <div className="px-5 mt-8 mb-3 flex items-baseline justify-between">
      <h3 className="text-base font-bold text-ink-900">{title}</h3>
      {action && <button type="button" onClick={onAction} className="text-sm font-semibold text-brand">{action}</button>}
    </div>
  )
}

/** A label/value line. With onClick it is a drill-in and carries a chevron. */
function Row({ icon: Icon, label, value, onClick, accent = false }: {
  icon: React.ComponentType<{ className?: string }>
  label: string
  value: string | null
  onClick?: () => void
  accent?: boolean
}) {
  const { t } = useTranslation()
  const body = (
    <>
      <Icon className="w-[18px] h-[18px] text-ink-500 shrink-0" aria-hidden />
      <span className="text-sm text-ink-700 shrink-0">{label}</span>
      <span className={`ms-auto text-sm text-end truncate min-w-0 ${
        value ? (accent ? 'font-semibold text-brand' : 'font-medium text-ink-900') : 'text-ink-500'
      }`}>{value ?? t('client.editProfile.notSet')}</span>
      {onClick && <ChevronRight className="w-4 h-4 text-ink-500 shrink-0 rtl-mirror" aria-hidden />}
    </>
  )
  const cls = 'w-full flex items-center gap-3 py-3.5 border-b border-ink-100 last:border-0'
  return onClick
    ? <button type="button" onClick={onClick} className={`${cls} text-start active:opacity-70`}>{body}</button>
    : <div className={cls}>{body}</div>
}

function Choice({ on, disabled, icon: Icon, title, hint, onClick }: {
  on: boolean
  disabled: boolean
  icon: React.ComponentType<{ className?: string }>
  title: string
  hint: string
  onClick: () => void
}) {
  return (
    <button type="button" role="radio" aria-checked={on} disabled={disabled} onClick={onClick}
      className={`w-full flex items-start gap-3 p-4 rounded-2xl border text-start transition-colors duration-150 disabled:opacity-70 ${
        on ? 'border-border-brand bg-surface-tint-1' : 'border-ink-100 bg-surface'
      }`}>
      <span className={`w-10 h-10 shrink-0 rounded-xl flex items-center justify-center transition-colors ${
        on ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
      }`}>
        <Icon className="w-[18px] h-[18px]" />
      </span>
      <span className="flex-1 min-w-0">
        <span className="block text-sm font-semibold text-ink-900">{title}</span>
        <span className="block text-xs text-ink-500 mt-0.5 leading-relaxed">{hint}</span>
      </span>
      <span className={`mt-1 w-5 h-5 shrink-0 rounded-full border-2 flex items-center justify-center ${
        on ? 'border-border-brand' : 'border-ink-300'
      }`} aria-hidden>
        {on && <span className="w-2.5 h-2.5 rounded-full bg-brand-fill fl-pop" />}
      </span>
    </button>
  )
}

function ModeSwitch({ mode, appLabel, onChange }: { mode: PickerMode; appLabel: string; onChange: (m: PickerMode) => void }) {
  const { t } = useTranslation()
  return (
    <div className="relative grid grid-cols-2 bg-ink-100 p-1 rounded-full">
      <span aria-hidden className="absolute top-1 bottom-1 w-[calc(50%-4px)] rounded-full bg-surface shadow-sm transition-[inset-inline-start] duration-200"
        style={{ insetInlineStart: mode === 'app' ? 4 : 'calc(50%)' }} />
      {(['app', 'other'] as PickerMode[]).map(m => (
        <button key={m} type="button" aria-pressed={mode === m} onClick={() => onChange(m)}
          className={`relative h-9 text-[13px] font-semibold rounded-full transition-colors ${mode === m ? 'text-ink-900' : 'text-ink-500'}`}>
          {m === 'app' ? appLabel : t('client.editProfile.other')}
        </button>
      ))}
    </div>
  )
}

function SearchBox({ value, label, onChange }: { value: string; label: string; onChange: (v: string) => void }) {
  return (
    <div className="relative mt-3">
      <Search className="w-4 h-4 text-ink-500 absolute top-1/2 -translate-y-1/2 start-3.5" aria-hidden />
      <input value={value} onChange={e => onChange(e.target.value)} placeholder={label} aria-label={label}
        className="w-full h-11 ps-10 pe-3 rounded-full bg-ink-100 text-sm text-ink-900 outline-none
                   focus:ring-2 focus:ring-[var(--color-border-brand)]" />
    </div>
  )
}

/** One search result. Tapping selects it in place — the list stays, so the
 *  choice can be changed without searching again. */
function PickRow({ on, onClick, media, title, sub }: {
  on: boolean
  onClick: () => void
  media: React.ReactNode
  title: string
  sub: string
}) {
  return (
    <button type="button" aria-pressed={on} onClick={onClick}
      className={`w-full flex items-center gap-3 px-2.5 py-2.5 -mx-2.5 rounded-2xl text-start transition-colors duration-150 ${
        on ? 'bg-surface-tint-1' : 'active:bg-ink-100'
      }`}
      style={{ width: 'calc(100% + 20px)' }}>
      {media}
      <span className="flex-1 min-w-0">
        <span className="block text-sm font-semibold text-ink-900 truncate">{title}</span>
        {sub && <span className="block text-xs text-ink-500 truncate mt-0.5">{sub}</span>}
      </span>
      <span className={`w-6 h-6 shrink-0 rounded-full flex items-center justify-center transition-colors ${
        on ? 'bg-brand-fill text-on-fill' : 'border-2 border-ink-300'
      }`} aria-hidden>
        {on && <Check className="w-3.5 h-3.5 fl-pop" strokeWidth={3} />}
      </span>
    </button>
  )
}

/** What is on the list now (saved or just added), each removable. */
function ChosenList({ entries, emptyText, render, onRemove }: {
  entries: TrainingBackgroundEntry[]
  emptyText: string
  render: (e: TrainingBackgroundEntry) => React.ReactNode
  onRemove: (index: number) => void
}) {
  const { t } = useTranslation()
  if (entries.length === 0) return <p className="text-sm text-ink-500 py-2">{emptyText}</p>
  return (
    <ul>
      {entries.map((e, i) => (
        <li key={`${e.id ?? 'other'}-${i}`} className="flex items-center gap-3 py-2.5 border-b border-ink-100 last:border-0 fl-fade-in">
          {render(e)}
          <span className="flex-1 min-w-0">
            <span className="block text-sm font-semibold text-ink-900 truncate">{e.name}</span>
            <span className="block text-xs text-ink-500">{t(e.id == null ? 'trainee.background.other' : 'trainee.background.onFitlink')}</span>
          </span>
          <button type="button" onClick={() => onRemove(i)}
            aria-label={t('client.editProfile.removeNamed', { name: e.name })}
            className="w-9 h-9 rounded-full flex items-center justify-center text-ink-500 hover:bg-ink-100">
            <X className="w-4 h-4" />
          </button>
        </li>
      ))}
    </ul>
  )
}

/** Save stays in reach at the foot of the screen while the list scrolls (no
 *  tab bar on this nested page). */
function StickyBar({ children }: { children: React.ReactNode }) {
  return (
    <div className="sticky bottom-0 z-10 px-5 pt-6 bg-gradient-to-t from-[var(--color-surface)] from-70% to-transparent"
      style={{ paddingBottom: 'max(12px, env(safe-area-inset-bottom))' }}>
      {children}
    </div>
  )
}

function namesPreview(list: TrainingBackgroundEntry[], t: (k: string, o?: Record<string, unknown>) => string): string | null {
  if (list.length === 0) return null
  if (list.length === 1) return list[0].name
  return t('trainee.background.andMore', { name: list[0].name, count: list.length - 1 })
}

function ageFrom(dob: string | null): number | null {
  if (!dob) return null
  const [y, m, d] = dob.split('-').map(Number)
  const now = new Date()
  let age = now.getFullYear() - y
  if (now.getMonth() + 1 < m || (now.getMonth() + 1 === m && now.getDate() < d)) age--
  return age >= 0 ? age : null
}

function profileSnapshot(city: string, trainers: TrainingBackgroundEntry[], gyms: TrainingBackgroundEntry[]): string {
  return JSON.stringify([city.trim(), trainers, gyms])
}

function goalsSnapshot(goals: Set<number>): string {
  return JSON.stringify([...goals].sort((a, b) => a - b))
}
