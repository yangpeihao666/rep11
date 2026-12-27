import { describe, expect, it } from 'vitest'
import { centers, mockLoadingList, mockLogin, mockReport, plans, stores, tasks } from '../api/mock'
import { reverseLoadingOrder } from '../logic/loading'

describe('演示数据完整性', () => {
  it('配送中心 1 + 门店 8，计划覆盖全部 8 店', () => {
    expect(centers).toHaveLength(1)
    expect(stores).toHaveLength(8)
    const covered = plans.flatMap(p => p.stops.map(s => s.storeId)).sort()
    expect(covered).toEqual([1, 2, 3, 4, 5, 6, 7, 8])
  })
  it('每辆车颜色不同（地图区分）', () => {
    expect(new Set(plans.map(p => p.color)).size).toBe(plans.length)
  })
  it('装车清单为计划停靠的逆序', () => {
    const list = mockLoadingList(2)
    expect(list.items.map(i => i.storeName)).toEqual(reverseLoadingOrder(plans[1].stops).map(i => i.storeName))
  })
  it('演示登录按账号分角色', () => {
    expect(mockLogin('dispatcher').role).toBe('DISPATCHER')
    expect(mockLogin('driver').role).toBe('DRIVER')
  })
  it('报表成本分摊：单店 = 总成本/门店数（取整）', () => {
    for (const c of mockReport().costs) {
      expect(c.costPerStore).toBe(Math.round(c.totalCost / c.storeCount))
      expect(c.totalCost).toBe(c.fuelCost + c.tollCost + c.laborCost)
    }
    expect(tasks.length).toBe(plans[0].stops.length)
  })
})
