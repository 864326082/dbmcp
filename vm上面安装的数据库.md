# VM 上面安装的数据库

截至 2026-03-21，当前 AlmaLinux 9.7 VM `192.168.141.128` 上与 `dbmcp` 相关的数据库环境如下。

## 当前 VM 上可访问的实例信息

| 类型 | 实际服务 | 地址 | 库/服务名 | 用户名 | 密码 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| MySQL | MariaDB 11.4 | `192.168.141.128:3306` | `appdb` | `dbmcp` | `dbmcp123` | 走 MySQL 协议 |
| PostgreSQL | PostgreSQL 16 | `192.168.141.128:5432` | `appdb` | `dbmcp` | `dbmcp123` | 本轮已完成播种与冒烟 |
| SQL Server 兼容入口 | Babelfish | `192.168.141.128:1433` | `master` | `babelfish_user` | `12345678` | 不是微软官方 SQL Server，而是兼容入口 |
| Oracle | Oracle Free | `192.168.141.128:1521` | `FREEPDB1` | `dbmcp` | `Dbmcp123!` | 当前 schema 为 `DBMCP` |
| 达梦 | Dameng | `192.168.141.128:5236` | 留空即可 | `SYSDBA` | `Dbmcp123` | 当前环境下“库/服务名”建议留空 |
| MongoDB | mongod | `192.168.141.128:27017` | `appdb` | 无 | 无 | 本轮已完成 live 播种与冒烟 |
| Redis | Redis 7 | `192.168.141.128:6379` | `db 0` | 无 | `dbmcp123` | 本轮已完成播种与冒烟 |

## KingbaseES 状态

KingbaseES 这轮已经完成：

- `DbType` 接入
- JDBC 适配器接入
- 连接表单与 smoke CLI 支持
- Maven 驱动依赖集成

但当前 VM 上没有纳入一个可直接用于联调的 KingbaseES 实例，本轮也不把 license 相关部署作为阻塞项。

## dbmcp 当前数据库支持状态

### 已完成代码接入

- SQL Server
- Oracle
- MySQL
- 达梦
- PostgreSQL
- KingbaseES
- MongoDB
- Redis

### 已完成当前 VM 环境 live 验证

- MySQL
- SQL Server 兼容入口（Babelfish）
- Oracle
- 达梦
- MongoDB
- PostgreSQL
- Redis

## 保留的样本对象

为了手工复测和发版前验收，当前保留这些样本对象：

### 关系型

- MySQL：`appdb.DBMCP_UI_PREVIEW_SAMPLE`
- SQL Server 兼容入口（Babelfish）：`dbo.DBMCP_UI_PREVIEW_SAMPLE`
- Oracle：`DBMCP.DBMCP_UI_PREVIEW_SAMPLE`
- 达梦：`SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`
- PostgreSQL 目标样本表：`public.dbmcp_ui_preview_sample`

### 非关系型

- MongoDB：`appdb.dbmcp_ui_preview_sample`
- Redis：
  - `db0:dbmcp_ui_preview_string`
  - `db0:dbmcp_ui_preview_hash`
  - `db0:dbmcp_ui_preview_list`
  - `db0:dbmcp_ui_preview_set`
  - `db0:dbmcp_ui_preview_zset`

## 统一样本语义

统一主键 / 标识样本：

- `1001`
- `1002`
- `1003`

统一敏感字段语义：

- `PHONE_NO`
- `EMAIL`
- `ID_CARD_NO`
- `QQ_NO`
- `WECHAT_ID`
- `CONTACT_ADDRESS`

说明：

- 达梦保留了更早的 UI 回归样本，所以 `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE` 当前总行数为 `6`
- 其他已播种成功的关系型样本对象当前总行数为 `3`
- MongoDB 样本集合当前为 `3` 个文档
- Redis 样本按键类型分开保留，不伪造成“表”

## 使用提示

- 如果 VM 重启后服务没起来，需要先在 VM 上启动对应容器。
- 当前 VM 只有 2.6 GiB 内存。为了拉起 PostgreSQL 和 Redis，我本轮先停掉了 `dbmcp-mysql`、`dbmcp-babelfish`、`dbmcp-oracle`，再启动 `dbmcp-postgres` 和 `dbmcp-redis`。
- 如果你后续要回测 MySQL / SQL Server 兼容入口 / Oracle，需要把前面三个容器重新启动，并视情况停掉 PostgreSQL / Redis。
- 当前 `1433` 是 Babelfish 兼容环境，不是微软官方 SQL Server；产品 UI 里仍只保留一个 `SQL Server` 类型。
- Babelfish 返回的表名 / 列名可能显示为小写，这是预期兼容行为。
- `dbmcp` 已修复 Babelfish preview 行键名大小写与列元数据不一致导致的“有 3 行但预览表格空白”问题。
- MongoDB 在 `dbmcp` 里按 `数据库 -> 集合 -> 字段` 展示；嵌套对象会拍平成点路径。
- Redis 在 `dbmcp` 里按 `逻辑库 -> 键类型 -> 键` 展示；`HASH` 最适合字段级脱敏，其他键类型主要展示合成列预览。
