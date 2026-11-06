import { defineStore } from 'pinia'
import { authApi, userApi } from '@/api/user'
import { getToken, setToken } from '@/api/http'

const USER_KEY = 'fantasy_user'

function readCachedUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    user: readCachedUser(),
    loading: false
  }),
  getters: {
    isLoggedIn: (s) => Boolean(s.token),
    displayName: (s) => s.user?.nickname || s.user?.username || '未登录',
    avatar: (s) => s.user?.avatarUrl || '',
    userId: (s) => s.user?.id || null,
    isAdmin: (s) => s.user?.role === 'ADMIN',
    /** 音乐人身份：歌手就是多了一个 ARTIST 身份的平台用户 */
    isArtist: (s) => s.user?.role === 'ARTIST',
    isBanned: (s) => s.user?.status === 'BANNED' || s.user?.status === 'PERMANENT_BANNED'
  },
  actions: {
    setSession(data) {
      this.token = data.token || ''
      this.user = data.user || null
      setToken(this.token)
      if (this.user) localStorage.setItem(USER_KEY, JSON.stringify(this.user))
    },
    async login(payload) {
      const data = await authApi.login(payload)
      this.setSession(data)
      return data
    },
    async register(payload) {
      const data = await authApi.register(payload)
      this.setSession(data)
      return data
    },
    async smsLogin(payload) {
      const data = await authApi.smsLogin(payload)
      this.setSession(data)
      return data
    },
    async smsRegister(payload) {
      const data = await authApi.smsRegister(payload)
      this.setSession(data)
      return data
    },
    async emailLogin(payload) {
      const data = await authApi.emailLogin(payload)
      this.setSession(data)
      return data
    },
    async emailRegister(payload) {
      const data = await authApi.emailRegister(payload)
      this.setSession(data)
      return data
    },
    async fetchMe() {
      if (!this.token) return null
      try {
        const user = await userApi.me()
        this.user = user
        localStorage.setItem(USER_KEY, JSON.stringify(user))
        return user
      } catch (e) {
        if (e.code === 401) this.clear()
        return null
      }
    },
    async updateProfile(payload) {
      const user = await userApi.updateProfile(payload)
      this.user = user
      localStorage.setItem(USER_KEY, JSON.stringify(user))
      return user
    },
    /** 局部刷新用户信息（换绑手机号 / 邮箱等） */
    applyUser(patch) {
      if (!patch) return this.user
      this.user = { ...(this.user || {}), ...patch }
      localStorage.setItem(USER_KEY, JSON.stringify(this.user))
      return this.user
    },
    async uploadAvatar(file) {
      const data = await userApi.uploadAvatar(file)
      if (this.user) {
        this.user = { ...this.user, avatarUrl: data.avatarUrl }
        localStorage.setItem(USER_KEY, JSON.stringify(this.user))
      }
      return data.avatarUrl
    },
    async logout() {
      try {
        await authApi.logout()
      } catch {
        /* 忽略登出接口异常 */
      }
      this.clear()
    },
    clear() {
      this.token = ''
      this.user = null
      setToken('')
      localStorage.removeItem(USER_KEY)
    }
  }
})
