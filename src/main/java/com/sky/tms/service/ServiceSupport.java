package com.sky.tms.service;

import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 服务层共用小工具：日期解析、主数据查表、视图组装（口径统一，避免各服务各写一份）。 */
final class ServiceSupport {
    private ServiceSupport() {}

    static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String nowTs() {
        return LocalDateTime.now().format(TS);
    }

    static LocalDate parseDate(String s, String label) {
        if (s == null || s.trim().isEmpty()) throw new BizException(label + "不能为空");
        try {
            return LocalDate.parse(s.trim());
        } catch (RuntimeException e) {
            throw new BizException(label + "格式应为 yyyy-MM-dd：" + s);
        }
    }

    /** 温区入参兼容数组与逗号字符串，统一落库为逗号字符串并校验温区合法。 */
    static String zonesCsv(Object v) {
        String csv = R.csvOf(v);
        if (csv == null || csv.isEmpty()) return "AMBIENT";
        Set<String> zones = com.sky.tms.domain.TempZone.parse(csv);
        for (String z : zones) {
            if (!com.sky.tms.domain.TempZone.isValid(z)) {
                throw new BizException("温区不合法：" + z + "（应为 AMBIENT/CHILLED/FROZEN）");
            }
        }
        return com.sky.tms.domain.TempZone.join(zones);
    }

    static Map<String, Object> storeByCode(TmsMapper mapper, String code) {
        for (Map<String, Object> s : mapper.listStore()) {
            if (Objects.equals(code, R.str(s, "code"))) return s;
        }
        return null;
    }

    static Map<String, Object> centerByCode(TmsMapper mapper, String code) {
        for (Map<String, Object> c : mapper.listCenter()) {
            if (Objects.equals(code, R.str(c, "code"))) return c;
        }
        return null;
    }

    /** 计划的停靠点（按 seq 排序）。 */
    static List<Map<String, Object>> stopsOf(TmsMapper mapper, long planId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : mapper.listPlanStop()) {
            if (R.lng(s, "planId") != null && R.lng(s, "planId") == planId) out.add(s);
        }
        out.sort(Comparator.comparingInt(s -> R.int0(s, "seq")));
        return out;
    }

    static BigDecimal bd2(double v) {
        return BigDecimal.valueOf(Math.round(v * 100.0) / 100.0);
    }
}
