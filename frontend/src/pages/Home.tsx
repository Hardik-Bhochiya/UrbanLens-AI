import { Link } from 'react-router-dom'

const featureCards = [
  {
    num: '1.',
    title: 'Report Civic Issues',
    desc: 'Describe a pothole, water shortage or streetlight failure. Text-only works everywhere — photos optional.',
  },
  {
    num: '2.',
    title: 'AI Triage & Priority',
    desc: 'Get structured drafts, evidence checks, duplicate detection and a transparent 100-point priority score.',
    highlight: true,
  },
  {
    num: '3.',
    title: 'Track & Resolve',
    desc: 'Follow status updates from submission to assignment and resolution — every action audited.',
  },
]

export default function Home() {
  return (
    <div className="relative overflow-hidden bg-[#050705] text-slate-100">
      {/* green ambient glows */}
      <div className="pointer-events-none absolute -top-40 left-1/2 h-[500px] w-[800px] -translate-x-1/2 rounded-full bg-[#7CFF3A]/10 blur-[140px]" />

      {/* HERO */}
      <section className="relative mx-auto grid max-w-5xl items-center gap-12 px-6 pb-20 pt-16 lg:grid-cols-2 lg:pt-24">
        <div>
          <h1 className="text-3xl font-extrabold leading-tight sm:text-4xl lg:text-5xl">
            Manage all your <br />
            <span className="text-[#7CFF3A]">civic reports</span> <br />
            from one place
          </h1>

          <div className="mt-6 flex items-center gap-3">
            <span className="flex h-9 w-9 items-center justify-center rounded-full bg-[#7CFF3A]/15 text-[#7CFF3A]">
              <svg className="h-4 w-4" fill="currentColor" viewBox="0 0 20 20">
                <path d="M10 18a8 8 0 100-16 8 8 0 000 16zm.75-11.25a.75.75 0 00-1.5 0v4.5c0 .3.18.57.46.69l3 1.25a.75.75 0 10.58-1.38L10.75 10.5V6.75z" />
              </svg>
            </span>
            <div>
              <p className="text-sm font-bold text-white">430K+</p>
              <p className="text-xs text-[#8a9a8a]">Citizens served</p>
            </div>
          </div>

          <p className="mt-5 max-w-sm text-sm leading-relaxed text-[#8a9a8a]">
            Submit incomplete descriptions, optional photos and location pins — UrbanLens-AI turns them into structured municipal reports and tracks them to resolution.
          </p>

          <div className="mt-7 flex flex-wrap gap-3">
            <Link
              to="/register"
              className="rounded-full bg-[#7CFF3A] px-6 py-2.5 text-xs font-extrabold uppercase tracking-wider text-black transition hover:brightness-110"
            >
              Create Account
            </Link>
            <Link
              to="/login"
              className="rounded-full border border-white/15 px-6 py-2.5 text-xs font-extrabold uppercase tracking-wider text-white transition hover:bg-white/5"
            >
              Sign In
            </Link>
          </div>
        </div>

        {/* Phone mock */}
        <div className="relative mx-auto w-full max-w-[240px]">
          <div className="absolute inset-x-6 bottom-2 h-10 rounded-full bg-[#7CFF3A]/30 blur-2xl" />
          <div className="relative rotate-6 rounded-[2rem] border border-[#1c241c] bg-[#0c0f0c] p-4 shadow-2xl">
            <div className="mx-auto mb-3 h-1 w-12 rounded-full bg-white/10" />
            <p className="text-[10px] text-[#8a9a8a]">Priority Score</p>
            <p className="text-2xl font-extrabold text-[#7CFF3A]">86</p>
            <div className="mt-3 flex justify-center">
              <div className="flex h-20 w-20 items-center justify-center rounded-full border-4 border-[#7CFF3A] text-sm font-bold text-white">
                86%
              </div>
            </div>
            <div className="mt-4 space-y-2">
              <div className="rounded-lg bg-white/[0.03] px-3 py-2 text-[10px] text-slate-300">
                Pothole · MG Road
              </div>
              <div className="rounded-lg bg-[#7CFF3A]/10 px-3 py-2 text-[10px] font-semibold text-[#7CFF3A]">
                Critical · Assigned
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* FEATURES */}
      <section className="mx-auto max-w-5xl px-6 pb-24 pt-10">
        <h2 className="text-center text-2xl font-bold tracking-wide text-white">Features</h2>

        <div className="mt-12 grid gap-6 md:grid-cols-3 md:items-center">
          {featureCards.map((card) => (
            <div
              key={card.title}
              className={
                card.highlight
                  ? 'rounded-2xl bg-[#7CFF3A] p-6 text-black shadow-[0_0_40px_rgba(124,255,58,0.35)] md:-my-6 md:py-9'
                  : 'rounded-2xl border border-[#1c241c] bg-[#0c0f0c] p-6 text-slate-200'
              }
            >
              <p className={`text-sm font-bold ${card.highlight ? 'text-black' : 'text-[#7CFF3A]'}`}>
                {card.num}
              </p>
              <h3 className={`mt-2 text-base font-bold ${card.highlight ? 'text-black' : 'text-white'}`}>
                {card.title}
              </h3>
              <p className={`mt-3 text-xs leading-relaxed ${card.highlight ? 'text-black/80' : 'text-[#8a9a8a]'}`}>
                {card.desc}
              </p>
            </div>
          ))}
        </div>
      </section>
    </div>
  )
}