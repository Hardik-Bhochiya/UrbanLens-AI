import { Link, NavLink, Route, Routes } from 'react-router-dom'
import { pages } from './routes/pages'

export default function App() {
  return (
    <div className="mx-auto max-w-6xl px-6 sm:px-10">
      <header className="flex flex-wrap items-center justify-between gap-5 border-b border-teal-900/15 py-6">
        <Link className="text-xl font-bold tracking-tight" to="/">UrbanLens-AI</Link>
        <nav aria-label="Main" className="flex flex-wrap gap-x-5 gap-y-3 text-sm">
          {pages.map(({ path, label }) => (
            <NavLink key={path} to={path} className="hover:underline aria-[current=page]:font-bold">
              {label}
            </NavLink>
          ))}
        </nav>
      </header>
      <main className="py-16 sm:py-28">
        <Routes>
          {pages.map(({ path, Component }) => <Route key={path} path={path} element={<Component />} />)}
          <Route path="*" element={<Link to="/">Page not found. Return home</Link>} />
        </Routes>
      </main>
    </div>
  )
}
