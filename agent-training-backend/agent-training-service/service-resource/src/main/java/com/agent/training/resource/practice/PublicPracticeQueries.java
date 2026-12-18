package com.agent.training.resource.practice;

import com.agent.training.common.workflow.plan.PracticeDoi;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.PracticeDataClient.Receipt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.transport.ProxyProvider;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** 只发送提取过的公共标识或坐标，问题、学号、令牌以及学生图均不交给数据源。 */
@Component
public final class PublicPracticeQueries {
    private static final Logger log = LoggerFactory.getLogger(PublicPracticeQueries.class);
    private static final String CROSSREF = "https://api.crossref.org";
    private static final String GEOCODING = "https://geocoding-api.open-meteo.com";
    private static final Set<String> TOOLS = Set.of("paper.title", "sun.rise", "sun.set", "geo.locate", "geo.weather");
    private static final Pattern POINT = Pattern.compile("([0-9]{1,2}(?:\\.[0-9]{1,6})?)[,，]\\s*([0-9]{2,3}(?:\\.[0-9]{1,6})?)");
    // 同音地名不能用英文检索的第一条结果。按 GeoNames 编号查询并检查返回的城市。
    private static final Map<String, Integer> CITIES = Map.of("杭州",1808926, "苏州",1886760, "南京",1799962,
            "上海",1796236, "北京",1816670, "广州",1809858);
    private final ObjectMapper json;
    private final String local;
    private final Semaphore papers = new Semaphore(1);
    private final Semaphore weather = new Semaphore(6);
    private final WebClient client;

    public PublicPracticeQueries(ObjectMapper json,
            @Value("${practice.weather.url:" + WeatherSource.PUBLIC + "}") String endpoint,
            @Value("${practice.public-query.proxy-port:0}") int proxyPort) {
        this.json = json;
        if (WeatherSource.PUBLIC.equals(endpoint)) local = null;
        else if (endpoint.matches("http://127[.]0[.]0[.]1:[0-9]{1,5}/v1/forecast")) local = URI.create(endpoint).resolve("/").toString();
        else throw new IllegalArgumentException("不支持的实训数据服务");
        if (proxyPort < 0 || proxyPort > 65535) throw new IllegalArgumentException("公开查询代理端口无效");

        // 仅为固定公开数据源配置本机代理。内部调用、模型请求、回环验收不使用这个客户端。
        var transport = HttpClient.create().followRedirect(false).disableRetry(true);
        if (local == null && proxyPort != 0) {
            transport = transport.proxy(spec -> spec.type(ProxyProvider.Proxy.HTTP)
                    .host("127.0.0.1").port(proxyPort));
        }
        client = WebClient.builder().clientConnector(new ReactorClientHttpConnector(transport))
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(512 * 1024))
                .build();
    }

    static boolean supports(String tool) {
        return TOOLS.contains(tool);
    }

    Receipt lookup(String tool, String text) {
        if ("paper.title".equals(tool)) return title(text);
        if ("geo.weather".equals(tool)) {
            String point;
            try {
                point = coordinates(text.strip());
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException(400, invalid.getMessage());
            }
            return forecast(tool, point, null);
        }
        var names = CITIES.keySet().stream().filter(text::contains).toList();
        if (names.size() != 1) throw new BusinessException(400, "请指定一个城市，支持杭州、苏州、南京、上海、北京和广州");
        String city = names.get(0);
        if ("geo.locate".equals(tool)) {
            int id = CITIES.get(city);
            var result = read(GEOCODING, "/v1/get?id=" + id + "&language=zh", false);
            if (result.path("id").asInt(-1) != id || !"CN".equals(result.path("country_code").asText())
                    || !result.path("name").asText().startsWith(city)
                    || !result.path("latitude").isNumber() || !result.path("longitude").isNumber())
                throw unavailable("Open-Meteo", "返回的地名或坐标与查询不符");
            String point = number(result.get("latitude")) + "," + number(result.get("longitude"));
            // 学生传错参数可以自行改正。上游返回错误坐标则需要保留本次评测资格。
            try {
                return proof(tool, city, coordinates(point), "Open-Meteo · GeoNames " + id, null);
            } catch (IllegalArgumentException invalid) {
                throw unavailable("Open-Meteo", "返回的坐标超出查询区域或格式异常");
            }
        }
        return forecast(tool, city, WeatherSource.position(city));
    }

    /** 教师维护的推荐场馆只提供城市和场馆名。天气部分与坐标工具复用同一条请求链路。 */
    Receipt cityWeather(String city) {
        if (!WeatherSource.supported(city)) throw new BusinessException(400, "该城市尚未录入预报坐标");
        return forecast("geo.weather", city, WeatherSource.position(city));
    }

    private static String number(JsonNode value) {
        return value.decimalValue().stripTrailingZeros().toPlainString();
    }

    private static String coordinates(String text) {
        var pair = POINT.matcher(text);
        if (!pair.matches()) throw new IllegalArgumentException("请使用地名定位的输出，按“纬度,经度”输入，例如 31.30408,120.59538");
        var latitude = new BigDecimal(pair.group(1));
        var longitude = new BigDecimal(pair.group(2));
        if (latitude.doubleValue()<17 || latitude.doubleValue()>55 || longitude.doubleValue()<72 || longitude.doubleValue()>136)
            throw new IllegalArgumentException("请核对经纬度顺序与查询区域");
        return latitude.stripTrailingZeros().toPlainString() + "," + longitude.stripTrailingZeros().toPlainString();
    }

    private Receipt title(String text) {
        String identifier;
        try {
            identifier = PracticeDoi.single(text);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(400, invalid.getMessage());
        }
        var result = read(CROSSREF, "/works/" + identifier, true);
        // 只有 DOI 服务明确的 404 表示查无记录。超时、限流与空响应都不能进入兜底分支。
        if (result == null) return proof("paper.title", identifier, "未收录","Crossref · 404", null);
        var work = result.path("message");
        var title = work.path("title").path(0);
        if (!identifier.equalsIgnoreCase(work.path("DOI").asText()) || !title.isTextual()
                || title.asText().isBlank() || title.asText().length()>2000)
            throw unavailable("Crossref", "未返回与该 DOI 匹配的有效题名");
        return proof("paper.title", identifier, title.asText().strip(),"Crossref", null);
    }

    private Receipt forecast(String tool, String key, String cityPosition) {
        String variable = switch (tool) {
            case "sun.rise" -> "sunrise";
            case "sun.set" -> "sunset";
            case "geo.weather" -> "weather_code";
            default -> throw new IllegalArgumentException("预报工具不受支持");
        };
        String params = cityPosition == null ? "latitude=" + key.replace(",", "&longitude=") : cityPosition;
        var date = LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1);
        var daily = read("https://api.open-meteo.com", "/v1/forecast?" + params + "&daily=" + variable
                + "&forecast_days=2&timezone=Asia%2FShanghai", false).path("daily");
        for (int i=0; i<daily.path("time").size(); i++) {
            if (!date.toString().equals(daily.path("time").path(i).asText())) continue;
            var value = daily.path(variable).path(i);
            if ("geo.weather".equals(tool) && value.isIntegralNumber() && value.canConvertToInt())
                return proof(tool,key,WeatherSource.describe(value.intValue()),"Open-Meteo",date.toString());
            if (cityPosition!=null && value.isTextual()) {
                try {
                    var time = LocalDateTime.parse(value.asText());
                    if (date.equals(time.toLocalDate())) return proof(tool,key,time.format(DateTimeFormatter.ofPattern("HH:mm")),
                            "Open-Meteo",date.toString());
                } catch (java.time.format.DateTimeParseException invalid) {
                    throw unavailable("Open-Meteo", "返回的日出或日落时间格式异常");
                }
            }
        }
        throw unavailable("Open-Meteo", "未返回指定日期的有效预报");
    }

    private Receipt proof(String tool, String subject, String text, String provider, String date) {
        return new Receipt(tool,subject,List.of(subject),text,null,null,
                local==null ? provider : "本机验收服务",Instant.now().toString(),date,0);
    }

    private JsonNode read(String host, String path, boolean paper) {
        Semaphore limit = paper ? papers : weather;
        String provider = paper ? "Crossref" : "Open-Meteo";
        if (!limit.tryAcquire()) throw unavailable(provider, "查询繁忙");
        try {
            URI url = URI.create(local == null ? host + path : local + path.substring(1));
            ResponseEntity<byte[]> response;
            try {
                response = client.get().uri(url).accept(MediaType.APPLICATION_JSON)
                        .header("User-Agent", "AgentTraining/1.0 (educational lookup)")
                        .exchangeToMono(reply -> reply.toEntity(byte[].class))
                        .timeout(Duration.ofSeconds(10)).block();
            } catch (RuntimeException failure) {
                throw connectionFailure(provider, failure);
            }
            if (response == null) throw unavailable(provider, "未返回响应");
            int status = response.getStatusCode().value();
            // 只有论文查询的明确 404 能作为有效的未收录证据。限流、超时与坏响应均不可代替作答。
            if (paper && status == 404) return null;
            if (status == 429) throw unavailable(provider, "触发限流");
            if (status != 200) throw unavailable(provider, "返回 HTTP " + status);
            if (!response.hasBody()) throw unavailable(provider, "未返回数据");
            var body = json.readTree(response.getBody());
            if (body == null || !body.isObject()) throw unavailable(provider, "返回格式异常");
            return body;
        } catch (IOException invalid) {
            throw unavailable(provider, "返回格式异常");
        } finally {
            limit.release();
        }
    }

    private BusinessException connectionFailure(String provider, RuntimeException failure) {
        // 只记录异常类型。异常消息、URL、正文可能带有查询内容，不写入日志或传到前端。
        String reason = "连接失败";
        Throwable cause = failure;
        for (int depth = 0; depth < 8; depth++) {
            if (cause instanceof DataBufferLimitException) reason = "响应超出大小限制";
            if (cause instanceof TimeoutException) reason = "查询超时";
            if (cause instanceof SSLException) reason = "无法建立安全连接";
            if (cause instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                reason = "查询被中断";
            }
            if (cause.getCause() == null) break;
            cause = cause.getCause();
        }
        log.warn("公开数据请求失败 provider={} type={} cause={}", provider,
                failure.getClass().getSimpleName(), cause.getClass().getSimpleName());
        return unavailable(provider, reason);
    }

    private BusinessException unavailable(String provider, String reason) {
        String name = local == null ? provider : "本机验收服务（" + provider + "）";
        return new BusinessException(503, name + " " + reason + "，本次不计分");
    }
}
