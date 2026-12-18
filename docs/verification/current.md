# 当前版本验证与维护记录

全新部署使用同版源码和应用镜像。[最新正式版](https://github.com/WangJinyangX/CampusEats/releases/latest) · [启动与升级](../platform-deployment.md)

## v1.2.1 · MySQL 安全更新

2026-12-14 发布 v1.2.1，标签与公开应用镜像对应提交 [`895e52a`](https://github.com/WangJinyangX/CampusEats/commit/895e52aaf3ea593303454377d16665f03a31c036)。Flyway 保持 V25，前端与小程序构建版本沿用 1.2.0，Java 构建元数据沿用 1.1.1。[变更记录](../../CHANGELOG.md#v121--mysql-安全更新)

本地隔离库从 MySQL 8.4.13 升级至 8.4.13.1，原记录读取及新增写入通过。新旧服务端的 `SELECT VERSION()` 均返回 `8.4.13`，`version_with_update` 从 `8.4.13.0` 变为 `8.4.13.1`。按[升级流程](../platform-deployment.md)选择原项目，核对服务端 RPM、原卷和数据。

本地浏览器回归在隔离环境延迟订单请求，确认售后记录先返回时“申请平台介入”暂不可用。订单刷新完成后可提交申请，平台批准后模拟退款仅成功一次。

| 范围 | 发布时的验证结果 |
| --- | --- |
| 源码与构建 | [主线 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/49269440870)和[标签 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/49274219199)各通过 372 项后端测试和 100 项浏览器测试（99 项常规回归、1 项独立渠道对账），双实例与独立恢复验证通过。 |
| 安全与质量 | [主线安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/49269440660)和[标签安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/49274219286)通过。主线四个镜像的系统包与 Java 依赖共五项扫描、两端 npm 审计均未报告漏洞。CodeQL 既有发现见[审阅说明](../security-review.md)。 |
| 公开镜像 | [镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/49278815511)后，按摘要匿名拉取 Server 和 Web，核对源码提交、配置和层顺序。搭配同批 CI 的 MySQL、Redis 在隔离空卷启动，接口冒烟和 9 项浏览器回归通过，包含售后修复。渠道对账专项仅在 CI 专用环境验证。 |
| 本机日常 | 部署主线 CI 四服务制品，沿用原三个卷、端口和非镜像配置。核对 69 张表的原列及原主键记录、10 个原上传文件和 Redis 持久化状态。健康、冒烟和运维检查通过后恢复停机。 |

镜像摘要和隔离验收范围见 [v1.2.1 Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.2.1) 与[验收回执](https://github.com/WangJinyangX/CampusEats/releases/download/v1.2.1/campuseats-v1.2.1-verification.json)。写入式回归使用隔离数据和模拟资金。真实微信支付与身份、腾讯云服务、小程序真机及生产流量仍需单独验收。

## v1.2.0 · 跨店点餐与角色工作台

2026-12-12 发布 v1.2.0，标签和公开应用镜像对应提交 [`11b666d`](https://github.com/WangJinyangX/CampusEats/commit/11b666d4f7829167883f1a6e9c546ca16cf80c0f)。员工端、用户端与小程序构建版本为 1.2.0。Java 构建元数据为 1.1.1，Flyway 保持 V25。交付身份以实际发布标签、源码提交与镜像摘要为准。[变更记录](../../CHANGELOG.md#v120--跨店点餐与角色工作台)

在 Windows 隔离环境中，使用 H5 和模拟资金完成默认地址设置、跨校区选餐、分店加购、按店选择配送或自取、合并报价、付款及履约状态筛选。使用 320、375、390、768 和 1440 像素宽的浏览器视口检查用户端和工作台。小程序编译、模拟支付及隔离验收不能替代真实微信、腾讯云和生产环境验证。

以下结果对应 v1.2.0 发布时的应用提交。后续文档提交的检查单独记录。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | [主线 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48980068640)和[标签 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48982396362)各通过 372 项后端测试、100 项浏览器测试（99 项常规回归、1 项独立渠道对账），双实例与独立恢复验证通过。 |
| 安全与质量 | [主线安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/48980068612)和[标签安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/48982396355)通过。发布时主线的四个镜像系统包与 Java 依赖共五项扫描均未发现漏洞。 |
| 公开镜像 | [镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/48985561071)后，按摘要匿名拉取 Server 与 Web，核对配置、层顺序及源码提交。搭配同批 CI 的 MySQL 和 Redis 在独立空卷启动，Flyway V25、接口冒烟和 8 条浏览器用例通过。 |
| 本机日常 | 使用主线 CI 的四服务制品，沿用三个业务卷、原端口和非镜像配置。核对 69 张表的原字段及主键记录、10 个原上传文件和 Redis 持久化状态。健康、冒烟及运维检查通过后恢复停机。 |

详细证据见 [v1.2.0 Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.2.0) 和[验收回执](https://github.com/WangJinyangX/CampusEats/releases/download/v1.2.0/campuseats-v1.2.0-verification.json)。

## v1.1.6 · 渠道对账与测试隔离

2026-12-12 发布 v1.1.6，标签与公开应用镜像对应提交 `8ff0761`。Flyway 目标为 V25，Java 和小程序的构建元数据为 1.1.1。[变更记录](../../CHANGELOG.md#v116--渠道对账与测试隔离)

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 主线与标签各通过 372 项后端测试和 97 项浏览器测试（96 项常规回归、1 项独立渠道对账专项），完成管理端、H5、小程序构建、接口契约、双实例和独立恢复验证。[主线 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48967390193) · [标签 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48969677469) |
| 安全与质量 | 更新 Web 的 Nginx 和 MySQL 镜像的 OpenSSL 后，四个镜像的系统包和 Server 的 Java 依赖扫描均通过。[主线安全 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48967390238) · [标签安全 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48969677454) |
| 公开镜像 | 在 Windows Docker Desktop / WSL2 按 `linux/amd64` 摘要匿名拉取 Server、Web，核对源码提交、配置摘要和有序解压层。与同次主线 CI 的 MySQL、Redis 在隔离空卷启动，四服务健康，Flyway 初始化至 V25，接口冒烟通过。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/48971960805) · [验收回执](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.6/campuseats-v1.1.6-verification.json) |
| 公开镜像业务 | Chromium 通过 5 条隔离用例，覆盖渠道对账、翻页、支付重查与角色权限，以及跨校区合单、配送与自取、模拟退款、评价、优惠券与收藏。使用合成数据和模拟资金。 |
| 本机日常 | 四服务升级至同批主线 CI 制品，保留原三个业务卷和非镜像配置。复核 69 张表的原字段与主键记录、10 个原上传文件及依赖升级前后的 Redis 状态。独立恢复、冒烟与运维检查通过，验收后四服务恢复停止。 |

微信真实资金与身份、腾讯云服务、小程序真机及生产多实例仍需按[接入指南](../production-readiness.md)单独验收。

## v1.1.5 · 告警与支付异常诊断

2026-12-11 发布 v1.1.5，发布标签和公开应用镜像对应提交 `caf4a9c`。Flyway 迁移目标为 V25，Java 和小程序的构建版本为 1.1.1。发布页列出 Server、Web 的不可变摘要及四个校验附件。[Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.1.5)

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 主线及标签应用 CI 各通过 366 项后端测试与 96 项浏览器测试，完成管理端、H5 与小程序构建、接口契约、双实例及独立备份恢复验证。[主线 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48574087206) · [标签 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48580397095) |
| 安全与质量 | 主线及标签安全 CI 通过。MySQL 镜像更新 GLib、Zstandard 和 RPM 后，四镜像扫描通过。发布时复核的 CodeQL、Dependabot 和秘密扫描未解决项均为 0。[主线安全 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48574087990) · [标签安全 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/48580397080) |
| 公开镜像 | 在 Windows Docker Desktop / WSL2 按 `linux/amd64` 摘要匿名拉取 Server、Web，校验配置摘要和有序解压层与主线 CI 一致。使用同批 MySQL、Redis 在隔离空卷启动四服务，Flyway 初始化到 V25，冒烟通过。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/48692255916) · [验收回执](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.5/campuseats-v1.1.5-verification.json) |
| 公开镜像业务 | Chromium 通过两条隔离用例，覆盖支付异常详情、管理员重查与店长权限限制，以及跨校区合单、配送、自取和退款。使用合成业务数据及模拟资金。 |
| 本机日常 | 2026-12-11 将四服务升级为同次主线 CI 制品，沿用原三个业务卷和非镜像配置，Flyway 继续使用 V25。核对 69 张表的原有字段和主键记录及 10 个上传文件。独立恢复、接口冒烟和运维检查通过，用户端与工作台入口均可访问。复验后四服务恢复停止。 |

### 发布前专项验证

缓存与控制 Redis 的慢响应、断连和恢复场景覆盖菜单降级、本地限流、关键写入拒绝及恢复后的下单幂等。Prometheus 回归验证采集有效性指标缺失时的告警，隔离 Alertmanager 验证触发与恢复的通知投递。签名渠道夹具覆盖原支付单号重查及重复落账拦截。

本机候选在独立源码快照和 Testcontainers 中完成一次 `mvn -B -ntp clean verify`，通过 366 项测试并完成 JAR 打包与 SBOM 校验。临时源码和构建产物按本机维护要求回收。真机登录、实际微信资金、腾讯云服务和生产多实例仍按[接入指南](../production-readiness.md)验收。

## v1.1.4 · 地址、售后与依赖修复

2026-12-06 发布 v1.1.4。H5 等待校区加载后才开放新增地址，避免过早请求楼栋导致会话清除。员工工作台在正在刷新售后列表时禁用处理按钮。前端依赖和 MySQL 镜像的 Oracle Linux 补丁见[变更记录](../../CHANGELOG.md)。应用制品来自 `200297a`，Flyway 仍为 V25，应用及小程序构建元数据为 1.1.1。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 361 项后端测试、96 项浏览器测试、接口契约、双实例、独立恢复和四镜像扫描通过。[master CI](https://github.com/WangJinyangX/CampusEats/actions/runs/47612562822) · [Tag CI](https://github.com/WangJinyangX/CampusEats/actions/runs/47614933466) |
| 安全与质量 | master、Tag 安全检查通过。2026-12-06 复核 CodeQL、Dependabot 和秘密扫描的未解决告警均为 0。[master 安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/47612562847) · [Tag 安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/47614933444) |
| 公开镜像 | Server、Web 按 `linux/amd64` 摘要匿名拉取，配置摘要和解压层与同次 CI 制品一致。全新隔离数据卷完成初始化、冒烟及两条浏览器旅程，覆盖 H5 地址、跨校区合单、模拟支付与退款、配送和履约超时跟进。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/47615305932) · [验证附件](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.4/campuseats-v1.1.4-verification.json) |
| 本机日常 | 四服务换为同次 CI 制品，沿用原 MySQL、Redis 和上传卷及非镜像配置。复核 69 张原表与 10 个上传文件。冷启动通过冒烟、运营检查和平台管理员、用户的只读浏览器复验，随后四服务恢复停止。 |

## v1.1.3 · 镜像与依赖安全更新

2026-12-02 发布 v1.1.3。Server 使用 Tomcat 11.0.29 与 Temurin JRE 21.0.13.1+2，Web 使用 Node.js 24.22.3 构建并保留 Nginx 1.30.8-r1。前端依赖及 MySQL、Redis 镜像系统包更新见[变更记录](../../CHANGELOG.md)。Flyway 继续使用 V25，应用构建元数据为 1.1.1。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 361 项后端、96 项浏览器测试、双实例、独立恢复和四镜像扫描通过。[master CI](https://github.com/WangJinyangX/CampusEats/actions/runs/46819254929) · [Tag CI](https://github.com/WangJinyangX/CampusEats/actions/runs/46823745767) |
| 安全与质量 | master 和 Tag 安全检查通过。2026-12-02 复核 CodeQL、Dependabot 和秘密扫描的未解决告警均为 0，保留既有审阅处置。两个公开摘要与日常 MySQL、Redis 内容摘要使用 Trivy 0.76.0 复扫，五项 OS/JAR 门禁发现数均为 0。[master 安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/46819254922) · [Tag 安全检查](https://github.com/WangJinyangX/CampusEats/actions/runs/46823745665) · [审阅范围](../security-review.md) |
| 公开镜像 | Java 和 Web 按摘要匿名拉取，配置摘要和解压层与 CI 制品相符。在独立空测试卷上通过首次初始化、默认店铺模拟支付及自取核销。浏览器另实测跨校区合单、配送、自取及分次模拟退款，订单变价触发重新报价，越权请求被拒绝。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/46824909001) · [验证附件](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.3/campuseats-v1.1.3-verification.json) |
| 源码首次启动 | 在 Windows Docker Desktop / WSL2 独立环境重新克隆 v1.1.3，构建四个 `linux/amd64` 镜像，从空卷初始化并通过冒烟和默认店铺首单验收。[源码 Docker 启动步骤](../../README.md#从源码构建-docker-镜像) |

## v1.1.2 · Web 安全补丁

2026-11-28 发布 v1.1.2。Web 镜像包含 `nginx 1.30.8-r1`，修复 CVE-2026-132779。Flyway 继续使用 V25。Java 和 Web 直接使用应用提交 `6b33aa4f8ccd78e4d93067b6d296f73cffa7a0a4` 的已通过 CI 制品，应用和小程序构建元数据仍为 1.1.1。[Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.1.2)。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 361 项后端、96 项浏览器测试、双实例、独立恢复和四镜像扫描通过，Web 漏洞扫描发现数为 0。[master CI](https://github.com/WangJinyangX/CampusEats/actions/runs/46132028906) · [Tag CI](https://github.com/WangJinyangX/CampusEats/actions/runs/46134117734) |
| 安全与质量 | [master 安全质量](https://github.com/WangJinyangX/CampusEats/actions/runs/46132028845)和 [Tag 安全质量](https://github.com/WangJinyangX/CampusEats/actions/runs/46134117716)通过。 |
| 公开镜像 | `linux/amd64` 的 Java 和 Web 镜像按不可变摘要匿名拉取，配置摘要和有序解压层匹配原 CI，在空测试卷上通过冒烟和 8 项浏览器检查，订单和资金使用模拟演示数据。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/46134839744) · [验证附件](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.2/campuseats-v1.1.2-verification.json) |

## v1.1.1 · 日常维护补丁

2026-11-25 发布 v1.1.1。Java 和 Web 镜像来自应用提交 `fe43ac026be284b423112159f18c5d6293427425`，验证平台为 `linux/amd64`。[版本与镜像摘要](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.1.1)。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 应用 CI 通过 361 项后端测试、96 项浏览器测试，失败和跳过均为 0。管理端、H5、微信小程序构建，实时接口契约、双实例和独立恢复检查通过。[master CI](https://github.com/WangJinyangX/CampusEats/actions/runs/45537243332) · [Tag CI](https://github.com/WangJinyangX/CampusEats/actions/runs/45540183153)。 |
| 安全与质量 | CodeQL 工作流和四镜像扫描通过。发布时三类未解决告警均为 0，原有 9 条已审阅发现继续保留。[安全质量 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/45537243322) · [审阅说明](../security-review.md)。 |
| 公开镜像 | Java、Web 以不可变摘要匿名拉取，配置摘要和解压层顺序与 CI 制品一致。用空测试卷启动四服务后通过 8 项浏览器检查，其中包含取餐码重置、刷新和核销、跨店配送、退款及异常提示。测试使用合成数据和模拟资金。[镜像推广](https://github.com/WangJinyangX/CampusEats/actions/runs/45540432832) · [验证附件](https://github.com/WangJinyangX/CampusEats/releases/download/v1.1.1/campuseats-v1.1.1-verification.json)。 |
| 本机日常 | 使用同次 CI 制品更新，Flyway 继续使用 V25。沿用三个业务卷，核对 69 张历史表字段和主键记录以及 10 个上传文件。四服务通过健康及界面入口检查，随后恢复停止。 |

## v1.1.0 · 学生点餐体验与 V25 迁移

2026-11-22 发布 v1.1.0，应用镜像来自 `966b306d1f6f77cca0d565b65a49ef3532124153` 的同一次成功构建，验证平台为 `linux/amd64`。[版本与镜像摘要](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.1.0)。

| 范围 | 验证结果 |
| --- | --- |
| 源码与构建 | 应用 master CI 通过 361 项后端、95 项浏览器测试，失败、错误和跳过均为 0。包含实时 OpenAPI 对照、双实例、独立恢复及管理端、H5、微信小程序构建。[master CI](https://github.com/WangJinyangX/CampusEats/actions/runs/44992691241) · [Tag CI](https://github.com/WangJinyangX/CampusEats/actions/runs/44994813010)。 |
| 安全与质量 | 四镜像扫描通过，保留报告和 SBOM。CodeQL、Dependabot、秘密扫描未解决项均为 0，原始 CodeQL 保留 9 条已有审阅记录。[安全质量 CI](https://github.com/WangJinyangX/CampusEats/actions/runs/44992691277) · [审阅说明](../security-review.md)。 |
| 公开镜像 | Java、Web 按不可变摘要匿名拉取，配置与解压层顺序匹配 CI 制品。隔离四服务通过逐店重报价、配送、自取、分次退款和跨角色访问验证，金额为模拟。[推广记录](https://github.com/WangJinyangX/CampusEats/actions/runs/44995503138)。 |
| 本机日常 | 保留 MySQL、Redis、上传三卷，Flyway 由 V24 升至 V25。69 张原表的字段和主键、10 个上传文件及非镜像配置核对通过，Redis 非过期持久键前后均为 0。四服务通过健康与只读访问检查，验收后恢复停止。 |

镜像首次部署和已有数据升级见[部署与恢复](../platform-deployment.md)。外部真实支付、腾讯云、小程序真机及生产负载另行验收。

### 2026-11-23 补充验收

在 Windows Docker Desktop 的独立 Compose 项目中，按 v1.1.0 标签的配置使用本机保留的四个已验收镜像，从空测试卷启动。Java、Web 的解压层序列与正式镜像发布记录一致，Flyway 初始化到 V25，四服务健康，部署 smoke 检查通过。通过 Chromium 在员工工作台和移动布局 H5 实测以下场景。

- 店长从「营业配置」保存取餐点，刷新后读回同一值，顾客自取报价显示该取餐点。
- 结算前缺货时，页面标记受影响的商品，提交失败后没有生成结算单，两店购物车仍保留。优惠券门槛失效时，页面指出对应优惠券，移除该券后可重新报价。
- 暂不结算和恢复店铺时，报价随所选店铺更新。只提交另一店时，被跳过店铺的商品仍在购物车。
- 两店分别多付和少付 ¥0.50、总计仍为 ¥20.00 时，旧报价提交被拒绝，页面列出两店差额供用户重新确认。

## v1.0.4 · 镜像发布与本轮验证

2026-11-10 发布 [v1.0.4](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.0.4)，应用来源为 [`b88b67ae074fb2cb27decebde03a1eeaff9a6d5e`](https://github.com/WangJinyangX/CampusEats/commit/b88b67ae074fb2cb27decebde03a1eeaff9a6d5e)。本节是该版本的实测结果，后续 README 提交不改变其 Tag 或镜像身份。

| 范围 | 本轮结果与证据 |
| --- | --- |
| 源码 CI | [master](https://github.com/WangJinyangX/CampusEats/actions/runs/42781284511)、[Tag](https://github.com/WangJinyangX/CampusEats/actions/runs/42784938669) 均成功，各为后端 360 项、浏览器 95 项，失败、错误、跳过为 0；包括真实集成和隔离协议/传输边界测试 |
| 安全与质量 | [完整 CodeQL 分析](https://github.com/WangJinyangX/CampusEats/actions/runs/42781284651)通过，四语言分析均完成。当次验收时 CodeQL、Dependabot、秘密扫描未解决项为 0。9 条经维护者认可的原始 CodeQL 发现继续保留，见[审阅说明](../security-review.md) |
| 四镜像扫描 | 同次 master CI 的 Java、Web、MySQL、Redis 扫描均通过，SBOM、完整报告与清单哈希绑定；不以扫描通过保证不存在所有安全风险 |
| 实际镜像发布 | [推广任务](https://github.com/WangJinyangX/CampusEats/actions/runs/42789942941)第二次尝试成功；第一次为 GHCR `unknown blob`，先确认目标标签均不存在再重试，没有重建镜像或新建版本 |
| 公开获取与运行 | 两个 GHCR 应用镜像匿名摘要拉取通过，配置摘要与解压层序列匹配原 CI；隔离四服务健康，真实页面完成选餐、优惠报价、配送、分次退款、平台介入和评价，资金为模拟 |
| 宿主源码 | Windows 上 Maven 3.9.9 / Java 21 安装与 `spring-boot:run` 通过，独立数据库/Redis、健康、两种登录和目录读取通过；安装跳过测试，测试结论来自上述完整 CI。复用同配方精确依赖镜像，未新做 Windows 依赖镜像构建 |
| 本机日常升级 | 四镜像采用同次 CI 内容；V24、69 张表原字段、10 个上传文件、非镜像配置核对通过。Redis 的非过期持久键前后均为 0，指纹一致；未将此检查称为对任意 Redis 数据集的完整迁移证明 |
| 日常只读边界 | 平台管理员/用户实际覆盖 14 页、30 项 API，店长、运营、配送员凭据未提供；隔离环境的合成角色流程不代替这些日常角色验收。四服务最终恢复停止 |

应用版本均为 `1.0.4`，小程序版本号 `104`，没有新增数据库迁移。旧密码 MD5 首次登录迁移与微信账单 SHA-1 协议作为明确审阅的兼容/协议约束保留，不称为算法已替换或零原始发现。

镜像仓库为 `ghcr.io/wangjinyangx/campuseats-server`、`ghcr.io/wangjinyangx/campuseats-web`，仅支持本次验证的 `linux/amd64`。不可变摘要、完整验证 JSON、五文件 `SHA256SUMS`、运行时对应源码和 Java 完整源码补充均在 [Release 附件](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.0.4)。小附件完成匿名完整下载与摘要核对；大型运行时源码归档核对完整存储摘要与匿名 1 MiB 字节段，没有声称匿名完整下载整个归档。

本机升级的临时恢复资料经过独立恢复；其具体保留/回收由本机清单与维护者确认管理，禁用指针和历史核验元数据不是可用恢复负载。真实微信支付/身份、腾讯云、生产多实例和小程序真机仍未在本轮验收，亦未新增生产容量认证。

v1.0.4 的两张合成订单截图见[当时的 README 快照](https://github.com/WangJinyangX/CampusEats/blob/68ec2be3056abd8a5439edf5fdc71380b7bc79e7/README.md)。v1.1.1 的报价和订单截图见 [v1.1.6 README](https://github.com/WangJinyangX/CampusEats/blob/v1.1.6/README.md#真实界面)。[项目首页](../../README.md#真实界面)展示 v1.2.0 的点餐和跨校区购物车。

## v1.0.3 发布准备修复

2026-11-09 的维护源码版本为 `1.0.3`。修复 `release.ps1` 在升级前数据指纹采集失败时未恢复原应用状态、未保存失败回执的问题；此阶段没有启动候选或迁移。运行中的应用会请求恢复，已停止的应用继续停止，已验证备份及 `capture_failed` 回执保留。迁移后失败仍保持停写。

本地故障注入已先复现旧行为，再验证运行中与已停止两种应用状态、配置不变、候选未启动、恢复引用和失败时间记录；现有发布编排回归通过。没有新增依赖、业务接口或 V1—V24 迁移。当时的本机收尾回执已退役。公开版本状态可查 [v1.0.3 源码](https://github.com/WangJinyangX/CampusEats/tree/v1.0.3)、[Actions](https://github.com/WangJinyangX/CampusEats/actions/workflows/verify.yml) 与 [Releases](https://github.com/WangJinyangX/CampusEats/releases)。

## v1.0.2 源码与本地验证

2026-11-09 的维护源码版本为 `1.0.2`：修复两端开发服务器的演示图片 404、生产 Nginx 模板未提供演示图片和许可文件，以及固定工具下载连续遇到 HTTP 504 而中断 CI 的问题。没有业务接口、数据迁移或运行依赖变化。Trivy/age 保持原版本、来源和固定摘要；仅对 502/503/504 最多请求三次，每次 120 秒超时、间隔 2 秒，摘要验证后才写入最终缓存；其他错误及重试耗尽直接失败。

本地 Node.js 24.19.0 / PowerShell 7 验证：管理端 2 项和用户端 7 项工具链测试、管理端构建、用户端类型检查、H5 与微信小程序构建通过；两端真实开发服务器的 2 项 HTTP 回归通过。隔离 Nginx 容器使用生产模板验证图片及三份许可文件可访问、缺失资源和内部端点返回 404。该容器只使用独立端口与临时配置，不挂载业务卷，测试后自动退出。

上述结果属于提交前的本地验证；公开版本状态可查 [v1.0.2 源码](https://github.com/WangJinyangX/CampusEats/tree/v1.0.2)、[Actions](https://github.com/WangJinyangX/CampusEats/actions/workflows/verify.yml) 与 [Releases](https://github.com/WangJinyangX/CampusEats/releases)。当时的本机回执已退役，日常环境在该次验证后继续使用 v1.0.1。

初始候选 `cf28b36` 的两次 CI 分别因 Trivy 和 age 下载返回 504 失败，不能视作完整通过。追加工具下载修复后，本地真实 HTTP 的重试上限、404/摘要失败、缓存保留回归通过；现有真实 age 加密往返与损坏拒绝、运维 runner 和扫描编排回归通过。最终发布以包含该修复的后续提交及其 CI 为准。

下载传输后续收敛为显式 HTTP/1.1 与同一 GitHub 资产的 `?download=1` 入口，age/Trivy 的完整归档通过原固定摘要核对；不增加宿主依赖或镜像站。持续网络失败仍会明确中断，不能将有限重试当作外部服务可用性保证。

## v1.0.1 发布与日常部署记录

2026-11-07 发布的 [v1.0.1](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.0.1) 为当时日常部署版本，后端模块为 `campuseats-common`、`campuseats-api` 和 `campuseats-server`，Java 包名为 `com.campuseats`，入口为 `CampusEatsApplication`。该版本后端与两端应用均为 `1.0.1`，没有改变 HTTP 契约或 V1—V24 迁移内容；数据库标识和业务卷保持原样。

该版的公开证据见 [v1.0.1 源码](https://github.com/WangJinyangX/CampusEats/tree/v1.0.1)、[CI 记录](https://github.com/WangJinyangX/CampusEats/actions/workflows/verify.yml) 和 [Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.0.1)。当时的本机收尾回执已退役。

下文是 2026-11-06 的历史业务基线、容量测量和当时的收尾统计；不将历史容量数字当成本轮重新执行的容量测试。各次发布和部署状态以对应版本回执为准。

## 已完成的业务基线验收

2026-11-06 完成应用提交 `58fac94e5dca7531d241d37c3d90722b167740cc` 的验证与日常部署，数据库升级至 V24。[CI 运行 42226756510](https://github.com/WangJinyangX/CampusEats/actions/runs/42226756510) 成功，部署使用该次 CI 测试并扫描的同一制品。

| 检查             | 结果                                                                            |
| ---------------- | ------------------------------------------------------------------------------- |
| 后端完整验证     | 343 项通过，失败、错误、跳过均为 0                                              |
| 前端与接口       | 两端工具链、类型、管理台/H5/小程序构建及 OpenAPI 生成比对通过                   |
| 浏览器与实时通知 | 95 项浏览器测试及 WebSocket 检查通过                                            |
| 双实例           | 会话、目录版本、票据、广播、幂等与停止节点恢复共 7 项通过                       |
| 数据与文件       | 独立恢复通过；日常升级时原 49 张表的旧字段与主键核对通过，10 个上传文件摘要一致 |
| 安全与制品       | 依赖审计、四服务镜像扫描及制品内容核验通过                                      |

早期候选阶段另见[历史留档](production-upgrade.md)。本节保留当时的结果摘要，原始本机验收目录已退役。

## 容量测量

使用原午餐场景：30 个用户、3 个员工、20 万条合成历史订单、300 秒三波交易。读取 P95 目标为 1 秒，交易 P95 目标为 10 秒。

| 指标                                  | 最终实测          |
| ------------------------------------- | ----------------- |
| HTTP 请求 / 完整交易                  | 9,727 / 90        |
| 非预期错误 / 失败工作线程             | 0 / 0             |
| 总体读取 P95                          | 124.50 ms         |
| 商家历史 / 对账 P95                   | 76.20 / 610.18 ms |
| 完整交易 P95                          | 5,219.08 ms       |
| 任务积压、业务约束、OOM、异常重启检查 | 通过              |

资源条件为 Windows / Docker Desktop / WSL2 共享开发主机，MySQL 内存上限 2 GiB、memory+swap 上限 4 GiB、InnoDB 缓冲池 512 MiB；Java 768 MiB、Redis 160 MiB、Web 128 MiB。结果对应本机合成数据与模拟资金场景。前两轮未达标。原始本机报告已退役，上表保留最终场景结果与适用条件。

## 源码、CI 与运行实例

上述提交是 2026-11-06 的业务验收基线。后续整理统一了新增页面、脚本和配置的排版，并将订单页的支付状态名称映射移入脚本区。实际部署随后采用对应的成功 CI 制品，当前日常版本见本页顶部。

- 使用 `git rev-parse HEAD`、`git status --short` 和 `git ls-remote origin refs/heads/master` 核对本地与远端。
- [Verify CampusEats](https://github.com/WangJinyangX/CampusEats/actions/workflows/verify.yml) 保存各提交的完整自动验证结果。
- CI 的 `release-<SHA>` 制品绑定来源、run、attempt、镜像和扫描摘要；发布按该清单核验。
- 使用 `docker compose ps -a` 查看容器状态，以 `docker inspect` 的内容摘要对照本机 `.local/releases/artifact-*/release.json` 中的部署记录。

写入式回归在独立项目、端口和合成数据中执行。日常环境检查健康、角色权限、只读数据和文件。

## 本机收尾状态

以下为 **2026-11-06 的历史收尾**，当前版本见顶部记录。日常四个容器在当时健康验收后停止，三个业务卷和上传文件保留。当时清理 24 个测试容器、18 个测试卷、6 个旧网络和 13 个旧镜像。78 项过时文件及临时备份共 4,001,984,923 字节移入 Windows 回收站并核验。

当时完整数据备份、离线镜像包与自动备份保持停用，`LATEST.json` / `LATEST.txt` 为 `DISABLED_BY_USER` 标记，未保留可用恢复集。后续临时人工恢复资料另按相应维护回执核对，详细约定见[本机保留策略](../platform-deployment.md#本机保留策略)。

## 后续外部接入

微信商户权限、真实付款退款、腾讯云短信与 COS、CLB/CVM、云端监控、托管 MySQL PITR、COS 版本恢复及小程序真机验收，在准备好真实资源后按[生产接入](../production-readiness.md)和[生产部署](../production-deployment.md)执行。
