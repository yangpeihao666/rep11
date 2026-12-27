# sky-tms 后端说明草稿（README/设计说明整合素材）

物流配送 TMS 后端：Java 17 / Spring Boot 2.7.3 / MyBatis（注解 Mapper）/ Oracle，端口 **8086**
（订货 8080 / ERP 8081 / 财务 8082 / 门户 8083 / MES 8084 / HR 8085）。
本地 JWT + OIDC 开关默认关；Kafka 可选默认关，事件走 Outbox 落库。
结构与离线构建口径同 sky-hr / sky-mes：单模块分包
`controller/service/mapper/domain/config/integration`，行数据 Map + `R` 工具取数。

## 构建与启动

```bash
export JAVA_HOME=~/workspace/integration-test/tools/jdk17
# 离线构建（~/.m2 已缓存；须显式指定本地仓库路径）
~/workspace/integration-test/tools/maven/bin/mvn -o -Dmaven.repo.local=$HOME/.m2/repository test
~/workspace/integration-test/tools/maven/bin/mvn -o -Dmaven.repo.local=$HOME/.m2/repository package -DskipTests
# demo 冒烟（无 Oracle/Kafka，内存仓储+相对日期种子，重启重置）
$JAVA_HOME/bin/java -jar target/sky-tms-1.0-SNAPSHOT.jar --spring.profiles.active=demo
# Oracle 模式：先执行 docs/schema.sql，再注入环境变量
TMS_DB_URL=jdbc:oracle:thin:@localhost:1521/FREEPDB1 TMS_DB_USERNAME=sky_tms \
TMS_DB_PASSWORD=*** TMS_JWT_SECRET=<长随机串> java -jar target/sky-tms-1.0-SNAPSHOT.jar
```

密钥只走环境变量：`TMS_JWT_SECRET`（缺省/过短拒绝启动，demo 除外）、`TMS_DB_PASSWORD`；
OIDC：`TMS_OIDC_ENABLED`（默认 false）+ `TMS_OIDC_ISSUER_URI` 等，与本地账密并行，
有效角色 = 本地 ∩ 令牌映射（group-admin/tms-admin→ADMIN、dispatcher→DISPATCHER、
driver→DRIVER、readonly→READONLY），未建档拒绝。
Kafka：`TMS_KAFKA_ENABLED`（默认 false）；关时 Outbox 只落库、入站走 simulate 同一处理链。
管理员初始化：库中无 ADMIN 且 `TMS_ADMIN_USERNAME/PASSWORD` 都设置时创建。

## 演示账号（上线必改/删除）

| 账号 | 口令 | 角色 | 说明 |
|---|---|---|---|
| admin | Admin@123456 | ADMIN | 管理员 |
| dispatcher | Dispatch@123456 | DISPATCHER | 调度 |
| driver1 | Driver@123456 | DRIVER | 绑定司机 D001 田中健 |
| driver2 | Driver@123456 | DRIVER | 绑定司机 D002 佐藤亮 |
| readonly | Read@123456 | READONLY | 只读 |

种子：1 配送中心 DC001、8 门店 SH001..SH008（坐标/时间窗/卸货时长/温区需求）、
4 车辆（常温/冷藏/冷冻舱组合，V4 车检 +12 天临期）、5 司机（D005 驾照 +20 天临期）、
2 线路模板、昨日已完成计划（签收/温度样本含 1 条超温/成本已关闭）、当日 8 张待排配送单。

## API 清单（统一信封 {code,msg,data}，code=1 成功 / 0 业务失败；无 token 401、无权限 403）

字段 camelCase，金额/数量为数字。**所有列表直接返回数组**（演示规模不分页）；
过滤参数均为可选 query。

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | /api/auth/login | 放行 | {username,password} → {token,role,name,username,driverId}；role=ADMIN/DISPATCHER/DRIVER/READONLY |
| GET | /api/auth/me | 登录 | 当前用户 |
| GET | /api/master/centers\|stores\|vehicles\|drivers\|route-templates | master:read | 主数据数组。门店含 lat/lng/windowStart/windowEnd/unloadMinutes/zones；车辆含 capacityKg/capacityVolume/zones/inspectionExpiry/insuranceExpiry/status；司机含 licenseLevel/licenseExpiry/fleet |
| GET | /api/orders?date=&status=&storeCode= | order:read | 配送单数组 |
| POST | /api/orders | order:write | 手工建单 {storeCode,deliveryDate?,totalQty,totalWeightKg,totalVolume?,zones?,centerCode?}，zones 数组或逗号串 |
| GET | /api/plans?date=&status= | plan:read | 计划数组，每项带 stops[]（含 storeName/windowStart/windowEnd/totalQty/eta/seq/status）、plateNo、driverName |
| POST | /api/plans/generate | plan:write | {date?} → {date,plans[],unassignedOrderIds[]}；多车分配+最近邻/2-opt，排不下的单明示不丢 |
| POST | /api/plans/{id}/adjust | plan:write | 仅 DRAFT：{vehicleId?,driverId?,storeOrder:[storeCode]}，storeOrder 须完整排列；超载/温区/晚到/工时超限拦截不落库 |
| POST | /api/plans/{id}/publish | plan:write | DRAFT→PUBLISHED |
| GET | /api/plans/{id}/loading-list | plan:read | 配载清单：{loadOrder[{loadSeq,seq,storeCode,storeName,zones,weightKg,volume,hint}],totalWeightKg,totalVolume,capacityKg,capacityVolume,loadRate,overloaded,zoneMismatchStores,ok}，装车为配送逆序 |
| POST | /api/plans/{id}/load-confirm | loading:write | PUBLISHED→LOADED，超载/温区分区不匹配拦截 |
| POST | /api/plans/{id}/depart | loading:write | {sealNo} 必填，LOADED→DEPARTED，发 DELIVERY_DEPARTED |
| GET | /api/driver/tasks?driverId=&date= | task:read | 任务数组（已发布计划停靠点，含历史已签收，前端按 date/status 过滤）；**司机强制只看本人**，driverId 入参对司机无效 |
| POST | /api/tasks/{id}/arrive | task:write | 到店打卡（计划须 DEPARTED），滚动重算后续 ETA，发 DELIVERY_ARRIVED |
| POST | /api/tasks/{id}/sign | task:write | POD {receivedQty,damagedQty,rejectedQty,signer}；全收 SIGNED / 部分 PARTIAL / 实收0 REJECTED；全站结案计划→COMPLETED；发 DELIVERY_SIGNED |
| POST | /api/tasks/{id}/temperature | task:write | {zone,temp} → 温度记录 {thresholdMin,thresholdMax,alarm}；超温发 DELIVERY_EXCEPTION(TEMP_ALARM) |
| POST | /api/tasks/{id}/exception | task:write | {type,note,reassignDriverId?\|reassignToPlanId?} 异常上报/改派，发 DELIVERY_EXCEPTION |
| GET | /api/temperatures?planId= | report:read | 温度记录数组（附加接口） |
| GET | /api/reports/summary?date= | report:read | {planCount,completedPlanCount,totalDistanceKm,totalCost,onTimeRate,damageRate,avgLoadRate,vehicleUtilization,signedStops,totalStops,tempAlarmCount,storeAllocations[{storeCode,amount}],plans[]}，率均为 0~1 小数 |
| POST | /api/costs/{planId}/close | cost:close | 单趟成本关闭（幂等）：{distanceKm,fuelLiters,fuelCost,tollCost,driverHours,driverCost,totalCost,allocations[{storeCode,weightKg,ratio,amount}]}，分摊合计=总成本，发 DELIVERY_COST_CLOSED |
| GET | /api/portal/todos | 登录 | {total,items[{type,title,count,link}]}：DRAFT_PLAN/PENDING_ORDER/VEHICLE_EXPIRY/LICENSE_EXPIRY/INTEGRATION_EXCEPTION/TEMP_ALARM/DELIVERY_EXCEPTION，司机为 MY_TASK+本人超温/异常 |
| POST | /api/integration/simulate | integration:write | {topic,eventType,payload} 与 Kafka 同一处理链 |
| GET | /api/integration/outbox | integration:read | Outbox 数组（附加接口） |
| POST | /api/integration/outbox/{id}/replay | integration:write | Outbox 死信/积压重放（attempts 清零） |
| GET | /api/integration/exceptions | integration:read | 异常队列数组（附加接口） |
| POST | /api/integration/exceptions/{id}/retry | integration:write | 异常重试（附加接口） |
| POST | /api/integration/exceptions/{id}/close | integration:write | 异常关闭 |
| GET | /api/integration/health | integration:read | 健康汇总：Outbox 积压/死信、异常 OPEN/DEAD |

权限矩阵：ADMIN 全量；DISPATCHER 调度全流程（主数据只读）；DRIVER 仅 master:read +
task:read/write（本人任务后端强制，越权 403/业务拒绝）；READONLY 只读主数据/配送单/计划/报表。

## 领域口径

- **路径优化**：haversine 直线距离（无路网服务，演示口径）；最近邻构造 + 2-opt 改进
  （只接受严格变短，不劣于最近邻基线）；闭合回路回中心。生成计划多车贪心：
  受限优先（可选车辆少的单先装，如冷冻单）+ 最近可行，逐单校验容量（载重/容积）、
  温区覆盖、时间窗（早到等待、晚到不可行）、司机工时上限（默认 600 分钟）；
  车检/保险/驾照过期车辆司机不参与分配，当日已占用车辆/司机不重复分配。
- **温区**：AMBIENT 常温 5~30℃ / CHILLED 冷藏 0~5℃ / FROZEN 冷冻 -25~-18℃（演示阈值）。
  门店需求、配送单货品、车辆舱位均为温区集合，配载校验需求 ⊆ 车辆能力。
- **状态机**：计划 DRAFT→PUBLISHED→LOADED→DEPARTED→COMPLETED→COST_CLOSED（草稿/已发布可取消）；
  配送单 PENDING→PLANNED→IN_TRANSIT→SIGNED/PARTIAL/REJECTED/EXCEPTION；
  任务 PENDING→ARRIVED→SIGNED/PARTIAL/REJECTED，未签可 EXCEPTION。非法流转业务拒绝。
- **成本**：油耗=里程×18L/100km×7.5 元/L，高速=里程×0.6 元/km，司机=工时×45 元/h
  （均可配置 `sky.tms.cost.*`）；工时取发车→完成实际时长，缺失按线路评估兜底；
  按门店载重占比分摊，尾差补最大权重项，合计严格等于总成本。
- **ETA 滚动**：到店打卡后以当前时刻+卸货时长为起点重算后续站 ETA 写回。

## 事件联动

- 入站 `inventory-events`：只认 REQUISITION_SHIPPED 建/更新配送单待装车
  （READY_TO_LOAD，保存 requisitionNumber），其余事件登记忽略不进异常。
- 入站 `requisition-events` 预排语义：REQUISITION_APPROVED 建预排单
  （expectedDeliveryDate/qty/weightKg 解析、items 汇总），
  REQUISITION_CANCELLED 联动取消未发车单，其余忽略。
- 入站 `wms-events`：COLLECTION_COMPLETED 按 storeCode/关联键建或更新
  配送单待装车，其余忽略；无门店无关联键进异常待补键重试。
- 缺 eventId 拒绝进异常；幂等先登记唯一键再处理；解析失败原文进异常；
  异常自动重试退避封顶、达上限转 DEAD；Kafka ack-mode manual、批量上限 50。
- 出站 `delivery-events`（统一信封顶层 eventId/contractVersion/eventType/
  aggregateId/aggregateVersion/occurredAt/payload）：
  DELIVERY_DEPARTED / DELIVERY_ARRIVED / DELIVERY_SIGNED（带 requisitionNumber/
  storeCode/实收/破损）/ DELIVERY_EXCEPTION（含 TEMP_ALARM）/
  DELIVERY_COST_CLOSED（按门店拆条，aggregateId=月份+门店，
  eventId 确定性 `DELIVERY_COST_CLOSED-{planId}-{storeCode}`）。

## 配置（sky.tms.*，环境变量见 application.yml）

`route.avg-speed-kmh=35`、`route.depart-time=06:00`、`route.max-driver-minutes=600`；
`cost.fuel-liters-per-100km=18`、`cost.fuel-price-per-liter=7.5`、`cost.toll-per-km=0.6`、
`cost.driver-wage-per-hour=45`；kafka 三个 topic 名可配。

## 已知限制 / 遗留

- 距离为直线 haversine，无路网/实时路况；ETA 为估算。
- 列表全表返回服务层过滤（演示规模），生产应加 WHERE/索引/分页。
- 主数据仅查询接口（无增删改 API），维护走 SQL/种子；用户管理无 API（演示账号+管理员初始化）。
- 一车一趟一司机当日一趟；同门店同日多单生成时按单停靠（storeOrder 以门店编码排列，
  同店多单场景 adjust 需前端注意，种子为一店一单）。
- Oracle 模式未实机验证（本机无 Oracle），schema 与注解 Mapper 按 HR 口径生成；
  demo 内存仓储与 Oracle 共用服务层。Kafka 开启路径未实机验证（默认关，Outbox 落库已验）。
- 异常改派到目标计划不重算目标计划容量/ETA 汇总（停靠点追加末尾），调度需再 adjust 校验。
