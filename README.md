# CampusEats · 校园多校区点餐平台

[![CI](https://github.com/W205614/CampusEats/actions/workflows/verify.yml/badge.svg?branch=master)](https://github.com/W205614/CampusEats/actions/workflows/verify.yml)
[![Release](https://img.shields.io/github/v/release/W205614/CampusEats)](https://github.com/W205614/CampusEats/releases/latest)
[![MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

CampusEats 面向校园点餐与食堂店铺管理：学生可以跨店选餐、合并报价和付款，各店分别备餐，再按订单选择校园配送或到店自取；员工在各自权限内处理履约、售后和经营核对。

它解决的是多店重复下单、优惠与费用难以核对、履约和售后分散的问题。当前定位为个人开发、学习和本机演示，默认监听回环地址，付款与退款使用模拟渠道。微信、腾讯云和多实例适配已有代码，真实商户、云端生产和小程序真机仍需单独验收。

**当前正式版 v1.1.5** 补齐采集指标缺失时的告警、支付异常诊断和 Redis 故障恢复评测，并更新 MySQL 镜像的 Oracle Linux 系统包。Flyway 使用 V25，Java 与小程序的构建版本为 1.1.1。[v1.1.5 Release](https://github.com/W205614/CampusEats/releases/tag/v1.1.5) · [变更记录](CHANGELOG.md#v115--告警与支付异常诊断)

## 可以完成什么

| 使用者 | 操作与结果 |
| --- | --- |
| 点餐用户 | 按营业状态、库存和价格选餐。按店选配送或自取，核对各店费用或报价差额后模拟付款，查看订单、消息与按商品退款的结果 |
| 店长 | 维护本店的商品、配额、营业配置、优惠和取餐点，处理履约与售后，查看经营报表 |
| 店铺运营员 | 处理本店接单、备餐、配送安排、自取码核销和职责范围内的售后 |
| 配送员 | 在所属校区领取或接受任务，完成取餐与送达；订单字段和后续访问随权限及履约状态收敛 |
| 平台管理员 | 管理校区、店铺、员工和独立体验账号，处理履约异常、售后介入、审计及模拟账务核对 |

商家独立收款，平台不抽佣；跨店联合优惠由参与商家承担。默认演示中的金额流转不发生真实扣款，规则见[平台架构](docs/platform-architecture.md)。

```mermaid
flowchart LR
    A[选校区与店铺] --> B[加购与合并报价]
    B --> C[模拟付款]
    C --> D[各店分别备餐]
    D --> E[配送送达或自取核销]
    E --> F[完成订单与评价]
    C -. 按状态和权限 .-> G[售后与退款]
```

## 真实界面

以下画面来自 **v1.1.1 公开镜像的隔离业务验收**，使用合成校区、店铺、优惠和订单。左图展示跨校区合单的分店报价，配送店报价上涨 ¥1.00，自取店金额保持不变。右图展示两店履约完成后的订单、取餐点和分次模拟退款记录。

<p>
  <img src='docs/images/v1.1.1-h5-requote.png' alt='跨校区合单更新报价，配送店多付 1 元，自取店金额保持不变' width='300'>
  <img src='docs/images/v1.1.1-h5-orders.png' alt='已完成的配送和自取订单，显示取餐点及分次模拟退款明细' width='300'>
</p>

同一隔离旅程核对了优惠分摊、配送与自取、按商品分次退款及跨角色访问边界。[验证记录](docs/verification/current.md)。

## 前置条件

安装 Git、PowerShell 7、Docker 和 Compose，启动 Linux 容器引擎。v1.1.5 的 `linux/amd64` 镜像已在 Windows Docker Desktop / WSL2 隔离验收，源码构建与启动已在 Ubuntu 24.04 CI 验收。两条 Docker 路线都无需在宿主安装 Java、Maven 或 Node.js。[验证记录](docs/verification/current.md#v115--告警与支付异常诊断)

| 路线 | 宿主依赖与入口 |
| --- | --- |
| **预构建应用镜像** | Java/Web 从 GHCR 拉取，MySQL/Redis 按本版配方本地构建，使用端口 `28104` |
| **源码 Docker 构建** | 从固定版本构建全部四个镜像，使用端口 `28105` |
| **宿主源码开发** | 另需 Java 21、Maven 3.9、Node.js `24.22.3`，Java `18084`、员工端 `5173/admin/`、H5 `5174/app/`。按[宿主开发指南](docs/development.md#host-source)配置和启动 |

## 配置

命令在项目根目录的 **PowerShell 7** 中执行；Windows 与 Linux 都使用 `pwsh`，无需切换 Bash 环境变量语法。先取得稳定版的 Compose、配置示例和脚本：

```powershell
git clone --depth 1 --branch v1.1.5 https://github.com/W205614/CampusEats.git
cd CampusEats
```

`v1.1.5` 固定应用源码、Compose 和依赖镜像配方。部署时从同版 Release 复制应用镜像摘要。已有数据环境请按升级流程保留原卷。[v1.1.5 Release](https://github.com/W205614/CampusEats/releases/tag/v1.1.5) · [升级与恢复](docs/platform-deployment.md)

默认演示使用 `APP_MODE=demo`、`MOCK_PAYMENT_ENABLED=true` 和 `BIND_ADDRESS=127.0.0.1`。配置以 [.env.example](.env.example) 为模板。`MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`REDIS_PASSWORD`、`JWT_ADMIN_SECRET`、`DEMO_ADMIN_PASSWORD` 分别使用独立随机值，保存在本机配置中。

**预构建镜像。** 按[镜像首次部署步骤](docs/platform-deployment.md#ghcr-start)生成随机凭据及 `.local/ghcr-demo/demo.env`，并填入两个应用镜像的不可变摘要。

**源码 Docker 构建。** 在全新克隆中准备以下配置。已有 `.env` 请保留，后续使用原项目名与配置。确认端口 `28105` 和项目名 `campuseats-source-demo` 可用后执行：

```powershell
. ./scripts/secure-files.ps1
if (Test-Path -LiteralPath .env) { throw '配置已存在，请继续使用原配置。' }
$sourceConfig = (Get-Content .env.example -Raw).Replace('WEB_PORT=18083', 'WEB_PORT=28105').Replace('http://localhost:18083,http://127.0.0.1:18083', 'http://localhost:28105,http://127.0.0.1:28105')
$sourceConfig = $sourceConfig.Replace('MYSQL_IMAGE=campuseats-mysql:v1', 'MYSQL_IMAGE=campuseats-mysql:source-demo').Replace('REDIS_IMAGE=campuseats-redis:v1', 'REDIS_IMAGE=campuseats-redis:source-demo')
$sourceConfig += "`nSERVER_IMAGE=campuseats-server:source-demo`nWEB_IMAGE=campuseats-web:source-demo`n"
foreach ($purpose in @('root-password', 'app-password', 'redis-password', 'admin-signing-key', 'demo-password')) {
  $random = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
  $sourceConfig = $sourceConfig.Replace("replace-with-random-$purpose", $random)
}
Write-SecureTextFile -Path (Join-Path $PWD '.env') -Content $sourceConfig
$sourceConfig = $null
$random = $null
```

此配置使用独立项目名、端口、镜像标签和数据卷，可以与维护者的 `campuseats-v1` 日常部署并存。更换端口时同时更新 `WEB_PORT` 和 `ALLOWED_ORIGINS`。

## 启动

### 拉取预构建应用镜像

```powershell
$composeArgs = @('compose', '--env-file', '.local/ghcr-demo/demo.env', '-p', 'campuseats-ghcr-demo')
docker @composeArgs build --pull mysql redis
docker @composeArgs pull server web
docker @composeArgs up -d --no-build --wait --wait-timeout 300
```

首次启动时，Java 通过 Flyway 初始化数据库和演示资料。

| 项目发布的应用镜像 | 已验证平台与职责 |
| --- | --- |
| `ghcr.io/w205614/campuseats-server:v1.1.5` | `linux/amd64`，Java 服务 |
| `ghcr.io/w205614/campuseats-web:v1.1.5` | `linux/amd64`，Nginx、员工工作台与用户 H5 |

公开应用镜像可匿名拉取，部署配置使用完整摘要。MySQL 和 Redis 由 Compose 按同版配方在本地构建，首次构建需访问 Docker Hub、Alpine 和 Oracle 下载源。Release 提供运行时对应源码、发布清单、验收回执及 SHA-256 校验文件。[镜像摘要和下载附件](https://github.com/W205614/CampusEats/releases/tag/v1.1.5)

### 从源码构建 Docker 镜像

使用上面准备的 `.env`：

```powershell
$composeArgs = @('compose', '--env-file', '.env', '-p', 'campuseats-source-demo')
$revision = git rev-parse HEAD
docker @composeArgs build --pull mysql redis
docker @composeArgs build --pull --build-arg "SOURCE_REVISION=$revision" server
docker buildx build --load --pull --build-arg "SOURCE_REVISION=$revision" -f deploy/web.Dockerfile -t campuseats-web:source-demo .
docker @composeArgs up -d --no-build --wait --wait-timeout 300
```

逐条执行，前一条构建成功后再继续。首次构建需访问基础镜像、Alpine、Maven、npm 与 Oracle 补丁来源。已有 CI 制品环境使用[制品升级流程](docs/platform-deployment.md#已采用-ci-制品的日常环境)。

### 在宿主运行源码

按[宿主 Java 与独立数据库步骤](docs/development.md#host-source)准备依赖、变量、本地构建并启动 Java，再按[前端热更新](docs/development.md#frontend-dev)启动两端。Maven 只用于源码构建和开发进程，不提供 Maven 应用包下载或运行入口。

微信小程序另行构建并导入微信开发者工具，见[小程序开发](docs/development.md#微信小程序)。服务端镜像不能替代客户端平台验收，编译通过不代表真机登录、支付和订阅消息已验证。

## 访问

| 路线 | 用户端 | 员工工作台 |
| --- | --- | --- |
| 预构建镜像 | [28104](http://127.0.0.1:28104/) | [28104/admin/](http://127.0.0.1:28104/admin/) |
| 源码 Docker 构建 | [28105](http://127.0.0.1:28105/) | [28105/admin/](http://127.0.0.1:28105/admin/) |

### 状态、日志与暂停

以下用于两条 Docker 应用路线。保留其 `$composeArgs`，新开终端先恢复对应配置与项目名；宿主开发进程按开发指南在原终端停止：

```powershell
docker @composeArgs ps
docker @composeArgs logs --tail 100 server web
```

首次部署应看到 `mysql`、`redis`、`server`、`web` 全部健康。在项目根目录按所选路线执行一条只读冒烟命令。

预构建镜像使用端口 `28104`。

```powershell
pwsh -NoProfile -File ./scripts/smoke.ps1 -BaseUrl http://127.0.0.1:28104
```

源码 Docker 构建使用端口 `28105`。

```powershell
pwsh -NoProfile -File ./scripts/smoke.ps1 -BaseUrl http://127.0.0.1:28105
```

体验结束后停止服务。

```powershell
docker @composeArgs stop --timeout 60
```

停止保留数据；删除持久卷可能丢失数据库、Redis 或上传内容。日常启停见[维护指南](docs/operations.md#日常启停与排障)。

## 首次使用

以下为全新数据库的演示模式，访问地址取决于所选路线。

1. 使用平台账号 `admin` 登录员工工作台。初始口令为本路线配置中的 `DEMO_ADMIN_PASSWORD`。已有账号继续使用当前口令。
2. 在「校区与店铺」找到「默认店铺」，进入「营业配置」，开启「接收新订单」并保存。演示时可把营业时段设为 `00:00-24:00`。
3. 用户端点击「登录点餐」，选择「进入演示用户 1」。在「默认校区 → 默认店铺」对「番茄鸡蛋饭」点击「选餐」和「加入本店购物车」，进入购物车，点击「选择此店」和「合并结算」。
4. 保持「到店自取」，点击「计算报价」「提交订单，随后付款」和「整批模拟支付」。体验配送时先添加该店所在校区的地址。
5. 工作台退出 `admin`，以 `manager1` 和初始口令登录，改密后重新登录。在「订单履约」打开新订单，依次点击「接单备餐」「备餐完成」，再用用户订单页的 8 位取餐码核销。刷新用户订单确认已完成。

平台也可创建独立体验账号，用户选择「独立账号登录」。更多角色与试用模式见[演示账号说明](docs/operations.md#演示账号)。

## 常见问题

| 现象 | 先检查 |
| --- | --- |
| 启动失败、端口冲突 | 所选端口是否占用、Docker 是否运行 Linux 容器、Compose 是否读取正确环境文件 |
| 数据库或服务不健康 | 用上面的状态和日志命令定位，检查口令与原数据卷是否匹配 |
| 镜像拉取失败 | GHCR 网络、完整镜像引用和 `amd64` 平台。确认 MySQL/Redis 依赖已构建 |
| 构建时 Oracle、Alpine 或 npm 下载中断 | 检查 Docker 的网络和代理连通性，恢复后重新执行出错的构建命令 |
| 能登录但不能下单 | 店铺是否接单、是否在营业时段、配额和地址是否匹配、是否完成报价与模拟付款 |
| 开发 API 失败 | `API_PROXY`、允许的 Origin、宿主数据库映射是否一致，前端是否误连日常后端 |

## 架构与源码入口

本机演示由四服务组成：

```mermaid
flowchart LR
    U[浏览器：用户 H5 / 员工工作台] --> W[Web：Nginx 与前端静态文件]
    W --> J[Java：认证、报价、订单、履约、售后与账务]
    J --> D[(MySQL：业务记录、流水与持久消息)]
    J --> R[(Redis：缓存、限流与按模式启用的协调)]
    J --> F[上传卷：默认本地文件存储]
```

后端为 Java 21 / Spring Boot 4.1，数据层为 MySQL 8.4 / Redis 7.4。员工端使用 Vue 3、Pinia、Element Plus 和 Vite；用户端由 uni-app 构建 H5 与微信小程序。WebSocket 提供实时提示，持久消息及权限判断由后端和数据库负责，详见[平台架构](docs/platform-architecture.md)。

| 目录 | 职责与阅读入口 |
| --- | --- |
| `campuseats-server/` | Spring 应用，从 [HTTP 入口](campuseats-server/src/main/java/com/campuseats/web/)沿服务追踪；[Flyway 迁移](campuseats-server/src/main/resources/db/migration/)维护数据库演进 |
| `campuseats-api/`、`campuseats-common/` | Java 请求/响应类型、共享异常与摘要工具 |
| `frontend/admin/`、`frontend/client/` | 员工工作台和用户端；[开发指南](docs/development.md#按业务追踪请求)提供业务调用链 |
| `frontend/contracts/` | OpenAPI 快照、生成类型和前端共享模型；生成文件按脚本维护 |
| `deploy/`、`scripts/` | [容器配置](deploy/README.md)、[构建/发布/备份工具](scripts/README.md) |
| `.github/workflows/` | 构建、浏览器回归、镜像扫描、CodeQL 与手动镜像推广 |

## 环境、配置与外部服务

宿主 Java 按[开发步骤](docs/development.md#host-source)单独设置数据库、Redis 与上传目录等变量。

微信付款退款、微信身份、腾讯云短信/COS 和订阅消息均为**可选外部接入**。默认缺少真实账号、授权、密钥、模板和资源，这些真实渠道不可用，模拟点餐可独立运行。接入可能产生服务费用，按[生产接入](docs/production-readiness.md)、[身份与通知](docs/identity-notifications.md)、[文件存储](docs/storage-integration.md)准备并真实验收。CLB/CVM、托管数据库和生产多实例方案是模板及接入指导，不能据此认定已生产部署。

## 验证、排错与数据维护

v1.1.5 的主线与标签 CI 均通过 366 项后端测试、96 项浏览器测试、双实例、独立恢复和四镜像扫描。公开 Server 与 Web 按摘要拉取后，在隔离环境验证了支付异常复核、跨校区合单、配送、自取与模拟退款。微信真实渠道、腾讯云和小程序真机按各自的接入流程验收。[版本验证记录](docs/verification/current.md) · [公开验收回执](https://github.com/W205614/CampusEats/releases/download/v1.1.5/campuseats-v1.1.5-verification.json)

常用源码检查从根目录执行，按改动选择范围；Java 集成测试需要 Docker，写入式浏览器测试使用独立数据库：

```powershell
mvn -B -ntp clean verify
npm run test:toolchain --prefix frontend/admin
npm run build --prefix frontend/admin
npm run test:toolchain --prefix frontend/client
npm run typecheck --prefix frontend/client
npm run build:h5 --prefix frontend/client
npm run build:mp-weixin --prefix frontend/client
```

CI、浏览器凭据与隔离测试步骤见[贡献指南](CONTRIBUTING.md)。本轮没有生产容量认证，历史合成负载测量只适用于当时版本、环境和方法。

MySQL、Redis 和上传分别持久化到 Compose 的 `mysql-data`、`redis-data`、`uploads` 命名卷。v1.1.5 使用 Flyway **V25**。升级前备份数据库、上传与配置并独立验证恢复，随后沿用原卷。[备份、升级与恢复](docs/platform-deployment.md) · [日常排障](docs/operations.md)

## 版本、参与与许可

源码、镜像与第三方对应源码材料集中在本版本的 Release。历史版本和变更见 [Tags](https://github.com/W205614/CampusEats/tags) · [Releases](https://github.com/W205614/CampusEats/releases) · [变更记录](CHANGELOG.md)。

使用问题与脱敏缺陷通过 [Issues](https://github.com/W205614/CampusEats/issues)反馈，修改按[贡献指南](CONTRIBUTING.md)提交 Pull Request；安全问题按[安全政策](SECURITY.md)报告。更多主题见[文档目录](docs/README.md)。

项目自有源码、文档与素材采用 [MIT License](LICENSE)。第三方代码、基础镜像和制品分别适用其许可证；通知、SBOM 和对应源码获取见[许可说明](docs/licensing.md)。
