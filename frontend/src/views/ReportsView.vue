<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { closeCost, getReportSummary } from '../api/tms'
import type { ReportSummary } from '../types'
import { pct } from '../logic/status'
import BarChart from '../components/BarChart.vue'

const report = ref<ReportSummary | null>(null); const loading = ref(true)
onMounted(async () => { try { report.value = await getReportSummary() } finally { loading.value = false } })

async function close(planId: number) {
  await closeCost(planId)
  const c = report.value?.costs.find(x => x.planId === planId)
  if (c) c.closed = true
  ElMessage.success('成本已结账分摊（原価締め済）')
}
const yen = (n: number) => `¥${n.toLocaleString()}`
</script>
<template>
  <div class="page" v-loading="loading">
    <template v-if="report">
      <div class="grid grid-4">
        <el-card><div class="kpi-label">准时率（定時率）</div><div class="kpi-num">{{ pct(report.onTimeRate) }}</div></el-card>
        <el-card><div class="kpi-label">破损率（破損率）</div><div class="kpi-num">{{ pct(report.damageRate) }}</div></el-card>
        <el-card><div class="kpi-label">满载率（積載率）</div><div class="kpi-num">{{ pct(report.loadRate) }}</div></el-card>
        <el-card><div class="kpi-label">车辆利用率（車両稼働率）</div><div class="kpi-num">{{ pct(report.vehicleUtilization) }}</div></el-card>
      </div>
      <el-card>
        <h2 class="card-title">近 7 日趋势（SVG 手绘）· {{ report.date }} · 总成本 {{ yen(report.totalCost) }} · {{ report.totalCases }}件</h2>
        <BarChart :labels="report.trend.map(t => t.label)" :series-a="report.trend.map(t => t.onTimeRate)"
          :series-b="report.trend.map(t => t.loadRate)" name-a="准时率" name-b="满载率" />
      </el-card>
      <el-card>
        <h2 class="card-title">成本分摊（原価配賦 · 按计划/门店）</h2>
        <el-table :data="report.costs" stripe>
          <el-table-column prop="planNo" label="计划号" min-width="160" />
          <el-table-column prop="plateNo" label="车辆" min-width="150" />
          <el-table-column label="里程" width="90"><template #default="{ row }">{{ row.distanceKm }}km</template></el-table-column>
          <el-table-column label="燃油" width="100"><template #default="{ row }">{{ yen(row.fuelCost) }}</template></el-table-column>
          <el-table-column label="高速费" width="100"><template #default="{ row }">{{ yen(row.tollCost) }}</template></el-table-column>
          <el-table-column label="人工" width="100"><template #default="{ row }">{{ yen(row.laborCost) }}</template></el-table-column>
          <el-table-column label="总成本" width="110"><template #default="{ row }"><strong>{{ yen(row.totalCost) }}</strong></template></el-table-column>
          <el-table-column label="单店分摊" width="110"><template #default="{ row }">{{ yen(row.costPerStore) }} /店</template></el-table-column>
          <el-table-column label="结账" width="130">
            <template #default="{ row }">
              <el-tag v-if="row.closed" type="success">已结账（締め済）</el-tag>
              <el-button v-else size="small" type="primary" @click="close(row.planId)">成本结账</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </template>
  </div>
</template>
