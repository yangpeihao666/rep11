<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getAlarms, getCenters, getPlans, getReportSummary, getVehicles } from '../api/tms'
import type { Alarm, Center, Plan, ReportSummary, Vehicle } from '../types'
import { planStatusLabel, planStatusTag, vehicleStatusLabel, pct } from '../logic/status'
import { loadRate } from '../logic/loading'
import RouteMap from '../components/RouteMap.vue'

const plans = ref<Plan[]>([]); const vehicles = ref<Vehicle[]>([]); const alarms = ref<Alarm[]>([])
const report = ref<ReportSummary | null>(null); const center = ref<Center | null>(null); const loading = ref(true)

onMounted(async () => {
  try {
    ;[plans.value, vehicles.value, alarms.value, report.value] = await Promise.all([getPlans(), getVehicles(), getAlarms(), getReportSummary()])
    center.value = (await getCenters())[0] ?? null
  } finally { loading.value = false }
})
</script>
<template>
  <div class="page" v-loading="loading">
    <div class="grid grid-4">
      <el-card><div class="kpi-label">准时率（定時率）</div><div class="kpi-num">{{ report ? pct(report.onTimeRate) : '-' }}</div></el-card>
      <el-card><div class="kpi-label">满载率（積載率）</div><div class="kpi-num">{{ report ? pct(report.loadRate) : '-' }}</div></el-card>
      <el-card><div class="kpi-label">今日计划 / 门店（計画・店舗）</div><div class="kpi-num">{{ report?.totalPlans ?? '-' }} / {{ report?.totalStores ?? '-' }}</div></el-card>
      <el-card><div class="kpi-label">异常报警（異常アラーム）</div><div class="kpi-num" :style="{ color: alarms.length ? '#c0392b' : undefined }">{{ alarms.length }}</div></el-card>
    </div>

    <div class="grid grid-2">
      <el-card>
        <h2 class="card-title">当日配送计划（本日の配送計画）</h2>
        <el-table :data="plans" stripe>
          <el-table-column prop="planNo" label="计划号" min-width="150" />
          <el-table-column prop="plateNo" label="车辆（車両）" min-width="140" />
          <el-table-column prop="driverName" label="司机" width="90" />
          <el-table-column label="门店数" width="80"><template #default="{ row }">{{ row.stops.length }}</template></el-table-column>
          <el-table-column label="满载率" width="110">
            <template #default="{ row }"><el-progress :percentage="Math.min(100, Math.round(loadRate(row.totalWeightKg, row.totalVolumeM3, row.capacityKg, row.capacityM3) * 100))" :status="loadRate(row.totalWeightKg, row.totalVolumeM3, row.capacityKg, row.capacityM3) > 1 ? 'exception' : undefined" /></template>
          </el-table-column>
          <el-table-column label="状态" width="140">
            <template #default="{ row }"><el-tag :type="planStatusTag[row.status as keyof typeof planStatusTag] as never">{{ planStatusLabel[row.status as keyof typeof planStatusLabel] }}</el-tag></template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card>
        <h2 class="card-title">异常 / 超温报警（異常・温度アラーム）</h2>
        <el-empty v-if="!alarms.length" description="暂无报警" />
        <el-alert v-for="a in alarms" :key="a.id" :type="a.level === 'CRITICAL' ? 'error' : 'warning'" :closable="false" show-icon style="margin-bottom: 10px">
          <template #title>{{ a.time }} · {{ a.storeName }} · {{ a.plateNo }}</template>
          {{ a.message }}
        </el-alert>
        <h2 class="card-title" style="margin-top: 18px">车辆状态（車両状態）</h2>
        <div class="row">
          <el-tag v-for="v in vehicles" :key="v.id" size="large" :color="v.color" effect="dark" style="border: none">
            {{ v.plateNo }} · {{ vehicleStatusLabel[v.status] }}
          </el-tag>
        </div>
      </el-card>
    </div>

    <el-card v-if="center">
      <h2 class="card-title">线路总览（ルート図 · SVG 自绘）</h2>
      <RouteMap :center="center" :plans="plans" />
    </el-card>
  </div>
</template>
