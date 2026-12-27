# 物流配送 TMS 前端（配送・積載・冷蔵冷凍・納品）

Vue3 + Vite + TS + Element Plus（依赖版本对齐 `sky-hr/frontend`），调度管理端 + 司机 H5 同应用路由区分。

## 运行

```bash
npm install
npm run dev        # http://localhost:5178
npm run typecheck  # vue-tsc
npm test           # Vitest（src/logic 纯逻辑 + mock 完整性）
npm run build
```

演示账号：`dispatcher / 123456`（调度管理端）、`driver / 123456`（司机 H5）。

## 页面

- `/login` 登录（演示账号提示，一键填充）
- `/dashboard` 调度看板：当日计划、车辆状态、异常/超温报警、KPI（准时率/满载率）、线路总览
- `/master` 主数据：配送中心、门店配送点 / 车辆 / 司机 / 线路模板
- `/plans` 配送计划：订单新建、生成计划、SVG 自绘地图（配送中心 + 8 门店 + 线路折线，不同车辆不同颜色，不依赖地图 API）、计划详情改序/换车、发布
- `/loading` 装车配载：逆序清单（后送先装）、温区分区（常温/冷蔵/冷凍）、超载提示、装车确认、发车封签
- `/driver/tasks` 司机 H5（移动优先大按钮）：任务列表、ETA、到店打卡、签收 POD（实收/破损/拒收/签收人）、温度上报（超温判定）、异常上报
- `/reports` 报表：成本分摊（燃油/高速/人工、单店分摊、结账）、准时率/破损率/满载率/车辆利用率，图表 SVG 手绘

## API 契约

统一信封 `{code, msg, data}`（`src/api/client.ts` 解包，`src/api/tms.ts` 封装）：

- `POST /api/auth/login`
- `GET /api/master/centers|stores|vehicles|drivers|route-templates`
- `GET/POST /api/orders`
- `GET /api/plans`、`POST /api/plans/generate`、`POST /api/plans/{id}/adjust|publish`
- `GET /api/plans/{id}/loading-list`、`POST /api/plans/{id}/load-confirm|depart`
- `GET /api/driver/tasks`、`POST /api/tasks/{id}/arrive|sign|temperature|exception`
- `GET /api/reports/summary`、`POST /api/costs/{planId}/close`
- 另：看板报警 `GET /api/alarms`（契约未列，失败降级演示报警；后端若有其它路径改 `getAlarms` 一处即可）

开发代理：`/api` → `http://localhost:8086`（按既有系统端口顺延推定，可用 `VITE_PROXY_TARGET` 改目标、`VITE_API_BASE` 直连）。
**后端未就绪时 API 失败（无响应/404/5xx）自动降级 mock 演示数据**，顶栏标注「演示数据」；业务错误（code≠0 / 4xx）正常抛出不降级。演示模式下改序/换车/发布/装车/签收等在内存中生效，刷新恢复。

## 结构

- `src/logic/` 纯逻辑：`geo.ts`（坐标投影/线路长度/ETA）、`loading.ts`（逆序装车/满载率/超载/改序/KPI）、`status.ts`（状态·温区文案/温度判定），Vitest 在 `src/__tests__/`
- `src/components/` `RouteMap.vue`（SVG 地图）、`BarChart.vue`（SVG 柱状图）、`DemoBadge.vue`
- `src/api/` `client.ts`（信封+降级）、`tms.ts`（契约）、`mock.ts`（演示数据）
