import { Link } from 'react-router-dom'

export default function Home() {
  return (
    <section className="grid items-center gap-12 md:grid-cols-[3fr_2fr]">
      <div>
        <p className="text-sm font-semibold uppercase tracking-widest text-teal-700">Civic assistance · Preview</p>
        <h1 className="my-6 text-5xl font-bold tracking-tighter sm:text-7xl">UrbanLens-AI</h1>
        <p className="max-w-md text-xl leading-relaxed text-slate-600">
          A future home for reporting neighborhood issues, tracking repairs and finding municipal services.
        </p>
        <Link to="/citizen" className="mt-9 inline-block rounded-lg bg-teal-900 px-5 py-3 font-medium text-white hover:bg-teal-800">
          Preview citizen dashboard →
        </Link>
      </div>
      <svg aria-hidden="true" viewBox="0 0 360 320" className="mx-auto w-full max-w-sm">
        <circle cx="180" cy="160" r="152" fill="#dcebe0"/>
        <circle cx="242" cy="88" r="40" fill="#ffb458"/>
        <path fill="#66b3a1" d="M42 240V140h55v100h95V110h75v130h42v35H42z"/>
        <path fill="#115e59" d="M90 275V100l84-36v211zm130 0V165h68v110z"/>
        <path stroke="#dcebe0" strokeWidth="9" strokeDasharray="10 11" d="M110 121v120m22-120v120m22-120v120m86-55v70m26-70v70"/>
        <path d="M18 276h324" stroke="#102e2c" strokeWidth="5"/>
        <path fill="#ffac48" d="M186 201q-44-46-44-72a44 44 0 1 1 88 0q0 26-44 72"/>
        <circle cx="186" cy="129" r="16" fill="#fff"/>
      </svg>
    </section>
  )
}
