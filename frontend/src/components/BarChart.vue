<script setup lang="ts">
// SVG 手绘双系列柱状图（0~1 比率），不引入图表库。
import { computed } from 'vue'
const props = defineProps<{ labels: string[]; seriesA: number[]; seriesB: number[]; nameA: string; nameB: string }>()
const W = 720, H = 300, PAD = 44
const groupW = computed(() => (W - PAD * 2) / Math.max(props.labels.length, 1))
const barH = (v: number) => Math.max(0, Math.min(1, v)) * (H - PAD * 2)
</script>
<template>
  <svg :viewBox="`0 0 ${W} ${H}`" class="bar-chart" role="img" aria-label="趋势图">
    <g stroke="#e3e9e6">
      <line v-for="g in [0, 0.25, 0.5, 0.75, 1]" :key="g" :x1="PAD" :x2="W - PAD" :y1="H - PAD - barH(g)" :y2="H - PAD - barH(g)" />
    </g>
    <g font-size="12" fill="#667">
      <text v-for="g in [0, 0.5, 1]" :key="`t${g}`" :x="PAD - 6" :y="H - PAD - barH(g) + 4" text-anchor="end">{{ Math.round(g * 100) }}%</text>
    </g>
    <g v-for="(label, i) in labels" :key="label">
      <rect :x="PAD + i * groupW + groupW * 0.18" :y="H - PAD - barH(seriesA[i])" :width="groupW * 0.28" :height="barH(seriesA[i])" fill="#0e6e5c" rx="3" />
      <rect :x="PAD + i * groupW + groupW * 0.52" :y="H - PAD - barH(seriesB[i])" :width="groupW * 0.28" :height="barH(seriesB[i])" fill="#f0a13c" rx="3" />
      <text :x="PAD + i * groupW + groupW / 2" :y="H - PAD + 20" text-anchor="middle" font-size="13" fill="#445">{{ label }}</text>
    </g>
    <g font-size="13">
      <rect :x="W - 240" y="10" width="14" height="14" fill="#0e6e5c" rx="3" /><text :x="W - 220" y="22" fill="#334">{{ nameA }}</text>
      <rect :x="W - 120" y="10" width="14" height="14" fill="#f0a13c" rx="3" /><text :x="W - 100" y="22" fill="#334">{{ nameB }}</text>
    </g>
  </svg>
</template>
<style scoped>.bar-chart { width: 100%; height: auto; display: block; }</style>
