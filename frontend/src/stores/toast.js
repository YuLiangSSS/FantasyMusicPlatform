import { defineStore } from 'pinia'

export const useToastStore = defineStore('toast', {
  state: () => ({
    items: [],
    seq: 0
  }),
  actions: {
    push(message, type = 'info', duration = 2600, action = null) {
      const id = ++this.seq
      this.items.push({ id, message, type, action })
      setTimeout(() => this.remove(id), duration)
      return id
    },
    success(message) {
      return this.push(message, 'success')
    },
    error(message) {
      return this.push(message, 'error', 3200)
    },
    info(message) {
      return this.push(message, 'info')
    },
    remove(id) {
      this.items = this.items.filter((item) => item.id !== id)
    }
  }
})
