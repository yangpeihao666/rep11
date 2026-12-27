package com.sky.tms.service;

import com.alibaba.fastjson.JSON;
import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 入站集成（三路联动，统一契约口径）：
 * - inventory-events（ERP）：只认 REQUISITION_SHIPPED 建/更新配送单
 *   （关联订货单号 requisitionNumber 建单时保存，签收事件回带）；
 *   其余 inventory 事件（收货/报损/预警等财务与订货关心）登记后忽略，
 *   不进异常队列；
 * - requisition-events（订货）预排语义：REQUISITION_APPROVED 建预排单
 *   （PENDING 待排，expectedDeliveryDate/qty/weightKg 正确解析，
 *   items 数量/重量可汇总），REQUISITION_CANCELLED 联动取消未发车配送单，
 *   收货/退货等其余类型忽略；取消先于批准到达时批准不再建单（墓碑检查）；
 * - wms-events（仓储）：COLLECTION_COMPLETED 按 storeCode/关联键
 *   （requisitionNumber/sourceRef/orderCode/labels）建或更新配送单为
 *   READY_TO_LOAD 待装车，其余类型忽略。
 * 共同口径：缺 eventId 拒绝进异常（禁止随机派生）；幂等先登记唯一键
 * （tms_event_log PROCESSING）再处理；解析失败进异常保留原文；
 * 异常自动重试退避封顶、达上限转 DEAD；健康汇总 health()。
 * Kafka 消费者与 /simulate 手工模拟走同一 handle 入口。
 */
@Service
public class IntegrationService {
    static final int MAX_EXCEPTION_RETRIES = 5;
    static final int AUTO_RETRY_BATCH = 20;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TmsMapper mapper;
    private final OrderService orderService;
    public IntegrationService(TmsMapper mapper, OrderService orderService) {
        this.mapper = mapper; this.orderService = orderService;
    }

    /** 统一入口；返回处理摘要。重复 eventId 返回 duplicate=true 不重复落库。 */
    public Map<String, Object> handle(String topic, String eventType, Map<String, Object> payload) {
        if (payload == null) payload = Collections.emptyMap();
        String eventId = R.str(payload, "eventId");
        if (eventId == null || eventId.trim().isEmpty()) {
            BizException e = new BizException("事件缺少 eventId，拒绝处理（无法幂等登记）");
            recordException(null, topic, eventType, e.getMessage(), JSON.toJSONString(payload));
            throw e;
        }
        Map<String, Object> existing = mapper.eventLogByEventId(eventId);
        if (existing != null) {
            String st = R.str(existing, "status");
            if ("PROCESSED".equals(st) || "IGNORED".equals(st) || "PROCESSING".equals(st)) {
                return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
            }
            mapper.deleteEventLog(eventId); // FAILED 重放：清旧登记再处理
        }
        // 幂等先登记唯一键再处理
        try {
            mapper.insertEventLog(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "status", "PROCESSING", "createdAt", ServiceSupport.nowTs()));
        } catch (RuntimeException dup) {
            return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
        }
        try {
            Map<String, Object> result = dispatch(topic, eventType, payload);
            boolean ignored = Boolean.TRUE.equals(result.get("ignored"));
            updateLogStatus(eventId, ignored ? "IGNORED" : "PROCESSED");
            result.put("eventId", eventId);
            result.put("duplicate", false);
            if (!result.containsKey("status")) result.put("status", ignored ? "IGNORED" : "PROCESSED");
            return result;
        } catch (RuntimeException e) {
            updateLogStatus(eventId, "FAILED");
            recordException(eventId, topic, eventType, e.getMessage(), JSON.toJSONString(payload));
            throw e;
        }
    }

    private void updateLogStatus(String eventId, String status) {
        Map<String, Object> row = mapper.eventLogByEventId(eventId);
        if (row == null) return;
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("status", status);
        mapper.updateEventLog(upd);
    }

    /** Kafka 解析失败入口：原文进异常队列，不堵分区。 */
    public void recordParseFailure(String topic, String raw, String error) {
        recordException(null, topic, null, "事件解析失败：" + error, raw);
    }

    /** 异常登记：同 eventId 已有 OPEN 行则更新计数（达上限转 DEAD），不堆重复行。 */
    void recordException(String eventId, String topic, String eventType, String error, String payloadJson) {
        String msg = error == null ? "未知错误" : error;
        if (msg.length() > 1000) msg = msg.substring(0, 1000);
        if (eventId != null) {
            for (Map<String, Object> ex : mapper.listExceptionRow()) {
                if (eventId.equals(R.str(ex, "eventId")) && "OPEN".equals(R.str(ex, "status"))) {
                    Map<String, Object> upd = new LinkedHashMap<>(ex);
                    int retries = R.int0(ex, "retryCount") + 1;
                    upd.put("retryCount", retries);
                    upd.put("errorMessage", msg);
                    upd.put("payloadJson", payloadJson);
                    upd.put("status", retries >= MAX_EXCEPTION_RETRIES ? "DEAD" : "OPEN");
                    upd.put("updatedAt", ServiceSupport.nowTs());
                    mapper.updateExceptionRow(upd);
                    return;
                }
            }
        }
        mapper.insertExceptionRow(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                "eventType", eventType, "payloadJson", payloadJson,
                "errorMessage", msg, "status", "OPEN", "retryCount", 0,
                "createdAt", ServiceSupport.nowTs(), "updatedAt", ServiceSupport.nowTs()));
    }

    @Transactional
    Map<String, Object> dispatch(String topic, String eventType, Map<String, Object> payload) {
        if ("inventory-events".equals(topic)) {
            // 只认 ERP 发货名，其余登记忽略不进异常（收货/报损是财务/订货的账）
            if ("REQUISITION_SHIPPED".equals(eventType)) {
                return upsertDeliveryOrder(payload, "ERP_INVENTORY", "READY_TO_LOAD");
            }
            return ignored(topic, eventType);
        }
        if ("requisition-events".equals(topic)) {
            if ("REQUISITION_APPROVED".equals(eventType)
                    || "DELIVERY_REQUESTED".equals(eventType)) { // 旧名兼容：配送需求=预排
                return upsertDeliveryOrder(payload, "REQUISITION", "PENDING");
            }
            if ("REQUISITION_CANCELLED".equals(eventType)) {
                return cancelDeliveryOrder(payload);
            }
            return ignored(topic, eventType); // 收货/退货等不归 TMS 建单
        }
        if ("wms-events".equals(topic)) {
            if ("COLLECTION_COMPLETED".equals(eventType)) {
                return collectionCompleted(payload);
            }
            return ignored(topic, eventType);
        }
        throw new BizException("不支持的事件：" + topic + "/" + eventType);
    }

    private Map<String, Object> ignored(String topic, String eventType) {
        return R.of("ignored", true, "status", "IGNORED",
                "message", "忽略不建单事件：" + topic + "/" + eventType);
    }

    /**
     * 建/更新配送单（批准预排 PENDING / ERP 发货 READY_TO_LOAD 待装车）。
     * 关联键 requisitionNumber（兼容 requisitionNo/sourceRef）建单时保存，
     * 同键已有未取消单则更新数量/重量/日期（发货覆盖预排估算），不重复建单；
     * 已排计划/在途/已签收不降级状态。取消墓碑：该订货单已取消则不再建单。
     * 字段解析：日期 expectedDeliveryDate 优先；qty 认 totalQty/qty/quantity
     * 或 items[].quantity 汇总；weightKg 认 totalWeightKg/weightKg 或
     * items[].weightKg 汇总（ERP 发货无重量时为 0，不拦截建单）。
     */
    private Map<String, Object> upsertDeliveryOrder(Map<String, Object> payload, String source,
                                                    String targetStatus) {
        String requisitionNumber = firstText(payload, "requisitionNumber", "requisitionNo");
        String sourceRef = firstText(payload, "sourceRef", "shipmentNo", "pickingNo", "orderNo");
        if (requisitionNumber == null && "REQUISITION".equals(source)) {
            requisitionNumber = sourceRef;
        }
        if (requisitionNumber != null && cancelledTombstone(requisitionNumber)) {
            return R.of("ignored", true, "status", "IGNORED",
                    "message", "订货单 " + requisitionNumber + " 已取消，不建配送单",
                    "requisitionNumber", requisitionNumber);
        }
        String storeCode = firstText(payload, "storeCode", "code");
        Map<String, Object> existing = findLinkedOrder(requisitionNumber, sourceRef, storeCode);
        if (existing == null && storeCode == null) {
            throw new BizException("配送事件缺少 storeCode 且无关联配送单，无法建单");
        }
        Parsed parsed = parse(payload);
        if (existing != null) {
            Map<String, Object> upd = new LinkedHashMap<>(existing);
            if (storeCode != null) upd.put("storeCode", storeCode);
            if (parsed.date != null) upd.put("deliveryDate", parsed.date);
            if (parsed.qty > 0) upd.put("totalQty", parsed.qty);
            if (parsed.weightKg.signum() > 0) upd.put("totalWeightKg", parsed.weightKg);
            if (parsed.volume.signum() > 0) upd.put("totalVolume", parsed.volume);
            if (parsed.zonesCsv != null) upd.put("zones", parsed.zonesCsv);
            if (requisitionNumber != null) upd.put("requisitionNumber", requisitionNumber);
            if (sourceRef != null && R.str(upd, "sourceRef") == null) upd.put("sourceRef", sourceRef);
            String cur = R.str(existing, "status");
            // 状态只前进不降级：预排 PENDING 可被发货/集货推进待装车，已排/在途不动
            if ("PENDING".equals(cur) && "READY_TO_LOAD".equals(targetStatus)) {
                upd.put("status", "READY_TO_LOAD");
            }
            mapper.updateDeliveryOrder(upd);
            Map<String, Object> saved = mapper.deliveryOrderById(R.lng(existing, "id"));
            return orderResult(saved, source, false);
        }
        String date = parsed.date != null ? parsed.date : LocalDate.now().toString();
        Map<String, Object> order = orderService.createIntegrationOrder(storeCode, date,
                parsed.centerCode, source, sourceRef, requisitionNumber,
                parsed.qty, parsed.weightKg, parsed.volume, parsed.zonesCsv, targetStatus);
        return orderResult(order, source, true);
    }

    /** 订货取消联动：未发车（待排/待装车/已排）配送单取消；已在途/已签收只登记说明。 */
    private Map<String, Object> cancelDeliveryOrder(Map<String, Object> payload) {
        String requisitionNumber = firstText(payload, "requisitionNumber", "requisitionNo", "sourceRef");
        String storeCode = firstText(payload, "storeCode", "code");
        Map<String, Object> existing = findLinkedOrder(requisitionNumber, null, storeCode);
        if (existing == null) {
            // 取消先于批准到达：事件日志即墓碑，后续批准查墓碑不再建单
            return R.of("cancelled", false, "requisitionNumber", requisitionNumber,
                    "message", "无关联配送单，取消已登记（后续批准不再建单）");
        }
        String cur = R.str(existing, "status");
        if ("PENDING".equals(cur) || "READY_TO_LOAD".equals(cur) || "PLANNED".equals(cur)) {
            Map<String, Object> upd = new LinkedHashMap<>(existing);
            upd.put("status", "CANCELLED");
            mapper.updateDeliveryOrder(upd);
            return R.of("cancelled", true, "orderId", R.lng(existing, "id"),
                    "orderNo", R.str(existing, "orderNo"),
                    "requisitionNumber", requisitionNumber, "storeCode", R.str(existing, "storeCode"));
        }
        return R.of("cancelled", false, "orderId", R.lng(existing, "id"),
                "requisitionNumber", requisitionNumber,
                "message", "配送单状态 " + cur + " 已发车/结案，不能联动取消");
    }

    /**
     * WMS 集货完成：按 storeCode/关联键建或更新配送单待装车（READY_TO_LOAD）。
     * 形态兼容：顶层 storeCode/requisitionNumber/sourceRef，或 labels[]
     * （{orderCode,storeCode,labelCode,weightKg} 按门店分组；字符串标签只作核对）。
     * 无门店且无关联键命中 -> 进异常队列待人工补键重试，不静默丢弃。
     */
    private Map<String, Object> collectionCompleted(Map<String, Object> payload) {
        // 按门店分组 labels
        Map<String, List<Map<String, Object>>> byStore = new LinkedHashMap<>();
        Object labels = payload.get("labels");
        if (labels instanceof List) {
            for (Object o : (List<?>) labels) {
                if (o instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> label = (Map<String, Object>) o;
                    String sc = firstText(label, "storeCode", "code");
                    if (sc != null) byStore.computeIfAbsent(sc, k -> new ArrayList<>()).add(label);
                }
            }
        }
        String topStore = firstText(payload, "storeCode", "code");
        if (byStore.isEmpty() && topStore != null) byStore.put(topStore, new ArrayList<>());
        if (byStore.isEmpty()) {
            // 无门店：试关联键命中已有单则推进待装车，否则进异常
            String req = firstText(payload, "requisitionNumber", "requisitionNo", "sourceRef");
            Map<String, Object> existing = findLinkedOrder(req, req, null);
            if (existing == null) {
                throw new BizException("COLLECTION_COMPLETED 缺少 storeCode 且关联键未命中配送单"
                        + "（waveCode=" + firstText(payload, "waveCode", "inboundCode") + "），"
                        + "请补 storeCode/requisitionNumber 后重试");
            }
            byStore.put(R.str(existing, "storeCode"), new ArrayList<>());
        }
        List<Map<String, Object>> orders = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> en : byStore.entrySet()) {
            Map<String, Object> merged = new LinkedHashMap<>(payload);
            merged.put("storeCode", en.getKey());
            // labels 重量汇总/箱数兜底数量（顶层已有 qty/weightKg 时优先）
            BigDecimal labelWeight = BigDecimal.ZERO;
            String labelReq = null;
            for (Map<String, Object> label : en.getValue()) {
                BigDecimal w = R.bd(label, "weightKg");
                if (w != null) labelWeight = labelWeight.add(w);
                if (labelReq == null) labelReq = firstText(label, "requisitionNumber", "orderCode");
            }
            if (merged.get("weightKg") == null && merged.get("totalWeightKg") == null
                    && labelWeight.signum() > 0) {
                merged.put("weightKg", labelWeight);
            }
            if (merged.get("qty") == null && merged.get("totalQty") == null
                    && !en.getValue().isEmpty()) {
                merged.put("qty", en.getValue().size());
            }
            if (firstText(merged, "requisitionNumber", "requisitionNo") == null && labelReq != null) {
                merged.put("requisitionNumber", labelReq);
            }
            orders.add(upsertDeliveryOrder(merged, "WMS_COLLECTION", "READY_TO_LOAD"));
        }
        return R.of("orders", orders, "orderCount", orders.size(),
                "waveCode", firstText(payload, "waveCode", "inboundCode"),
                "message", "集货完成，配送单待装车 " + orders.size() + " 单");
    }

    private Map<String, Object> orderResult(Map<String, Object> order, String source, boolean created) {
        return R.of("orderId", R.lng(order, "id"), "orderNo", R.str(order, "orderNo"),
                "storeCode", R.str(order, "storeCode"),
                "deliveryDate", R.str(order, "deliveryDate"),
                "requisitionNumber", R.str(order, "requisitionNumber"),
                "orderStatus", R.str(order, "status"),
                "created", created, "source", source);
    }

    /** 关联单查找：requisitionNumber 字段/sourceRef 命中优先，其次 sourceRef+门店。 */
    private Map<String, Object> findLinkedOrder(String requisitionNumber, String sourceRef,
                                                String storeCode) {
        Map<String, Object> cancelled = null;
        for (Map<String, Object> o : mapper.listDeliveryOrder()) {
            boolean hit = (requisitionNumber != null
                    && (requisitionNumber.equals(R.str(o, "requisitionNumber"))
                        || requisitionNumber.equals(R.str(o, "sourceRef"))))
                    || (sourceRef != null && sourceRef.equals(R.str(o, "sourceRef"))
                        && (storeCode == null || storeCode.equals(R.str(o, "storeCode"))));
            if (!hit) continue;
            if (!"CANCELLED".equals(R.str(o, "status"))) return o;
            cancelled = o;
        }
        return cancelled;
    }

    /** 取消墓碑：事件日志已有该订货单的 REQUISITION_CANCELLED（取消先于批准）。 */
    private boolean cancelledTombstone(String requisitionNumber) {
        for (Map<String, Object> log : mapper.listEventLog()) {
            if (!"REQUISITION_CANCELLED".equals(R.str(log, "eventType"))) continue;
            String json = R.str(log, "payloadJson");
            if (json == null) continue;
            try {
                com.alibaba.fastjson.JSONObject obj = JSON.parseObject(json);
                if (requisitionNumber.equals(obj.getString("requisitionNumber"))
                        || requisitionNumber.equals(obj.getString("requisitionNo"))
                        || requisitionNumber.equals(obj.getString("sourceRef"))) return true;
            } catch (RuntimeException ignored) { /* 原文损坏不作墓碑 */ }
        }
        // 已有取消状态的关联单同样是墓碑
        Map<String, Object> linked = findLinkedOrder(requisitionNumber, null, null);
        return linked != null && "CANCELLED".equals(R.str(linked, "status"));
    }

    /** payload 字段解析结果（日期/数量/重量/容积/温区/中心）。 */
    static class Parsed {
        String date; int qty; BigDecimal weightKg = BigDecimal.ZERO;
        BigDecimal volume = BigDecimal.ZERO; String zonesCsv; String centerCode;
    }

    static Parsed parse(Map<String, Object> payload) {
        Parsed p = new Parsed();
        String date = firstText(payload, "expectedDeliveryDate", "deliveryDate", "date",
                "expectedDate", "shippedAt");
        if (date != null) p.date = date.length() > 10 ? date.substring(0, 10) : date;
        BigDecimal qty = firstBd(payload, "totalQty", "qty", "quantity", "totalQuantity");
        if (qty == null) qty = sumItems(payload, "quantity", "qty", "totalQty");
        if (qty != null && qty.signum() > 0) {
            p.qty = Math.max(1, qty.setScale(0, RoundingMode.HALF_UP).intValue());
        }
        BigDecimal weight = firstBd(payload, "totalWeightKg", "weightKg", "weight");
        if (weight == null) weight = sumItems(payload, "weightKg", "weight");
        if (weight != null && weight.signum() > 0) p.weightKg = weight;
        BigDecimal volume = firstBd(payload, "totalVolume", "volume", "volumeM3");
        if (volume != null && volume.signum() > 0) p.volume = volume;
        Object zones = payload.get("zones") != null ? payload.get("zones") : payload.get("tempZone");
        p.zonesCsv = ServiceSupport.zonesCsv(zones);
        p.centerCode = firstText(payload, "centerCode");
        return p;
    }

    @SuppressWarnings("unchecked")
    private static BigDecimal sumItems(Map<String, Object> payload, String... keys) {
        Object items = payload.get("items");
        if (!(items instanceof List) || ((List<?>) items).isEmpty()) return null;
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Object o : (List<?>) items) {
            if (!(o instanceof Map)) continue;
            BigDecimal v = firstBd((Map<String, Object>) o, keys);
            if (v != null) { sum = sum.add(v); any = true; }
        }
        return any ? sum : null;
    }

    public List<Map<String, Object>> outbox() { return mapper.listOutbox(); }
    public List<Map<String, Object>> exceptions() { return mapper.listExceptionRow(); }

    /** 异常重试：用原始 payload 重新走 handle。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> retry(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        if ("RESOLVED".equals(R.str(ex, "status"))) throw new BizException("异常已解决");
        if ("CLOSED".equals(R.str(ex, "status"))) throw new BizException("异常已关闭，不能重试");
        Map<String, Object> payload;
        try {
            payload = JSON.parseObject(R.str(ex, "payloadJson"), Map.class);
        } catch (RuntimeException parseError) {
            throw new BizException("异常原文不是合法 JSON payload，无法自动重试，请人工核对后关闭");
        }
        if (payload == null) payload = new HashMap<>();
        if (R.str(payload, "eventId") == null && R.str(ex, "eventId") != null) {
            payload.put("eventId", R.str(ex, "eventId"));
        }
        Map<String, Object> result = handle(R.str(ex, "topic"), R.str(ex, "eventType"), payload);
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "RESOLVED");
        upd.put("retryCount", R.int0(ex, "retryCount") + 1);
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return result;
    }

    public Map<String, Object> closeException(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "CLOSED");
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return upd;
    }

    /** Outbox 死信/积压重放：attempts 清零回 PENDING。 */
    public Map<String, Object> replayOutbox(long id) {
        Map<String, Object> row = mapper.outboxById(id);
        if (row == null) throw new BizException("Outbox 记录不存在");
        if ("SENT".equals(R.str(row, "status"))) throw new BizException("Outbox 已发送，不能重放");
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("status", "PENDING");
        upd.put("attempts", 0);
        mapper.updateOutbox(upd);
        return upd;
    }

    /** 异常自动重试调度：OPEN 且退避到期批量重试（上限 20/轮，退避封顶 30 分钟）。 */
    @Scheduled(fixedDelayString = "${sky.tms.integration.auto-retry-delay-millis:60000}")
    public int autoRetryExceptions() {
        int tried = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> ex : mapper.listExceptionRow()) {
            if (tried >= AUTO_RETRY_BATCH) break;
            if (!"OPEN".equals(R.str(ex, "status"))) continue;
            if (R.int0(ex, "retryCount") >= MAX_EXCEPTION_RETRIES) continue;
            if (!backoffDue(R.str(ex, "updatedAt"), R.int0(ex, "retryCount"), now)) continue;
            tried++;
            try {
                retry(R.lng(ex, "id"));
            } catch (RuntimeException ignored) {
                // 失败已登记计数/转 DEAD，继续下一条
            }
        }
        return tried;
    }

    static boolean backoffDue(String updatedAt, int retryCount, LocalDateTime now) {
        if (updatedAt == null) return true;
        try {
            long delayMinutes = Math.min(1L << Math.min(retryCount, 5), 30L);
            return !LocalDateTime.parse(updatedAt, TS).plusMinutes(delayMinutes).isAfter(now);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** 健康汇总：Outbox 积压/死信、异常 OPEN/DEAD 计数。 */
    public Map<String, Object> health() {
        Map<String, Integer> outboxCounts = new LinkedHashMap<>();
        String oldestPending = null;
        for (Map<String, Object> o : mapper.listOutbox()) {
            outboxCounts.merge(R.str(o, "status"), 1, Integer::sum);
            if ("PENDING".equals(R.str(o, "status"))) {
                String created = R.str(o, "createdAt");
                if (created != null && (oldestPending == null || created.compareTo(oldestPending) < 0)) {
                    oldestPending = created;
                }
            }
        }
        Map<String, Integer> exceptionCounts = new LinkedHashMap<>();
        for (Map<String, Object> e : mapper.listExceptionRow()) {
            exceptionCounts.merge(R.str(e, "status"), 1, Integer::sum);
        }
        int dead = outboxCounts.getOrDefault("DEAD", 0) + exceptionCounts.getOrDefault("DEAD", 0);
        return R.of("system", "sky-tms", "status", dead > 0 ? "DEGRADED" : "UP",
                "outbox", outboxCounts, "outboxPending", outboxCounts.getOrDefault("PENDING", 0),
                "outboxDeadLetter", outboxCounts.getOrDefault("DEAD", 0),
                "oldestPendingAt", oldestPending,
                "exceptions", exceptionCounts,
                "exceptionOpen", exceptionCounts.getOrDefault("OPEN", 0),
                "exceptionDead", exceptionCounts.getOrDefault("DEAD", 0));
    }

    private static String firstText(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            String v = R.str(m, k);
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    private static BigDecimal firstBd(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) == null) continue;
            try {
                return R.bd(m, k);
            } catch (RuntimeException ignored) {
                // 非数字字段跳过，继续找别名
            }
        }
        return null;
    }
}
