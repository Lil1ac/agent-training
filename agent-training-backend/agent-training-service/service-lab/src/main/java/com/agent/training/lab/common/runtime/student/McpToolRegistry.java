package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.resource.client.PracticeDataClient;
import org.springframework.beans.factory.annotation.Autowired;
import com.agent.training.common.workflow.plan.PracticeWorld;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.ToolCatalog.Signature;
import com.agent.training.common.workflow.plan.WorkflowPlan.Kind;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 可公开签名和部署信息分离。仅登记经过部署者确认、允许所有学员使用的只读工具。 */
@Component
@ConfigurationProperties(prefix = "workflow.mcp")
public final class McpToolRegistry {
    private volatile Map<String, Tool> registered = Map.of();
    private final McpTransport transport = new McpTransport();
    private static final Set<String> QUERY_TOOLS = Set.of("travel.weather", "travel.hours",
            "library.stock", "library.policy", "campus.rules", "paper.title", "sun.rise", "sun.set", "geo.locate", "geo.weather");
    private final PracticeDataClient data;

    @Autowired
    public McpToolRegistry(PracticeDataClient data) {
        this.data = java.util.Objects.requireNonNull(data);
    }

    // 单元测试直接构造的本地执行器没有 Spring 服务。部署时只使用上面的构造器，异常不能切回样例数据。
    public McpToolRegistry() {
        this.data = null;
    }

    public record Tool(URI url, String remoteName, String description, Map<String, String> inputs,
                       String token, String revision, int timeoutSeconds, boolean readOnly) {
        public Tool {
            token = token == null ? "" : token;
            inputs = inputs == null ? Map.of() : Map.copyOf(inputs);
            if (url == null || url.getHost() == null || url.getUserInfo() != null || url.getQuery() != null
                    || url.getFragment() != null || !"https".equals(url.getScheme()) && !("http".equals(url.getScheme())
                    && Set.of("127.0.0.1", "[::1]").contains(url.getHost())) || !readOnly
                    || remoteName == null || !remoteName.matches("[a-zA-Z0-9_.-]{1,128}")
                    || description == null || description.isBlank() || description.length() > 256
                    || revision == null || revision.isBlank() || revision.length() > 128
                    || timeoutSeconds < 1 || timeoutSeconds > 30 || inputs.size() > 8
                    || !token.matches("[!-~]{0,4096}")) {
                throw new IllegalArgumentException("请检查 MCP 只读工具的注册配置");
            }
            inputs.forEach((key, kind) -> {
                if (!key.matches("[a-zA-Z_][a-zA-Z_0-9-]{0,63}")
                        || Set.of("prototype", "__proto__", "constructor").contains(key)
                        || !Set.of("string", "number", "boolean").contains(kind)) {
                    throw new IllegalArgumentException("MCP 工具参数名称或类型无效");
                }
            });
        }

        @Override public String toString() { return "MCP 注册工具"; }

        Signature signature(String name) {
            var args = new TreeMap<String, Kind>();
            inputs.forEach((field, kind) -> args.put(field, switch (kind) {
                case "number" -> Kind.NUMBER;
                case "boolean" -> Kind.BOOLEAN;
                default -> Kind.TEXT;
            }));
            return new Signature(name, description, Map.copyOf(args), Map.of("text", Kind.TEXT));
        }

        String fingerprint() {
            // 令牌可轮换而不进入数据库。服务实现或权限变化时部署者同时递增 revision。
            return WorkflowDag.fingerprint(McpTransport.VERSION, url.toASCIIString(), remoteName, description,
                    new TreeMap<>(inputs).toString(), revision, Integer.toString(timeoutSeconds));
        }
    }

    public void setTools(Map<String, Tool> tools) {
        if (tools.size() > 32) throw new IllegalArgumentException("MCP 工具数量超出限制");
        var copy = new TreeMap<String, Tool>();
        tools.forEach((alias, tool) -> {
            String name = "mcp." + alias;
            if (!ToolCatalog.external(name)) throw new IllegalArgumentException("MCP 工具别名格式错误");
            copy.put(name, tool);
        });
        registered = Map.copyOf(copy);
    }

    public List<Signature> list() {
        var result = new ArrayList<>(ToolCatalog.list());
        new TreeMap<>(registered).forEach((key, service) -> result.add(service.signature(key)));
        return List.copyOf(result);
    }

    /** 每个 Agent 和 Tool 只得到自己声明过的工具集合，不共享其他节点的权限。 */
    Bound bind(List<String> names) {
        return new Bound(names, registered, null, null);
    }

    Bound grading(List<String> names, TrajectorySpec rule) {
        return grading(names, rule, null);
    }

    Bound grading(List<String> names, TrajectorySpec rule, PracticeWorld world) {
        if (rule == null && names.stream().anyMatch(ToolCatalog::external)) {
            throw new IllegalArgumentException("禁止在隐藏用例中调用外部服务");
        }
        return new Bound(names, registered, rule, world);
    }

    final class Bound {
        private final Map<String, Signature> allowed = new LinkedHashMap<>();
        private final Map<String, Tool> remote = new TreeMap<>();

        private final TrajectorySpec simulation;
        private final PracticeWorld world;
        private GradingUsage usage;

        void observe(GradingUsage usage) { this.usage = usage; }

        private Bound(List<String> names, Map<String, Tool> snapshot, TrajectorySpec simulation, PracticeWorld world) {
            this.simulation = simulation;
            this.world = world;
            for (String name : names) {
                if (!ToolCatalog.external(name)) {
                    allowed.put(name, ToolCatalog.signature(name));
                    continue;
                }
                var tool = snapshot.get(name);
                if (tool == null) throw new IllegalArgumentException("第三方工具尚未注册或已停用，请重新选择");
                allowed.put(name, tool.signature(name));
                remote.put(name, tool);
                if (simulation != null) {
                    var mocks = simulation.paths().stream().flatMap(List::stream)
                            .filter(a -> name.equals(a.tool())).toList();
                    if (mocks.isEmpty()) throw new IllegalArgumentException("缺少模拟工具响应");
                    for (var mock : mocks) checked(name, mock.arguments());
                }
            }
        }

        Signature signature(String name) {
            var value = allowed.get(name);
            if (value == null) throw new IllegalArgumentException("此节点没有使用该工具的权限");
            return value;
        }

        String revision() {
            var parts = new ArrayList<String>();
            remote.forEach((name, tool) -> {
                parts.add(name);
                parts.add(tool.fingerprint());
            });
            return remote.isEmpty() ? null : WorkflowDag.fingerprint(parts.toArray(String[]::new));
        }

        ObjectNode invoke(String name, JsonNode args) {
            signature(name);
            var tool = remote.get(name);
            // 有独立环境的用例必须从冻住的数据读取，不能把隐藏查询发给默认教学数据服务。
            if (world == null && data != null && QUERY_TOOLS.contains(name)) {
                if (args == null || !args.isObject() || args.size() != 1 || !args.path("text").isTextual())
                    throw new IllegalArgumentException("请输入工具查询文本");
                String request = args.path("text").asText();
                var receipt = data.lookup(new PracticeDataClient.Query(name,request));
                if (receipt == null || !name.equals(receipt.tool()) || receipt.text() == null || receipt.provider() == null)
                    throw new IllegalStateException("工具数据来源无法核对");
                // 只把业务值交给模型。独立保存的查询凭据不来自模型或学生图。
                if (usage != null) usage.observe(request,receipt);
                return JsonNodeFactory.instance.objectNode().put("text", receipt.text());
            }
            if (tool == null) return ToolCatalog.invoke(name, args, world);
            var checked = checked(name, args);
            // 模拟未命中也只返回本地观察，绝不降级为真实请求。判分时不能把未命中当作证据。
            if (simulation != null) {
                var text = simulation.response(name, checked);
                return text == null ? JsonNodeFactory.instance.objectNode().put("unmatched", true)
                        : JsonNodeFactory.instance.objectNode().put("text", text);
            }
            return transport.invoke(tool, checked);
        }

        private ObjectNode checked(String name, JsonNode args) {
            var signature = signature(name);
            if (remote.get(name) != registered.get(name) || args == null || !args.isObject()
                    || args.size() != signature.inputs().size()) {
                throw new IllegalArgumentException("第三方工具已变更或参数不匹配");
            }
            var checked = JsonNodeFactory.instance.objectNode();
            signature.inputs().forEach((key, kind) -> checked.set(key, ToolCatalog.externalValue(kind, args.get(key))));
            return checked;
        }
    }
}
