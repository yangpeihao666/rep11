<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adjustPlan, createOrder, generatePlans, getCenters, getOrders, getPlans, getStores, getVehicles, publishPlan } from '../api/tms'
import type { Center, Order, Plan, Store, TempZone, Vehicle } from '../types'
import { orderStatusLabel, planStatusLabel, planStatusTag, zoneLabel, zoneShort } from '../logic/status'
import { isOverloaded, loadRate, moveStop } from '../logic/loading'
import RouteMap from '../components/RouteMap.vue'

const plans = ref<Plan[]>([]); const orders = ref<Order[]>([]); const vehicles = ref<Vehicle[]>([])
const stores = ref<Store[]>([]); const center = ref<Center | null>(null); const loading = ref(true)
const date = ref(new Date().toISOString().slice(0, 10))
const selectedId = ref<number | null>(null)
const selected = computed(() => plans.value.find(p => p.id === selectedId.value) ?? plans.value[0])
const orderForm = ref({ storeId: 1, cases: 20, weightKg: 300, volumeM3: 1.5, zone: 'CHILLED' as TempZone })

async function reload() {
  ;[plans.value, orders.value, vehicles.value, stores.value] = await Promise.all([getPlans(), getOrders(), getVehicles(), getStores()])
  center.value = (await getCenters())[0] ?? null
  if (!selectedId.value && plans.value.length) selectedId.value = plans.value[0].id
}
onMounted(async () => { try { await reload() } finally { loading.value = false } })

async function generate() {
  plans.value = await generatePlans(date.value)
  ElMessage.success('配送计划已生成（配送計画を生成しました）')
}
async function addOrder() {
  const o = await createOrder(orderForm.value)
  orders.value = [...orders.value, o]
  ElMessage.success(`订单 ${o.orderNo} 已创建，待排计划`)
}
async function reorder(from: number, dir: -1 | 1) {
  if (!selected.value) return
  const stops = moveStop(selected.value.stops, from, from + dir)
  selected.value.stops = stops
  await adjustPlan(selected.value.id, { storeOrder: stops.map(s => s.storeId) })
  ElMessage.success('顺序已调整（巡回順を変更しました）')
}
async function changeVehicle(vehicleId: number) {
  if (!selected.value) return
  const p = await adjustPlan(selected.value.id, { vehicleId })
  Object.assign(selected.value, p)
  if (isOverloaded(p.totalWeightKg, p.totalVolumeM3, p.capacityKg, p.capacityM3)) ElMessage.warning('⚠️ 换车后超载（積載オーバー），请拆分或换大车')
  else ElMessage.success('已换车（車両を変更しました）')
}
async function publish() {
  if (!selected.value) return
  Object.assign(selected.value, await publishPlan(selected.value.id))
  ElMessage.success('计划已发布，司机端可见（配車確定）')
}
</script>
<template>
  <div class="page" v-loading="loading">
    <el-card>
      <div class="row">
        <strong>生成计划（計画生成）</strong>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" />
        <el-button type="primary" @click="generate">按订单生成配送计划</el-button>
        <span class="spacer" />
        <span class="muted">SVG 自绘地图：配送中心 + 8 门店，不同车辆不同颜色</span>
      </div>
      <RouteMap v-if="center" :center="center" :plans="plans" style="margin-top: 14px" />
    </el-card>

    <div class="grid grid-2">
      <el-card>
        <h2 class="card-title">计划列表（計画一覧）</h2>
        <el-table :data="plans" stripe highlight-current-row @current-change="(r: Plan) => selectedId = r?.id">
          <el-table-column prop="planNo" label="计划号" min-width="150" />
          <el-table-column label="车辆/司机" min-width="170"><template #default="{ row }"><span class="dot" :style="{ background: row.color }" /> {{ row.plateNo }} · {{ row.driverName }}</template></el-table-column>
          <el-table-column label="里程" width="80"><template #default="{ row }">{{ row.distanceKm }}km</template></el-table-column>
          <el-table-column label="状态" width="130"><template #default="{ row }"><el-tag :type="planStatusTag[row.status as keyof typeof planStatusTag] as never">{{ planStatusLabel[row.status as keyof typeof planStatusLabel] }}</el-tag></template></el-table-column>
        </el-table>

        <h2 class="card-title" style="margin-top: 20px">配送订单（配送オーダー）</h2>
        <el-table :data="orders" stripe max-height="300">
          <el-table-column prop="orderNo" label="订单号" min-width="150" /><el-table-column prop="storeName" label="门店" width="100" />
          <el-table-column label="件/重/积" width="150"><template #default="{ row }">{{ row.cases }}件 {{ row.weightKg }}kg {{ row.volumeM3 }}m³</template></el-table-column>
          <el-table-column label="温区" width="80"><template #default="{ row }">{{ zoneShort[row.zone as TempZone] }}</template></el-table-column>
          <el-table-column label="状态" width="130"><template #default="{ row }">{{ orderStatusLabel[row.status as keyof typeof orderStatusLabel] }}</template></el-table-column>
        </el-table>
        <el-form :inline="true" style="margin-top: 14px">
          <el-form-item label="门店"><el-select v-model="orderForm.storeId" style="width: 130px"><el-option v-for="s in stores" :key="s.id" :label="s.name" :value="s.id" /></el-select></el-form-item>
          <el-form-item label="件数"><el-input-number v-model="orderForm.cases" :min="1" /></el-form-item>
          <el-form-item label="重量kg"><el-input-number v-model="orderForm.weightKg" :min="1" /></el-form-item>
          <el-form-item label="温区"><el-select v-model="orderForm.zone" style="width: 170px"><el-option v-for="(v, k) in zoneLabel" :key="k" :label="v" :value="k" /></el-select></el-form-item>
          <el-button type="primary" @click="addOrder">新建订单</el-button>
        </el-form>
      </el-card>

      <el-card v-if="selected">
        <h2 class="card-title">计划详情（計画詳細）· {{ selected.planNo }}</h2>
        <el-alert v-if="isOverloaded(selected.totalWeightKg, selected.totalVolumeM3, selected.capacityKg, selected.capacityM3)"
          type="error" :closable="false" show-icon title="超载警告（積載オーバー）" style="margin-bottom: 12px">
          总重 {{ selected.totalWeightKg }}kg / 载重 {{ selected.capacityKg }}kg，总积 {{ selected.totalVolumeM3 }}m³ / 容积 {{ selected.capacityM3 }}m³
        </el-alert>
        <div class="row">
          <span>满载率（積載率）</span>
          <el-progress style="flex: 1" :percentage="Math.min(100, Math.round(loadRate(selected.totalWeightKg, selected.totalVolumeM3, selected.capacityKg, selected.capacityM3) * 100))" />
          <span class="muted">{{ selected.totalCases }}件 · {{ selected.totalWeightKg }}kg · {{ selected.distanceKm }}km · {{ selected.departTime }} 发车</span>
        </div>
        <el-table :data="selected.stops" stripe style="margin-top: 12px">
          <el-table-column prop="seq" label="序" width="50" /><el-table-column prop="storeName" label="门店（納品先）" min-width="110" />
          <el-table-column prop="eta" label="ETA" width="80" />
          <el-table-column label="件/重" width="120"><template #default="{ row }">{{ row.cases }}件 {{ row.weightKg }}kg</template></el-table-column>
          <el-table-column label="温区" width="80"><template #default="{ row }">{{ zoneShort[row.zone as TempZone] }}</template></el-table-column>
          <el-table-column label="改序" width="110">
            <template #default="{ $index }">
              <el-button size="small" :disabled="$index === 0" @click="reorder($index, -1)">↑</el-button>
              <el-button size="small" :disabled="$index === selected.stops.length - 1" @click="reorder($index, 1)">↓</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-form label-position="top" style="margin-top: 16px">
          <el-form-item label="换车（車両変更）">
            <el-select :model-value="selected.vehicleId" style="width: 100%" @change="changeVehicle">
              <el-option v-for="v in vehicles" :key="v.id" :value="v.id" :label="`${v.plateNo} · ${v.model} · ${v.capacityKg}kg/${v.capacityM3}m³`" />
            </el-select>
          </el-form-item>
          <el-button type="success" size="large" class="big-btn" :disabled="selected.status !== 'DRAFT'" @click="publish">
            {{ selected.status === 'DRAFT' ? '发布计划（配車確定・公開）' : `已发布：${planStatusLabel[selected.status]}` }}
          </el-button>
        </el-form>
      </el-card>
    </div>
  </div>
</template>
<style scoped>.dot { display: inline-block; width: 12px; height: 12px; border-radius: 50%; vertical-align: middle; }</style>
