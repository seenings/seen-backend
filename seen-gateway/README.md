# seen-gateway 网关

> **池老师出品** — 「转觅」（SEEN）后端的统一入口：基于 Spring Cloud Gateway（WebFlux）的路由网关。

简体中文 | [English](README.en.md)

> **文档约定**：本文件与 [README.en.md](README.en.md) 为双语对照文档，章节编号、段落、表格行与链接一一对应；修改其中一份时必须同步修改另一份。本文件只做模块介绍，环境配置与构建、发布命令见上级 [HELP.md](../HELP.md)。

## 1 模块定位

| 项目属性 | 内容 |
|---|---|
| 模块坐标 | `io.github.seenings:seen-gateway` |
| 父工程 | [seen-backend](../README.md) |
| 核心依赖 | `spring-cloud-starter-gateway-server-webflux`（响应式网关）、`spring-cloud-starter-zookeeper-discovery`（服务发现） |
| 核心职责 | 路由微服务应用：统一入口、路由转发、服务发现 |
| 作者 | 池老师 |

## 2 工作方式

1. 网关以 WebFlux 响应式方式运行，向下游微服务转发请求；
2. 通过 ZooKeeper 注册中心发现下游服务实例，无需写死地址；
3. 属于多模块工程的一个子模块，随父工程一起构建与发布。

## 3 文档导航

| 文档 | 用途 |
|---|---|
| [README.md](README.md) | 模块介绍（简体中文，本文件） |
| [README.en.md](README.en.md) | Module introduction (English) |
| [../README.md](../README.md) | 后端项目总览（简体中文） |
| [../HELP.md](../HELP.md) | 后端操作手册：构建、发布、原生镜像命令 |

---

池老师出品
