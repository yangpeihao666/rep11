# 物流配送 TMS（sky-tms）

餐饮集团第七系统：**物流配送执行系统**（后端 8086，前端 5178）。管出仓之后——
车辆司机、配送计划与线路、装车配载、在途冷链、到店签收、配送成本；
不管仓内拣货（ERP）、门店收货确认业务（订货）、账务（财务）。

## 七系统架构

| 系统 | 端口 | 职责 | 与 TMS 的关系 |
|---|---|---|---|
| 门户 | 8083 | Keycloak SSO、待办聚合 | TMS 卡片+待办（待发布/超温/异常/车检到期），角色 dispatcher/driver |
| 订货 | 8080 | 门店订货、收货确认 | 发配送需求；消费 TMS 签收/异常生成收货提醒（不改收货状态机） |
| ERP | 8081 | 中央仓拣货出库 | 发货事件生成 TMS 配送单 |
| MES | 8084 | 中央厨房生产 | 半成品经 ERP 入库后由 TMS 配送 |
| 人事 | 8085 | 考勤排班 | 司机工时上限口径呼应 36協定（TMS 只做校验提示） |
| 财务 | 8082 | 账务 | 消费 DELIVERY_COST_CLOSED 记配送费用凭证（6151/2242） |
| **TMS（本系统）** | **8086** | **配送执行** | — |

## 技术选型

- Java 17 + Spring Boot 2.7.3 + MyBatis + Oracle，本地 JWT，OIDC 开关默认关
  （接门户 Keycloak，角色交集、未建档拒绝），Kafka 可选默认关、事件走 Outbox。
- 前端 Vue 3 + Element Plus：调度管理端（SVG 自绘门店点位与线路，不依赖地图 API）
  + 司机 H5（大按钮、任务/打卡/签收/温度/异常）。
- demo profile 内存仓储+种子，无数据库可冒烟启动（同 HR 口径）。

## 启动

```bash
# 后端（demo 冒烟）
mvn spring-boot:run -Dspring-boot.run.profiles=demo   # 8086
# 前端
cd frontend && npm install && npm run dev             # 5178，代理 /api -> 8086
# Oracle 模式：执行 docs/schema.sql 后配置环境变量（见 docs/backend-notes.md）
```

演示账号（上线必改/删除）：`dispatcher / Dispatch@123456`（调度）、
`driver1 / Driver@123456`（司机）、`admin / Admin@123456`、`readonly / Read@123456`。

## 演示闭环

1. dispatcher 登录 → 配送计划生成（8 单 3 车，容量/温区/时间窗/工时校验）→ 地图看线路 → 发布；
2. 装车配载逆序清单确认 → 发车登记封签号；
3. driver1 登录 H5 → 逐站到店打卡 → 温度上报（超温报警）→ 签收 POD；
4. 成本关闭 → 按门店分摊（合计=总成本）→ 报表准时率/满载率；
5. 事件：签收回订货生成收货提醒，成本关闭进财务记配送费用凭证。

## 文档

- [设计说明](docs/设计说明.md)：状态机、路径优化、配载与冷链、事件契约、已知限制
- [后端说明](docs/backend-notes.md)：API 全表、配置、演示账号
- [schema.sql](docs/schema.sql)：Oracle 建库与种子
- [前端说明](frontend/README.md)
