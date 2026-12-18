package com.agent.training.resource.practice;

import com.agent.training.common.exception.BusinessException;

import java.util.Map;

/** 天气工具共用的城市坐标与 WMO 代码表。网络访问由 PublicPracticeQueries 统一处理。 */
final class WeatherSource {
    private WeatherSource() {}

    static final String PUBLIC = "https://api.open-meteo.com/v1/forecast";
    private static final Map<String, String> CITIES = Map.of(
            "杭州", "latitude=30.2741&longitude=120.1551",
            "苏州", "latitude=31.2989&longitude=120.5853",
            "南京", "latitude=32.0603&longitude=118.7969",
            "上海", "latitude=31.2304&longitude=121.4737",
            "北京", "latitude=39.9042&longitude=116.4074",
            "广州", "latitude=23.1291&longitude=113.2644");

    static String position(String city) { return CITIES.get(city); }
    static boolean supported(String city) { return CITIES.containsKey(city); }

    // WMO 天气现象代码。缺测或未知代码不能变成“晴”或“未收录”。
    static String describe(int code) {
        return switch (code) {
            case 0 -> "晴";
            case 1 -> "晴间多云";
            case 2 -> "多云";
            case 3 -> "阴";
            case 45, 48 -> "雾";
            case 51, 53, 55 -> "毛毛雨";
            case 56, 57, 66, 67 -> "冻雨";
            case 61 -> "小雨";
            case 63 -> "中雨";
            case 65 -> "大雨";
            case 71 -> "小雪";
            case 73 -> "中雪";
            case 75 -> "大雪";
            case 77 -> "雪粒";
            case 80, 81, 82 -> "阵雨";
            case 85, 86 -> "阵雪";
            case 95 -> "雷雨";
            case 96, 99 -> "雷雨伴冰雹";
            default -> throw unavailable();
        };
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "未取得可核验的明日预报，本次不计分");
    }
}
