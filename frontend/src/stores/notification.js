import { defineStore } from 'pinia'
import { notificationApi } from '@/api/notification'
import { getToken } from '@/api/http'

const POLL_INTERVAL = 30 * 1000

/**
 * 消息通知未读数：登录后轮询刷新，驱动顶部导航栏铃铛红点
 */
export const useNotificationStore = defineStore('notification', {
  state: () => ({
    total: 0,
    interact: 0,
    system: 0,
    timer: null
  }),
  getters: {
    unread: (s) => s.total
  },
  actions: {
    /** 拉取一次未读数（未登录或失败时静默清零） */
    async refresh() {
      if (!getToken()) {
        this.reset()
        return
      }
      try {
        const data = await notificationApi.unreadCount()
        this.total = Number(data?.total) || 0
        this.interact = Number(data?.interact) || 0
        this.system = Number(data?.system) || 0
      } catch {
        // 网络波动不闪烁红点，保持上次值
      }
    },
    startPolling() {
      this.stopPolling()
      if (!getToken()) return
      this.refresh()
      this.timer = setInterval(() => this.refresh(), POLL_INTERVAL)
    },
    stopPolling() {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = null
      }
    },
    reset() {
      this.total = 0
      this.interact = 0
      this.system = 0
    }
  }
})
