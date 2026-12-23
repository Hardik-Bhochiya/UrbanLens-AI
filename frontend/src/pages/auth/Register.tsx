import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { defaultMunicipalityCode } from '../../config/env'
import { extractErrorMessage } from './Login'

export default function Register() {
  const { register } = useAuth()
  const navigate = useNavigate()

  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [municipalityCode, setMunicipalityCode] = useState(defaultMunicipalityCode)
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    if (password.length < 12) {
      setError('Password must be at least 12 characters')
      return
    }
    setSubmitting(true)
    try {
      await register({ email, displayName, password, municipalityCode })
      navigate('/login', { replace: true })
    } catch (err) {
      setError(extractErrorMessage(err) || 'Registration failed')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="mx-auto max-w-md rounded-2xl border border-[#1c241c] bg-[#0c0f0c] p-8">
      <h1 className="text-3xl font-bold text-white">Register</h1>
      <p className="mt-2 text-sm text-slate-400">
        Public registration creates a citizen account. Officer, CMO and admin accounts are provisioned by the municipality.
      </p>

      <form onSubmit={handleSubmit} className="mt-6 space-y-4">
        <div>
          <label className="block text-sm font-medium text-slate-200" htmlFor="displayName">Display name</label>
          <input
            id="displayName" required maxLength={160} value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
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
            id="password" type="password" required minLength={12} maxLength={72}
            autoComplete="new-password" value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
          />
          <p className="mt-1 text-xs text-slate-500">At least 12 characters.</p>
        </div>
        <div>
          <label className="block text-sm font-medium text-slate-200" htmlFor="municipality">Municipality code</label>
          <input
            id="municipality" required value={municipalityCode}
            onChange={(e) => setMunicipalityCode(e.target.value)}
            className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
          />
        </div>

        {error && <p role="alert" className="text-sm text-rose-400">{error}</p>}

        <button
          type="submit" disabled={submitting}
          className="w-full rounded-full bg-[#7CFF3A] px-4 py-2.5 font-extrabold text-black disabled:opacity-60"
        >
          {submitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>

      <p className="mt-6 text-sm text-slate-400">
        Already have an account?{' '}
        <Link className="font-semibold text-[#7CFF3A] underline" to="/login">Sign in</Link>
      </p>
    </section>
  )
}