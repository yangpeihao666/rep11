<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getCenters, getDrivers, getRouteTemplates, getStores, getVehicles } from '../api/tms'
import type { Center, Driver, RouteTemplate, Store, Vehicle } from '../types'
import { vehicleStatusLabel, zoneShort } from '../logic/status'

const centers = ref<Center[]>([]); const stores = ref<Store[]>([]); const vehicles = ref<Vehicle[]>([])
const drivers = ref<Driver[]>([]); const templates = ref<RouteTemplate[]>([]); const tab = ref('stores'); const loading = ref(true)
const storeName = (id: number) => stores.value.find(s => s.id === id)?.name ?? `#${id}`

onMounted(async () => {
  try {
    ;[centers.value, stores.value, vehicles.value, drivers.value, templates.value] =
      await Promise.all([getCenters(), getStores(), getVehicles(), getDrivers(), getRouteTemplates()])
  } finally { loading.value = false }
})
</script>
<template>
  <div class="page" v-loading="loading">
    <el-card v-for="c in centers" :key="c.id">
      <strong>🏭 {{ c.name }}</strong> <span class="muted">{{ c.code }} · {{ c.address }} · ({{ c.lat }}, {{ c.lng }})</span>
    </el-card>
    <el-card>
      <el-tabs v-model="tab">
        <el-tab-pane label="门店配送点（店舗・納品先）" name="stores">
          <el-table :data="stores" stripe>
            <el-table-column prop="code" label="编码" width="90" /><el-table-column prop="name" label="门店" width="120" />
            <el-table-column prop="address" label="地址（住所）" min-width="180" />
            <el-table-column label="纳品时间窗（納品時間帯）" width="170"><template #default="{ row }">{{ row.windowStart }}–{{ row.windowEnd }}</template></el-table-column>
            <el-table-column prop="contact" label="联系人" width="100" />
            <el-table-column label="坐标" width="180"><template #default="{ row }">{{ row.lat }}, {{ row.lng }}</template></el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="车辆（車両）" name="vehicles">
          <el-table :data="vehicles" stripe>
            <el-table-column prop="plateNo" label="车牌（ナンバー）" min-width="170" /><el-table-column prop="model" label="车型" min-width="160" />
            <el-table-column label="载重/容积（積載）" width="180"><template #default="{ row }">{{ row.capacityKg }}kg / {{ row.capacityM3 }}m³</template></el-table-column>
            <el-table-column label="温区（温度帯）" width="180"><template #default="{ row }"><el-tag v-for="z in row.zones" :key="z" size="small" style="margin-right: 4px">{{ zoneShort[z as keyof typeof zoneShort] }}</el-tag></template></el-table-column>
            <el-table-column label="状态" width="150"><template #default="{ row }">{{ vehicleStatusLabel[row.status as keyof typeof vehicleStatusLabel] }}</template></el-table-column>
            <el-table-column label="线路色" width="90"><template #default="{ row }"><span class="dot" :style="{ background: row.color }" /></template></el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="司机（ドライバー）" name="drivers">
          <el-table :data="drivers" stripe>
            <el-table-column prop="code" label="编码" width="90" /><el-table-column prop="name" label="姓名" width="130" />
            <el-table-column prop="phone" label="电话" width="160" /><el-table-column prop="license" label="驾照（免許）" width="120" />
            <el-table-column label="绑定车辆" min-width="170"><template #default="{ row }">{{ vehicles.find(v => v.id === row.vehicleId)?.plateNo ?? '-' }}</template></el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="线路模板（ルートテンプレート）" name="templates">
          <el-table :data="templates" stripe>
            <el-table-column prop="code" label="编码" width="90" /><el-table-column prop="name" label="名称" min-width="180" />
            <el-table-column label="停靠顺序（巡回順）" min-width="260"><template #default="{ row }">{{ row.storeIds.map(storeName).join(' → ') }}</template></el-table-column>
            <el-table-column prop="departTime" label="发车（出発）" width="110" /><el-table-column prop="vehicleType" label="车型" width="150" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>
<style scoped>.dot { display: inline-block; width: 18px; height: 18px; border-radius: 50%; vertical-align: middle; }</style>
