# 个人成就系统

**把值得纪念的事，留在自己的成就图谱里。**

个人成就系统是一款本地优先的 Windows 桌面应用。用它记录第一次独立完成的作品、坚持积累的阅读量，或某个想在将来纪念的日子。已经解锁的成就会成为永久记录。

[下载 Windows 安装包](https://github.com/Finaway-sustain/personal-achievement-system/releases) · [反馈问题](https://github.com/Finaway-sustain/personal-achievement-system/issues/new) · [MIT 许可证](LICENSE)

| 主页 · 成就图谱 | 成就库 | 设置 |
| --- | --- | --- |
| <img src="validation/screenshots/soft-home.png" alt="浅灰等高线画布上的成就图谱" width="255"> | <img src="validation/screenshots/soft-library.png" alt="显示解锁概况、累计进度和倒计时的成就库" width="255"> | <img src="validation/screenshots/soft-settings.png" alt="按偏好与应用数据分组的设置页" width="255"> |

## 可以做什么

- **整理成就图谱**。拖动成就卡片、平移画布，用连线表达展示顺序。按分类浏览，也可以为成就使用自定义图片或 GIF 图标。
- **记录不同类型的里程碑**。手动解锁，或按累计进度、已解锁成就数、指定日期和时间自动解锁。隐藏成就会在解锁后揭示。
- **回看积累过程**。在成就库查看完成概况、进度与倒计时。累计进度记录可纠错，也可导出 CSV。
- **随时回到成就记录**。通过系统托盘打开应用，支持解锁通知、音效、全局快捷键和登录时启动。
- **管理自己的数据**。成就存储在本机 SQLite 中。支持完整备份与恢复，以及通过 JSON 导出或合并成就数据。

## 安装和使用

1. 在 [Releases](https://github.com/Finaway-sustain/personal-achievement-system/releases) 下载已发布的 Windows x64 MSI，双击安装。安装包已包含 Java 运行时。
2. 从开始菜单搜索 **个人成就系统**。在成就库点击 **新建成就**，决定手动解锁还是设置自动条件。
3. 升级前从系统托盘选择 **退出程序**，再运行较新版本的 MSI。用户数据库独立存放在 `%LOCALAPPDATA%\PersonalAchievementSystem\achievements.db`。

在「设置 → 备份与迁移」可以备份数据库和导出 JSON。在「设置 → 关于与更新」可以查看版本及检查更新。

## 可选 AI 功能与联网

可以在「设置 → AI 配置」填写兼容 Chat Completions 的服务地址、模型和密钥。只有在新建分类时主动使用生成入口，应用才会把分类名称、说明和生成数量发送到你配置的服务。API 密钥使用 Windows 保护机制保存在本机。清空密钥后保存可移除。应用更新检查会访问 GitHub，可以在「关于与更新」关闭自动检查。

## 从源码运行

本项目使用 **Java 25、JavaFX、SQLite 和 Maven**。系统托盘、全局快捷键及安装集成面向 Windows。

先安装 JDK 25 和 Maven，将 `JAVA_HOME` 指向 JDK，再在项目根目录运行：

```powershell
mvn clean test
mvn javafx:run
```

如需打包 Windows x64 MSI，安装 WiX 3.14，将工具目录加入 PATH，然后运行 `./package-windows.ps1`。输出位于 `dist/<版本>/`。验证界面时可用 `./run.ps1 -Database validation/demo.db` 指定独立数据库。

欢迎在 [Issues](https://github.com/Finaway-sustain/personal-achievement-system/issues) 提交问题或建议。报告问题时，写明应用版本、Windows 版本和复现步骤。

## 许可证

本项目源码使用 [MIT 许可证](LICENSE)。第三方依赖遵循各自的许可证。
