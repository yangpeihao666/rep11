import { describe, expect, it } from 'vitest'
import { addMinutesToClock, etaMinutes, haversineKm, polylinePoints, projectPoints, routeLengthKm } from '../logic/geo'

describe('地图坐标投影 projectPoints', () => {
  it('经度向右、纬度向上（y 翻转），且落在画布内', () => {
    const [sw, ne] = projectPoints([{ lat: 35.7, lng: 139.6 }, { lat: 35.8, lng: 139.8 }], 800, 500, 40)
    expect(ne.x).toBeGreaterThan(sw.x)
    expect(ne.y).toBeLessThan(sw.y)
    for (const p of [sw, ne]) {
      expect(p.x).toBeGreaterThanOrEqual(0); expect(p.x).toBeLessThanOrEqual(800)
      expect(p.y).toBeGreaterThanOrEqual(0); expect(p.y).toBeLessThanOrEqual(500)
    }
  })
  it('单点/同点退化为画布中心，不除零', () => {
    expect(projectPoints([{ lat: 35.7, lng: 139.7 }], 800, 500)).toEqual([{ x: 400, y: 250 }])
    expect(projectPoints([], 800, 500)).toEqual([])
  })
  it('保持长宽比：正方形经纬跨度投影后宽≈高（纬度修正后略窄）', () => {
    const pts = projectPoints(
      [{ lat: 35, lng: 139 }, { lat: 36, lng: 140 }, { lat: 35, lng: 140 }, { lat: 36, lng: 139 }], 800, 800, 0)
    const xs = pts.map(p => p.x), ys = pts.map(p => p.y)
    const w = Math.max(...xs) - Math.min(...xs), h = Math.max(...ys) - Math.min(...ys)
    expect(h).toBeCloseTo(800, 0)
    expect(w).toBeLessThan(h) // cos(35.5°)≈0.81，经度实际更短
    expect(w / h).toBeCloseTo(Math.cos(35.5 * Math.PI / 180), 2)
  })
})

describe('线路长度', () => {
  it('haversine：东京站到新宿站约 6km 量级', () => {
    const d = haversineKm({ lat: 35.681, lng: 139.767 }, { lat: 35.689, lng: 139.700 })
    expect(d).toBeGreaterThan(5.5); expect(d).toBeLessThan(6.8)
  })
  it('routeLengthKm 往返含回程，单点为 0', () => {
    const a = { lat: 35.778, lng: 139.713 }, b = { lat: 35.777, lng: 139.721 }
    expect(routeLengthKm([a])).toBe(0)
    expect(routeLengthKm([a, b], true)).toBeCloseTo(routeLengthKm([a, b], false) * 2, 0)
  })
  it('polylinePoints 格式', () => {
    expect(polylinePoints([{ x: 1.234, y: 5.678 }, { x: 10, y: 20 }])).toBe('1.2,5.7 10.0,20.0')
  })
})

describe('ETA', () => {
  it('etaMinutes 含停靠时间', () => {
    expect(etaMinutes(32, 32, 0)).toBe(60)
    expect(etaMinutes(32, 32, 2, 12)).toBe(84)
    expect(etaMinutes(0, 32, 1)).toBe(12)
  })
  it('addMinutesToClock 跨日取模', () => {
    expect(addMinutesToClock('05:30', 95)).toBe('07:05')
    expect(addMinutesToClock('23:50', 30)).toBe('00:20')
  })
})
