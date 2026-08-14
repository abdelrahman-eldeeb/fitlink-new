import { useEffect, useState } from 'react'
import { Check } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { authApi } from '../../api/auth'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import {
  TrainingHistoryEditor,
  trainingHistoryComplete,
} from '../../components/TrainingHistoryEditor'
import type { GymResponse, Specialty, TrainingHistoryEntry } from '../../types'

export function RegisterCoach() {
  const navigate = useNavigate()
  const { googleId, completeSession } = useAuth()

  // Basic fields
  const [fullName, setFullName]                       = useState('')
  const [email, setEmail]                             = useState('')
  const [phoneNumber, setPhoneNumber]                 = useState('')
  const [password, setPassword]                       = useState('')
  const [dateOfBirth, setDateOfBirth]                 = useState('')
  const [gender, setGender]                           = useState<'male' | 'female' | ''>('')
  const [city, setCity]                               = useState('')
  const [bio, setBio]                                 = useState('')
  const [trainingHistory, setTrainingHistory]         = useState<TrainingHistoryEntry[]>([])
  const [experienceDescription, setExperienceDescription] = useState('')
  const [offersOnline, setOffersOnline]               = useState(false)
  const [certFile, setCertFile]                       = useState<File | null>(null)
  const [specialties, setSpecialties]                 = useState<Specialty[]>([])
  const [selectedSpecialties, setSelectedSpecialties] = useState<Set<number>>(new Set())

  // Platform gyms for the "where you trained" picker. Loaded once — the picker
  // is a dropdown, unlike the affiliation field's debounced search.
  const [allGyms, setAllGyms]                         = useState<GymResponse[]>([])

  // Gym affiliation
  const [isAffiliated, setIsAffiliated]               = useState<boolean | null>(null)
  const [gymSearch, setGymSearch]                     = useState('')
  const [gymResults, setGymResults]                   = useState<GymResponse[]>([])
  const [selectedGym, setSelectedGym]                 = useState<GymResponse | null>(null)
  const [isOtherGym, setIsOtherGym]                   = useState(false)
  const [otherGymName, setOtherGymName]               = useState('')
  const [searchingGyms, setSearchingGyms]             = useState(false)

  const [error, setError]         = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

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
    allFilled(fullName, email, phoneNumber, dateOfBirth, gender, password)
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

  useEffect(() => {
    gymsApi.search({}).then(setAllGyms).catch(() => setAllGyms([]))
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
        const results = await gymsApi.search({ search: gymSearch.trim() })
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
    if (!gender) { setError('Please select a gender.'); return }
    if (isAffiliated === null) { setError('Please specify whether you are affiliated with a gym.'); return }
    if (isAffiliated && !selectedGym && !isOtherGym) {
      setError('Please select a gym or choose "My gym is not listed".'); return
    }
    if (isAffiliated && isOtherGym && !otherGymName.trim()) {
      setError('Please enter your gym name.'); return
    }
    if (!trainingHistoryComplete(trainingHistory)) {
      setError('Add at least one place you have trained, with valid years.'); return
    }
    if (!certFile) { setError('Please attach your certification document.'); return }
    if (selectedSpecialties.size === 0) { setError('Select at least one specialty.'); return }
    setSubmitting(true); setError(null)
    try {
      const certificationPdf = await readFileAsDataUrl(certFile)
      const user = await authApi.registerCoach({
        googleId: googleId!,
        password,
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
        isIndependent: !isAffiliated,
        offersOnline,
        city: city || null,
        affiliatedGymId:   selectedGym?.id ?? null,
        affiliatedGymName: isOtherGym ? otherGymName.trim() : null,
        specialtyIds: [...selectedSpecialties],
      })
      await completeSession(user)
      navigate('/coach/home', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Registration failed. Try again.')
    } finally { setSubmitting(false) }
  }

  return (
    <div className="app-page overflow-y-auto">
      <TopHeader title="Join as a Coach" subtitle="Needs admin approval" />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">

        <TextField label="Full name" required value={fullName} onChange={e => setFullName(e.target.value)} />
        <TextField label="Email" type="email" required value={email} onChange={e => setEmail(e.target.value)} />
        <TextField label="Phone number" required value={phoneNumber} onChange={e => setPhoneNumber(e.target.value)} />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={e => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={e => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender…</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>
        <TextField label="City" value={city} onChange={e => setCity(e.target.value)} />
        {/* Years of experience is no longer typed in — it is derived from these
            entries server-side, so the two can never disagree. */}
        <TrainingHistoryEditor
          history={trainingHistory}
          gyms={allGyms}
          onChange={setTrainingHistory}
        />
        <TextArea label="Experience description" value={experienceDescription} onChange={e => setExperienceDescription(e.target.value)} />
        <TextArea label="Bio" value={bio} onChange={e => setBio(e.target.value)} />

        {/* ── Gym affiliation ── */}
        <div>
          <p className="text-sm font-medium text-ink-700 mb-2">Are you affiliated with a gym?</p>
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
                {v ? 'Yes' : 'No'}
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
                  label="Search for your gym"
                  value={gymSearch}
                  onChange={e => { setGymSearch(e.target.value); setSelectedGym(null) }}
                  placeholder="Type gym name or city…"
                />
                {searchingGyms && <p className="text-xs text-ink-500">Searching…</p>}

                {/* Gym results */}
                {gymResults.length > 0 && !selectedGym && (
                  <div className="border border-ink-200 rounded-2xl overflow-hidden">
                    {gymResults.map(g => (
                      <button key={g.id} type="button"
                        onClick={() => { setSelectedGym(g); setGymResults([]) }}
                        className="w-full flex justify-between items-center px-4 py-3
                                   hover:bg-surface-tint-1 border-b border-ink-100 last:border-0 text-left">
                        <div>
                          <p className="text-sm font-medium text-ink-900">{g.businessName}</p>
                          <p className="text-xs text-ink-500">{g.city}</p>
                        </div>
                        <span className="text-xs text-brand font-semibold">Select</span>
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
                      Change
                    </button>
                  </div>
                )}
              </>
            )}

            {/* Other gym input */}
            {isOtherGym && (
              <TextField
                label="Your gym's name"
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
              {isOtherGym
                ? '← Search gyms on FitLink instead'
                : "My gym isn't listed here →"}
            </button>
          </div>
        )}

        {/* Specialties — required, unlike the client's optional fitness goals.
            A client with none just gets generic recommendations; a coach with
            none is missing from the searches meant to surface them. */}
        {specialties.length > 0 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-1.5">
              What do you specialize in?
              <span className="text-red-500 ml-0.5" aria-hidden>*</span>
            </p>
            <p className="text-xs text-ink-500 mb-2">
              Pick at least one. Clients find you by these.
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
            Certification document (PDF or photo)
            <span className="text-red-500 ml-0.5" aria-hidden>*</span>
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

        <label className="flex items-center gap-2 text-sm text-ink-700">
          <input type="checkbox" checked={offersOnline}
            onChange={e => setOffersOnline(e.target.checked)} className="w-4 h-4" />
          I also offer online sessions
        </label>

        <PasswordField label="Password" required value={password} onChange={setPassword} />
        <Button type="submit" fullWidth loading={submitting} disabled={!complete}>
          {submitting ? 'Submitting…' : 'Submit for approval'}
        </Button>
      </form>
    </div>
  )
}
