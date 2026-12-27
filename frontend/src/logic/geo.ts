// 纯逻辑：地图坐标投影与线路长度（SVG 自绘地图，不依赖地图 API）

export interface LatLng { lat: number; lng: number }
export interface XY { x: number; y: number }

/**
 * 等距圆柱投影的简化版：lng -> x，lat -> y（翻转），
 * 按包围盒等比缩放进 width×height（留 padding），保持长宽比并居中。
 * 单点 / 退化包围盒时返回画布中心，避免除零。
 */
export function projectPoints(points: LatLng[], width: number, height: number, padding = 36): XY[] {
  if (points.length === 0) return []
  const lats = points.map(p => p.lat)
  const lngs = points.map(p => p.lng)
  const minLat = Math.min(...lats), maxLat = Math.max(...lats)
  const minLng = Math.min(...lngs), maxLng = Math.max(...lngs)
  const spanLat = maxLat - minLat
  const spanLng = maxLng - minLng
  const innerW = Math.max(width - padding * 2, 1)
  const innerH = Math.max(height - padding * 2, 1)
  if (spanLat === 0 && spanLng === 0) return points.map(() => ({ x: width / 2, y: height / 2 }))
  // 纬度方向乘 cos(平均纬度) 修正经度实际距离，避免地图横向拉伸
  const cosLat = Math.cos(((minLat + maxLat) / 2) * Math.PI / 180)
  const scale = Math.min(
    spanLng > 0 ? innerW / (spanLng * cosLat) : Infinity,
    spanLat > 0 ? innerH / spanLat : Infinity,
  )
  const drawnW = spanLng * cosLat * scale
  const drawnH = spanLat * scale
  const offsetX = (width - drawnW) / 2
  const offsetY = (height - drawnH) / 2
  return points.map(p => ({
    x: offsetX + (p.lng - minLng) * cosLat * scale,
    y: offsetY + (maxLat - p.lat) * scale,
  }))
}

/** 两点大圆距离（km，Haversine） */
export function haversineKm(a: LatLng, b: LatLng): number {
  const R = 6371
  const dLat = (b.lat - a.lat) * Math.PI / 180
  const dLng = (b.lng - a.lng) * Math.PI / 180
  const s = Math.sin(dLat / 2) ** 2 +
    Math.cos(a.lat * Math.PI / 180) * Math.cos(b.lat * Math.PI / 180) * Math.sin(dLng / 2) ** 2
  return 2 * R * Math.asin(Math.min(1, Math.sqrt(s)))
}

/** 线路总长：依次连点；roundTrip=true 时末点再回首点（配送中心往返） */
export function routeLengthKm(points: LatLng[], roundTrip = true): number {
  if (points.length < 2) return 0
  let total = 0
  for (let i = 1; i < points.length; i++) total += haversineKm(points[i - 1], points[i])
  if (roundTrip) total += haversineKm(points[points.length - 1], points[0])
  return Math.round(total * 10) / 10
}

/** SVG polyline 的 points 属性串 */
export function polylinePoints(coords: XY[]): string {
  return coords.map(c => `${c.x.toFixed(1)},${c.y.toFixed(1)}`).join(' ')
}

/** 按平均速度估 ETA（分钟，含每站停靠卸货时间） */
export function etaMinutes(distanceKm: number, avgSpeedKmh = 32, stopsBefore = 0, dwellMinutes = 12): number {
  if (distanceKm <= 0) return stopsBefore * dwellMinutes
  return Math.round(distanceKm / avgSpeedKmh * 60) + stopsBefore * dwellMinutes
}

/** 出发时刻 + 分钟 -> HH:mm（跨日取模） */
export function addMinutesToClock(clock: string, minutes: number): string {
  const [h, m] = clock.split(':').map(Number)
  const total = ((h * 60 + m + minutes) % 1440 + 1440) % 1440
  return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`
}
