import { describe, expect, it } from 'vitest'
import { damageRate, isOverloaded, loadRate, moveStop, onTimeRate, reverseLoadingOrder } from '../logic/loading'
import { planStatusLabel, tempVerdict, zoneLabel } from '../logic/status'
import type { PlanStop } from '../types'

const stop = (seq: number, name: string): PlanStop => ({
  seq, storeId: seq, storeName: name, lat: 35.7, lng: 139.7, eta: '07:00',
  cases: 10, weightKg: 100, volumeM3: 0.5, zone: 'CHILLED', status: 'PENDING',
})

describe('装车配载（積載）', () => {
  it('逆序清单：后送先装', () => {
    const items = reverseLoadingOrder([stop(1, '赤羽店'), stop(2, '十条店'), stop(3, '王子店')])
    expect(items.map(i => i.storeName)).toEqual(['王子店', '十条店', '赤羽店'])
    expect(items.map(i => i.loadSeq)).toEqual([1, 2, 3])
    expect(items[0].stopSeq).toBe(3)
  })
  it('满载率取重量/体积瓶颈，超载判定', () => {
    expect(loadRate(1000, 4.5, 2000, 9)).toBeCloseTo(0.5)
    expect(loadRate(1000, 9, 2000, 9)).toBe(1)
    expect(isOverloaded(2001, 1, 2000, 9)).toBe(true)
    expect(isOverloaded(100, 9.1, 2000, 9)).toBe(true)
    expect(isOverloaded(2000, 9, 2000, 9)).toBe(false)
  })
  it('moveStop 改序并重编 seq，不改原数组', () => {
    const orig = [stop(1, 'A'), stop(2, 'B'), stop(3, 'C')]
    const moved = moveStop(orig, 2, 0)
    expect(moved.map(s => s.storeName)).toEqual(['C', 'A', 'B'])
    expect(moved.map(s => s.seq)).toEqual([1, 2, 3])
    expect(orig.map(s => s.storeName)).toEqual(['A', 'B', 'C'])
    expect(moveStop(orig, 9, 0).map(s => s.storeName)).toEqual(['A', 'B', 'C'])
  })
  it('准时率/破损率', () => {
    expect(onTimeRate([{ eta: '08:00', actual: '07:50' }, { eta: '08:00', actual: '08:20' }])).toBe(0.5)
    expect(onTimeRate([])).toBe(1)
    expect(damageRate(3, 1000)).toBeCloseTo(0.003)
    expect(damageRate(1, 0)).toBe(0)
  })
})

describe('状态文案与温度判定', () => {
  it('文案附日语术语', () => {
    expect(zoneLabel.CHILLED).toContain('冷蔵')
    expect(zoneLabel.FROZEN).toContain('冷凍')
    expect(planStatusLabel.DEPARTED).toContain('出発')
  })
  it('冷蔵 0〜5℃ 正常、5〜7 临界、>7 超温', () => {
    expect(tempVerdict('CHILLED', 3)).toBe('OK')
    expect(tempVerdict('CHILLED', 6)).toBe('WARN')
    expect(tempVerdict('CHILLED', 7.8)).toBe('ALARM')
    expect(tempVerdict('CHILLED', -1)).toBe('ALARM')
  })
  it('冷凍 ≤-18 正常、-16 临界、-10 超温；常温 ≤25 正常', () => {
    expect(tempVerdict('FROZEN', -20)).toBe('OK')
    expect(tempVerdict('FROZEN', -16)).toBe('WARN')
    expect(tempVerdict('FROZEN', -10)).toBe('ALARM')
    expect(tempVerdict('AMBIENT', 24)).toBe('OK')
    expect(tempVerdict('AMBIENT', 31)).toBe('ALARM')
  })
})
