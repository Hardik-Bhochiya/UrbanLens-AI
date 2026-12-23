import Home from '../pages/Home'
import Login from '../pages/auth/Login'
import Register from '../pages/auth/Register'
import CitizenDashboard from '../pages/citizen/CitizenDashboard'
import Assistant from '../pages/citizen/Assistant'
import AdminDashboard from '../pages/admin/AdminDashboard'

export const pages = [
  { path: '/', label: 'Home', Component: Home },
  { path: '/citizen', label: 'Citizen dashboard', Component: CitizenDashboard },
  { path: '/assistant', label: 'AI assistant', Component: Assistant },
  { path: '/admin', label: 'Admin dashboard', Component: AdminDashboard },
<<<<<<< HEAD
  { path: '/login', label: 'Login', Component: Login },
  { path: '/register', label: 'Register', Component: Register },
]
=======
  { path: '/login', label: 'Login', Component: Login, hideFromNav: true },
  { path: '/register', label: 'Register', Component: Register, hideFromNav: true },
]
>>>>>>> e7f556e6073286e1404d1dfbceabc735d005605b
