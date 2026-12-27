package com.sky.tms.service;

import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 配送单：手工建单 + 列表（可按 date/status/storeCode 过滤，参数可选）。
 * ERP 发货 / 订货需求生成的配送单走 IntegrationService 同一建单口径（createOrder）。
 */
@Service
public class OrderService {
    private final TmsMapper mapper;
    public OrderService(TmsMapper mapper) { this.mapper = mapper; }

    public List<Map<String, Object>> list(String date, String status, String storeCode) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> o : mapper.listDeliveryOrder()) {
            if (date != null && !date.equals(R.str(o, "deliveryDate"))) continue;
            if (status != null && !status.equals(R.str(o, "status"))) continue;
            if (storeCode != null && !storeCode.equals(R.str(o, "storeCode"))) continue;
            out.add(o);
        }
        return out;
    }

    /** 手工建单：{storeCode, deliveryDate?, totalQty, totalWeightKg, totalVolume?, zones?, centerCode?}。 */
    public Map<String, Object> create(Map<String, Object> body) {
        String storeCode = R.requireText(body, "storeCode", "门店编码");
        String date = R.str(body, "deliveryDate");
        if (date == null) date = LocalDate.now().toString();
        ServiceSupport.parseDate(date, "配送日期");
        Map<String, Object> created = createOrder(storeCode, date,
                R.str(body, "centerCode") == null ? "DC001" : R.str(body, "centerCode"),
                "MANUAL", R.str(body, "sourceRef"),
                R.int0(body, "totalQty"), R.bd0(body, "totalWeightKg"), R.bd0(body, "totalVolume"),
                ServiceSupport.zonesCsv(body.get("zones")));
        if (R.str(body, "requisitionNumber") != null) {
            Map<String, Object> upd = new java.util.LinkedHashMap<>(created);
            upd.put("requisitionNumber", R.str(body, "requisitionNumber"));
            mapper.updateDeliveryOrder(upd);
            return mapper.deliveryOrderById(R.lng(created, "id"));
        }
        return created;
    }

    /** 统一建单：校验门店/中心存在、数量载重为正，生成单号并落 PENDING。 */
    public Map<String, Object> createOrder(String storeCode, String deliveryDate, String centerCode,
                                           String source, String sourceRef, int totalQty,
                                           java.math.BigDecimal weightKg, java.math.BigDecimal volume,
                                           String zonesCsv) {
        if (ServiceSupport.storeByCode(mapper, storeCode) == null) {
            throw new BizException("门店配送点不存在：" + storeCode);
        }
        if (ServiceSupport.centerByCode(mapper, centerCode) == null) {
            throw new BizException("配送中心不存在：" + centerCode);
        }
        if (totalQty <= 0) throw new BizException("配送数量 totalQty 必须大于 0");
        if (weightKg == null || weightKg.signum() <= 0) {
            throw new BizException("配送载重 totalWeightKg 必须大于 0");
        }
        long id = mapper.nextId();
        Map<String, Object> row = R.of("id", id,
                "orderNo", "DO-" + deliveryDate + "-" + id,
                "deliveryDate", deliveryDate, "storeCode", storeCode, "centerCode", centerCode,
                "source", source, "sourceRef", sourceRef, "requisitionNumber", null,
                "totalQty", totalQty,
                "totalWeightKg", weightKg,
                "totalVolume", volume == null ? java.math.BigDecimal.ZERO : volume,
                "zones", zonesCsv, "status", "PENDING", "createdAt", ServiceSupport.nowTs());
        mapper.insertDeliveryOrder(row);
        return mapper.deliveryOrderById(id);
    }

    /**
     * 集成建单（订货预排/ERP 发货/WMS 集货）：保存关联订货单号 requisitionNumber
     * （签收事件回带、取消联动按此键找单）；数量/重量允许未知为 0
     * （ERP 发货事件无重量、订货批准只有件数时不拦截建单，计划生成按已知量排），
     * 门店主数据不存在仍拦截进异常队列（建档后重试）；中心不存在回退 DC001。
     */
    public Map<String, Object> createIntegrationOrder(String storeCode, String deliveryDate,
                                                      String centerCode, String source,
                                                      String sourceRef, String requisitionNumber,
                                                      int totalQty, java.math.BigDecimal weightKg,
                                                      java.math.BigDecimal volume, String zonesCsv,
                                                      String status) {
        if (ServiceSupport.storeByCode(mapper, storeCode) == null) {
            throw new BizException("门店配送点不存在：" + storeCode + "，请先建门店主数据后重试");
        }
        String center = centerCode;
        if (center == null || ServiceSupport.centerByCode(mapper, center) == null) {
            center = "DC001";
        }
        if (ServiceSupport.centerByCode(mapper, center) == null) {
            throw new BizException("配送中心不存在：" + center);
        }
        ServiceSupport.parseDate(deliveryDate, "配送日期");
        long id = mapper.nextId();
        Map<String, Object> row = R.of("id", id,
                "orderNo", "DO-" + deliveryDate + "-" + id,
                "deliveryDate", deliveryDate, "storeCode", storeCode, "centerCode", center,
                "source", source, "sourceRef", sourceRef,
                "requisitionNumber", requisitionNumber,
                "totalQty", Math.max(totalQty, 0),
                "totalWeightKg", weightKg == null ? java.math.BigDecimal.ZERO : weightKg,
                "totalVolume", volume == null ? java.math.BigDecimal.ZERO : volume,
                "zones", zonesCsv, "status", status, "createdAt", ServiceSupport.nowTs());
        mapper.insertDeliveryOrder(row);
        return mapper.deliveryOrderById(id);
    }
}
