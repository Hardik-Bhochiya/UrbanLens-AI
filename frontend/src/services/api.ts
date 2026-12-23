<<<<<<< HEAD
import axios from 'axios'
import { apiBaseUrl } from '../config/env'

export const api = axios.create({ baseURL: apiBaseUrl, timeout: 10000 })
=======
import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { apiBaseUrl } from '../config/env'

export const api = axios.create({ baseURL: apiBaseUrl, timeout: 10000 })

export const ACCESS_KEY = 'urbanlens_access_token'
export const REFRESH_KEY = 'urbanlens_refresh_token'
export const USER_KEY = 'urbanlens_user'

let refreshing: Promise<string | null> | null = null

async function refreshAccessToken(): Promise<string | null> {
  if (refreshing) return refreshing
  const refreshToken = localStorage.getItem(REFRESH_KEY)
  if (!refreshToken) return Promise.resolve(null)

  refreshing = axios
    .post(`${apiBaseUrl}/auth/refresh`, { refreshToken })
    .then((res) => {
      const data = res.data?.data
      const newAccess = data?.accessToken as string | undefined
      const newRefresh = data?.refreshToken as string | undefined
      if (!newAccess) return null
      localStorage.setItem(ACCESS_KEY, newAccess)
      if (newRefresh) localStorage.setItem(REFRESH_KEY, newRefresh)
      return newAccess
    })
    .catch(() => null)
    .finally(() => {
      refreshing = null
    })

  return refreshing
}

api.interceptors.request.use((config) => {
  const token = localStorage.getItem(ACCESS_KEY)
  if (token) {
    config.headers = config.headers ?? {}
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const original = error.config as
      | (InternalAxiosRequestConfig & { _retried?: boolean })
      | undefined

    if (error.response?.status === 401 && original && !original._retried) {
      original._retried = true
      const newToken = await refreshAccessToken()
      if (newToken) {
        original.headers = original.headers ?? {}
        original.headers.Authorization = `Bearer ${newToken}`
        return api(original)
      }
      localStorage.removeItem(ACCESS_KEY)
      localStorage.removeItem(REFRESH_KEY)
      localStorage.removeItem(USER_KEY)
      if (!window.location.pathname.startsWith('/login')) {
        window.location.href = '/login'
      }
    }
    return Promise.reject(error)
  }
)
>>>>>>> e7f556e6073286e1404d1dfbceabc735d005605b
