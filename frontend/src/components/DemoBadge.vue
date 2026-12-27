<script setup lang="ts">
import { demoState } from '../api/client'
</script>
<template>
  <el-tag v-if="demoState.active" type="warning" effect="dark" :title="demoState.lastError">
    演示数据（デモ）· 后端未就绪，API 失败已降级 mock
  </el-tag>
</template>
