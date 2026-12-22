import { Navigate, useLocation } from 'react-router-dom'
import { useAuth, primaryRole, type Role } from '../context/AuthContext'
import type { ReactNode } from 'react'

type Props = { children: ReactNode; allowedRoles?: Role[] }

export default function ProtectedRoute({ children, allowedRoles }: Props) {
  const { user, loading } = useAuth()
  const location = useLocation()

  if (loading) return <p className="py-10 text-slate-400">Checking session…</p>

  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />

  const role = primaryRole(user)
  if (allowedRoles && role && !allowedRoles.includes(role)) {
    return (
      <section className="py-10">
        <h1 className="text-2xl font-bold text-white">Access denied</h1>
        <p className="mt-2 text-slate-400">
          Your role ({role}) does not have permission to view this page.
        </p>
      </section>
    )
  }
  return <>{children}</>
}