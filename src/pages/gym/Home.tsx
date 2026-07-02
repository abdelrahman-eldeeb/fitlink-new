import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import type { GymResponse } from '../../types'

export function GymHome() {
  const { profileId } = useAuth()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [openPositions, setOpenPositions] = useState(0)

  useEffect(() => {
    if (!profileId) return
    gymsApi.getById(profileId).then(setGym)
    gymsApi.listPositionsForGym(profileId).then((p) => setOpenPositions(p.filter((x) => x.status === 'OPEN').length))
  }, [profileId])

  if (!gym) return <Spinner />

  return (
    <div className="px-5 pt-6">
      <p className="text-sm text-ink-500">Gym Dashboard</p>
      <div className="flex items-center gap-2 mt-1">
        <h1 className="text-xl font-bold text-ink-900">{gym.businessName}</h1>
        <Badge tone={statusTone(gym.approvalStatus)}>{gym.approvalStatus}</Badge>
      </div>

      {gym.approvalStatus !== 'APPROVED' && (
        <Card className="mt-4 border-amber-200 bg-amber-50">
          <p className="text-sm font-semibold text-amber-700">Awaiting admin approval</p>
          <p className="text-xs text-amber-700 mt-1">Your gym won't appear in client search until approved.</p>
        </Card>
      )}

      <div className="grid grid-cols-2 gap-3 mt-5">
        <Card>
          <p className="text-2xl font-bold text-ink-900">{openPositions}</p>
          <p className="text-xs text-ink-500">Open Positions</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-ink-900">{gym.city}</p>
          <p className="text-xs text-ink-500">Location</p>
        </Card>
      </div>

      <p className="font-semibold text-ink-900 mt-6 mb-3">Quick Actions</p>
      <div className="grid grid-cols-2 gap-3">
        <Link to="/gym/positions" className="flex flex-col items-center gap-1.5 p-4 rounded-card border border-ink-100 text-center">
          <span className="text-xl">🧑‍🏫</span>
          <span className="text-xs font-medium text-ink-700">Post a Position</span>
        </Link>
        <Link to="/gym/classes" className="flex flex-col items-center gap-1.5 p-4 rounded-card border border-ink-100 text-center">
          <span className="text-xl">🗂️</span>
          <span className="text-xs font-medium text-ink-700">Schedule a Class</span>
        </Link>
      </div>
    </div>
  )
}
