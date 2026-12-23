<<<<<<< HEAD
export default function CitizenDashboard() {
  return (
    <section>
      <h1 className="text-4xl font-bold">Citizen Dashboard</h1>
      <p className="mt-4 text-slate-600">This page is a preview. Complaint tracking is not available yet.</p>
    </section>
  )
}
=======
import { useAuth } from '../../context/AuthContext'

export default function CitizenDashboard() {
  const { user } = useAuth()
  return (
    <section>
      <h1 className="text-3xl font-bold text-white">Citizen dashboard</h1>
      <p className="mt-2 text-sm text-slate-400">
        Welcome, {user?.displayName ?? 'citizen'}. Your complaints will appear here (FR02 / FR11).
      </p>
    </section>
  )
}
>>>>>>> e7f556e6073286e1404d1dfbceabc735d005605b
