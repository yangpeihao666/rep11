package com.sky.tms.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 单趟成本与门店分摊纯逻辑：
 * 成本 = 油耗（里程×油耗/100×油价）+ 高速费（里程×单价）+ 司机工时（工时×时薪）；
 * 按门店载重占比分摊，尾差用最大余数法补到分摊额最大的一家，保证分摊合计 == 总成本（财务对账）。
 */
public final class CostCalculator {
    private CostCalculator() {}

    public static class Cost {
        public BigDecimal distanceKm;
        public BigDecimal fuelLiters;
        public BigDecimal fuelCost;
        public BigDecimal tollCost;
        public BigDecimal driverHours;
        public BigDecimal driverCost;
        public BigDecimal totalCost;
    }

    public static Cost calculate(BigDecimal distanceKm, int driverMinutes,
                                 BigDecimal fuelPer100km, BigDecimal fuelPrice,
                                 BigDecimal tollPerKm, BigDecimal wagePerHour) {
        Cost c = new Cost();
        c.distanceKm = money(distanceKm);
        c.fuelLiters = distanceKm.multiply(fuelPer100km)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        c.fuelCost = money(c.fuelLiters.multiply(fuelPrice));
        c.tollCost = money(distanceKm.multiply(tollPerKm));
        c.driverHours = new BigDecimal(driverMinutes)
                .divide(new BigDecimal("60"), 2, RoundingMode.HALF_UP);
        c.driverCost = money(c.driverHours.multiply(wagePerHour));
        c.totalCost = c.fuelCost.add(c.tollCost).add(c.driverCost);
        return c;
    }

    /**
     * 按权重分摊 total（保留 2 位）：先按占比取整到分，尾差加到权重最大项。
     * weights 全零时均摊。返回与 weights 等长的分摊额列表，合计严格等于 total。
     */
    public static List<BigDecimal> allocate(BigDecimal total, List<BigDecimal> weights) {
        List<BigDecimal> out = new ArrayList<>();
        if (weights.isEmpty()) return out;
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal w : weights) sum = sum.add(w == null ? BigDecimal.ZERO : w);
        int maxIdx = 0;
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < weights.size(); i++) {
            BigDecimal w = weights.get(i) == null ? BigDecimal.ZERO : weights.get(i);
            if (w.compareTo(weights.get(maxIdx) == null ? BigDecimal.ZERO : weights.get(maxIdx)) > 0) {
                maxIdx = i;
            }
            BigDecimal share = sum.signum() == 0
                    ? total.divide(new BigDecimal(weights.size()), 2, RoundingMode.HALF_UP)
                    : total.multiply(w).divide(sum, 2, RoundingMode.HALF_UP);
            out.add(share);
            allocated = allocated.add(share);
        }
        // 尾差（分级）补到权重最大项，保证合计 == total
        BigDecimal diff = total.subtract(allocated);
        if (diff.signum() != 0) {
            out.set(maxIdx, out.get(maxIdx).add(diff));
        }
        return out;
    }

    public static BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v.setScale(2, RoundingMode.HALF_UP);
    }
}
