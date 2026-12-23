import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useAuth, primaryRole, type UserProfile } from '../../context/AuthContext'
import { defaultMunicipalityCode } from '../../config/env'

const ERROR_MESSAGES: Record<string, string> = {
  INVALID_CREDENTIALS: 'Invalid email, password or municipality code.',
  EMAIL_ALREADY_REGISTERED: 'An account with this email already exists.',
  VALIDATION_FAILED: 'Please check the form — some fields are invalid.',
  MALFORMED_REQUEST: 'Request was malformed. Please try again.',
  AUTHENTICATION_REQUIRED: 'Please sign in again.',
  INVALID_REFRESH_TOKEN: 'Your session expired. Please sign in again.',
  ACCESS_DENIED: 'You do not have permission to do that.',
  NOT_FOUND: 'Not found.',
  CONFLICT: 'This conflicts with existing data.',
  INTERNAL_ERROR: 'Server error. Please try again later.',
}

export function extractErrorMessage(err: unknown): string {
  const anyErr = err as {
    response?: { data?: { error?: string; message?: string } }
    message?: string
  }
  const code = anyErr?.response?.data?.error
  if (typeof code === 'string' && code) {
    return ERROR_MESSAGES[code] ?? code
  }
  return anyErr?.response?.data?.message ?? anyErr?.message ?? ''
}

export default function Login() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [municipalityCode, setMunicipalityCode] = useState(defaultMunicipalityCode)
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setSubmitting(true)
    try {
      await login(email, password, municipalityCode)
      const saved = JSON.parse(localStorage.getItem('urbanlens_user') || 'null') as UserProfile | null
      const role = primaryRole(saved)
      const target = from || (role === 'ADMIN' ? '/admin' : '/citizen')
      navigate(target, { replace: true })
    } catch (err) {
      setError(extractErrorMessage(err) || 'Sign in failed')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="mx-auto max-w-md rounded-2xl border border-[#1c241c] bg-[#0c0f0c] p-8">
      <h1 className="text-3xl font-bold text-white">Login</h1>
      <p className="mt-2 text-sm text-slate-400">Sign in to report or track civic issues.</p>

      <form onSubmit={handleSubmit} className="mt-6 space-y-4">
        <div>
          <label className="block text-sm font-medium text-slate-200" htmlFor="municipality">
            Municipality code
          </label>
          <input
            id="municipality" required value={municipalityCode}
            onChange={(e) => setMunicipalityCode(e.target.value)}
            className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
          />
        </div>
        <div>
          <label className="block text-sm font-medium text-slate-200" htmlFor="email">Email</label>
          <input
            id="email" type="email" required autoComplete="email" value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
          />
        </div>
        <div>
          <label className="block text-sm font-medium text-slate-200" htmlFor="password">Password</label>
          <input
            id="password" type="password" required autoComplete="current-password" value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
          />
        </div>

        {error && <p role="alert" className="text-sm text-rose-400">{error}</p>}

        <button
          type="submit" disabled={submitting}
          className="w-full rounded-full bg-[#7CFF3A] px-4 py-2.5 font-extrabold text-black disabled:opacity-60"
        >
          {submitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>

      <p className="mt-6 text-sm text-slate-400">
        New here?{' '}
        <Link className="font-semibold text-[#7CFF3A] underline" to="/register">
          Create a citizen account
        </Link>
      </p>
    </section>
  )
}