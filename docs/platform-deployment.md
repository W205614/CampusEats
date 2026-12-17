# 多校区版本部署与恢复

首次部署选 [GHCR 镜像](#ghcr-start)或[本地源码构建](#source-start)，使用同一正式版本的 Compose、Dockerfile、配置示例和安全配置工具。启动路线见[项目首页](../README.md)，前端开发和微信小程序配置见[开发指南](development.md)。

已有环境按原部署方式选择 [GHCR 演示升级](#ghcr-演示升级)、[源码环境升级](#源码环境升级)或 [CI 制品升级](#已采用-ci-制品的日常环境)。只需重新启动原容器时，按[日常启停](operations.md#日常启停与排障)操作。

<a id="ghcr-start"></a>

## 从 GHCR 首次部署

这一路线用于全新独立演示。从同一个版本取得源码和 Java、Web 的镜像摘要。确认端口 `28104` 与 Compose 项目名 `campuseats-ghcr-demo` 可用，再在项目根目录的 PowerShell 7 中生成配置。[源码克隆命令](../README.md#配置) · [v1.2.1 Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.2.1)

```powershell
. ./scripts/secure-files.ps1
$demoDirectory = New-SecureDirectory -Path (Join-Path $PWD '.local/ghcr-demo')
$demoEnvironment = Join-Path $demoDirectory 'demo.env'
if (Test-Path -LiteralPath $demoEnvironment) { throw '配置已存在；保留原凭据，直接使用原配置启动。' }
$serverDigest = Read-Host 'Java 镜像摘要（sha256:…）'
$webDigest = Read-Host 'Web 镜像摘要（sha256:…）'
if ($serverDigest -cnotmatch '^sha256:[0-9a-f]{64}$' -or $webDigest -cnotmatch '^sha256:[0-9a-f]{64}$') { throw '请填写 Release 列出的完整摘要。' }
$demoConfiguration = Get-Content .env.example -Raw
foreach ($purpose in @('root-password','app-password','redis-password','admin-signing-key','demo-password')) {
  $random = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
  $demoConfiguration = $demoConfiguration.Replace("replace-with-random-$purpose", $random)
}
$demoConfiguration = $demoConfiguration.Replace('WEB_PORT=18083', 'WEB_PORT=28104')
$demoConfiguration = $demoConfiguration.Replace('http://localhost:18083,http://127.0.0.1:18083', 'http://localhost:28104,http://127.0.0.1:28104')
$demoConfiguration = $demoConfiguration.Replace('MYSQL_IMAGE=campuseats-mysql:v1', 'MYSQL_IMAGE=campuseats-mysql:v1.2.1-local-demo')
$demoConfiguration = $demoConfiguration.Replace('REDIS_IMAGE=campuseats-redis:v1', 'REDIS_IMAGE=campuseats-redis:v1.2.1-local-demo')
$demoConfiguration += "`nSERVER_IMAGE=ghcr.io/wangjinyangx/campuseats-server@$serverDigest`nWEB_IMAGE=ghcr.io/wangjinyangx/campuseats-web@$webDigest`n"
Write-SecureTextFile -Path $demoEnvironment -Content $demoConfiguration
$demoConfiguration = $null
$random = $null
```

然后执行首页[拉取预构建应用镜像](../README.md#拉取预构建应用镜像)的依赖构建、应用拉取及四服务启动命令。不要对这个镜像环境调用会重新构建应用的 `start.ps1`。MySQL/Redis 的本地镜像标签与默认源码环境分开；它们需要按当前 Dockerfile 下载固定基础镜像与安全补丁，不能用任意同名第三方镜像替代。

Release 提供两个应用镜像的摘要、运行时对应源码、发布清单、验收回执及 SHA-256 校验文件。公开镜像验收使用同一次 CI 制品中的 MySQL 和 Redis。首次演示按标签内的 Dockerfile 构建这两个配套镜像，需访问 Docker Hub、Alpine 和 Oracle 下载源。若改用源码构建，按[源码 Docker 路线](#source-start)使用独立项目 `campuseats-source-demo` 和端口 `28105`。[v1.2.1 验收记录](verification/current.md#v121--mysql-安全更新)

四服务健康后访问 `http://127.0.0.1:28104/` 和 `/admin/`。平台账号为 `admin`，初始口令在受保护配置的 `DEMO_ADMIN_PASSWORD` 中；本路线不生成 `demo-credentials.txt`，不要将环境文件或凭据截图提交。重启继续使用原配置，不重新生成数据库口令。其他 demo 员工的首次密码与改密要求见[演示账号](operations.md#演示账号)。

端口冲突时先更改这个独立配置的 `WEB_PORT`，并同步 `ALLOWED_ORIGINS`；不要停止其他项目。健康检查、日志和停止命令集中在首页。停止保留三个持久卷；删除卷可能丢失数据。

<a id="source-start"></a>

## 首次从源码构建

在全新克隆中准备以下配置。已有 `.env` 请保留，后续使用原项目名与配置。确认端口 `28105` 和项目名 `campuseats-source-demo` 可用后执行：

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

配置完成后，按首页[从源码构建 Docker 镜像](../README.md#从源码构建-docker-镜像)启动四个服务。后续升级继续指定 `campuseats-source-demo` 和原环境文件，见[源码环境升级](#源码环境升级)。

## GHCR 演示升级

适用于按首页拉取 Server 和 Web、在本地构建 MySQL 和 Redis 的已有演示环境。以下以升级至 v1.2.1 为例。先在独立恢复副本演练，再安排维护窗口。每步确认成功后再继续，失败时保持停写并按[失败与回滚](#失败与回滚)处理。

1. 在原版本目录确认项目名、环境文件、端口和三个卷的归属，记录并保留四个旧镜像及原配置。下列命令使用首页默认值，自定义部署替换为原值。先停写，确保备份脚本恢复原服务状态时 Web 和 Java 仍处于停止状态。

   ```powershell
   $composeArgs = @('compose', '--env-file', '.local/ghcr-demo/demo.env', '-p', 'campuseats-ghcr-demo')
   docker @composeArgs ps -a
   docker @composeArgs stop --timeout 60 web server
   pwsh -NoProfile -File ./scripts/safe-backup.ps1 -ProjectName campuseats-ghcr-demo -EnvFile .local/ghcr-demo/demo.env
   ```

2. 确认本次备份有独立恢复成功标记 `verified.json`，记录原表、上传文件和 Redis 状态。切换到目标标签的 Compose 和构建文件，沿用原配置及项目名。对照新版 `.env.example` 补齐必要项，保留原口令、端口和来源地址。不要重新运行首次配置脚本。
3. 在原环境文件中将 `SERVER_IMAGE`、`WEB_IMAGE` 的 `@sha256:…` 更新为[目标 Release](https://github.com/WangJinyangX/CampusEats/releases/tag/v1.2.1) 中各自的完整摘要。为依赖指定独立新标签，如 `campuseats-mysql:v1.2.1-local-demo` 和 `campuseats-redis:v1.2.1-local-demo`。保持上面的 `$composeArgs`，在目标版本根目录逐条执行。

   ```powershell
   docker @composeArgs config --quiet
   docker @composeArgs pull server web
   docker @composeArgs build --pull mysql redis
   docker @composeArgs up -d --no-build --wait --wait-timeout 180 mysql redis
   docker @composeArgs exec -T mysql rpm -qf /usr/sbin/mysqld
   ```

4. 确认服务端包为 `mysql-community-server-minimal-8.4.13.1-1.el9.x86_64`，核对原卷、数据库记录和 Redis 状态。在环境文件中暂设 `TASKS_ENABLED=false`，保持 Web 停止，启动 Java 执行迁移。

   ```powershell
   docker @composeArgs up -d --no-build --no-deps --wait --wait-timeout 300 server
   ```

5. 确认 Flyway V25、原记录和上传文件无误后，将环境文件中的 `TASKS_ENABLED` 恢复原值，重新应用 Java 配置，再启动 Web。按原端口运行冒烟检查，通过后结束维护。检查失败时先停止 Web 和 Java。

   ```powershell
   docker @composeArgs up -d --no-build --no-deps --wait --wait-timeout 300 server
   docker @composeArgs up -d --no-build --no-deps --wait --wait-timeout 300 web
   pwsh -NoProfile -File ./scripts/smoke.ps1 -BaseUrl http://127.0.0.1:28104
   ```

## 本机保留策略

维护者本机使用单实例演示，自动备份停用。升级期间保留已独立验证的恢复集，核对 `.local/backups/LATEST.json` 与 `LATEST.txt` 指向同一套可用材料。若全部恢复集已按确认清单回收，两个指针均标记为 `DISABLED_BY_USER`。恢复到旧版还需匹配的旧数据库、上传文件和镜像，仅有校验记录无法回退。其他部署应自行制定并验证备份策略。

`release.ps1` 在升级时创建临时备份、独立验证恢复并更新 `LATEST`。失败时保留现场。成功后核对恢复集、当前部署和保留清单，经维护者确认后才回收指定材料或调整指针。脚本不会自动清理。GitHub Release 与 GHCR 镜像由独立的[镜像推广流程](../scripts/README.md)交付。

## 已采用 CI 制品的日常环境

CI 在同一镜像上完成浏览器回归、独立恢复和安全扫描。主线推送触发的验证成功后，[工作流](../.github/workflows/verify.yml)将四服务部署包 `release-<完整提交SHA>` 保留 7 天。下载时指定成功的运行编号、来源 SHA 和 CI 日志中的 `RELEASE_MANIFEST_SHA256`，不选择名称相似的包或失败批次。

到期后无法再从该次 Actions 运行下载完整部署包。已有容器用 `docker compose start --wait --wait-timeout 300` 启动，无需重新下载。GHCR 公开镜像和 Release 附件独立分发。新环境可按[项目首页](../README.md#启动)部署同版应用。升级脚本仍需完整的四服务制品。

`release.ps1` 的应用发布阶段要求现有 MySQL/Redis 内容身份已匹配该制品。依赖镜像变化时，先按本节后续的原数据指纹、独立恢复和依赖替换流程处理。不能用 `-Initialize` 绕过已有数据库的升级要求。

以下为下载和升级参数模板。执行前确认对应制品仍可获取，并替换所有尖括号内容。

```powershell
pwsh -NoProfile -File ./scripts/download-release.ps1 -RunId '<成功run>' -SourceSha '<完整SHA>' -ManifestSha256 '<清单摘要>' -Destination '.local/releases/download-<SHA>'
pwsh -NoProfile -File ./scripts/release.ps1 -BundleDirectory '.local/releases/download-<SHA>' -ExpectedSourceSha '<完整SHA>' -ExpectedRunId '<成功run>' -ExpectedManifestSha256 '<清单摘要>'
```

下载使用当前 GitHub 凭据或进程内 `CAMPUS_GITHUB_TOKEN` 的 Actions 读取权限，不把令牌写入参数、文件或日志。制品校验包括归档与扫描报告哈希、镜像 ID／架构／revision、成功 run 及 attempt；迁移内容使用明确的 `utf8-lf-v1` 规范化摘要，避免 Windows 与 Linux 的换行差异。未知格式、来源不匹配或过期制品均停止发布。

大文件使用4 MiB分段传输，每段最多3次尝试；只恢复本次调用已经确认的前缀，不接续已有文件。单次请求90秒取消覆盖响应体，整体传输预算15分钟；每段的范围、总长度和实际字节数均须匹配，最终仍校验GitHub提供的完整归档SHA-256。GitHub认证只发送到官方API，存储地址不携带该认证，下载失败不进入发布。

发布清单分别记录源引擎运行ID、配置摘要和平台清单摘要。读取可信OCI归档时逐项验证索引、清单、配置及有序层的内容地址；导入后本机ID必须属于该图中已验证的配置／平台清单身份，文件系统层顺序、平台和源码revision也必须匹配。Compose固定本机已解析的内容ID，容器再次核对实际引用。身份核验以内容图及上述字段为准。

清单格式 V4 包含 Java、Web、MySQL 和 Redis 四个已测试、扫描的镜像，读取器仍支持 V1–V3。MySQL 升级至 8.4.13.1，保留原入口、配置和数据目录，安装经 SHA-256 和 RPM 签名校验的 Oracle Linux BaseOS 更新。Redis 保留官方 7.4.12 二进制和入口，在固定 Alpine 3.24 基础上安装修复后的 zlib 与 OpenSSL 库，持久化格式保持一致。源构建的 `MYSQL_IMAGE`、`REDIS_IMAGE` 默认为 `campuseats-mysql:v1`、`campuseats-redis:v1`。日常部署以已验证制品的内容 ID 为准。

核验 v1.2.1 的数据库补丁时，在目标项目执行 `docker compose exec -T mysql rpm -qf /usr/sbin/mysqld`，预期输出 `mysql-community-server-minimal-8.4.13.1-1.el9.x86_64`。该镜像的 `SELECT VERSION()` 仍显示 `8.4.13`。在数据库中执行 `SHOW VARIABLES LIKE 'version_with_update';` 可读到完整版本 `8.4.13.1`。独立项目须同时指定原 `-p` 和 `--env-file` 参数。

已有日常库升级依赖补丁时，先停止Web／Java并独立恢复验证临时备份，保存原表原列及主键记录指纹，同时记录Redis键数量及持久化状态；从同一已验证V4归档导入依赖镜像，停止并只替换MySQL／Redis容器，复用原命名卷，禁止执行 `down -v`。健康、服务版本、原数据指纹及Redis数据核对通过后，再执行应用发布。`release.ps1` 会拒绝与V4制品身份不符的现有依赖容器；依赖升级失败时保持停写并保留临时材料。全新隔离初始化会直接选择制品内的依赖镜像。

应用发布保持 Web 停止，先备份并在独立恢复容器验证，再采集升级前数据指纹。备份或指纹采集失败时尚未启动候选或迁移，记录失败并请求恢复原先运行的 Web／Java，原先停止的服务保持停止；已验证备份继续保留。准备通过后，仅启动关闭后台任务的候选 Java 执行 Flyway。原表原列、原主键记录及上传卷挂载核对后，生成新 schema 的临时恢复集并独立恢复，比较原上传路径、大小及哈希。全部通过后才恢复正常后台任务并开放 Web。应用发布阶段保留已就绪的MySQL、Redis容器和三个日常数据卷；前述依赖补丁升级只更换对应依赖容器。

发布失败保持停写并保存现场，不自动切旧应用搭配新 schema。成功后将应用引用固定为 CI 标签、依赖固定为原镜像 ID；后续普通 Compose 启动继续使用该版本。`start.ps1` 拒绝在这种环境中源码覆盖构建。

独立角色验收采用全新 `campuseats-improvement-...` 项目和非日常端口，使用同一制品及匹配依赖镜像。只在明确全新环境为发布入口增加 `-Initialize -ProjectName <独立项目> -EnvFile <独立配置>`；它拒绝复用已有同名容器或卷。验收数据留在独立项目中。

发布验证使用的临时恢复材料须配套包含已验证数据库／上传／配置、匹配的应用制品与所需镜像，记录摘要及来源，并保留该次发布所需的实际文件。发布完成前及回收清单获确认前，临时恢复集保存在受保护的本机目录。回收后保留验收记录。

## 源码环境升级

仅适用于已从源码构建的环境。首次部署见[源码路线配置](#source-start)。GHCR 演示和已采用 CI 制品的环境不要执行 `start.ps1`。升级前核对原项目名、环境文件和持久卷，准备好 Java 21、Maven 和 Docker。脚本默认会运行后端验证。

**先保护旧版数据。** `start.ps1` 构建镜像后先对 MySQL 和 Redis 执行 `compose up`，镜像变化时可能重建依赖容器。脚本内置备份发生在这一步之后、应用迁移之前，无法保证保留依赖切换前的数据。

按首页源码路线升级时，在原版本根目录用 PowerShell 7 逐条执行。若最初部署选用了其他名称或配置，替换为原值。省略参数会选中 `campuseats-v1` 与根目录 `.env`。先核对并保留原卷、配置和四个旧镜像，停止 Web 和 Java 后单独备份。

```powershell
docker compose --env-file .env -p campuseats-source-demo stop --timeout 60 web server
pwsh -NoProfile -File ./scripts/safe-backup.ps1 -ProjectName campuseats-source-demo -EnvFile .env
```

确认本次独立恢复验证通过并生成 `verified.json` 后，再切换到已在独立环境验收的目标源码，沿用原项目名和配置。备份失败时停止升级。手动停写后，原应用在脚本启动时已停止，失败时勿依赖自动重启。

```powershell
pwsh -NoProfile -File ./scripts/start.ps1 -ProjectName campuseats-source-demo -EnvFile .env
```

脚本执行顺序及升级后的检查如下。

1. 默认执行后端验证，检查 Compose 配置，为原 Java 和 Web 镜像添加回退标签。
2. 构建镜像，在原卷上启动或更新 MySQL 和 Redis，然后检查已有业务表与 Flyway 历史。
3. 已有业务表且 Flyway 历史有效、数据库版本不高于源码时，确保 Web 和 Java 已停止，再做一次应用迁移前备份。即使没有新迁移也会执行。
4. 备份全部数据库表的行数与校验和、上传文件（包括私有举证）、配置及挂载清单，写入受保护的 `.local/backups`。
5. 独立 MySQL 容器导入备份，检查全表校验和、数量、文件哈希、订单归属与配额；新版备份额外检查结算总额及退款数量和金额约束。
6. 启动新版，Flyway执行尚未执行的迁移。V13—V17追加本地凭据、履约运营、持久消息、模拟账务与集合索引；V18—V19增加余额对账索引，V20—V23增加支付、身份通知、文件元数据及多实例协调，V24 补充期间流水覆盖索引，V25 为店铺和订单新增取餐点字段，并为消息新增退款关联字段。历史迁移不修改，原字段保持，历史模拟交易明确标记 `MOCK`，不伪造渠道记录。缺失阶段从升级时开始计时，历史金额保存为期初。
7. 脚本等待四服务健康。随后按[首页](../README.md#状态日志与暂停)手动执行对应端口的 `smoke.ps1`，确认通过后再结束维护。如果本次升级包含 V5，既有员工会话会在该迁移中撤销，员工需重新登录。

已有部署升级时沿用原 Compose 项目及持久卷。不要修改任何已经执行的迁移（以数据库 `flyway_schema_history` 为准），后续变更继续新增迁移；不能清空数据库或删除原卷代替升级。

## 独立验收

使用不同 Compose 项目名、端口和镜像标签，例如 `campuseats-improvement-20261026` 与 `28087`。迁移先在独立恢复副本演练，角色体验使用成功CI的同一应用制品。运行前检查名称和端口占用，不复用来源不明资源；验收项目产生的数据不复制回日常数据库。

验收镜像通过 `SERVER_IMAGE`、`WEB_IMAGE` 显式命名，避免覆盖其他项目使用的标签。密钥与 `.env` 留在 `.local`，不要输出或提交。

## 失败与回滚

数据库 DDL 不应假设能整体事务回滚。迁移失败时暂停应用写入，保留失败现场及升级前备份，不自动删除或重建业务数据。

启动脚本记录旧镜像、运行状态以及升级前后的数据库结构和完整Flyway历史指纹。候选启动失败时先停止候选应用；只有数据库结构及迁移历史均未变化、旧应用此前正常运行且旧镜像齐全时，才尝试恢复旧应用镜像并检查健康。自动恢复成功仍以发布失败退出，不将回退当作新版发布成功。结构发生变化、结果未知或回退失败时，保持维护状态并保留现场；记录位于 `.local/releases/`。

回退需要配套恢复升级前数据库、上传文件和原运行镜像；仅切换旧镜像不能撤销表结构变化。先在独立容器验证恢复，再在维护窗口执行恢复。升级后若已有新写入，恢复旧快照会丢失这些写入，必须先另行保存并决定恢复范围。

备份和回滚材料保存在受保护的本机 `.local`。清理重复镜像前可先用 `docker image save` 导出匹配备份的镜像，并记录 SHA-256；需要回滚时先 `docker image load`。只清理明确归属 CampusEats 的冗余容器、镜像和本轮验收专用卷，禁止全局 prune。

新版通过健康、数据一致性、镜像扫描和独立恢复验证后，按实际归属及引用关系处理旧应用镜像。完整备份、回退资料、离线镜像包及过时验证文件按维护者确认的清单移入 Windows 回收站，待确认的恢复材料继续留在受保护的 `.local`。保留当前镜像、日常业务卷、必要配置、其他项目及归属不明的资源。

源码构建会复用 Docker 缓存；更新系统包时刷新过期运行层并扫描实际镜像。已采用CI制品的环境应修复CI构建并重新获取通过门禁的包，不以本机重建替代同一制品，不在运行容器中手改包或放宽门禁。

菜单缓存属于可重建数据，不包含在数据库／上传恢复集内。缓存使用epoch和代际封装；跨缓存格式回滚到旧镜像时，应在暂停Web／Java、恢复匹配数据库与上传文件后，仅清理本项目Redis中的菜单键，再启动应用。保留限流等其它Redis状态，不能用全库清空替代。以下命令只针对日常项目的派生菜单键，不能在仍接受业务写入时执行：

```powershell
docker compose -p campuseats-v1 exec -T redis sh -c 'export REDISCLI_AUTH="$REDIS_PASSWORD"; redis-cli --scan --pattern "campus:store:*:catalog" | while IFS= read -r key; do redis-cli UNLINK "$key" >/dev/null; done'
```

历史支付、退款或完成时间缺失时保留为未知，按日统计只计入有可验证事件日期的金额。缺少完成时间的历史订单由人工核对售后期限。

## 构建与旧数据库注意事项

后端镜像使用 `MAVEN_MIRROR_URL` 构建参数选择 Maven 源，默认值见根目录 `Dockerfile`，可改为 `https://repo.maven.apache.org/maven2`。直接调用 `docker compose build` 前也应保留旧镜像；`start.ps1` 会先建立 `rollback-时间戳` 标签，构建失败不会停止旧应用。

无 Flyway 历史的非空数据库不能交给启动脚本自动 baseline。先保留旧镜像、数据库与上传备份，再恢复到独立克隆。可用 `scripts/migration-preflight.ps1 -ProjectName <克隆项目名>` 检查重复订单号、用户标识和孤立归属，并人工对照 `V1__legacy_schema.sql`；脚本检查上述重复标识和归属；完整 schema 对照与冲突处理由维护者完成。

只有确认克隆 schema 与 V1 一致后，才能在该克隆明确使用 `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`、`SPRING_FLYWAY_BASELINE_VERSION=1` 做一次性基线，之后移除配置，由 Flyway 执行后续迁移。克隆验收通过后再规划目标库维护窗口；不要对未知结构的日常库直接复制这些设置。
