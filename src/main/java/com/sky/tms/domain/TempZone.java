package com.sky.tms.domain;

import java.math.BigDecimal;
import java.util.*;

/**
 * 温区定义与冷链阈值（纯逻辑）：AMBIENT 常温 / CHILLED 冷藏 / FROZEN 冷冻。
 * 阈值演示口径：常温 5~30℃、冷藏 0~5℃、冷冻 -25~-18℃；超界即报警。
 * 门店需求/车辆能力/配送单货品都用温区集合（逗号串落库），配载时校验需求 ⊆ 车辆能力。
 */
public final class TempZone {
    public static final String AMBIENT = "AMBIENT";
    public static final String CHILLED = "CHILLED";
    public static final String FROZEN = "FROZEN";

    private static final Map<String, BigDecimal[]> THRESHOLDS = new HashMap<>();
    static {
        THRESHOLDS.put(AMBIENT, new BigDecimal[]{new BigDecimal("5"), new BigDecimal("30")});
        THRESHOLDS.put(CHILLED, new BigDecimal[]{new BigDecimal("0"), new BigDecimal("5")});
        THRESHOLDS.put(FROZEN, new BigDecimal[]{new BigDecimal("-25"), new BigDecimal("-18")});
    }
    private TempZone() {}

    public static boolean isValid(String zone) {
        return zone != null && THRESHOLDS.containsKey(zone.trim().toUpperCase());
    }

    /** 阈值 [下限, 上限]，未知温区返回 null。 */
    public static BigDecimal[] threshold(String zone) {
        return zone == null ? null : THRESHOLDS.get(zone.trim().toUpperCase());
    }

    /** 温度是否超界（报警）。未知温区视为报警，防漏报。 */
    public static boolean isAlarm(String zone, BigDecimal temp) {
        BigDecimal[] t = threshold(zone);
        if (t == null || temp == null) return true;
        return temp.compareTo(t[0]) < 0 || temp.compareTo(t[1]) > 0;
    }

    /** 逗号串 -> 温区集合（大写去空）。 */
    public static Set<String> parse(String csv) {
        Set<String> out = new LinkedHashSet<>();
        if (csv == null) return out;
        for (String s : csv.split(",")) {
            String v = s.trim().toUpperCase();
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }

    public static String join(Collection<String> zones) {
        return String.join(",", zones);
    }

    /** 需求温区是否被车辆能力覆盖（配载分区校验）。 */
    public static boolean coveredBy(String requiredCsv, String vehicleCsv) {
        return parse(vehicleCsv).containsAll(parse(requiredCsv));
    }
}
