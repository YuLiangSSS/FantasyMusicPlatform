import axios from 'axios'
import { getApiBase } from '@/utils/platform'

const TOKEN_KEY = 'fantasy_token'

export const http = axios.create({
  baseURL: (getApiBase() || '') + '/api',
  timeout: 15000
})

/** 原生 App 中修改服务器地址后，刷新 axios 的 baseURL */
export function refreshApiBase() {
  http.defaults.baseURL = (getApiBase() || '') + '/api'
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) return body.data
      const err = new Error(body.message || '请求失败')
      err.code = body.code
      if (body.code === 401) handleUnauthorized()
      if (body.code === 403 && typeof body.message === 'string' && body.message.includes('封禁') && getToken()) {
        window.dispatchEvent(new CustomEvent('fantasy:banned', { detail: body.message }))
      }
      return Promise.reject(err)
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    const bodyMessage = error.response?.data?.message
    const message = bodyMessage || (status === 401 ? '登录状态已失效，请重新登录' : '网络异常，请稍后再试')
    if (status === 401) handleUnauthorized()
    // 网关封禁拦截：已登录用户被 403 封禁时实时踢到申诉页（body 与 HTTP 状态两种形态都覆盖）
    if (status === 403 && typeof message === 'string' && message.includes('封禁') && getToken()) {
      window.dispatchEvent(new CustomEvent('fantasy:banned', { detail: message }))
    }
    const err = new Error(message)
    err.code = status
    return Promise.reject(err)
  }
)

function handleUnauthorized() {
  setToken('')
  localStorage.removeItem('fantasy_user')
  if (!window.location.pathname.startsWith('/login')) {
    window.dispatchEvent(new CustomEvent('fantasy:unauthorized'))
  }
}

export default http
