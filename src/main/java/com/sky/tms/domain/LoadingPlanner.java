package com.sky.tms.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 配载纯逻辑：装车顺序 = 配送顺序逆序（后送先装、先送后装在车门边），
 * 温区分区校验（每单需求温区 ⊆ 车辆温区能力）、超载拦截（载重/容积任一超限）。
 */
public final class LoadingPlanner {
    private LoadingPlanner() {}

    /** 一单的配载信息。 */
    public static class Item {
        public String storeCode;
        public int seq; // 配送顺序（1 起）
        public double weightKg;
        public double volume;
        public String zonesCsv;
        public Item(String storeCode, int seq, double weightKg, double volume, String zonesCsv) {
            this.storeCode = storeCode; this.seq = seq;
            this.weightKg = weightKg; this.volume = volume; this.zonesCsv = zonesCsv;
        }
    }

    public static class Result {
        /** 装车顺序（逆序后，loadSeq 从 1 起即先装）。 */
        public List<Item> loadOrder = new ArrayList<>();
        public double totalWeightKg;
        public double totalVolume;
        public double loadRate; // 载重满载率 0~1+
        public boolean overloaded;
        /** 温区不匹配的门店编码（车辆无对应温区舱）。 */
        public List<String> zoneMismatchStores = new ArrayList<>();
        public boolean ok() {
            return !overloaded && zoneMismatchStores.isEmpty();
        }
    }

    public static Result plan(List<Item> deliveryOrder, double capacityKg,
                              double capacityVolume, String vehicleZonesCsv) {
        Result r = new Result();
        List<Item> reversed = new ArrayList<>(deliveryOrder);
        Collections.reverse(reversed);
        r.loadOrder = reversed;
        for (Item it : deliveryOrder) {
            r.totalWeightKg += it.weightKg;
            r.totalVolume += it.volume;
            if (!TempZone.coveredBy(it.zonesCsv, vehicleZonesCsv)) {
                r.zoneMismatchStores.add(it.storeCode);
            }
        }
        r.totalWeightKg = RouteOptimizer.round2(r.totalWeightKg);
        r.totalVolume = RouteOptimizer.round2(r.totalVolume);
        r.loadRate = capacityKg > 0 ? RouteOptimizer.round2(r.totalWeightKg / capacityKg * 100) / 100.0 : 0;
        r.overloaded = r.totalWeightKg > capacityKg + 1e-9 || r.totalVolume > capacityVolume + 1e-9;
        return r;
    }
}
