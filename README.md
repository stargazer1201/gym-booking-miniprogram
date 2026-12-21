# 健身房会员预约管理微信小程序

毕业设计项目：**健身房会员预约管理微信小程序开发与实现**。

面向单门店健身房，采用单一微信小程序按登录身份提供**会员端、教练端、管理端**三类入口，支持**场地预约、教练一对一预约、团体课程预约**三类业务，并由服务端统一保障角色权限、资源时间冲突、团课容量与事务一致性。

## 技术方案

- **小程序端**：原生微信小程序 + Vant Weapp
- **服务端**：Java + Spring Boot + Spring MVC
- **数据库**：MySQL

## 目录结构

```text
.
├─ miniprogram/   原生微信小程序（23 个业务页、组件、统一请求与字典服务）
├─ server/        Spring Boot 后端服务（11 个控制器、服务层、鉴权与 25 项集成测试）
├─ database/      数据库建表、初始化字典及跨天保鲜演示数据脚本
├─ scripts/       本地一键全仓自动体检脚本（check.ps1 / audit_miniprogram.js）
└─ docs/          需求交接、接口文档、数据库设计、本地运行说明与阶段验收报告
```

## 本地一键体检命令

每次改完代码、提交前或答辩演示前，可直接复制运行：

```powershell
# 全量体检（前端静态契约 + 安全 + 后端 25 项测试）
cd d:\健身房预约管理系统
powershell -ExecutionPolicy Bypass -File .\scripts\check.ps1

# 仅改了小程序前端时跑极速体检（跳过后端 Maven，1 秒出结果）
powershell -ExecutionPolicy Bypass -File .\scripts\check.ps1 -SkipBackend
```

## 快速开始

请查阅 [docs/本地运行说明.md](docs/本地运行说明.md)、[docs/接口文档.md](docs/接口文档.md) 与 [docs/阶段验收测试报告.md](docs/阶段验收测试报告.md)。
