# M02：agent-training-api（Feign 与 DTO 契约）

#Agent实训 #模块详解 #SpringCloud

---

## 一、设计背景

微服务之间若通过「各自拷贝接口定义」或「直接依赖对方 JAR 中的实现类」会导致：

1. **循环依赖风险**：A 依赖 B 的 ServiceImpl，B 又依赖 A，Maven 无法解析。
2. **契约漂移**：接口签名在调用方手写，编译期不强制与提供方一致。
3. **DTO 泛滥**：同名不同结构的「UserVO」「UserDTO」散落各服务。

**`agent-training-api`** 作为 **独立 Maven 模块**，仅包含 **Feign 接口 + 跨服务 DTO**（及少量枚举），所有 `service-*` 依赖它，通过 Feign 声明式 HTTP 调用对方，**禁止**依赖对方 `impl` 包。

**仓库路径**：`agent-training-backend/agent-training-api/`

---

## 二、模块职责边界

| 放入 api 模块 | 不放入 api 模块 |
|----------------|-----------------|
| `@FeignClient` 接口方法签名 | 各服务的 `@RestController` |
| 服务 A → 服务 B 的请求/响应 DTO | 数据库 Entity、Mapper XML |
| 跨边界枚举（如状态码共享） | 仅本服务使用的内部 VO |
| Feign 配置用到的常量（若需共享） | Dify SDK 内部类型 |

---

## 三、Feign 客户端组织方式

### 3.1 典型模式

- 每个被调服务对应 **一个或多个** Feign 接口（按领域拆分，避免单文件过大）。
- 接口上 `@FeignClient(name = "agent-service-xxx", path = "/api/...")` 与 **Nacos 注册名**、**Controller 类级别 path** 对齐。
- 消费方通过 `@Autowired` 注入 Feign 接口，在 Service 中调用。

### 3.2 与内部调用头

由 [[M01-common-公共模块与统一响应]] 所述，Feign 出站请求携带 **`X-Inner-Action: true`**，提供方跳过 `ApiResponse` 包装，消费者获得 **裸 DTO**。

### 3.3 错误路径

下游返回 500 + `ApiResponse` JSON 时，**`FeignInnerErrorDecoder`** 转为 `BusinessException`，业务代码可 `catch` 后做降级或透传。

```mermaid
flowchart LR
  Lab[service-lab] -->|Feign| Task[service-task]
  Lab -->|Feign| Exec[service-execution]
  Lab -->|Feign| User[service-user]
```

---

## 四、DTO 设计约定

1. **不可变倾向**：重要 DTO 使用 Lombok `@Builder` 或全参构造，减少并发下意外修改（视团队规范）。
2. **版本演进**：新增字段尽量 **向后兼容**；破坏性变更需同步升级所有消费者并灰度。
3. **与 PO 分离**：Entity 仅出现在提供方 service 内部；对外只暴露 DTO，避免 ORM 注解泄漏到 api 模块。

---

## 五、与 MapStruct / 对象映射

各服务在 **本模块内** 使用 MapStruct（或同类工具）完成 `Entity ↔ DTO` 转换；**api 模块中的 DTO** 作为 Feign 边界类型。论文可写一句：「持久层模型与传输层模型分离，符合分层架构实践」。

---

## 六、典型调用链示例（叙述级）

**标准演练加载任务视图**：

1. `service-lab` 的 `LabWorkflowService` / `StandardTrainingService` 需任务详情、底图、协议。
2. 通过 Feign 调用 `service-task` 暴露的查询接口，获得 `TaskDTO`（名称以仓库为准）。
3. 在 lab 内组装 `StandardTrainingViewDTO` 返回给前端。

**执行记录写入**：

1. `service-lab` 在 Dify 流结束或节点回调时，Feign 调用 `service-execution` 创建或更新 trace。

---

## 七、测试与契约保障（论文可写）

| 手段 | 说明 |
|------|------|
| 编译期检查 | Feign 方法签名与提供方 Controller 返回类型一致（需团队纪律） |
| 集成测试 | Testcontainers + 多服务启动，验证端到端 Feign |
| 契约测试（可选） | Spring Cloud Contract / Pact，适合长期演进 |

---

## 八、已知限制

- Feign 默认不适合 **大文件流式** 跨服务（语音二进制等可能走直连 lab 或由网关统一入口）。
- 超时、重试、熔断策略需在 **消费方** `application.yml` 或配置类中显式配置，避免默认值在课堂高峰下过短。

---

## 九、与论文章节对应

- **总体设计**：服务划分 + 依赖图（api 居中）。
- **详细设计**：Feign 接口清单表（可从仓库 javadoc 或扫描生成附录）。

---

## 十、仓库延伸阅读

- `agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md`
- `agent-training-backend/docs/architecture/ERROR_HANDLING.md`
- `agent-training-api/` 下各 `*Client` 接口与 `*DTO` 类

---

## 十一、Nacos 注册名与 Feign `name` 对照（论文制表）

| 微服务模块 | 典型 `spring.application.name`（以各服务 `bootstrap.yml` 为准） | Feign `name` |
|------------|----------------------------------------------------------------|--------------|
| service-task | `agent-service-task` | 同左 |
| service-lab | `agent-service-lab` | 同左 |
| service-execution | `agent-service-execution` | 同左 |
| service-user | `agent-service-user` | 同左 |
| service-dify-admin | `agent-service-dify-admin` | 同左 |

**论文注意**：注册名与路由 id（gateway）**命名空间不同**，不可混写。

---

## 十二、Feign 超时、重试与熔断（配置级）

在 **消费方** `application.yml`（或 Nacos 共享配置）中通常需关注：

```yaml
# 示例结构，具体 key 以项目为准
spring:
  cloud:
    openfeign:
      client:
        config:
          default:
            connectTimeout: 5000
            readTimeout: 120000  # SSE/长耗时接口需更大
```

**论文表述**：「默认短超时在课堂高峰或 Dify 慢响应下易误判失败；对执行类 Client 单独拉长 readTimeout。」

熔断（Resilience4j）若启用，需说明 **与业务错误** 区分：业务 500 带 JSON 应由 ErrorDecoder 处理，而非一律触发熔断。

---

## 十三、Maven 依赖方向（与答辩图）

```mermaid
flowchart BT
  subgraph services [service_modules]
    GW[service-gateway]
    LAB[service-lab]
    TASK[service-task]
  end
  API[agent-training-api]
  COM[agent-training-common]
  LAB --> API
  LAB --> COM
  TASK --> API
  TASK --> COM
  GW --> COM
```

**gateway** 可能主要依赖 common + 自身配置；**业务服务** 依赖 **api + common**，不依赖其它 service 的 `impl`。

---

## 十四、DTO 版本演进策略（论文「可维护性」）

| 策略 | 说明 |
|------|------|
| 加字段默认可空 | 老消费者反序列化不失败 |
| 新接口新路径 | `/api/v2/...` 与 Feign 新接口并行 |
| 弃用字段标注 `@Deprecated` | JavaDoc 说明替代方案 |

---

## 十五、典型反模式（刻意避免）

- 在 lab 的 Service 里 `new RestTemplate` 手写 URL 调 task：绕过 Feign 与注册中心，**不可行**。
- api 模块依赖 MyBatis 注解：破坏 **无 ORM** 的纯净契约层。

---

## 十六、从接口清单生成论文附录

可用脚本扫描 `agent-training-api` 下所有 `*Client.java` 的方法签名，导出为 **「附录 A：微服务间 Feign 接口一览」**，答辩时备查。
