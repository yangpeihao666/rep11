package com.sky.tms.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 路径优化纯逻辑（无 DB/框架依赖，可单测）：最近邻构造 + 2-opt 改进。
 * 距离用 haversine 直线距离（演示口径，无地图路网服务；生产可换路网距离矩阵，算法不变）。
 * 线路为闭合回路：配送中心出发 -> 各门店 -> 回配送中心。
 * 时间窗评估：早到等待（计入工时）、晚到标记 late（生成计划时尽量避开，手工改序时提示）。
 */
public final class RouteOptimizer {
    private RouteOptimizer() {}

    /** 一个停靠点：坐标 + 时间窗（当日分钟数）+ 卸货时长 + 载荷。 */
    public static class Stop {
        public String storeCode;
        public double lat;
        public double lng;
        public int windowStartMin;
        public int windowEndMin;
        public int unloadMinutes;
        public double weightKg;
        public double volume;
        public Stop(String storeCode, double lat, double lng, int windowStartMin,
                    int windowEndMin, int unloadMinutes, double weightKg, double volume) {
            this.storeCode = storeCode; this.lat = lat; this.lng = lng;
            this.windowStartMin = windowStartMin; this.windowEndMin = windowEndMin;
            this.unloadMinutes = unloadMinutes; this.weightKg = weightKg; this.volume = volume;
        }
    }

    /** 一条线路的评估结果：总里程、各站 ETA（当日分钟）、晚到站数、总时长（含等待/卸货/返程）。 */
    public static class Evaluation {
        public double totalDistanceKm;
        public List<Integer> etaMinutes = new ArrayList<>();
        public List<Double> legDistanceKm = new ArrayList<>();
        public int lateCount;
        public int totalMinutes;
        public boolean feasible(int maxDriverMinutes) {
            return lateCount == 0 && totalMinutes <= maxDriverMinutes;
        }
    }

    /** haversine 直线距离（km）。 */
    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** 闭合回路总里程：中心 -> stops 顺序 -> 中心。 */
    public static double routeDistanceKm(double depotLat, double depotLng, List<Stop> stops) {
        double total = 0;
        double curLat = depotLat, curLng = depotLng;
        for (Stop s : stops) {
            total += distanceKm(curLat, curLng, s.lat, s.lng);
            curLat = s.lat; curLng = s.lng;
        }
        total += distanceKm(curLat, curLng, depotLat, depotLng);
        return total;
    }

    /** 最近邻构造：每步选离当前位置最近的未访门店（基线算法，2-opt 在此之上改进）。 */
    public static List<Stop> nearestNeighbor(double depotLat, double depotLng, List<Stop> stops) {
        List<Stop> remaining = new ArrayList<>(stops);
        List<Stop> route = new ArrayList<>();
        double curLat = depotLat, curLng = depotLng;
        while (!remaining.isEmpty()) {
            Stop best = null;
            double bestDist = Double.MAX_VALUE;
            for (Stop s : remaining) {
                double d = distanceKm(curLat, curLng, s.lat, s.lng);
                if (d < bestDist) { bestDist = d; best = s; }
            }
            route.add(best);
            remaining.remove(best);
            curLat = best.lat; curLng = best.lng;
        }
        return route;
    }

    /**
     * 2-opt 改进：反复尝试反转任意子段，里程变短就接受，直到无改进（局部最优）。
     * 只接受严格变短，保证结果不劣于输入（最近邻基线）；门店数小（单车一趟），O(n^2) 每轮足够。
     */
    public static List<Stop> twoOpt(double depotLat, double depotLng, List<Stop> stops) {
        List<Stop> route = new ArrayList<>(stops);
        double best = routeDistanceKm(depotLat, depotLng, route);
        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 0; i < route.size() - 1 && !improved; i++) {
                for (int j = i + 1; j < route.size(); j++) {
                    List<Stop> candidate = new ArrayList<>(route);
                    // 反转子段 [i, j]
                    for (int a = i, b = j; a < b; a++, b--) {
                        Stop tmp = candidate.get(a);
                        candidate.set(a, candidate.get(b));
                        candidate.set(b, tmp);
                    }
                    double dist = routeDistanceKm(depotLat, depotLng, candidate);
                    if (dist < best - 1e-9) {
                        route = candidate;
                        best = dist;
                        improved = true;
                        break;
                    }
                }
            }
        }
        return route;
    }

    /** 优化入口：最近邻构造后 2-opt 改进。 */
    public static List<Stop> optimize(double depotLat, double depotLng, List<Stop> stops) {
        return twoOpt(depotLat, depotLng, nearestNeighbor(depotLat, depotLng, stops));
    }

    /**
     * 时间窗/工时评估：departMin 出发，按车速行驶，早到等到窗开，卸货后去下一站，最后返中心。
     * lateCount>0 或 totalMinutes 超上限即不可行（生成计划时据此拆车/剔除，手工改序时拦截提示）。
     */
    public static Evaluation evaluate(double depotLat, double depotLng, List<Stop> stops,
                                      int departMin, double avgSpeedKmh) {
        Evaluation ev = new Evaluation();
        double curLat = depotLat, curLng = depotLng;
        int clock = departMin;
        for (Stop s : stops) {
            double leg = distanceKm(curLat, curLng, s.lat, s.lng);
            ev.legDistanceKm.add(round2(leg));
            ev.totalDistanceKm += leg;
            clock += (int) Math.ceil(leg / avgSpeedKmh * 60);
            if (clock < s.windowStartMin) clock = s.windowStartMin; // 早到等待
            if (clock > s.windowEndMin) ev.lateCount++;
            ev.etaMinutes.add(clock);
            clock += s.unloadMinutes;
            curLat = s.lat; curLng = s.lng;
        }
        double back = distanceKm(curLat, curLng, depotLat, depotLng);
        ev.totalDistanceKm += back;
        clock += (int) Math.ceil(back / avgSpeedKmh * 60);
        ev.totalDistanceKm = round2(ev.totalDistanceKm);
        ev.totalMinutes = clock - departMin;
        return ev;
    }

    /** 容量校验：总载重/容积不超车辆上限。 */
    public static boolean capacityOk(List<Stop> stops, double capacityKg, double capacityVolume) {
        double w = 0, v = 0;
        for (Stop s : stops) { w += s.weightKg; v += s.volume; }
        return w <= capacityKg + 1e-9 && v <= capacityVolume + 1e-9;
    }

    public static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** "HH:mm" -> 当日分钟数；非法返回 -1。 */
    public static int toMinutes(String hhmm) {
        if (hhmm == null) return -1;
        String[] p = hhmm.trim().split(":");
        if (p.length != 2) return -1;
        try {
            int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 当日分钟数 -> "HH:mm"（可超 24h 截断显示，演示口径）。 */
    public static String toHhmm(int minutes) {
        int m = Math.max(0, minutes);
        return String.format("%02d:%02d", (m / 60) % 24, m % 60);
    }
}
