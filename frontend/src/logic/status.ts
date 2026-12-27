// 纯逻辑：状态/温区文案（中文附日语术语）与温度判定
import type { PlanStatus, TempZone, VehicleStatus, OrderStatus } from '../types'

export const zoneLabel: Record<TempZone, string> = {
  AMBIENT: '常温（常温）',
  CHILLED: '冷藏（冷蔵 0〜5℃）',
  FROZEN: '冷冻（冷凍 -18℃以下）',
}
export const zoneShort: Record<TempZone, string> = { AMBIENT: '常温', CHILLED: '冷蔵', FROZEN: '冷凍' }
export const zoneColor: Record<TempZone, string> = { AMBIENT: '#e6a23c', CHILLED: '#409eff', FROZEN: '#7b61c9' }

export const planStatusLabel: Record<PlanStatus, string> = {
  DRAFT: '草稿（下書き）', PUBLISHED: '已发布（配車確定）', LOADING: '装车中（積込中）',
  DEPARTED: '已发车（出発済）', COMPLETED: '已完成（納品完了）', CLOSED: '已结账（締め済）',
}
export const planStatusTag: Record<PlanStatus, string> = {
  DRAFT: 'info', PUBLISHED: 'primary', LOADING: 'warning', DEPARTED: '', COMPLETED: 'success', CLOSED: 'info',
}
export const vehicleStatusLabel: Record<VehicleStatus, string> = {
  IDLE: '待命（待機）', LOADING: '装车中（積込中）', EN_ROUTE: '配送中（配送中）',
  RETURNING: '返程（帰庫中）', MAINTENANCE: '维修（整備中）',
}
export const orderStatusLabel: Record<OrderStatus, string> = {
  PENDING: '待排计划（未配車）', READY_TO_LOAD: '待装车（積込待ち）', PLANNED: '已排计划（配車済）', DELIVERING: '配送中',
  DELIVERED: '已签收（納品済）', EXCEPTION: '异常（異常）',
}
export const taskStatusLabel: Record<string, string> = {
  PENDING: '待配送（未着）', ARRIVED: '已到店（到着）', SIGNED: '已签收（納品済）', EXCEPTION: '异常（異常）',
}

export type TempVerdict = 'OK' | 'WARN' | 'ALARM'
/** 温度判定：冷蔵 0〜5℃、冷凍 ≤-18℃、常温 ≤25℃；临界带 WARN，越界 ALARM（超温报警） */
export function tempVerdict(zone: TempZone, tempC: number): TempVerdict {
  if (zone === 'CHILLED') {
    if (tempC >= 0 && tempC <= 5) return 'OK'
    if (tempC > 5 && tempC <= 7) return 'WARN'
    return 'ALARM'
  }
  if (zone === 'FROZEN') {
    if (tempC <= -18) return 'OK'
    if (tempC <= -15) return 'WARN'
    return 'ALARM'
  }
  if (tempC <= 25) return 'OK'
  if (tempC <= 30) return 'WARN'
  return 'ALARM'
}
export const tempVerdictLabel: Record<TempVerdict, string> = { OK: '正常', WARN: '临界（注意）', ALARM: '超温报警（温度異常）' }

export function pct(rate: number): string { return `${(rate * 100).toFixed(1)}%` }
