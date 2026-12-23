import { Link, NavLink, Route, Routes } from 'react-router-dom'
import { pages } from './routes/pages'
import { AuthProvider, useAuth, primaryRole } from './context/AuthContext'
import ProtectedRoute from './routes/ProtectedRoute'

function Header() {
  const { user, logout } = useAuth()
  const navItems = pages.filter((p) => !('hideFromNav' in p && p.hideFromNav))

  return (
    <header className="sticky top-0 z-50 border-b border-[#1c241c] bg-[#050705]/90 backdrop-blur">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-6 py-4">
        <Link to="/" className="text-xs font-extrabold uppercase tracking-[0.2em] text-white">
          <span className="text-[#7CFF3A]">UrbanLens</span> AI
        </Link>

        <nav aria-label="Main" className="flex flex-wrap items-center gap-x-6 gap-y-2 text-xs font-semibold text-[#8a9a8a]">
          {navItems.map(({ path, label }) => (
            <NavLink
              key={path}
              to={path}
              className="transition hover:text-white aria-[current=page]:text-[#7CFF3A]"
            >
              {label}
            </NavLink>
          ))}

          {user ? (
            <>
              <span className="text-[11px] text-[#8a9a8a]">
                ({user.displayName} · {primaryRole(user) ?? '—'})
              </span>
              <button
                onClick={logout}
                className="rounded-full border border-white/15 px-4 py-1.5 text-[11px] font-bold text-white hover:bg-white/5"
              >
                Logout
              </button>
            </>
          ) : (
            <NavLink
              to="/register"
              className="rounded-full bg-[#7CFF3A] px-4 py-1.5 text-[11px] font-extrabold uppercase tracking-wider text-black hover:brightness-110"
            >
              Create Account
            </NavLink>
          )}
        </nav>
      </div>
    </header>
  )
}

function AppRoutes() {
  const Home = pages.find((p) => p.path === '/')!.Component
  const Login = pages.find((p) => p.path === '/login')!.Component
  const Register = pages.find((p) => p.path === '/register')!.Component
  const CitizenDashboard = pages.find((p) => p.path === '/citizen')!.Component
  const Assistant = pages.find((p) => p.path === '/assistant')!.Component
  const AdminDashboard = pages.find((p) => p.path === '/admin')!.Component

  return (
    <div className="flex min-h-screen flex-col bg-[#050705] text-slate-100">
      <Header />
      <main className="flex-1">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/login" element={<div className="mx-auto max-w-5xl px-6 py-16"><Login /></div>} />
          <Route path="/register" element={<div className="mx-auto max-w-5xl px-6 py-16"><Register /></div>} />

          <Route
            path="/citizen"
            element={
              <ProtectedRoute allowedRoles={['CITIZEN', 'ADMIN']}>
                <div className="mx-auto max-w-5xl px-6 py-16"><CitizenDashboard /></div>
              </ProtectedRoute>
            }
          />
          <Route
            path="/assistant"
            element={
              <ProtectedRoute allowedRoles={['CITIZEN', 'ADMIN']}>
                <div className="mx-auto max-w-5xl px-6 py-16"><Assistant /></div>
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <div className="mx-auto max-w-5xl px-6 py-16"><AdminDashboard /></div>
              </ProtectedRoute>
            }
          />

          <Route
            path="*"
            element={
              <div className="mx-auto max-w-5xl px-6 py-20 text-center">
                <p className="text-lg font-semibold text-white">Page not found.</p>
                <Link to="/" className="mt-3 inline-block text-sm text-[#7CFF3A] underline">Return home</Link>
              </div>
            }
          />
        </Routes>
      </main>
    </div>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <AppRoutes />
    </AuthProvider>
  )
}