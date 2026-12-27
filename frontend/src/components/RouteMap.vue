<script setup lang="ts">
// SVG 自绘地图：配送中心 + 门店点位 + 各车线路折线（不同车辆不同颜色），不依赖地图 API。
import { computed } from 'vue'
import type { Center, Plan } from '../types'
import { projectPoints, polylinePoints } from '../logic/geo'

const props = withDefaults(defineProps<{ center: Center; plans: Plan[]; width?: number; height?: number }>(), { width: 760, height: 460 })

const allPoints = computed(() => [props.center, ...props.plans.flatMap(p => p.stops)])
const projected = computed(() => projectPoints(allPoints.value, props.width, props.height, 48))
const centerXY = computed(() => projected.value[0])

const lines = computed(() => {
  let idx = 1
  return props.plans.map(p => {
    const coords = [centerXY.value, ...p.stops.map(() => projected.value[idx++]), centerXY.value]
    return { plan: p, points: polylinePoints(coords), stopXY: coords.slice(1, -1) }
  })
})
</script>
<template>
  <svg :viewBox="`0 0 ${width} ${height}`" class="route-map" role="img" aria-label="配送线路图">
    <rect x="0" y="0" :width="width" :height="height" fill="#f2f7f4" />
    <!-- 经纬网格（示意） -->
    <g stroke="#dce8e1" stroke-width="1">
      <line v-for="i in 7" :key="`v${i}`" :x1="(width / 8) * i" y1="0" :x2="(width / 8) * i" :y2="height" />
      <line v-for="i in 5" :key="`h${i}`" x1="0" :y1="(height / 6) * i" :x2="width" :y2="(height / 6) * i" />
    </g>
    <g v-for="l in lines" :key="l.plan.id">
      <polyline :points="l.points" fill="none" :stroke="l.plan.color" stroke-width="3" stroke-linejoin="round" stroke-dasharray="1 0" opacity="0.85" />
      <g v-for="(xy, i) in l.stopXY" :key="i">
        <circle :cx="xy.x" :cy="xy.y" r="13" :fill="l.plan.color" stroke="#fff" stroke-width="2" />
        <text :x="xy.x" :y="xy.y + 4" text-anchor="middle" fill="#fff" font-size="12" font-weight="bold">{{ l.plan.stops[i].seq }}</text>
        <text :x="xy.x" :y="xy.y - 19" text-anchor="middle" fill="#243b33" font-size="13">{{ l.plan.stops[i].storeName }}</text>
      </g>
    </g>
    <!-- 配送中心 -->
    <g>
      <rect :x="centerXY.x - 14" :y="centerXY.y - 14" width="28" height="28" rx="5" fill="#173f35" stroke="#fff" stroke-width="2" />
      <text :x="centerXY.x" :y="centerXY.y + 5" text-anchor="middle" fill="#ffd166" font-size="14" font-weight="bold">配</text>
      <text :x="centerXY.x" :y="centerXY.y + 32" text-anchor="middle" fill="#173f35" font-size="13" font-weight="bold">{{ center.name }}</text>
    </g>
    <!-- 图例 -->
    <g font-size="13">
      <g v-for="(p, i) in plans" :key="`lg${p.id}`" :transform="`translate(14 ${18 + i * 22})`">
        <line x1="0" y1="0" x2="26" y2="0" :stroke="p.color" stroke-width="4" />
        <text x="32" y="4" fill="#243b33">{{ p.plateNo }} · {{ p.driverName }} · {{ p.distanceKm }}km</text>
      </g>
    </g>
  </svg>
</template>
<style scoped>
.route-map { width: 100%; height: auto; border: 1px solid #dce8e1; border-radius: 10px; display: block; }
</style>
