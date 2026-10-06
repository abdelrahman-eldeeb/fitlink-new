import { PinHeading, SignupPinField } from '../../components/map/LocationPicker'
import { PinMap, type Pin } from '../../components/map/PinMap'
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
import { SignupProgress, useSignupStep } from '../../components/SignupSteps'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { asciiDigits, EGYPTIAN_MOBILE, EGYPTIAN_NATIONAL_ID, STRONG_PASSWORD } from '../../lib/signupRules'
import { specialtyLabel } from '../../lib/specialtyLabel'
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

const STEPS = 5

/** Which step a server refusal belongs to, by what it is about. The server's
 *  messages are fixed English sentences (RegistrationValidator, AuthServiceImpl). */
function stepOfError(message: string): number {
  const m = message.toLowerCase()
  if (m.includes('phone') || m.includes('password')) return 1
  if (m.includes('email') || m.includes('national id') || m.includes('birth')
      || m.includes('years old') || m.includes('gender')) return 2
  if (m.includes('certificat') || m.includes('trained') || m.includes('gym')
      || m.includes('independent') || m.includes('affiliated') || m.includes('document')) return 3
  if (m.includes('specialt')) return 4
  return 5
}

/**
 * Coach sign-up in five short steps (owner brief 2026-10-05), one form
 * underneath: every answer lives here and the application is sent once, by
 * "Submit for approval" on step 5 — the same single registerCoach call as
 * before. Steps and Back: see SignupSteps.
 *
 *   1 phone, password
 *   2 name, email, national ID, date of birth, gender
 *   3 certificates, where you have trained, bio, gym affiliation
 *   4 specialties
 *   5 where you train, city, online sessions → Submit for approval
 *
 * Fields the brief did not place went where they belong: date of birth on
 * step 2 (the server requires it, 16+); training history on step 3 (required —
 * experience years are derived from it); city and "offer online sessions" on
 * step 5 with the map (all optional, all about where the coach trains).
 * "Experience description" is no longer asked here; the coach can still write
 * it on their profile, where it is shown.
 *
 * Step 5's location follows the gym answer on step 3 (owner brief 2026-10-05):
 *   - no gym: the coach's own pin, optional;
 *   - a FitLink gym: no pin — the coach is found at the gym's pin, shown here
 *     read-only (the server derives it, so it follows the gym if it moves);
 *   - a gym not on FitLink: a pin is required, it is the coach's own, and the
 *     coach is independent — no gym is created or linked.
 * Picking a FitLink gym drops any pin placed earlier, so switching back never
 * revives a stale one.
 *
 * Files picked on step 3 are kept as File objects, so they survive moving
 * between steps; the picker shows the chosen name when you come back to it.
 */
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
  const [nationalId, setNationalId]                   = useState('')
  const [dateOfBirth, setDateOfBirth]                 = useState('')
  const [gender, setGender]                           = useState<'male' | 'female' | ''>('')
  const [city, setCity]                               = useState('')
  const [bio, setBio]                                 = useState('')
  const [trainingHistory, setTrainingHistory]         = useState<TrainingHistoryEntry[]>([])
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

  /** Where the coach will be found, decided by the gym answer on step 3. */
  const locationMode: 'own' | 'gym' | 'external' =
    isAffiliated && selectedGym ? 'gym' : isAffiliated && isOtherGym ? 'external' : 'own'
  const gymPin: Pin | null = selectedGym?.latitude != null && selectedGym?.longitude != null
    ? [selectedGym.latitude, selectedGym.longitude] : null
  /** A coach whose gym is not on FitLink is the only one who can say where it is. */
  const locationDone = locationMode !== 'external' || pin != null

  const [error, setError]         = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  // Field-level messages, shown only on the step being left.
  const [phoneError, setPhoneError]           = useState<string | null>(null)
  const [passwordError, setPasswordError]     = useState<string | null>(null)
  const [nationalIdError, setNationalIdError] = useState<string | null>(null)

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || [phoneNumber, password, nationalId, dateOfBirth, gender, city, bio, otherGymName].some(v => v !== '')
    || trainingHistory.length > 0 || offersOnline || certFile !== null || nutritionCertFile !== null || pin !== null
    || selectedSpecialties.size > 0 || isAffiliated !== null
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty, { samePathFree: true })

  /* The gym question is a required choice with a conditional follow-up, so the
     step's Next stays grey until the answer, branches included, is complete. */
  const gymChoiceComplete =
    isAffiliated === false
    || (isAffiliated === true
        && (selectedGym != null || (isOtherGym && otherGymName.trim().length > 0)))

  // What each step needs before Next. Certificate, training history and
  // specialties are mandatory for a coach: admin approval reviews the document,
  // search ranks on the years derived from the history, and search and
  // recommendations both match on specialties.
  const stepDone = [
    googleSignup ? allFilled(phoneNumber) : allFilled(phoneNumber, password),
    allFilled(fullName, email, nationalId, dateOfBirth, gender),
    certFile != null && trainingHistoryComplete(trainingHistory) && gymChoiceComplete,
    selectedSpecialties.size > 0,
  ]
  const firstIncomplete = stepDone.findIndex(done => !done) + 1 || STEPS
  const { step, goTo, backTo } = useSignupStep(firstIncomplete)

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

  /** The checks a step makes on Next beyond "is everything filled". */
  function stepValid(): boolean {
    if (step === 1) {
      const phoneBad = !EGYPTIAN_MOBILE.test(phoneNumber.trim())
      const passwordBad = !googleSignup && !STRONG_PASSWORD.test(password)
      setPhoneError(phoneBad ? t('auth.register.phoneInvalid') : null)
      setPasswordError(passwordBad ? t('auth.register.passwordWeak') : null)
      return !phoneBad && !passwordBad
    }
    if (step === 2) {
      const idBad = !EGYPTIAN_NATIONAL_ID.test(asciiDigits(nationalId))
      setNationalIdError(idBad ? t('auth.register.coach.nationalIdInvalid') : null)
      if (idBad) return false
      if (!gender) { setError(t('auth.register.gym.pickGender')); return false }
    }
    if (step === 3) {
      // Backstops: a disabled Next doesn't stop every browser submitting on
      // Enter from inside a field.
      if (!certFile) { setError(t('auth.register.coach.needCert')); return false }
      if (!trainingHistoryComplete(trainingHistory)) { setError(t('auth.register.coach.needTrainingHistory')); return false }
      if (isAffiliated === null) { setError(t('auth.register.coach.pickAffiliation')); return false }
      if (isAffiliated && !selectedGym && !isOtherGym) { setError(t('auth.register.coach.pickGym')); return false }
      if (isAffiliated && isOtherGym && !otherGymName.trim()) { setError(t('auth.register.coach.enterGymName')); return false }
    }
    if (step === 4 && selectedSpecialties.size === 0) {
      setError(t('auth.register.coach.needSpecialty')); return false
    }
    if (step === 5 && !locationDone) { setError(t('location.needGymPin')); return false }
    return true
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    if (!stepValid()) return
    if (step < STEPS) { goTo(step + 1); return }
    if (!certFile) return   // step 3 guarantees it; narrows the type
    setSubmitting(true)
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
        phoneNumber: phoneNumber.trim(),
        profileImageUrl: null,
        dateOfBirth,
        gender,
        bio: bio || null,
        trainingHistory,
        certificationPdf,
        nutritionCertificationPdf,
        isIndependent: !isAffiliated,
        offersOnline,
        city: city || null,
        affiliatedGymId:   selectedGym?.id ?? null,
        affiliatedGymName: isOtherGym ? otherGymName.trim() : null,
        specialtyIds: [...selectedSpecialties],
        // At a FitLink gym the server places the coach at the gym; it refuses a pin.
        latitude:  locationMode === 'gym' ? null : pin?.[0] ?? null,
        longitude: locationMode === 'gym' ? null : pin?.[1] ?? null,
        nationalId: asciiDigits(nationalId),
      })
      clearPendingGoogleSignup()
      await completeSession(user)
      allowLeave()   // signed up: the form is done, not abandoned
      navigate('/coach/home', { replace: true })
    } catch (err) {
      const message = err instanceof ApiError ? err.message : t('auth.register.failed')
      setError(message)
      // Back to the step the refusal is about; every answer is still here.
      if (err instanceof ApiError) backTo(stepOfError(message))
    } finally { setSubmitting(false) }
  }

  const fileName = (file: File | null) => file && (
    <p className="text-xs text-brand mt-1 inline-flex items-center gap-1">
      <Check className="w-3.5 h-3.5" /> {file.name}
    </p>
  )

  return (
    <SignupScene role="coach">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.coach.title')} subtitle={t(`auth.register.coach.step${step}`)} />
      <SignupProgress step={step} total={STEPS} />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} noValidate={step < STEPS} className="px-5 pt-2 space-y-4 pb-10">

        {step === 1 && (
          <>
            <TextField label={t('auth.field.phone')} required type="tel" inputMode="tel" autoComplete="tel"
              value={phoneNumber} error={phoneError ?? undefined}
              onChange={e => { setPhoneNumber(e.target.value); setPhoneError(null) }} />
            {/* Google is the credential on a Google signup — see RegisterClient. */}
            {!googleSignup && (
              <div>
                <PasswordField label={t('auth.field.password')} required value={password}
                  onChange={v => { setPassword(v); setPasswordError(null) }} />
                {passwordError && <p role="alert" className="text-xs text-red-600 mt-1.5">{passwordError}</p>}
              </div>
            )}
          </>
        )}

        {step === 2 && (
          <>
            <TextField label={t('auth.field.fullName')} required autoComplete="name" value={fullName}
              onChange={e => setFullName(e.target.value)} />
            {/* Read-only on a Google signup: already verified, and the backend
                rejects an address that disagrees with the token. */}
            <TextField label={t('auth.field.email')} type="email" required autoComplete="email" value={email}
              onChange={e => setEmail(e.target.value)}
              readOnly={!!googleSignup} disabled={!!googleSignup} />
            {/* Identity, for admin approval only: stored encrypted, shown to
                nobody but admin. Arabic digits and spaces are accepted. */}
            <TextField label={t('auth.field.nationalId')} required inputMode="numeric" autoComplete="off"
              maxLength={20} dir="ltr" value={nationalId}
              hint={t('auth.register.coach.nationalIdHint')} error={nationalIdError ?? undefined}
              onChange={e => { setNationalId(e.target.value); setNationalIdError(null) }} />
            <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth}
              onChange={e => setDateOfBirth(e.target.value)} />
            <SelectField label={t('auth.field.gender')} required value={gender} onChange={e => setGender(e.target.value as 'male' | 'female')}>
              <option value="">{t('auth.field.selectGender')}</option>
              <option value="male">{t('gender.male')}</option>
              <option value="female">{t('gender.female')}</option>
            </SelectField>
          </>
        )}

        {step === 3 && (
          <>
            {/* Certification upload — required; admin approval reviews it. */}
            <label className="block">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                {t('auth.register.coach.certLabel')}
                <span className="text-red-600 ms-0.5" aria-hidden>*</span>
              </span>
              <input type="file" accept=".pdf,.jpg,.jpeg,.png,.heic,.webp"
                onChange={e => setCertFile(e.target.files?.[0] ?? certFile)}
                className="text-sm text-ink-700" />
              {fileName(certFile)}
            </label>

            {/* Optional nutrition certificate. Reviewed on its own track — leaving
                it out never holds up the coach's own approval, and it can be added
                from the profile at any time later. */}
            <label className="block">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                {t('auth.register.coach.nutritionCertLabel')}
              </span>
              <input type="file" accept=".pdf,.jpg,.jpeg,.png,.heic,.webp"
                onChange={e => setNutritionCertFile(e.target.files?.[0] ?? nutritionCertFile)}
                className="text-sm text-ink-700" />
              <p className="text-xs text-ink-500 mt-1">
                {t('auth.register.coach.nutritionCertHint')}
              </p>
              {fileName(nutritionCertFile)}
            </label>

            {/* Years of experience is not typed in — it is derived from these
                entries server-side, so the two can never disagree. */}
            <TrainingHistoryEditor
              history={trainingHistory}
              gyms={allGyms}
              onChange={setTrainingHistory}
            />
            <TextArea label={t('auth.field.bio')} value={bio} onChange={e => setBio(e.target.value)} />

            {/* ── Gym affiliation ── */}
            <div>
              <p className="text-sm font-medium text-ink-700 mb-2">{t('auth.register.coach.affiliatedQuestion')}</p>
              <div className="flex gap-2">
                {([true, false] as const).map(v => (
                  <button key={String(v)} type="button" aria-pressed={isAffiliated === v}
                    onClick={() => {
                      // A pin means "where I train" for one answer only; a new
                      // answer starts from an empty map rather than carry it over.
                      if (v !== isAffiliated) setPin(null)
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
                      <div className="border border-line rounded-2xl overflow-hidden">
                        {gymResults.map(g => (
                          <button key={g.id} type="button"
                            onClick={() => { setSelectedGym(g); setGymResults([]); setPin(null) }}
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
                      <div className="flex items-center justify-between bg-surface-tint-1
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
                    setSelectedGym(null); setGymSearch(''); setGymResults([]); setPin(null)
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
          </>
        )}

        {/* Specialties — required, unlike the client's optional fitness goals.
            A client with none just gets generic recommendations; a coach with
            none is missing from the searches meant to surface them. */}
        {step === 4 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-1.5">
              {t('auth.register.coach.specialtiesTitle')}
              <span className="text-red-600 ms-0.5" aria-hidden>*</span>
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {t('auth.register.coach.specialtiesHint')}
            </p>
            <div className="flex flex-wrap gap-2">
              {specialties.map(s => (
                <button key={s.id} type="button" aria-pressed={selectedSpecialties.has(s.id)}
                  onClick={() => toggleSpecialty(s.id)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                    selectedSpecialties.has(s.id)
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}>
                  {specialtyLabel(s.name, t)}
                </button>
              ))}
            </div>
          </div>
        )}

        {step === 5 && (
          <>
            {locationMode === 'gym' && selectedGym && (
              <div className="space-y-2">
                <PinHeading title={t('location.title')}
                  hint={t('location.signupFromGym', { gym: selectedGym.businessName })} />
                {gymPin
                  ? <PinMap value={gymPin} readOnly />
                  : <p className="text-xs text-ink-500">{t('location.signupGymNoPin', { gym: selectedGym.businessName })}</p>}
              </div>
            )}
            {locationMode === 'external' && (
              <SignupPinField
                value={pin}
                onChange={setPin}
                required
                title={t('location.signupExternalTitle')}
                hint={t('location.signupExternalHint', { gym: otherGymName.trim() })}
              />
            )}
            {locationMode === 'own' && (
              <SignupPinField value={pin} onChange={setPin} hint={t('location.coachHint')} />
            )}
            <TextField label={t('auth.field.city')} value={city} onChange={e => setCity(e.target.value)} />
            <label className="flex items-center gap-2 text-sm text-ink-700">
              <input type="checkbox" checked={offersOnline}
                onChange={e => setOffersOnline(e.target.checked)} className="w-4 h-4" />
              {t('auth.register.coach.offersOnline')}
            </label>
          </>
        )}

        <div className="pt-4">
          {step < STEPS ? (
            <Button type="submit" fullWidth disabled={!stepDone[step - 1]}>
              {t('auth.register.next')}
            </Button>
          ) : (
            <Button type="submit" fullWidth loading={submitting} disabled={!locationDone}>
              {submitting ? t('common.submitting') : t('auth.register.gym.submit')}
            </Button>
          )}
        </div>
      </form>
    </SignupScene>
  )
}
