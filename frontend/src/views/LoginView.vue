<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuth } from '../stores/auth'
import DemoBadge from '../components/DemoBadge.vue'

const router = useRouter(); const auth = useAuth()
const username = ref('dispatcher'); const password = ref('Dispatch@123456'); const loading = ref(false)

async function submit() {
  loading.value = true
  try {
    const r = await auth.login(username.value.trim(), password.value)
    ElMessage.success(`欢迎，${r.displayName}`)
    router.push(r.role === 'DRIVER' ? '/driver/tasks' : '/dashboard')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '登录失败')
  } finally { loading.value = false }
}
function fill(u: string, p: string) { username.value = u; password.value = p }
</script>
<template>
  <div class="login-wrap">
    <el-card class="login-card">
      <h1>🚚 物流配送 TMS</h1>
      <p class="muted">配送・積載・冷蔵冷凍・納品 管理系统</p>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="账号（ユーザー名）"><el-input v-model="username" size="large" placeholder="dispatcher / driver" /></el-form-item>
        <el-form-item label="密码（パスワード）"><el-input v-model="password" size="large" type="password" show-password @keyup.enter="submit" /></el-form-item>
        <el-button type="primary" size="large" class="big-btn" :loading="loading" @click="submit">登录（ログイン）</el-button>
      </el-form>
      <el-divider>演示账号（デモアカウント）</el-divider>
      <div class="row">
        <el-button @click="fill('dispatcher', 'Dispatch@123456')">调度员 dispatcher</el-button>
        <el-button @click="fill('driver1', 'Driver@123456')">司机 driver1</el-button>
      </div>
      <p class="muted">调度员进管理端，司机进移动 H5。后端未就绪时自动降级演示数据。</p>
      <DemoBadge />
    </el-card>
  </div>
</template>
<style scoped>
.login-wrap { min-height: 100vh; display: grid; place-items: center; padding: 20px; background: linear-gradient(160deg, #173f35, #0e6e5c); }
.login-card { width: min(440px, 100%); }
h1 { margin: 0 0 4px; font-size: 26px; }
</style>
