<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import DemoBadge from '../components/DemoBadge.vue'
const router = useRouter(); const auth = useAuth()
function logout() { auth.logout(); router.push('/login') }
</script>
<template>
  <div class="driver-shell">
    <header class="driver-header">
      <strong>🚚 司机端（ドライバー）</strong>
      <span class="spacer" />
      <span>{{ auth.displayName }}</span>
      <el-button size="small" plain @click="logout">退出</el-button>
    </header>
    <div class="demo-row"><DemoBadge /></div>
    <main class="driver-main"><router-view /></main>
    <nav class="driver-nav">
      <router-link to="/driver/tasks">任务（タスク）</router-link>
      <router-link to="/dashboard">调度端</router-link>
    </nav>
  </div>
</template>
<style scoped>
.driver-shell { max-width: 560px; margin: 0 auto; min-height: 100vh; background: #f6faf8; display: flex; flex-direction: column; }
.driver-header { display: flex; align-items: center; gap: 10px; padding: 14px 16px; background: #0e6e5c; color: #fff; position: sticky; top: 0; z-index: 10; }
.demo-row { padding: 8px 16px 0; }
.driver-main { flex: 1; padding: 14px 14px 84px; }
.driver-nav { position: fixed; bottom: 0; left: 50%; transform: translateX(-50%); width: min(560px, 100%); display: flex; background: #fff; border-top: 1px solid #dce8e1; }
.driver-nav a { flex: 1; text-align: center; padding: 16px 0; font-size: 16px; color: #44554e; }
.driver-nav a.router-link-active { color: #0e6e5c; font-weight: 700; }
</style>
