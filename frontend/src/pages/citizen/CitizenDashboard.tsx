import { useCallback, useEffect, useState } from 'react'
import { useAuth } from '../../context/AuthContext'
import { extractErrorMessage } from '../auth/Login'
import {
  listActiveCategories,
  listMyComplaints,
  submitComplaint,
  type Category,
  type ComplaintStatus,
  type ComplaintSummary,
} from '../../services/complaints'

const STATUS_OPTIONS: Array<ComplaintStatus | ''> = [
  '',
  'SUBMITTED',
  'UNDER_REVIEW',
  'ASSIGNED',
  'IN_PROGRESS',
  'RESOLVED',
  'CLOSED',
  'REJECTED',
  'DUPLICATE',
  'DRAFT',
]

export default function CitizenDashboard() {
  const { user } = useAuth()

  const [categories, setCategories] = useState<Category[]>([])
  const [complaints, setComplaints] = useState<ComplaintSummary[]>([])
  const [statusFilter, setStatusFilter] = useState<ComplaintStatus | ''>('')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')

  const [categoryId, setCategoryId] = useState('')
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [latitude, setLatitude] = useState('18.96')
  const [longitude, setLongitude] = useState('72.85')
  const [address, setAddress] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')
  const [submitSuccess, setSubmitSuccess] = useState('')

  const refreshComplaints = useCallback(
    async (targetPage = page, targetStatus = statusFilter) => {
      const result = await listMyComplaints({ status: targetStatus, page: targetPage, size: 10 })
      setComplaints(result.items)
      setTotalPages(result.totalPages)
    },
    [page, statusFilter]
  )

  useEffect(() => {
    let cancelled = false
    async function loadInitial() {
      setLoading(true)
      setLoadError('')
      try {
        const [cats, mine] = await Promise.all([
          listActiveCategories(0, 100),
          listMyComplaints({ status: statusFilter, page, size: 10 }),
        ])
        if (cancelled) return
        setCategories(cats.items)
        setCategoryId((prev) => prev || cats.items[0]?.id || '')
        setComplaints(mine.items)
        setTotalPages(mine.totalPages)
      } catch (err) {
        if (!cancelled) setLoadError(extractErrorMessage(err) || 'Failed to load dashboard data.')
      } finally {
        if (!cancelled) setLoading(false)
      }
    }
    loadInitial()
    return () => {
      cancelled = true
    }
  }, [page, statusFilter])

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitError('')
    setSubmitSuccess('')

    const lat = Number(latitude)
    const lon = Number(longitude)
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
      setSubmitError('Latitude must be between -90 and 90.')
      return
    }
    if (!Number.isFinite(lon) || lon < -180 || lon > 180) {
      setSubmitError('Longitude must be between -180 and 180.')
      return
    }

    setSubmitting(true)
    try {
      const trimmedAddress = address.trim()
      const created = await submitComplaint({
        categoryId,
        title: title.trim(),
        description: description.trim(),
        latitude: lat,
        longitude: lon,
        ...(trimmedAddress ? { address: trimmedAddress } : {}),
      })
      setSubmitSuccess(`Complaint submitted (${created.referenceNumber ?? created.id}).`)
      setTitle('')
      setDescription('')
      setAddress('')
      setPage(0)
      await refreshComplaints(0, statusFilter)
    } catch (err) {
      setSubmitError(extractErrorMessage(err) || 'Failed to submit complaint.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="space-y-8">
      <div>
        <h1 className="text-3xl font-bold text-white">Citizen dashboard</h1>
        <p className="mt-2 text-sm text-slate-400">
          Welcome, {user?.displayName ?? 'citizen'}. Submit civic issues (photos optional) and track
          their status.
        </p>
      </div>

      {loadError && (
        <p role="alert" className="rounded-lg border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-300">
          {loadError}
        </p>
      )}

      <div className="grid gap-8 lg:grid-cols-2">
        <form
          onSubmit={handleSubmit}
          className="space-y-4 rounded-2xl border border-[#1c241c] bg-[#0c0f0c] p-6"
        >
          <h2 className="text-xl font-semibold text-white">Report a civic issue</h2>
          <div>
            <label className="block text-sm font-medium text-slate-200" htmlFor="category">
              Category
            </label>
            <select
              id="category"
              required
              value={categoryId}
              onChange={(e) => setCategoryId(e.target.value)}
              className="mt-1 w-full rounded-lg border border-[#1c241c] bg-[#050705] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
            >
              {categories.length === 0 && <option value="">No active categories</option>}
              {categories.map((cat) => (
                <option key={cat.id} value={cat.id}>
                  {cat.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-sm font-medium text-slate-200" htmlFor="complaintTitle">
              Title
            </label>
            <input
              id="complaintTitle"
              required
              maxLength={160}
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g. Water shortage in Block B"
              className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-slate-200" htmlFor="description">
              Description
            </label>
            <textarea
              id="description"
              required
              rows={3}
              maxLength={5000}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Describe the issue clearly..."
              className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-sm font-medium text-slate-200" htmlFor="latitude">
                Latitude
              </label>
              <input
                id="latitude"
                required
                value={latitude}
                onChange={(e) => setLatitude(e.target.value)}
                className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-200" htmlFor="longitude">
                Longitude
              </label>
              <input
                id="longitude"
                required
                value={longitude}
                onChange={(e) => setLongitude(e.target.value)}
                className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
              />
            </div>
          </div>

          <div>
            <label className="block text-sm font-medium text-slate-200" htmlFor="address">
              Address (optional)
            </label>
            <input
              id="address"
              maxLength={300}
              value={address}
              onChange={(e) => setAddress(e.target.value)}
              placeholder="Landmark or street address"
              className="mt-1 w-full rounded-lg border border-[#1c241c] bg-white/[0.03] px-3 py-2 text-white outline-none focus:border-[#7CFF3A]"
            />
          </div>

          {submitError && (
            <p role="alert" className="text-sm text-rose-400">
              {submitError}
            </p>
          )}
          {submitSuccess && (
            <p role="status" className="text-sm text-[#7CFF3A]">
              {submitSuccess}
            </p>
          )}

          <button
            type="submit"
            disabled={submitting || !categoryId}
            className="w-full rounded-full bg-[#7CFF3A] px-4 py-2.5 font-extrabold text-black disabled:opacity-60"
          >
            {submitting ? 'Submitting…' : 'Submit complaint'}
          </button>
        </form>

        <div className="space-y-4 rounded-2xl border border-[#1c241c] bg-[#0c0f0c] p-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-xl font-semibold text-white">My complaints</h2>
            <select
              aria-label="Filter by status"
              value={statusFilter}
              onChange={(e) => {
                setPage(0)
                setStatusFilter(e.target.value as ComplaintStatus | '')
              }}
              className="rounded-lg border border-[#1c241c] bg-[#050705] px-3 py-1.5 text-sm text-white outline-none focus:border-[#7CFF3A]"
            >
              {STATUS_OPTIONS.map((opt) => (
                <option key={opt || 'ALL'} value={opt}>
                  {opt || 'All statuses'}
                </option>
              ))}
            </select>
          </div>

          {loading ? (
            <p className="text-sm text-slate-400">Loading complaints…</p>
          ) : complaints.length === 0 ? (
            <p className="text-sm text-slate-400">No complaints yet.</p>
          ) : (
            <ul className="space-y-3">
              {complaints.map((item) => (
                <li
                  key={item.id}
                  className="rounded-xl border border-[#1c241c] bg-white/[0.02] p-4"
                >
                  <div className="flex items-start justify-between gap-3">
                    <div>
                      <p className="font-semibold text-white">{item.title || 'Untitled draft'}</p>
                      <p className="mt-0.5 text-xs text-slate-400">
                        {item.referenceNumber ?? 'Draft'} · {item.categoryName ?? 'Uncategorized'}
                        {item.municipalAreaName ? ` · ${item.municipalAreaName}` : ''}
                      </p>
                    </div>
                    <span className="rounded-full bg-[#7CFF3A]/15 px-2.5 py-0.5 text-xs font-semibold text-[#7CFF3A]">
                      {item.status}
                    </span>
                  </div>
                </li>
              ))}
            </ul>
          )}

          {totalPages > 1 && (
            <div className="flex items-center justify-between pt-2 text-sm text-slate-400">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="rounded-lg border border-[#1c241c] px-3 py-1 text-white disabled:opacity-40"
              >
                Previous
              </button>
              <span>
                Page {page + 1} of {totalPages}
              </span>
              <button
                type="button"
                disabled={page + 1 >= totalPages}
                onClick={() => setPage((p) => p + 1)}
                className="rounded-lg border border-[#1c241c] px-3 py-1 text-white disabled:opacity-40"
              >
                Next
              </button>
            </div>
          )}
        </div>
      </div>
    </section>
  )
}
