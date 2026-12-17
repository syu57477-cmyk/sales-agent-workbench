# Sales Agent 智能销售工作台

销售在一次客户沟通后，通常要回查历史记录、确认下一步行动，再把执行结果写回客户档案。这个单体 Web 应用把这些操作放在同一个工作台，另提供带原文引用的销售资料问答。

以「星桥零售」为例，销售可以通过 Agent 查到客户正在试用库存看板，基于最近一次跟进起草任务，确认负责人和截止时间。完成任务时填入验收指标，下一次查询就能看到这条新记录。

![演示环境中的客户详情、已完成任务与跟进时间线](docs/images/customers.png)

[快速运行](#快速运行) · [系统架构](#系统架构) · [接口](#核心-rest-api) · [测试](#自动化测试) · [数据库与接口设计](docs/数据库与接口设计.md)

## 快速运行

准备 **JDK 21**，确保 `java -version` 和 `javac -version` 均为 21。首次构建需要访问 Maven Central。仓库附带 Maven Wrapper，无需另装 Maven、Node.js、数据库或模型服务。

```bash
git clone https://github.com/syu57477-cmyk/sales-agent-workbench.git
cd sales-agent-workbench
./mvnw clean package
java -jar target/sales-agent-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

Windows PowerShell 使用 `.\mvnw.cmd clean package`。等待应用启动后打开 [本地工作台](http://127.0.0.1:8088/)，或访问 [健康检查](http://127.0.0.1:8088/api/health) 查看 `status` 是否为 `ok`。

**演示模式**仅监听本机，内置 3 个模拟客户和 3 篇销售资料。数据保存在 H2 内存库，重启即重置。演示使用本地规则、字符二元组向量和内存余弦检索，回答摘录首条命中原文，不调用外部模型。

## 核心功能

| 场景 | 操作与可观察结果 |
| --- | --- |
| 客户管理 | 新增、编辑、分页浏览、按全名查询，同名客户通过编号区分。意向分为高、中、低三级。 |
| 跟进与分析 | 记录渠道、沟通内容、结果和下次跟进时间。按时间倒序浏览，生成客户概况、意向判断、行动建议、建议话术和风险提示。 |
| 查询与任务 | 在 Agent 查询中发送「查客户 星桥零售」，点击「起草跟进任务」。草稿可编辑，确认后才写入。完成时自动新增跟进记录。 |
| 知识库 | 搜索「报价」，或提交问题「试用申请的流程是什么？」。点击引用核对试用期限与审批条件。可通过 API 管理文档和重建索引。 |

### 从查询结果起草任务

![Agent 查询后展示来源跟进和可编辑任务草稿](docs/images/draft.png)

### 对照原文核查回答

![知识库问答及可点击的引用来源](docs/images/knowledge.png)

## 系统架构

```mermaid
flowchart TD
    UI[原生 JavaScript 页面] --> API[Spring MVC REST]
    API --> CRM[客户与跟进任务]
    API --> Agent[客户查询 Agent]
    Agent -->|只读工具| CRM
    API --> Analysis[客户分析]
    API --> KB[文档与检索问答]
    CRM --> SQL[MyBatis / MySQL 或 H2]
    Analysis --> SQL
    KB -->|原文与索引版本| SQL
    KB -->|文本向量化| Embed[SiliconFlow 或本地字符向量]
    KB -->|候选召回| Index[Qdrant 或内存索引]
    Agent -.-> Model[Spring AI / DeepSeek]
    Analysis -.-> Model
    KB -.-> Model
```

虚线表示可选的外部模型调用。浏览器通过同源 REST 接口访问服务，模型凭据仅在服务端配置。

| 层次 | 技术 |
| --- | --- |
| 服务端 | Java 21、Spring Boot 4.1.0、Spring MVC、Spring 事务 |
| 数据访问 | MyBatis Spring Boot Starter 4.0.0、MySQL Connector/J、H2（MySQL 兼容模式） |
| 模型与检索 | Spring AI 2.0.0、DeepSeek、SiliconFlow Embeddings、Qdrant Java Client 1.17.0 |
| 前端 | HTML、CSS、原生 JavaScript、Fetch API |
| 构建与测试 | Maven Wrapper 3.9.16、JUnit Jupiter、Spring Boot Test、MockMvc、Mockito、PowerShell |

### Agent 与数据边界

- **查询**。外部模式用 Spring AI 的 `ChatClient` 和 `ToolCallingAdvisor` 注册一个只读工具 `get_customer_by_name`。每次请求最多执行一次工具。调用工具时校验两轮模型调用，未调用时校验一轮。界面上的客户编号和名称直接来自工具结果。
- **数据范围**。工具返回编号、名称、意向、最近跟进时间及摘要。摘要替换常见邮箱与中国大陆手机号，正文最多保留 160 个 Unicode 码点。独立的客户分析接口会向模型提供客户编号、意向及最近最多 20 条跟进数据。自由文本仍可能包含敏感信息。
- **写入**。Agent 无创建、修改或删除工具。任务草稿由服务端规则从最新跟进中提取待办。界面要求人工确认，普通 REST 写接口仍可直接调用。应用没有登录或角色授权，请限制在本机使用，仅输入模拟数据。
- **资料问答**。文档按 800 个码点切片，步长 700。向量召回后去重，回查 SQL 核对文档、片段、索引版本、模型及 `READY` 状态。上下文带来源编号和长度限制，外部回答校验引用编号。缺少依据时返回「知识库中没有足够信息回答这个问题。」引用格式校验不能保证回答事实正确。

### 项目结构

```text
├── pom.xml、mvnw、mvnw.cmd、.mvn/    构建配置与包装器
├── src/main/java/sales_agent/
│   ├── controller/、dto/             HTTP 路由与请求响应
│   ├── service/                     业务规则、事务与索引协调
│   ├── entity/、mapper/              数据实体与 SQL 映射
│   ├── agent/、ai/                   只读工具、对话与客户分析
│   ├── rag/                         向量服务、检索与答案生成
│   └── demo/                        模拟数据与规则实现
├── src/main/resources/              配置、schema.sql 与 static/ 页面
├── src/test/                        自动化测试与 test 配置
├── scripts/Test-Demo.ps1            运行中服务的冒烟测试
└── docs/                            设计文档与演示截图
```

## 数据库设计

[建表脚本](src/main/resources/schema.sql) 定义 5 张表。客户与跟进记录、客户与任务、文档与片段均为一对多关系，删除父记录会级联删除对应子记录。

| 表 | 用途与约束 |
| --- | --- |
| `customers` | 客户名称、联系方式、意向等级，允许同名 |
| `customer_follow_ups` | 按客户归档每次沟通，保留结果和下次跟进时间 |
| `customer_tasks` | 负责人、截止时间、来源及完成跟进编号，按客户与请求 UUID 联合去重 |
| `knowledge_documents` | 保存原文、索引版本、模型及 PENDING / READY / FAILED 状态 |
| `knowledge_chunks` | 保存片段文本，文档编号与片段序号联合唯一 |

同一客户重复提交相同 `requestId` 和任务内容会返回已有任务，内容冲突返回 HTTP 409。完成任务时通过行锁串行处理，在同一事务中新增跟进并更新任务。以相同渠道和结果重试时复用原跟进编号。

## 核心 REST API

路径均以 `/api` 开头，表中省略此前缀。请求体使用 JSON，列表页码 `page` 从 0 开始。按 HTTP 方法与路径组合计 24 项，客户列表与按名称查询共用一路径，由参数区分。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/health`、`/demo-mode` | 进程状态与功能开关 |
| GET / POST | `/customers` | 分页或按 `name` 全名匹配、新建 |
| GET / PUT / DELETE | `/customers/{id}` | 详情、修改、删除 |
| GET / POST | `/customers/{id}/follow-ups` | 查看时间线、记录沟通 |
| POST | `/customers/{id}/ai-analysis` | 生成结构化分析 |
| POST | `/agent/chat` | 提交 `message`，返回回答、工具调用标记及客户引用 |
| GET | `/customers/{id}/tasks/draft` | 读取草稿，不写库 |
| GET / POST | `/customers/{id}/tasks` | 任务分页、确认创建 |
| POST | `/customers/{id}/tasks/{taskId}/complete` | 提交 `channel`、`result` 并回写跟进 |
| GET / POST | `/knowledge/documents` | 文档分页、新增文档 |
| GET / PUT / DELETE | `/knowledge/documents/{id}` | 查看原文、更新、删除 |
| POST | `/knowledge/documents/{id}/reindex` | 重新建立向量索引 |
| GET | `/knowledge/search`、`/knowledge/semantic-search` | 按 `query` 进行关键词或向量检索 |
| POST | `/knowledge/ask` | 提交 `question` 和可选的 `topK`（1–10，默认 5） |

启动演示后，在另一个 Bash 终端验证查询和引用。

```bash
curl -sS http://127.0.0.1:8088/api/agent/chat \
  -H 'Content-Type: application/json' -d '{"message":"查客户 星桥零售"}'

curl -sS http://127.0.0.1:8088/api/knowledge/ask \
  -H 'Content-Type: application/json' -d '{"question":"试用申请的流程是什么？","topK":3}'
```

第一条响应应包含 `toolUsed: true` 和客户引用。第二条应包含「14 天」与来源编号，可以用 `sources` 中的 `documentId` 获取原文。

## 可选部署与环境变量

只体验演示可跳过本节。使用 MySQL 时，准备独立的空数据库（建议 MySQL 8、utf8mb4），为专用账号授予该库建表、更新表结构和读写权限。应用启动时执行 [schema.sql](src/main/resources/schema.sql)，另有知识库表结构迁移逻辑。

1. 在根目录执行 `cp .env.example .env.local`。文件采用 Java Properties 格式，无需 `source`。仅非 demo、非 test 模式自动导入。
2. 填写数据库连接参数。示例关闭模型和向量服务，可以先验证客户、任务和关键词检索。若不用示例，需注意[应用默认配置](src/main/resources/application.properties)会启用外部依赖。
3. 运行 `java -jar target/sales-agent-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=8088`。此模式不预置演示数据。若使用系统环境变量，模型开关对应 `SPRING_AI_MODEL_CHAT`。

| 环境变量 | 配置说明 |
| --- | --- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | JDBC 地址、账号与密码。连接示例见 [.env.example](.env.example) |
| `SPRING_AI_MODEL_CHAT`、`DEEPSEEK_API_KEY`、`DEEPSEEK_MODEL` | 设置 `deepseek` 并提供密钥启用外部模型，默认模型名为 `deepseek-v4-flash`。设置 `none` 关闭 |
| `KNOWLEDGE_RAG_ENABLED`、`SILICONFLOW_API_KEY` | 设置 `true` 时同时配置向量服务。当前校验要求 `Qwen/Qwen3-Embedding-0.6B`，1024 维 |
| `QDRANT_HOST`、`QDRANT_API_KEY` | 仅填域名及对应密钥。要求 TLS、gRPC 端口 6334、集合 `sales_knowledge_chunks` |
| `KNOWLEDGE_MINIMUM_SCORE`、`KNOWLEDGE_MAX_CONTEXT_CODE_POINTS` | 外部模式默认相似度阈值 0.35，上下文上限 8000 码点 |

外部问答需要同时启用模型和向量服务。对尚未索引的文档调用 `reindex` 后检查状态。文档片段和检索问题会发送给向量服务，问题和召回上下文会发送给模型服务。请勿上传真实客户资料或提交本地配置。

## 自动化测试

在 JDK 21、Maven 3.9.16 和 H2 环境中执行了以下检查。测试使用独立的 `test` 配置，外部客户端通过模拟响应等方式验证。

| 检查 | 实测结果 | 主要覆盖范围 |
| --- | --- | --- |
| `./mvnw clean package` | 构建成功，31 个测试类，238 项通过，失败、错误、跳过均为 0 | 客户与跟进 API、任务重试、工具调用限制、索引版本、引用校验、异常响应与配置隔离 |
| `pwsh -NoProfile -File scripts/Test-Demo.ps1` | 20 项断言全部通过 | 实际 HTTP 请求、任务完成回写、同名客户、知识命中与无依据问答 |

只跑 Java 测试可执行 `./mvnw test`，报告位于 `target/surefire-reports/`。运行 PowerShell 脚本前需启动 demo，脚本会新增模拟数据，重启即可清除。上方截图来自运行中的 demo，已在 Chromium 中操作查询、草稿确认、任务完成和引用原文查看。

## 当前局限与后续方向

- 本次未连接真实 MySQL、DeepSeek、SiliconFlow 或 Qdrant。后续可增加 MySQL 与 Qdrant 集成测试，重点验证并发写入和索引失败恢复。
- 演示检索依赖字符重合，对同义改写的召回有限。可建立带预期来源的问答样本集，评估召回率和引用准确性。
- 接入真实业务前应增加身份认证、按客户授权、审计和发送到模型前的敏感信息过滤。
- Spring AI 2.0.0 编译时提示 `toolCallbacks` 已弃用，升级前需迁移调用方式并回归工具次数限制。

界面设计参考 [Twenty](https://github.com/twentyhq/twenty)、[Attio](https://attio.com/) 和 [Frappe CRM](https://github.com/frappe/crm)。
