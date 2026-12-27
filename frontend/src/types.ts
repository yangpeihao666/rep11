// 物流配送 TMS 前端类型（配送・積載・冷蔵冷凍・納品）
// API 统一信封 {code,msg,data}，见 src/api/client.ts。

export interface ApiResult<T> { code: number; msg: string; data: T }

export type Role = 'DISPATCHER' | 'DRIVER' | 'ADMIN'
export interface LoginResult { token: string; username: string; displayName: string; role: Role; driverId?: number }

export type TempZone = 'AMBIENT' | 'CHILLED' | 'FROZEN' // 常温 / 冷蔵 / 冷凍

export interface Center { id: number; code: string; name: string; address: string; lat: number; lng: number }
export interface Store { id: number; code: string; name: string; address: string; lat: number; lng: number; windowStart: string; windowEnd: string; contact: string }
export type VehicleStatus = 'IDLE' | 'LOADING' | 'EN_ROUTE' | 'RETURNING' | 'MAINTENANCE'
export interface Vehicle { id: number; plateNo: string; model: string; capacityKg: number; capacityM3: number; zones: TempZone[]; status: VehicleStatus; color: string }
export interface Driver { id: number; code: string; name: string; phone: string; license: string; vehicleId?: number }
export interface RouteTemplate { id: number; code: string; name: string; storeIds: number[]; departTime: string; vehicleType: string }

export type OrderStatus = 'PENDING' | 'READY_TO_LOAD' | 'PLANNED' | 'DELIVERING' | 'DELIVERED' | 'EXCEPTION'
export interface Order {
  id: number; orderNo: string; storeId: number; storeName: string; date: string
  cases: number; weightKg: number; volumeM3: number; zone: TempZone; status: OrderStatus
}

export type PlanStatus = 'DRAFT' | 'PUBLISHED' | 'LOADING' | 'DEPARTED' | 'COMPLETED' | 'CLOSED'
export interface PlanStop {
  seq: number; storeId: number; storeName: string; lat: number; lng: number
  eta: string; cases: number; weightKg: number; volumeM3: number; zone: TempZone
  status: 'PENDING' | 'ARRIVED' | 'SIGNED' | 'EXCEPTION'
}
export interface Plan {
  id: number; planNo: string; date: string; centerId: number
  vehicleId: number; plateNo: string; driverId: number; driverName: string; color: string
  status: PlanStatus; stops: PlanStop[]; totalCases: number; totalWeightKg: number; totalVolumeM3: number
  capacityKg: number; capacityM3: number; distanceKm: number; departTime: string; sealNo?: string
}

export interface LoadingItem {
  loadSeq: number; storeName: string; stopSeq: number; zone: TempZone
  cases: number; weightKg: number; volumeM3: number; loaded: boolean
}
export interface LoadingList { planId: number; planNo: string; items: LoadingItem[]; totalWeightKg: number; totalVolumeM3: number; capacityKg: number; capacityM3: number; confirmed: boolean }

export interface DriverTask {
  id: number; planId: number; planNo: string; seq: number; storeId: number; storeName: string; address: string
  eta: string; etaMinutes: number; cases: number; weightKg: number; zone: TempZone
  status: 'PENDING' | 'ARRIVED' | 'SIGNED' | 'EXCEPTION'
  signer?: string; actualCases?: number; damagedCases?: number; rejectedCases?: number
}

export interface Alarm { id: number; type: 'TEMP' | 'EXCEPTION' | 'DELAY'; level: 'WARN' | 'CRITICAL'; message: string; time: string; plateNo?: string; storeName?: string }

export interface CostLine { planId: number; planNo: string; plateNo: string; distanceKm: number; fuelCost: number; tollCost: number; laborCost: number; totalCost: number; storeCount: number; costPerStore: number; closed: boolean }
export interface ReportSummary {
  date: string; onTimeRate: number; damageRate: number; loadRate: number; vehicleUtilization: number
  totalPlans: number; totalStores: number; totalCases: number; totalCost: number
  trend: { label: string; onTimeRate: number; loadRate: number }[]
  costs: CostLine[]
}
