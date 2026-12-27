<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import DemoBadge from '../components/DemoBadge.vue'

const route = useRoute(); const router = useRouter(); const auth = useAuth()
const menus = [
  { path: '/dashboard', label: '调度看板（配車ボード）' },
  { path: '/master', label: '主数据（マスタ）' },
  { path: '/plans', label: '配送计划（配送計画）' },
  { path: '/loading', label: '装车配载（積載）' },
  { path: '/reports', label: '报表（レポート）' },
]
function logout() { auth.logout(); router.push('/login') }
</script>
<template>
  <el-container class="shell">
    <el-aside width="230px" class="aside">
      <div class="logo">🚚 物流配送 TMS<div class="logo-sub">配送管理システム</div></div>
      <el-menu :default-active="route.path" router background-color="#173f35" text-color="#cfe3dc" active-text-color="#ffd166">
        <el-menu-item v-for="m in menus" :key="m.path" :index="m.path">{{ m.label }}</el-menu-item>
        <el-menu-item index="/driver/tasks">司机 H5（ドライバー）</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <strong>{{ route.meta.title }}</strong>
        <DemoBadge />
        <span class="spacer" />
        <span class="muted">{{ auth.displayName }}</span>
        <el-button size="small" @click="logout">退出（ログアウト）</el-button>
      </el-header>
      <el-main><router-view /></el-main>
    </el-container>
  </el-container>
</template>
<style scoped>
.shell { min-height: 100vh; }
.aside { background: #173f35; }
.aside .el-menu { border-right: none; }
.logo { color: #fff; font-size: 19px; font-weight: 700; padding: 18px 16px 12px; }
.logo-sub { font-size: 12px; font-weight: 400; color: #9fc4b8; margin-top: 2px; }
.header { display: flex; align-items: center; gap: 14px; background: #fff; border-bottom: 1px solid #dce8e1; }
@media (max-width: 760px) { .aside { width: 64px !important; } .logo { font-size: 0; } .logo-sub { display: none; } }
</style>
