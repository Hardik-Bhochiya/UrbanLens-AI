import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from 'react'
import { api, ACCESS_KEY, REFRESH_KEY, USER_KEY } from '../services/api'

export type Role = 'CITIZEN' | 'OFFICER' | 'CMO' | 'ADMIN'

export type UserProfile = {
  id: string
  email: string
  displayName: string
  municipalityId: string
  municipalityCode: string
  roles: Role[]
  departmentIds: string[]
}

type ApiResponse<T> = { success: boolean; data: T; error: string | null }

type Tokens = {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
}

type AuthContextValue = {
  user: UserProfile | null
  loading: boolean
  login: (email: string, password: string, municipalityCode: string) => Promise<void>
  register: (input: {
    email: string
    displayName: string
    password: string
    municipalityCode: string
  }) => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    async function bootstrap() {
      const token = localStorage.getItem(ACCESS_KEY)
      const savedUser = localStorage.getItem(USER_KEY)
      if (!token) {
        setLoading(false)
        return
      }
      if (savedUser) setUser(JSON.parse(savedUser))
      try {
        const res = await api.get<ApiResponse<UserProfile>>('/auth/me')
        const profile = res.data.data
        localStorage.setItem(USER_KEY, JSON.stringify(profile))
        setUser(profile)
      } catch {
        localStorage.removeItem(ACCESS_KEY)
        localStorage.removeItem(REFRESH_KEY)
        localStorage.removeItem(USER_KEY)
        setUser(null)
      } finally {
        setLoading(false)
      }
    }
    bootstrap()
  }, [])

  async function fetchMe() {
    const res = await api.get<ApiResponse<UserProfile>>('/auth/me')
    const profile = res.data.data
    localStorage.setItem(USER_KEY, JSON.stringify(profile))
    setUser(profile)
    return profile
  }

  async function login(email: string, password: string, municipalityCode: string) {
    const res = await api.post<ApiResponse<Tokens>>('/auth/login', {
      email,
      password,
      municipalityCode,
    })
    const tokens = res.data.data
    localStorage.setItem(ACCESS_KEY, tokens.accessToken)
    localStorage.setItem(REFRESH_KEY, tokens.refreshToken)
    await fetchMe()
  }

  async function register(input: {
    email: string
    displayName: string
    password: string
    municipalityCode: string
  }) {
    await api.post<ApiResponse<UserProfile>>('/auth/register', input)
  }

  async function logout() {
    try {
      await api.post('/auth/logout')
    } catch {
      // ignore
    } finally {
      localStorage.removeItem(ACCESS_KEY)
      localStorage.removeItem(REFRESH_KEY)
      localStorage.removeItem(USER_KEY)
      setUser(null)
    }
  }

  return (
    <AuthContext.Provider value={{ user, loading, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}

export function primaryRole(user: UserProfile | null): Role | null {
  if (!user || !user.roles?.length) return null
  const order: Role[] = ['ADMIN', 'CMO', 'OFFICER', 'CITIZEN']
  return order.find((r) => user.roles.includes(r)) ?? user.roles[0]
}