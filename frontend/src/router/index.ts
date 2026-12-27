import { createRouter, createWebHistory } from 'vue-router'
import { useAuth } from '../stores/auth'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/login', component: () => import('../views/LoginView.vue'), meta: { public: true } },
    {
      path: '/', component: () => import('../layouts/AdminLayout.vue'), redirect: '/dashboard',
      children: [
        { path: 'dashboard', component: () => import('../views/DashboardView.vue'), meta: { title: '调度看板（配車ボード）' } },
        { path: 'master', component: () => import('../views/MasterView.vue'), meta: { title: '主数据（マスタ）' } },
        { path: 'plans', component: () => import('../views/PlansView.vue'), meta: { title: '配送计划（配送計画）' } },
        { path: 'loading', component: () => import('../views/LoadingView.vue'), meta: { title: '装车配载（積載・積込）' } },
        { path: 'reports', component: () => import('../views/ReportsView.vue'), meta: { title: '报表（レポート）' } },
      ],
    },
    {
      path: '/driver', component: () => import('../layouts/DriverLayout.vue'), redirect: '/driver/tasks',
      children: [
        { path: 'tasks', component: () => import('../views/DriverView.vue'), meta: { title: '司机任务（配送タスク）' } },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
  ],
})

router.beforeEach(to => {
  const auth = useAuth()
  if (!to.meta.public && !auth.loggedIn) return '/login'
  if (to.path === '/login' && auth.loggedIn) return auth.isDriver ? '/driver/tasks' : '/dashboard'
  return true
})

export default router
