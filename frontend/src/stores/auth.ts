import { defineStore } from 'pinia'
import { login as loginApi } from '../api/tms'
import type { Role } from '../types'

export const useAuth = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('tms-token') || '',
    username: localStorage.getItem('tms-username') || '',
    displayName: localStorage.getItem('tms-displayName') || '',
    role: (localStorage.getItem('tms-role') || '') as Role | '',
  }),
  getters: { loggedIn: s => !!s.token, isDriver: s => s.role === 'DRIVER' },
  actions: {
    async login(username: string, password: string) {
      const r = await loginApi(username, password)
      this.token = r.token; this.username = r.username; this.displayName = r.displayName; this.role = r.role
      localStorage.setItem('tms-token', r.token)
      localStorage.setItem('tms-username', r.username)
      localStorage.setItem('tms-displayName', r.displayName)
      localStorage.setItem('tms-role', r.role)
      return r
    },
    logout() {
      this.token = ''; this.username = ''; this.displayName = ''; this.role = ''
      ;['tms-token', 'tms-username', 'tms-displayName', 'tms-role'].forEach(k => localStorage.removeItem(k))
    },
  },
})
