# 平台隔离执行服务

工作流的 Python、JavaScript 和二进制文档分别由一次性 Linux 容器处理。Lab 与资源服务各持有一个仅用于对应能力的令牌，均不需要接触 Docker。多轮聊天、本地工具、MCP、数值表达式、TXT 和 Markdown 不依赖该进程。工作流协议与故障处理见[架构决策](../docs/adr/ADR-005-native-chat-sandbox-tools-documents.md)。

## 本机启动

准备 Python 3.10+、使用 Linux 容器的 Docker 和可信的本地执行账户。执行服务使用标准库，以下命令在仓库根目录用 PowerShell 7 运行。只启用文档解析可以略过两个脚本镜像的显式拉取，只启用脚本可以略过文档镜像构建。

```powershell
docker pull python@sha256:44cf1793efa7c7a476bb0f2cff81443f4a072c90c1cb127e2924933daa3e8c64
docker pull node@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070
docker build --file workflow-runner/Dockerfile.documents --tag training-documents:local workflow-runner
$env:RUNNER_DOCUMENT_IMAGE = docker image inspect training-documents:local --format '{{.Id}}'
```

为两类调用分别生成随机令牌，放进本机凭据管理器或部署环境的密钥配置。可在 PowerShell 7 使用 `[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))` 各生成一次。只启用一种能力时省略另一组变量。每个令牌只在表中的两个进程间共享，勿将其写入图、代码、共用 Nacos 配置或命令行参数。

| 进程 | 环境变量 | 用途 |
| --- | --- | --- |
| 执行服务 | `RUNNER_CODE_TOKEN` | 脚本访问令牌，32 至 128 位字母、数字、下划线或短横线 |
| 仅 Lab | `WORKFLOW_SANDBOX_URL`、`WORKFLOW_SANDBOX_TOKEN`、`WORKFLOW_SANDBOX_REVISION` | 地址 `http://127.0.0.1:8091`，与脚本令牌相同，修订默认 `1`。更换镜像、执行契约或资源策略时递增修订 |
| 执行服务 | `RUNNER_DOCUMENT_TOKEN`、`RUNNER_DOCUMENT_IMAGE` | 独立的文档令牌与上面构建的完整 `sha256:…` 镜像 ID |
| 仅资源服务 | `WORKFLOW_DOCUMENTS_URL`、`WORKFLOW_DOCUMENTS_TOKEN` | 同一地址，使用文档令牌 |

已将变量注入对应进程后，在执行服务终端运行以下命令。代码与文档可用不同地址和不同执行实例。

```powershell
$env:RUNNER_INSTANCE = 'training-local'
python -B -X utf8 workflow-runner/server.py
```

执行服务固定监听回环。默认端口 `RUNNER_PORT=8091`。实例名只允许 1 至 50 位小写字母、数字和短横线，同一 Docker 引擎上的实例必须使用不同且稳定的名字。启动会按名字清理本实例遗留的容器。保留该名字重启才能找回遗留任务。服务启动后按[本地运行说明](../docs/ops/本地运行说明.md)分别启动 Lab 和资源服务。

导入[双语言练习](../docs/examples/code-workflow.json)，输入 25，Python 先求三轮总分钟数，JavaScript 输出“三轮共 75 分钟”。导入[文档提取练习](../docs/examples/document-workflow.json)，打开文档节点，在资料集中上传 PDF 或 Word，等到“可检索”后查看分段和来源页。在“读取文档”里选择文件后，节点按已经授权的资料集和文档 ID 读取当前启用的正文，最多 64000 字符，不能读本地路径。

## 执行约束

| 范围 | 限制 |
| --- | --- |
| 执行额度 | 脚本共用 `RUNNER_CODE_SLOTS`，默认 2，可设 1 至 16。文档共用 `RUNNER_DOCUMENT_SLOTS`，默认 1，可设 1 至 4。并发 HTTP 连接上限 24，任务满时返回 429 |
| 每个容器 | 1 CPU、32 个进程、只读根文件系统、独立临时目录、UID/GID 65534、无外部网络、无主机目录挂载、清空代理配置。禁用镜像自动拉取。只从标准输入收取任务 |
| 脚本 | Python 3 或 JavaScript 的 `main(inputs)` 返回对象。最多 16 个命名输入、16 个输出，支持文本、数字、布尔和对应的一维数组。代码最长 16384 字符。请求 128 KiB、结果 64 KiB、内存 128 MiB、临时目录 12 MiB、执行时限 8 秒，含创建开销 |
| 文档 | 文件 10 MiB、结果 1.5 MiB、内存 640 MiB、临时目录 128 MiB、时限 60 秒。PDF 最多 32 页，其中至多 12 页 OCR。PNG 和 JPEG 单帧、最多 1600 万像素、单边不超过 12000。DOCX 最多 2048 项、展开总量 32 MiB、正文 XML 8 MiB |
| 分段 | 解析器正文上限 256000 个字符。入库另限每份 256 段，按页和换行切分，每段约 1000 字符，可能先达到分段上限。DOCX 按正文顺序取段落与表格，不还原排版和分页 |
| 调试 | 分别提示语法错误、缺少 `main`、运行异常、超时、超量和输出不符。可定位到源码时提供行号。脚本输出的错误字符串、源码片段和堆栈不作为提示回传 |
| 失败 | 先创建容器取得 ID，之后才启动和交付输入。完成、断连或超时后按 ID 清理。若无法确认清理结果，实例停止接单，需核对容器并重启。执行服务断连时，Lab 保留未知状态，禁止自动重复外部调用 |

执行主机需要专用账户和可信的 Docker 配置。面向公网的多租户部署应使用独立执行主机、经过验证的虚拟机或增强隔离运行时。可设置 `RUNNER_RUNTIME=runsc`，需事先由部署者安装并验证。远程部署时由执行主机的受控反向代理终止 TLS，只允许业务服务访问对应路径，并限制连接、总时限和请求体。客户端只接受 HTTPS 或回环 HTTP，禁止自动重定向及重试。不要向公网开放 Python 监听端口，不要把 Docker 套接字挂给网关、Lab、资源服务或任务容器。

## 回归

无容器时运行第一条命令检查协议、鉴权和并发隔离。完整集成测试还需上述镜像和本机 Pillow，用于生成合成图片。选择已安装、支持中文的字体，路径按本机修改。

```powershell
python -B -m unittest discover -s workflow-runner -p 'test_*.py' -v
$env:RUNNER_INTEGRATION = '1'
$env:TEST_CHINESE_FONT = 'C:\Windows\Fonts\msyh.ttc'
python -B -m unittest discover -s workflow-runner -p 'test_*.py' -v
```

[平台端到端验收](../scripts/runtime/README.md#原生扩展)会自行启动回环执行服务、配置一次性令牌，使用独立测试数据库与真实 Java 发布包。无需把本机开发密钥传给验收脚本。
