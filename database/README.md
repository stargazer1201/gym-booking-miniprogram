# 数据库脚本目录

本目录用于存放项目数据库初始化、版本迁移与可重复导入的虚构演示数据脚本。

## 目录内容

- `schema/001_init_schema.sql`：全套 19 张核心业务与数据字典表 DDL（支持 `IF NOT EXISTS` 安全重复执行）
- `seed/001_init_dict_and_demo.sql`：初始数据字典（12 类字典 + 全部业务分类与系统状态项）、门店预约规则配置及虚构演示数据（支持幂等重复执行）

## 本地库准备约定

- 数据库名：`gym_booking`
- 字符集：`utf8mb4`
- 排序规则：`utf8mb4_0900_ai_ci`
- 门店统一时区：`Asia/Shanghai`

## 执行方式（任选其一）

1. **通过 Navicat**：连接本机 MySQL → 打开 `gym_booking` → 依次运行 `schema/001_init_schema.sql` 与 `seed/001_init_dict_and_demo.sql`。
2. **通过 Spring Boot 受控参数（无需手输密码）**：在 `server/` 目录执行：
   ```powershell
   mvn spring-boot:run "-Dspring-boot.run.arguments=--app.db.run-init-scripts=true"
   ```
