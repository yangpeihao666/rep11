// 纯逻辑：装车配载（積載）——逆序清单、满载率、超载判定、KPI
import type { LoadingItem, PlanStop } from '../types'

/**
 * 逆序装车：后送的先装（车厢深处），先送的最后装（靠门），
 * 卸货时不用翻货。输入按配送顺序的停靠点，输出装车顺序清单。
 */
export function reverseLoadingOrder(stops: PlanStop[]): LoadingItem[] {
  return [...stops].sort((a, b) => a.seq - b.seq).reverse().map((s, i) => ({
    loadSeq: i + 1, storeName: s.storeName, stopSeq: s.seq, zone: s.zone,
    cases: s.cases, weightKg: s.weightKg, volumeM3: s.volumeM3, loaded: false,
  }))
}

/** 满载率（積載率）：重量与体积取瓶颈一侧，0..>1（>1 即超载） */
export function loadRate(weightKg: number, volumeM3: number, capacityKg: number, capacityM3: number): number {
  const byWeight = capacityKg > 0 ? weightKg / capacityKg : 0
  const byVolume = capacityM3 > 0 ? volumeM3 / capacityM3 : 0
  return Math.max(byWeight, byVolume)
}

export function isOverloaded(weightKg: number, volumeM3: number, capacityKg: number, capacityM3: number): boolean {
  return weightKg > capacityKg || volumeM3 > capacityM3
}

/** 改序：把第 from 位停靠点移到第 to 位并重编 seq（不改原数组） */
export function moveStop<T extends { seq: number }>(stops: T[], from: number, to: number): T[] {
  const arr = [...stops].sort((a, b) => a.seq - b.seq)
  if (from < 0 || from >= arr.length || to < 0 || to >= arr.length) return arr
  const [item] = arr.splice(from, 1)
  arr.splice(to, 0, item)
  return arr.map((s, i) => ({ ...s, seq: i + 1 }))
}

/** 准时率：实际到达不晚于时间窗结束的比例；无样本返回 1 */
export function onTimeRate(records: { eta: string; actual: string }[]): number {
  if (records.length === 0) return 1
  const ok = records.filter(r => r.actual <= r.eta).length
  return ok / records.length
}

/** 破损率（破損率）：破损件数 / 总件数 */
export function damageRate(damaged: number, total: number): number {
  return total > 0 ? damaged / total : 0
}
