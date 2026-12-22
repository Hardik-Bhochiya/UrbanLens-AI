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