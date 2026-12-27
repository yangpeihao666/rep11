<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { depart, getLoadingList, getPlans, loadConfirm } from '../api/tms'
import type { LoadingList, Plan, TempZone } from '../types'
import { isOverloaded, loadRate } from '../logic/loading'
import { zoneColor, zoneLabel, zoneShort } from '../logic/status'

const plans = ref<Plan[]>([]); const planId = ref<number | null>(null)
const list = ref<LoadingList | null>(null); const sealNo = ref(''); const loading = ref(true); const departed = ref(false)

const zones = computed(() => (['FROZEN', 'CHILLED', 'AMBIENT'] as TempZone[])
  .map(z => ({ zone: z, items: list.value?.items.filter(i => i.zone === z) ?? [] }))
  .filter(g => g.items.length))
const overloaded = computed(() => !!list.value && isOverloaded(list.value.totalWeightKg, list.value.totalVolumeM3, list.value.capacityKg, list.value.capacityM3))
const allLoaded = computed(() => !!list.value?.items.length && list.value.items.every(i => i.loaded))

async function loadList(id: number) { list.value = await getLoadingList(id); departed.value = false }
onMounted(async () => {
  try {
    plans.value = await getPlans()
    if (plans.value.length) { planId.value = plans.value[0].id; await loadList(planId.value) }
  } finally { loading.value = false }
})
async function confirm() {
  if (!planId.value) return
  list.value = await loadConfirm(planId.value)
  ElMessage.success('装车已确认（積込確認済）')
}
async function doDepart() {
  if (!planId.value) return
  if (!sealNo.value.trim()) { ElMessage.warning('请填写封签号（封印番号）'); return }
  const p = await depart(planId.value, sealNo.value.trim())
  departed.value = true
  ElMessage.success(`已发车（出発）· ${p.plateNo} · 封签 ${p.sealNo}`)
}
</script>
<template>
  <div class="page" v-loading="loading">
    <el-card>
      <div class="row">
        <strong>选择计划（計画選択）</strong>
        <el-select v-model="planId" style="width: 340px" @change="loadList">
          <el-option v-for="p in plans" :key="p.id" :value="p.id" :label="`${p.planNo} · ${p.plateNo} · ${p.driverName}`" />
        </el-select>
        <span class="muted">逆序装车：后送先装、先送靠门（後入れ先出し）</span>
      </div>
      <template v-if="list">
        <el-alert v-if="overloaded" type="error" show-icon :closable="false" style="margin-top: 14px"
          title="超载提示（積載オーバー）" :description="`总重 ${list.totalWeightKg}kg / 载重 ${list.capacityKg}kg，总积 ${list.totalVolumeM3}m³ / 容积 ${list.capacityM3}m³，请拆分计划或换大车`" />
        <div class="row" style="margin-top: 14px">
          <span>满载率（積載率）</span>
          <el-progress style="flex: 1" :percentage="Math.min(100, Math.round(loadRate(list.totalWeightKg, list.totalVolumeM3, list.capacityKg, list.capacityM3) * 100))"
            :status="overloaded ? 'exception' : undefined" />
          <span class="muted">{{ list.totalWeightKg }}kg / {{ list.capacityKg }}kg · {{ list.totalVolumeM3 }}m³ / {{ list.capacityM3 }}m³</span>
        </div>
      </template>
    </el-card>

    <div class="grid grid-2" v-if="list">
      <el-card>
        <h2 class="card-title">逆序装车清单（積込リスト）</h2>
        <el-table :data="list.items" stripe>
          <el-table-column prop="loadSeq" label="装序" width="70" />
          <el-table-column label="门店（配送順）" min-width="140"><template #default="{ row }">{{ row.storeName }} <span class="muted">第{{ row.stopSeq }}站</span></template></el-table-column>
          <el-table-column label="温区" width="90"><template #default="{ row }"><el-tag :color="zoneColor[row.zone as TempZone]" effect="dark" style="border: none">{{ zoneShort[row.zone as TempZone] }}</el-tag></template></el-table-column>
          <el-table-column label="件/重/积" width="160"><template #default="{ row }">{{ row.cases }}件 {{ row.weightKg }}kg {{ row.volumeM3 }}m³</template></el-table-column>
          <el-table-column label="已装" width="80"><template #default="{ row }"><el-checkbox v-model="row.loaded" size="large" /></template></el-table-column>
        </el-table>
        <el-button type="primary" size="large" class="big-btn" style="margin-top: 14px" :disabled="!allLoaded" @click="confirm">
          {{ list.confirmed ? '装车已确认（積込確認済）' : allLoaded ? '装车确认（積込確認）' : '全部勾选后可确认装车' }}
        </el-button>
      </el-card>

      <el-card>
        <h2 class="card-title">温区分区（温度帯ゾーン）</h2>
        <div v-for="g in zones" :key="g.zone" class="zone-box" :style="{ borderColor: zoneColor[g.zone] }">
          <strong :style="{ color: zoneColor[g.zone] }">{{ zoneLabel[g.zone] }}</strong>
          <span class="muted"> · {{ g.items.reduce((a, i) => a + i.cases, 0) }}件 / {{ g.items.reduce((a, i) => a + i.weightKg, 0) }}kg</span>
          <div class="row" style="margin-top: 8px">
            <el-tag v-for="i in g.items" :key="i.loadSeq">{{ i.loadSeq }}. {{ i.storeName }} {{ i.cases }}件</el-tag>
          </div>
        </div>
        <h2 class="card-title" style="margin-top: 20px">发车封签（出発・封印）</h2>
        <el-form label-position="top">
          <el-form-item label="封签号（封印番号）"><el-input v-model="sealNo" size="large" placeholder="如 SEAL-20261227-01" /></el-form-item>
          <el-button type="success" size="large" class="big-btn" :disabled="!list.confirmed || departed" @click="doDepart">
            {{ departed ? '已发车（出発済）' : list.confirmed ? '发车（出発）' : '先完成装车确认' }}
          </el-button>
        </el-form>
      </el-card>
    </div>
  </div>
</template>
<style scoped>
.zone-box { border: 2px solid; border-radius: 10px; padding: 12px 14px; margin-bottom: 12px; background: #fbfdfc; }
</style>
