// 演示数据（后端未就绪时降级）：配送中心 + 8 门店 + 3 车/司机，内存可变，
// 改序/换车/发布/装车/签收等操作在演示模式下同样生效（刷新恢复）。
import type { Alarm, Center, Driver, DriverTask, LoadingList, LoginResult, Order, Plan, ReportSummary, RouteTemplate, Store, Vehicle } from '../types'
import { reverseLoadingOrder } from '../logic/loading'
import { routeLengthKm } from '../logic/geo'

export const today = () => new Date().toISOString().slice(0, 10)

export const centers: Center[] = [
  { id: 1, code: 'DC01', name: '赤羽配送中心（配送センター）', address: '東京都北区赤羽台 2-1-1', lat: 35.778, lng: 139.713 },
]

export const stores: Store[] = [
  { id: 1, code: 'S001', name: '赤羽店', address: '北区赤羽 1-2-3', lat: 35.777, lng: 139.721, windowStart: '06:00', windowEnd: '08:00', contact: '佐藤' },
  { id: 2, code: 'S002', name: '王子店', address: '北区王子 1-4-5', lat: 35.753, lng: 139.737, windowStart: '06:30', windowEnd: '08:30', contact: '鈴木' },
  { id: 3, code: 'S003', name: '池袋店', address: '豊島区東池袋 2-6-7', lat: 35.729, lng: 139.716, windowStart: '07:00', windowEnd: '09:00', contact: '高橋' },
  { id: 4, code: 'S004', name: '板桥店', address: '板橋区板橋 3-8-9', lat: 35.751, lng: 139.692, windowStart: '06:00', windowEnd: '08:00', contact: '田中' },
  { id: 5, code: 'S005', name: '练马店', address: '練馬区練馬 1-10-11', lat: 35.738, lng: 139.654, windowStart: '07:30', windowEnd: '09:30', contact: '伊藤' },
  { id: 6, code: 'S006', name: '巣鴨店', address: '豊島区巣鴨 3-12-13', lat: 35.733, lng: 139.739, windowStart: '07:00', windowEnd: '09:00', contact: '渡辺' },
  { id: 7, code: 'S007', name: '十条店', address: '北区上十条 2-14-15', lat: 35.762, lng: 139.722, windowStart: '06:00', windowEnd: '07:30', contact: '山本' },
  { id: 8, code: 'S008', name: '大山店', address: '板橋区大山町 4-16-17', lat: 35.747, lng: 139.703, windowStart: '08:00', windowEnd: '10:00', contact: '中村' },
]

export const vehicles: Vehicle[] = [
  { id: 1, plateNo: '品川 100 あ 12-34', model: '2t 冷蔵冷凍车', capacityKg: 2000, capacityM3: 9.5, zones: ['AMBIENT', 'CHILLED', 'FROZEN'], status: 'EN_ROUTE', color: '#0e6e5c' },
  { id: 2, plateNo: '練馬 100 い 56-78', model: '2t 冷蔵车', capacityKg: 2000, capacityM3: 9.0, zones: ['AMBIENT', 'CHILLED'], status: 'LOADING', color: '#2563eb' },
  { id: 3, plateNo: '板橋 100 う 90-12', model: '4t 冷蔵冷凍车', capacityKg: 4000, capacityM3: 18.0, zones: ['AMBIENT', 'CHILLED', 'FROZEN'], status: 'IDLE', color: '#d97706' },
  { id: 4, plateNo: '足立 100 え 34-56', model: '2t 冷蔵车（整備中）', capacityKg: 2000, capacityM3: 9.0, zones: ['AMBIENT', 'CHILLED'], status: 'MAINTENANCE', color: '#9333ea' },
]

export const drivers: Driver[] = [
  { id: 1, code: 'D001', name: '山田健', phone: '090-1111-2222', license: '中型', vehicleId: 1 },
  { id: 2, code: 'D002', name: '李强', phone: '090-3333-4444', license: '中型', vehicleId: 2 },
  { id: 3, code: 'D003', name: '佐佐木翔', phone: '090-5555-6666', license: '大型', vehicleId: 3 },
]

export const routeTemplates: RouteTemplate[] = [
  { id: 1, code: 'RT-A', name: 'A线（北区·豊島）', storeIds: [1, 7, 2, 6], departTime: '05:30', vehicleType: '2t 冷蔵冷凍' },
  { id: 2, code: 'RT-B', name: 'B线（板橋·練馬）', storeIds: [4, 8, 5], departTime: '05:45', vehicleType: '2t 冷蔵' },
  { id: 3, code: 'RT-C', name: 'C线（池袋直送）', storeIds: [3], departTime: '06:00', vehicleType: '4t 冷蔵冷凍' },
]

const storeById = (id: number) => stores.find(s => s.id === id)!

function makePlan(id: number, vehicle: Vehicle, driver: Driver, storeIds: number[], status: Plan['status'], departTime: string): Plan {
  const zones = ['CHILLED', 'FROZEN', 'AMBIENT'] as const
  const stops = storeIds.map((sid, i) => {
    const s = storeById(sid)
    return {
      seq: i + 1, storeId: sid, storeName: s.name, lat: s.lat, lng: s.lng,
      eta: `${String(6 + Math.floor((i * 35 + 40) / 60)).padStart(2, '0')}:${String((i * 35 + 40) % 60).padStart(2, '0')}`,
      cases: 42 - i * 6, weightKg: 520 - i * 70, volumeM3: Math.round((2.6 - i * 0.35) * 10) / 10,
      zone: zones[i % 3], status: (status === 'DEPARTED' && i === 0 ? 'SIGNED' : 'PENDING') as 'PENDING' | 'SIGNED',
    }
  })
  const total = (k: 'cases' | 'weightKg' | 'volumeM3') => Math.round(stops.reduce((a, s) => a + s[k], 0) * 10) / 10
  return {
    id, planNo: `PLN-${today().replace(/-/g, '')}-${String(id).padStart(2, '0')}`, date: today(), centerId: 1,
    vehicleId: vehicle.id, plateNo: vehicle.plateNo, driverId: driver.id, driverName: driver.name, color: vehicle.color,
    status, stops, totalCases: total('cases'), totalWeightKg: total('weightKg'), totalVolumeM3: total('volumeM3'),
    capacityKg: vehicle.capacityKg, capacityM3: vehicle.capacityM3,
    distanceKm: routeLengthKm([centers[0], ...stops]), departTime,
  }
}

export const plans: Plan[] = [
  makePlan(1, vehicles[0], drivers[0], [1, 7, 2], 'DEPARTED', '05:30'),
  makePlan(2, vehicles[1], drivers[1], [4, 8, 5], 'LOADING', '05:45'),
  makePlan(3, vehicles[2], drivers[2], [6, 3], 'DRAFT', '06:00'),
]

export const orders: Order[] = stores.map((s, i) => ({
  id: i + 1, orderNo: `ORD-${today().replace(/-/g, '')}-${String(i + 1).padStart(3, '0')}`,
  storeId: s.id, storeName: s.name, date: today(), cases: 30 + i * 4, weightKg: 380 + i * 45,
  volumeM3: Math.round((1.9 + i * 0.22) * 10) / 10,
  zone: (['CHILLED', 'FROZEN', 'AMBIENT'] as const)[i % 3],
  status: i < 6 ? 'PLANNED' : 'PENDING',
}))

export const alarms: Alarm[] = [
  { id: 1, type: 'TEMP', level: 'CRITICAL', message: '冷蔵区 7.8℃ 超温（上限 5℃）', time: '07:12', plateNo: vehicles[0].plateNo, storeName: '十条店' },
  { id: 2, type: 'DELAY', level: 'WARN', message: '王子店 ETA 晚于时间窗 15 分钟', time: '07:20', plateNo: vehicles[0].plateNo, storeName: '王子店' },
  { id: 3, type: 'EXCEPTION', level: 'WARN', message: '大山店 卸货口被占用，等待中', time: '07:26', plateNo: vehicles[1].plateNo, storeName: '大山店' },
]

export const tasks: DriverTask[] = plans[0].stops.map((s, i) => ({
  id: i + 1, planId: 1, planNo: plans[0].planNo, seq: s.seq, storeId: s.storeId, storeName: s.storeName,
  address: storeById(s.storeId).address, eta: s.eta, etaMinutes: [0, 28, 63][i] ?? 90,
  cases: s.cases, weightKg: s.weightKg, zone: s.zone,
  status: i === 0 ? 'SIGNED' : 'PENDING',
  ...(i === 0 ? { signer: '佐藤', actualCases: s.cases, damagedCases: 0, rejectedCases: 0 } : {}),
}))

const loadingState = new Map<number, LoadingList>()
export function mockLoadingList(planId: number): LoadingList {
  if (!loadingState.has(planId)) {
    const p = plans.find(x => x.id === planId) ?? plans[0]
    loadingState.set(planId, {
      planId: p.id, planNo: p.planNo, items: reverseLoadingOrder(p.stops),
      totalWeightKg: p.totalWeightKg, totalVolumeM3: p.totalVolumeM3,
      capacityKg: p.capacityKg, capacityM3: p.capacityM3, confirmed: false,
    })
  }
  return loadingState.get(planId)!
}

export function mockLogin(username: string): LoginResult {
  if (username.startsWith('driver')) return { token: 'demo-driver-token', username, displayName: '山田健（司机）', role: 'DRIVER', driverId: 1 }
  return { token: 'demo-dispatcher-token', username, displayName: '调度员（配車担当）', role: 'DISPATCHER' }
}

export function mockReport(): ReportSummary {
  const costs = plans.map((p, i) => {
    const fuel = Math.round(p.distanceKm * 42), toll = [0, 860, 1320][i], labor = 9800 + i * 1400
    const total = fuel + toll + labor
    return {
      planId: p.id, planNo: p.planNo, plateNo: p.plateNo, distanceKm: p.distanceKm,
      fuelCost: fuel, tollCost: toll, laborCost: labor, totalCost: total,
      storeCount: p.stops.length, costPerStore: Math.round(total / p.stops.length), closed: p.status === 'CLOSED',
    }
  })
  return {
    date: today(), onTimeRate: 0.94, damageRate: 0.003, loadRate: 0.82, vehicleUtilization: 0.75,
    totalPlans: plans.length, totalStores: 8, totalCases: orders.reduce((a, o) => a + o.cases, 0),
    totalCost: costs.reduce((a, c) => a + c.totalCost, 0),
    trend: ['周一', '周二', '周三', '周四', '周五', '周六', '今日'].map((label, i) => ({
      label, onTimeRate: [0.91, 0.93, 0.9, 0.95, 0.94, 0.92, 0.94][i], loadRate: [0.78, 0.8, 0.76, 0.84, 0.82, 0.79, 0.82][i],
    })),
    costs,
  }
}
