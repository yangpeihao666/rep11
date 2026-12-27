<script setup lang="ts">
// 司机 H5（ドライバー）：移动优先大按钮——任务/到店打卡/POD签收/温度上报/异常上报/ETA
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { arriveTask, getDriverTasks, reportException, reportTemperature, signTask } from '../api/tms'
import type { DriverTask, TempZone } from '../types'
import { taskStatusLabel, tempVerdict, tempVerdictLabel, zoneColor, zoneLabel, zoneShort } from '../logic/status'

const tasks = ref<DriverTask[]>([]); const loading = ref(true)
const openId = ref<number | null>(null)
const signForm = ref({ actualCases: 0, damagedCases: 0, rejectedCases: 0, signer: '' })
const tempForm = ref({ zone: 'CHILLED' as TempZone, tempC: 3.5 })
const excForm = ref({ type: 'DELAY', description: '' })
const doneCount = computed(() => tasks.value.filter(t => t.status === 'SIGNED').length)
const verdict = computed(() => tempVerdict(tempForm.value.zone, tempForm.value.tempC))

onMounted(async () => { try { tasks.value = await getDriverTasks() } finally { loading.value = false } })

function toggle(t: DriverTask) {
  openId.value = openId.value === t.id ? null : t.id
  signForm.value = { actualCases: t.cases, damagedCases: 0, rejectedCases: 0, signer: '' }
  tempForm.value.zone = t.zone
}
async function arrive(t: DriverTask) {
  Object.assign(t, await arriveTask(t.id))
  ElMessage.success(`${t.storeName} 已到店打卡（到着）`)
}
async function sign(t: DriverTask) {
  if (!signForm.value.signer.trim()) { ElMessage.warning('请填写签收人（受領者）'); return }
  Object.assign(t, await signTask(t.id, { ...signForm.value, signer: signForm.value.signer.trim() }))
  ElMessage.success(`${t.storeName} 签收完成 POD（納品完了）`)
  openId.value = null
}
async function submitTemp(t: DriverTask) {
  await reportTemperature(t.id, tempForm.value)
  if (verdict.value === 'ALARM') ElMessage.error(`⚠️ 超温报警已上报调度（温度異常）${tempForm.value.tempC}℃`)
  else ElMessage.success(`温度已上报：${tempForm.value.tempC}℃（${tempVerdictLabel[verdict.value]}）`)
}
async function submitExc(t: DriverTask) {
  if (!excForm.value.description.trim()) { ElMessage.warning('请填写异常说明'); return }
  await reportException(t.id, { ...excForm.value })
  ElMessage.success('异常已上报调度（異常報告済）')
  excForm.value.description = ''
}
</script>
<template>
  <div class="page" v-loading="loading">
    <el-card>
      <div class="row">
        <strong>今日任务（本日のタスク）</strong><span class="spacer" />
        <el-tag type="success" size="large">{{ doneCount }} / {{ tasks.length }} 已签收</el-tag>
      </div>
      <el-progress :percentage="tasks.length ? Math.round(doneCount / tasks.length * 100) : 0" style="margin-top: 10px" />
    </el-card>

    <el-card v-for="t in tasks" :key="t.id" :class="{ done: t.status === 'SIGNED' }">
      <div class="row">
        <span class="seq">{{ t.seq }}</span>
        <div>
          <div class="store">{{ t.storeName }} <el-tag :color="zoneColor[t.zone]" effect="dark" size="small" style="border: none">{{ zoneShort[t.zone] }}</el-tag></div>
          <div class="muted">{{ t.address }} · {{ t.planNo }}</div>
        </div>
        <span class="spacer" />
        <div class="eta">
          <div class="eta-time">{{ t.eta }}</div>
          <div class="muted">{{ t.status === 'SIGNED' ? '已签收' : t.etaMinutes === 0 ? '已到达' : `ETA 约 ${t.etaMinutes} 分钟` }}</div>
        </div>
      </div>
      <div class="row" style="margin-top: 10px">
        <el-tag size="large">{{ taskStatusLabel[t.status] }}</el-tag>
        <span class="muted">{{ t.cases }}件 · {{ t.weightKg }}kg</span>
        <span v-if="t.status === 'SIGNED'" class="muted">实收 {{ t.actualCases }} · 破损 {{ t.damagedCases }} · 拒收 {{ t.rejectedCases }} · 签收人 {{ t.signer }}</span>
      </div>
      <div class="grid grid-2" style="margin-top: 12px; gap: 10px">
        <el-button type="primary" size="large" class="big-btn" :disabled="t.status !== 'PENDING'" @click="arrive(t)">
          {{ t.status === 'PENDING' ? '📍 到店打卡（到着）' : '已到店' }}
        </el-button>
        <el-button size="large" class="big-btn" @click="toggle(t)">{{ openId === t.id ? '收起' : '签收 / 上报（納品・報告）' }}</el-button>
      </div>

      <div v-if="openId === t.id" class="panel">
        <h3>签收 POD（納品受領）</h3>
        <el-form label-position="top">
          <div class="grid grid-2" style="gap: 10px">
            <el-form-item label="实收件数（実納品数）"><el-input-number v-model="signForm.actualCases" :min="0" size="large" style="width: 100%" /></el-form-item>
            <el-form-item label="破损件数（破損数）"><el-input-number v-model="signForm.damagedCases" :min="0" size="large" style="width: 100%" /></el-form-item>
            <el-form-item label="拒收件数（返品数）"><el-input-number v-model="signForm.rejectedCases" :min="0" size="large" style="width: 100%" /></el-form-item>
            <el-form-item label="签收人（受領者）"><el-input v-model="signForm.signer" size="large" placeholder="门店签收人姓名" /></el-form-item>
          </div>
          <el-button type="success" size="large" class="big-btn" :disabled="t.status === 'SIGNED'" @click="sign(t)">确认签收（受領確認）</el-button>
        </el-form>

        <h3>温度上报（温度報告）</h3>
        <el-form label-position="top">
          <div class="grid grid-2" style="gap: 10px">
            <el-form-item label="温区"><el-select v-model="tempForm.zone" size="large" style="width: 100%"><el-option v-for="(v, k) in zoneLabel" :key="k" :label="v" :value="k" /></el-select></el-form-item>
            <el-form-item label="温度 ℃"><el-input-number v-model="tempForm.tempC" :step="0.5" size="large" style="width: 100%" /></el-form-item>
          </div>
          <el-alert :type="verdict === 'OK' ? 'success' : verdict === 'WARN' ? 'warning' : 'error'" :closable="false" show-icon
            :title="`${zoneShort[tempForm.zone]} ${tempForm.tempC}℃ · ${tempVerdictLabel[verdict]}`" style="margin-bottom: 10px" />
          <el-button type="warning" size="large" class="big-btn" @click="submitTemp(t)">🌡 上报温度</el-button>
        </el-form>

        <h3>异常上报（異常報告）</h3>
        <el-form label-position="top">
          <el-form-item label="异常类型">
            <el-select v-model="excForm.type" size="large" style="width: 100%">
              <el-option label="延误（遅延）" value="DELAY" /><el-option label="货物破损（破損）" value="DAMAGE" />
              <el-option label="拒收（受取拒否）" value="REJECT" /><el-option label="车辆故障（車両故障）" value="VEHICLE" />
              <el-option label="其他（その他）" value="OTHER" />
            </el-select>
          </el-form-item>
          <el-form-item label="说明"><el-input v-model="excForm.description" type="textarea" :rows="3" placeholder="如：卸货口占用，预计等待 20 分钟" /></el-form-item>
          <el-button type="danger" size="large" class="big-btn" @click="submitExc(t)">⚠️ 上报异常</el-button>
        </el-form>
      </div>
    </el-card>
    <el-empty v-if="!loading && !tasks.length" description="暂无任务（タスクなし）" />
  </div>
</template>
<style scoped>
.seq { width: 38px; height: 38px; border-radius: 50%; background: #0e6e5c; color: #fff; display: grid; place-items: center; font-size: 18px; font-weight: 700; flex: none; }
.store { font-size: 19px; font-weight: 700; }
.eta { text-align: right; }
.eta-time { font-size: 22px; font-weight: 700; color: #0e6e5c; }
.done { opacity: 0.72; }
.panel { margin-top: 14px; border-top: 1px dashed #c9d8d1; padding-top: 6px; }
.panel h3 { margin: 18px 0 10px; font-size: 16px; }
</style>
