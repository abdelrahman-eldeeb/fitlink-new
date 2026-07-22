import { useEffect, useState } from 'react'
import { Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { GymResponse } from '../../types'

const GOVERNORATES = [
  'Cairo','Alexandria','Giza','Qalyubia','Port Said','Suez','Ismailia',
  'Sharqia','Dakahlia','Damietta','Gharbia','Monufia','Kafr El Sheikh',
  'Beheira','Matrouh','North Sinai','South Sinai','Red Sea','New Valley',
  'Assiut','Minya','Beni Suef','Faiyum','Sohag','Qena','Aswan','Luxor',
]

export function GymProfile() {
  const { user, profileId, logout } = useAuth()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [businessName, setBusinessName] = useState('')
  const [buildingNumber, setBuildingNumber] = useState('')
  const [streetName, setStreetName] = useState('')
  const [area, setArea] = useState('')
  const [city, setCity] = useState('')
  const [governorate, setGovernorate] = useState('')
  const [googleMapsUrl, setGoogleMapsUrl] = useState('')
  const [bio, setBio] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [showRejection, setShowRejection] = useState(false)

  useEffect(() => {
    if (!profileId) return
    gymsApi.getById(profileId).then((g) => {
      setGym(g)
      setBusinessName(g.businessName)
      setBuildingNumber(g.buildingNumber ?? '')
      setStreetName(g.streetName ?? '')
      setArea(g.area ?? '')
      setCity(g.city)
      setGovernorate(g.governorate ?? '')
      setGoogleMapsUrl(g.googleMapsUrl ?? '')
      setBio(g.bio ?? '')
      if (g.pendingRejectionReason) setShowRejection(true)
    })
  }, [profileId])

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    await gymsApi.acknowledgeRejection(profileId)
  }

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await gymsApi.updateGym(profileId, {
        businessName, buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        bio: bio || null,
      })
      setGym(updated)
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setSaving(false)
    }
  }

  if (!gym) return <Spinner />

  return (
    <div>
      {showRejection && gym.pendingRejectionReason && (
        <RejectionModal role="gym" reason={gym.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title="Gym Profile" showBack={false} />
      <div className="px-5 space-y-4">
        <Card className="flex justify-between items-start">
          <div>
            <p className="font-semibold text-ink-900">{gym.businessName}</p>
            <p className="text-xs text-ink-500 mt-1">Managed by {user?.fullName}</p>
          </div>
          <Badge tone={statusTone(gym.approvalStatus)}>{gym.approvalStatus}</Badge>
        </Card>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Edit details</p>
          <form onSubmit={handleSave} className="space-y-3">
            <TextField label="Business name" required value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
            <TextField label="Building number" required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} />
            <TextField label="Street name" required value={streetName} onChange={(e) => setStreetName(e.target.value)} />
            <TextField label="Area / District" required value={area} onChange={(e) => setArea(e.target.value)} />
            <TextField label="City" required value={city} onChange={(e) => setCity(e.target.value)} />
            <SelectField label="Governorate" required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
              <option value="">Select…</option>
              {GOVERNORATES.map(g => <option key={g} value={g}>{g}</option>)}
            </SelectField>
            <TextField
              label="Google Maps link (optional)"
              value={googleMapsUrl}
              onChange={(e) => setGoogleMapsUrl(e.target.value)}
              placeholder="https://maps.google.com/…"
            />
            <TextArea
              label="Bio"
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="A brief introduction clients will see on your gym's profile"
            />
            <Button type="submit" fullWidth disabled={saving}>
              {saved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                : saving ? 'Saving…' : 'Save Changes'}
            </Button>
          </form>
        </Card>

        <Button variant="ghost" fullWidth onClick={logout}>Sign Out</Button>
      </div>
    </div>
  )
}
