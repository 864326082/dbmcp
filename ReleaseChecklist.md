# Release Checklist

最后更新：2026-03-23

这份清单用于 `dbmcp` 发版前的最短人工验收。

## 1. 构建与测试

先设置 JDK：

```powershell
$env:JAVA_HOME='D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'
$env:Path="$env:JAVA_HOME\bin;C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin;$env:Path"
```

编译：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile
```

完整测试：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q test
```

打安装包：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package
```

安装包产物：
- `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.3.msi`

## 2. 安装版验收

建议使用当前用户安装，并保留目录选择。

推荐安装到：
- `D:\dbmcp`

安装后确认：
- 开始菜单可以启动 `dbmcp`
- 如果安装时选择了创建桌面快捷方式，桌面会出现 `dbmcp`，且不会出现 `dbmcp-mcp`
- 桌面启动没有黑色控制台窗口
- 安装目录同时包含 `dbmcp.exe` 和 `dbmcp-mcp.exe`
- 导出的 MCP 配置优先引用安装目录里的 `dbmcp-mcp.exe`

## 3. 数据库手工验收对象

关系型：
- MySQL：`appdb.DBMCP_UI_PREVIEW_SAMPLE`
- SQL Server 兼容入口：`master.dbo.DBMCP_UI_PREVIEW_SAMPLE`
- Oracle：`DBMCP.DBMCP_UI_PREVIEW_SAMPLE`
- 达梦：`SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`
- PostgreSQL：`public.dbmcp_ui_preview_sample`

非关系型：
- MongoDB：`appdb.dbmcp_ui_preview_sample`
- Redis：
  - `db0:dbmcp_ui_preview_hash`
  - `db0:dbmcp_ui_preview_string`
  - `db0:dbmcp_ui_preview_list`
  - `db0:dbmcp_ui_preview_set`
  - `db0:dbmcp_ui_preview_zset`

## 4. 桌面端手工检查

每个数据库至少走一遍：
1. 新建连接
2. 确认数据库类型切换后，端口和提示文案会联动
3. 测试连接成功且弹窗不关闭
4. 保存连接
5. 左侧导航树展开到对象
6. 双击打开对象详情
7. 查看右侧规则编辑区
8. 查看底部预览数据

额外检查点：
- 自动敏感列回显正常
- `BIZ_*`.`name` 和 `SYS_USER`.`name` 默认自动脱敏，而未命中范围规则的名称类列保持默认可见
- SQL Server 留空“数据库名”时，左侧先出现业务数据库节点，而不是直接刷出 `master/sys/db_*`
- SQL Server 默认不显示 `master / model / msdb / tempdb` 和 `sys / INFORMATION_SCHEMA / guest / db_*`；勾选“显示系统对象”后才出现
- SQL Server 如果连接里已填写数据库名，左侧只显示该数据库一个节点，不再扫描整机数据库
- Oracle / 达梦 的 `CLOB` 预览列显示真实文本内容，而不是 `oracle.sql.CLOB@...` 或驱动对象引用
- 邮箱类字段显示新的部分脱敏形态，例如 `8573217@example.com -> 85****7@e******.com`
- 文本中如果嵌有多个邮箱片段，会逐个部分脱敏，而不是只处理整段值里的第一个标准邮箱
- 密码类字段固定显示 `******`
- 账号标识类字段按“保留首尾”脱敏
- 手工规则保存后预览立即刷新
- Redis 对象列表达到扫描上限时，摘要区出现截断提示

## 5. MCP 验收

重点检查这些目标：
- Trae
- Cursor
- Claude Code
- Codex

检查点：
- Trae 导出包含 `DBMCP_STDIO_OUTPUT_MODE=jsonl`
- Codex 导出是 TOML，不是 JSON
- 安装版导出命令指向安装目录内的 `dbmcp-mcp.exe`
- 不依赖 Maven 路径

## 6. 当前发版结果

当前已重新构建的安装包：
- `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.3.msi`
- SHA256: `4A153F0A602AF3BEDF74DE2172969254D8E9AAD77CEBEA900900F9D00468DEA4`

当前应优先验收的版本：
- `0.1.3`

当前安装验证目录：
- `D:\dbmcp`
