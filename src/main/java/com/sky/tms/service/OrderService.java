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
        return createOrder(storeCode, date,
                R.str(body, "centerCode") == null ? "DC001" : R.str(body, "centerCode"),
                "MANUAL", R.str(body, "sourceRef"),
                R.int0(body, "totalQty"), R.bd0(body, "totalWeightKg"), R.bd0(body, "totalVolume"),
                ServiceSupport.zonesCsv(body.get("zones")));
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
                "source", source, "sourceRef", sourceRef, "totalQty", totalQty,
                "totalWeightKg", weightKg,
                "totalVolume", volume == null ? java.math.BigDecimal.ZERO : volume,
                "zones", zonesCsv, "status", "PENDING", "createdAt", ServiceSupport.nowTs());
        mapper.insertDeliveryOrder(row);
        return mapper.deliveryOrderById(id);
    }
}
