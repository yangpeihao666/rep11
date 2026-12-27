// TMS API 契约（统一信封 {code,msg,data}，失败降级 mock 演示数据）
import { request } from './client'
import * as mock from './mock'
import type { Alarm, Center, Driver, DriverTask, LoadingList, LoginResult, Order, Plan, ReportSummary, RouteTemplate, Store, TempZone, Vehicle } from '../types'

export const login = (username: string, password: string) =>
  request<LoginResult>({ method: 'POST', url: '/api/auth/login', data: { username, password } }, () => mock.mockLogin(username))

export const getCenters = () => request<Center[]>({ url: '/api/master/centers' }, () => mock.centers)
export const getStores = () => request<Store[]>({ url: '/api/master/stores' }, () => mock.stores)
export const getVehicles = () => request<Vehicle[]>({ url: '/api/master/vehicles' }, () => mock.vehicles)
export const getDrivers = () => request<Driver[]>({ url: '/api/master/drivers' }, () => mock.drivers)
export const getRouteTemplates = () => request<RouteTemplate[]>({ url: '/api/master/route-templates' }, () => mock.routeTemplates)

export const getOrders = () => request<Order[]>({ url: '/api/orders' }, () => [...mock.orders])
export const createOrder = (data: { storeId: number; cases: number; weightKg: number; volumeM3: number; zone: TempZone }) =>
  request<Order>({ method: 'POST', url: '/api/orders', data }, () => {
    const s = mock.stores.find(x => x.id === data.storeId)!
    const o: Order = {
      id: mock.orders.length + 1, orderNo: `ORD-${mock.today().replace(/-/g, '')}-${String(mock.orders.length + 1).padStart(3, '0')}`,
      storeId: data.storeId, storeName: s.name, date: mock.today(), cases: data.cases,
      weightKg: data.weightKg, volumeM3: data.volumeM3, zone: data.zone, status: 'PENDING',
    }
    mock.orders.push(o)
    return o
  })

export const getPlans = () => request<Plan[]>({ url: '/api/plans' }, () => mock.plans)
export const generatePlans = (date: string) =>
  request<Plan[]>({ method: 'POST', url: '/api/plans/generate', data: { date } }, () => mock.plans)
export const adjustPlan = (id: number, data: { vehicleId?: number; storeOrder?: number[] }) =>
  request<Plan>({ method: 'POST', url: `/api/plans/${id}/adjust`, data }, () => {
    const p = mock.plans.find(x => x.id === id)!
    if (data.vehicleId) {
      const v = mock.vehicles.find(x => x.id === data.vehicleId)!
      p.vehicleId = v.id; p.plateNo = v.plateNo; p.color = v.color; p.capacityKg = v.capacityKg; p.capacityM3 = v.capacityM3
    }
    if (data.storeOrder) {
      p.stops = data.storeOrder.map((sid, i) => ({ ...p.stops.find(s => s.storeId === sid)!, seq: i + 1 }))
    }
    return p
  })
export const publishPlan = (id: number) =>
  request<Plan>({ method: 'POST', url: `/api/plans/${id}/publish` }, () => {
    const p = mock.plans.find(x => x.id === id)!
    if (p.status === 'DRAFT') p.status = 'PUBLISHED'
    return p
  })

export const getLoadingList = (planId: number) =>
  request<LoadingList>({ url: `/api/plans/${planId}/loading-list` }, () => mock.mockLoadingList(planId))
export const loadConfirm = (planId: number) =>
  request<LoadingList>({ method: 'POST', url: `/api/plans/${planId}/load-confirm` }, () => {
    const l = mock.mockLoadingList(planId)
    l.items.forEach(i => { i.loaded = true }); l.confirmed = true
    const p = mock.plans.find(x => x.id === planId); if (p && p.status !== 'DEPARTED') p.status = 'LOADING'
    return l
  })
export const depart = (planId: number, sealNo: string) =>
  request<Plan>({ method: 'POST', url: `/api/plans/${planId}/depart`, data: { sealNo } }, () => {
    const p = mock.plans.find(x => x.id === planId)!
    p.status = 'DEPARTED'; p.sealNo = sealNo
    const v = mock.vehicles.find(x => x.id === p.vehicleId); if (v) v.status = 'EN_ROUTE'
    return p
  })

export const getDriverTasks = () => request<DriverTask[]>({ url: '/api/driver/tasks' }, () => mock.tasks)
export const arriveTask = (id: number) =>
  request<DriverTask>({ method: 'POST', url: `/api/tasks/${id}/arrive` }, () => {
    const t = mock.tasks.find(x => x.id === id)!; t.status = 'ARRIVED'; return t
  })
export const signTask = (id: number, data: { actualCases: number; damagedCases: number; rejectedCases: number; signer: string }) =>
  request<DriverTask>({ method: 'POST', url: `/api/tasks/${id}/sign`, data }, () => {
    const t = mock.tasks.find(x => x.id === id)!
    Object.assign(t, data, { status: 'SIGNED' as const }); return t
  })
export const reportTemperature = (id: number, data: { zone: TempZone; tempC: number }) =>
  request<{ ok: boolean }>({ method: 'POST', url: `/api/tasks/${id}/temperature`, data }, () => ({ ok: true }))
export const reportException = (id: number, data: { type: string; description: string }) =>
  request<{ ok: boolean }>({ method: 'POST', url: `/api/tasks/${id}/exception`, data }, () => ({ ok: true }))

export const getReportSummary = () => request<ReportSummary>({ url: '/api/reports/summary' }, () => mock.mockReport())
export const closeCost = (planId: number) =>
  request<{ ok: boolean }>({ method: 'POST', url: `/api/costs/${planId}/close` }, () => {
    const p = mock.plans.find(x => x.id === planId); if (p) p.status = 'CLOSED'
    return { ok: true }
  })

// 看板报警暂随报表/计划接口派生；后端若提供 /api/alarms 可在此切换，失败用演示报警。
export const getAlarms = () => request<Alarm[]>({ url: '/api/alarms' }, () => mock.alarms)
