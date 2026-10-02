import { SignupPinField } from '../../components/map/LocationPicker'
import type { Pin } from '../../components/map/PinMap'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { SignupScene } from '../../components/SignupScene'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { clearPendingGoogleSignup, getPendingGoogleSignup } from '../../lib/googleSignup'
import { authApi } from '../../api/auth'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import {
  TrainingHistoryEditor,
  trainingHistoryComplete,
} from '../../components/TrainingHistoryEditor'
import type { GymDirectoryEntry, Specialty, TrainingHistoryEntry } from '../../types'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'

export function RegisterCoach() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { completeSession } = useAuth()
  /* Verified Google identity carried from sign-in — see RegisterClient. */
  const [googleSignup] = useState(() => getPendingGoogleSignup())

  // Basic fields
  const [fullName, setFullName]                       = useState(googleSignup?.profile.fullName ?? '')
  const [email, setEmail]                             = useState(googleSignup?.profile.email ?? '')
  const [phoneNumber, setPhoneNumber]                 = useState('')
  const [password, setPassword]                       = useState('')
  const [dateOfBirth, setDateOfBirth]                 = useState('')
  const [gender, setGender]                           = useState<'male' | 'female' | ''>('')
  const [city, setCity]                               = useState('')
  const [bio, setBio]                                 = useState('')
  const [trainingHistory, setTrainingHistory]         = useState<TrainingHistoryEntry[]>([])
  const [experienceDescription, setExperienceDescription] = useState('')
  const [offersOnline, setOffersOnline]               = useState(false)
  const [pin, setPin]                                 = useState<Pin | null>(null)
  const [certFile, setCertFile]                       = useState<File | null>(null)
  const [nutritionCertFile, setNutritionCertFile]     = useState<File | null>(null)
  const [specialties, setSpecialties]                 = useState<Specialty[]>([])
  const [selectedSpecialties, setSelectedSpecialties] = useState<Set<number>>(new Set())

  // Platform gyms for the "where you trained" picker. Loaded once — the picker
  // is a dropdown, unlike the affiliation field's debounced search.
  const [allGyms, setAllGyms]                         = useState<GymDirectoryEntry[]>([])

  // Gym affiliation
  const [isAffiliated, setIsAffiliated]               = useState<boolean | null>(null)
  const [gymSearch, setGymSearch]                     = useState('')
  const [gymResults, setGymResults]                   = useState<GymDirectoryEntry[]>([])
  const [selectedGym, setSelectedGym]                 = useState<GymDirectoryEntry | null>(null)
  const [isOtherGym, setIsOtherGym]                   = useState(false)
  const [otherGymName, setOtherGymName]               = useState('')
  const [searchingGyms, setSearchingGyms]             = useState(false)

  const [error, setError]         = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || [phoneNumber, password, dateOfBirth, gender, city, bio, experienceDescription, otherGymName].some(v => v !== '')
    || trainingHistory.length > 0 || offersOnline || certFile !== null || nutritionCertFile !== null || pin !== null
    || selectedSpecialties.size > 0 || isAffiliated !== null
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty)

  /* The gym question is a required choice with a conditional follow-up, so it
     belongs in the same gate as the plain fields — the submit button stays grey
     until the whole form, branches included, is answerable. */
  const gymChoiceComplete =
    isAffiliated === false
    || (isAffiliated === true
        && (selectedGym != null || (isOtherGym && otherGymName.trim().length > 0)))

  /* Experience, certification and specialties join the same gate: all are
     mandatory for a coach, since admin approval reviews the document, search
     ranks on the years derived from the history, and search and
     recommendations both match on specialties. */
  const complete =
    (googleSignup
      ? allFilled(fullName, email, phoneNumber, dateOfBirth, gender)
      : allFilled(fullName, email, phoneNumber, dateOfBirth, gender, password))
    && gymChoiceComplete
    && trainingHistoryComplete(trainingHistory)
    && certFile != null
    && selectedSpecialties.size > 0

  function toggleSpecialty(id: number) {
    setSelectedSpecialties(prev => {
      const next = new Set(prev)
      next.has(id) ? next.delete(id) : next.add(id)
      return next
    })
  }

  // Nobody is signed in on this screen, so every read here has to be public —
  // hence the gym directory rather than gymsApi.search, which 401s signed out.
  useEffect(() => {
    gymsApi.directory().then(setAllGyms).catch(() => setAllGyms([]))
    specialtiesApi.listActive().then(setSpecialties).catch(() => setSpecialties([]))
  }, [])

  // Debounced gym search
  useEffect(() => {
    if (!isAffiliated || isOtherGym || gymSearch.trim().length < 2) {
      setGymResults([])
      return
    }
    const t = setTimeout(async () => {
      setSearchingGyms(true)
      try {
        const results = await gymsApi.directory(gymSearch.trim())
        setGymResults(results)
      } catch { setGymResults([]) }
      finally { setSearchingGyms(false) }
    }, 300)
    return () => clearTimeout(t)
  }, [gymSearch, isAffiliated, isOtherGym])

  async function readFileAsDataUrl(file: File): Promise<string> {
    return new Promise((res, rej) => {
      const r = new FileReader()
      r.onload  = () => res(r.result as string)   // keep full data URL with MIME type
      r.onerror = rej
      r.readAsDataURL(file)
    })
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    // Kept as a backstop: a disabled submit button doesn't stop every browser
    // from submitting on Enter from inside a field.
    if (!gender) { setError(t('auth.register.gym.pickGender')); return }
    if (isAffiliated === null) { setError(t('auth.register.coach.pickAffiliation')); return }
    if (isAffiliated && !selectedGym && !isOtherGym) {
      setError(t('auth.register.coach.pickGym')); return
    }
    if (isAffiliated && isOtherGym && !otherGymName.trim()) {
      setError(t('auth.register.coach.enterGymName')); return
    }
    if (!trainingHistoryComplete(trainingHistory)) {
      setError(t('auth.register.coach.needTrainingHistory')); return
    }
    if (!certFile) { setError(t('auth.register.coach.needCert')); return }
    if (selectedSpecialties.size === 0) { setError(t('auth.register.coach.needSpecialty')); return }
    setSubmitting(true); setError(null)
    try {
      const certificationPdf = await readFileAsDataUrl(certFile)
      const nutritionCertificationPdf = nutritionCertFile
        ? await readFileAsDataUrl(nutritionCertFile)
        : null
      const user = await authApi.registerCoach({
        googleIdToken: googleSignup?.idToken ?? null,
        password: googleSignup ? null : password,
        email,
        fullName,
        phoneNumber,
        profileImageUrl: null,
        dateOfBirth,
        gender,
        bio: bio || null,
        trainingHistory,
        experienceDescription: experienceDescription || null,
        certificationPdf,
        nutritionCertificationPdf,
        isIndependent: !isAffiliated,
        offersOnline,
        city: city || null,
        affiliatedGymId:   selectedGym?.id ?? null,
        affiliatedGymName: isOtherGym ? otherGymName.trim() : null,
        specialtyIds: [...selectedSpecialties],
        latitude: pin?.[0] ?? null,
        longitude: pin?.[1] ?? null,
      })
      clearPendingGoogleSignup()
      await completeSession(user)
      allowLeave()   // signed up: the form is done, not abandoned
      navigate('/coach/home', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.register.failed'))
    } finally { setSubmitting(false) }
  }

  return (
    <SignupScene role="coach">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.coach.title')} subtitle={t('auth.register.gym.subtitle')} />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">

        <TextField label={t('auth.field.fullName')} required value={fullName} onChange={e => setFullName(e.target.value)} />
        <TextField label={t('auth.field.email')} type="email" required value={email} onChange={e => setEmail(e.target.value)} />
        <TextField label={t('auth.field.phone')} required value={phoneNumber} onChange={e => setPhoneNumber(e.target.value)} />
        <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth} onChange={e => setDateOfBirth(e.target.value)} />
        <SelectField label={t('auth.field.gender')} required value={gender} onChange={e => setGender(e.target.value as 'male' | 'female')}>
          <option value="">{t('auth.field.selectGender')}</option>
          <option value="male">{t('gender.male')}</option>
          <option value="female">{t('gender.female')}</option>
        </SelectField>
        <TextField label={t('auth.field.city')} value={city} onChange={e => setCity(e.target.value)} />
        {/* Years of experience is no longer typed in — it is derived from these
            entries server-side, so the two can never disagree. */}
        <TrainingHistoryEditor
          history={trainingHistory}
          gyms={allGyms}
          onChange={setTrainingHistory}
        />
        <TextArea label={t('auth.field.experienceDescription')} value={experienceDescription} onChange={e => setExperienceDescription(e.target.value)} />
        <TextArea label={t('auth.field.bio')} value={bio} onChange={e => setBio(e.target.value)} />

        {/* ── Gym affiliation ── */}
        <div>
          <p className="text-sm font-medium text-ink-700 mb-2">{t('auth.register.coach.affiliatedQuestion')}</p>
          <div className="flex gap-2">
            {([true, false] as const).map(v => (
              <button key={String(v)} type="button"
                onClick={() => {
                  setIsAffiliated(v)
                  if (!v) { setSelectedGym(null); setGymSearch(''); setGymResults([]); setIsOtherGym(false); setOtherGymName('') }
                }}
                className={`flex-1 h-11 rounded-pill text-sm font-medium border transition-colors ${
                  isAffiliated === v
                    ? 'bg-brand-fill text-on-fill border-border-brand'
                    : 'border-ink-300 text-ink-700'
                }`}>
                {t(v ? 'common.yes' : 'common.no')}
              </button>
            ))}
          </div>
        </div>

        {/* Gym search (shown when affiliated = true) */}
        {isAffiliated && (
          <div className="space-y-3">
            {!isOtherGym && (
              <>
                <TextField
                  label={t('auth.register.coach.searchGym')}
                  value={gymSearch}
                  onChange={e => { setGymSearch(e.target.value); setSelectedGym(null) }}
                  placeholder={t('auth.register.coach.searchGymPlaceholder')}
                />
                {searchingGyms && <p className="text-xs text-ink-500">{t('auth.register.coach.searching')}</p>}

                {/* Gym results */}
                {gymResults.length > 0 && !selectedGym && (
                  <div className="border border-ink-200 rounded-2xl overflow-hidden">
                    {gymResults.map(g => (
                      <button key={g.id} type="button"
                        onClick={() => { setSelectedGym(g); setGymResults([]) }}
                        className="w-full flex justify-between items-center px-4 py-3
                                   hover:bg-surface-tint-1 border-b border-ink-100 last:border-0 text-start">
                        <div>
                          <p className="text-sm font-medium text-ink-900">{g.businessName}</p>
                          <p className="text-xs text-ink-500">{g.city}</p>
                        </div>
                        <span className="text-xs text-brand font-semibold">{t('auth.register.coach.select')}</span>
                      </button>
                    ))}
                  </div>
                )}

                {/* Selected gym */}
                {selectedGym && (
                  <div className="flex items-center justify-between bg-surface-tint-1 border border-border-brand-subtle
                                  rounded-2xl px-4 py-3">
                    <div>
                      <p className="text-sm font-semibold text-brand-strong">{selectedGym.businessName}</p>
                      <p className="text-xs text-brand">{selectedGym.city}</p>
                    </div>
                    <button type="button" onClick={() => setSelectedGym(null)}
                      className="text-xs text-red-600 font-semibold">
                      {t('auth.register.coach.change')}
                    </button>
                  </div>
                )}
              </>
            )}

            {/* Other gym input */}
            {isOtherGym && (
              <TextField
                label={t('auth.register.coach.yourGymName')}
                required
                value={otherGymName}
                onChange={e => setOtherGymName(e.target.value)}
              />
            )}

            {/* Toggle between search and "other" */}
            <button type="button"
              onClick={() => {
                setIsOtherGym(v => !v)
                setSelectedGym(null); setGymSearch(''); setGymResults([])
              }}
              className="text-xs font-semibold text-brand">
              {/* The arrow is part of the string so the translator can put it
                  on the side the language actually reads toward. */}
              {isOtherGym
                ? t('auth.register.coach.searchInstead')
                : t('auth.register.coach.notListed')}
            </button>
          </div>
        )}

        {/* Specialties — required, unlike the client's optional fitness goals.
            A client with none just gets generic recommendations; a coach with
            none is missing from the searches meant to surface them. */}
        {specialties.length > 0 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-1.5">
              {t('auth.register.coach.specialtiesTitle')}
              <span className="text-red-600 ms-0.5" aria-hidden>*</span>
            </p>
            <p className="text-xs text-ink-500 mb-2">
              {t('auth.register.coach.specialtiesHint')}
            </p>
            <div className="flex flex-wrap gap-2">
              {specialties.map(s => (
                <button key={s.id} type="button"
                  onClick={() => toggleSpecialty(s.id)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                    selectedSpecialties.has(s.id)
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}>
                  {s.name}
                </button>
              ))}
            </div>
          </div>
        )}

        {/* Certification upload */}
        <label className="block">
          <span className="text-sm font-medium text-ink-700 mb-1.5 block">
            {t('auth.register.coach.certLabel')}
            <span className="text-red-600 ms-0.5" aria-hidden>*</span>
          </span>
          <input type="file" accept=".pdf,.jpg,.jpeg,.png,.heic,.webp"
            onChange={e => setCertFile(e.target.files?.[0] ?? null)}
            className="text-sm text-ink-700" />
          {certFile && (
            <p className="text-xs text-brand mt-1 inline-flex items-center gap-1">
              <Check className="w-3.5 h-3.5" /> {certFile.name}
            </p>
          )}
        </label>

        {/* Optional nutrition certificate. Reviewed on its own track — leaving
            it out never holds up the coach's own approval, and it can be added
            from the profile at any time later. */}
        <label className="block">
          <span className="text-sm font-medium text-ink-700 mb-1.5 block">
            {t('auth.register.coach.nutritionCertLabel')}
          </span>
          <input type="file" accept=".pdf,.jpg,.jpeg,.png,.heic,.webp"
            onChange={e => setNutritionCertFile(e.target.files?.[0] ?? null)}
            className="text-sm text-ink-700" />
          <p className="text-xs text-ink-500 mt-1">
            {t('auth.register.coach.nutritionCertHint')}
          </p>
          {nutritionCertFile && (
            <p className="text-xs text-brand mt-1 inline-flex items-center gap-1">
              <Check className="w-3.5 h-3.5" /> {nutritionCertFile.name}
            </p>
          )}
        </label>

        <label className="flex items-center gap-2 text-sm text-ink-700">
          <input type="checkbox" checked={offersOnline}
            onChange={e => setOffersOnline(e.target.checked)} className="w-4 h-4" />
          {t('auth.register.coach.offersOnline')}
        </label>

        {/* Optional: where clients find this coach on Explore's map. A coach
            employed by a platform gym who skips it is shown at that gym. */}
        <SignupPinField
          value={pin}
          onChange={setPin}
          hint={selectedGym ? t('location.signupCoachAtGym', { gym: selectedGym.businessName }) : t('location.coachHint')}
        />

        {/* Google is the credential on a Google signup — see RegisterClient. */}
        {!googleSignup && (
          <PasswordField label={t('auth.field.password')} required value={password} onChange={setPassword} />
        )}
        <Button type="submit" fullWidth loading={submitting} disabled={!complete}>
          {submitting ? t('common.submitting') : t('auth.register.gym.submit')}
        </Button>
      </form>
    </SignupScene>
  )
}
