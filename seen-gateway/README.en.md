# seen-gateway Gateway

> **Produced by 池老师** — The single entry point of the "转觅" (SEEN) backend: a routing gateway built on Spring Cloud Gateway (WebFlux).

[简体中文](README.md) | English

> **Document convention**: This file and [README.md](README.md) are bilingual counterparts. Section numbers, paragraphs, table rows, and links correspond one-to-one; whenever either file is changed, the other must be updated in sync. This file is the module introduction only — for environment setup, build, and release commands see the parent [HELP.md](../HELP.md).

## 1 Module Overview

| Attribute | Content |
|---|---|
| Coordinates | `io.github.seenings:seen-gateway` |
| Parent project | [seen-backend](../README.en.md) |
| Core dependencies | `spring-cloud-starter-gateway-server-webflux` (reactive gateway), `spring-cloud-starter-zookeeper-discovery` (service discovery) |
| Responsibility | Routing microservice: single entry point, route forwarding, service discovery |
| Author | 池老师 |

## 2 How It Works

1. The gateway runs reactively on WebFlux and forwards requests to downstream microservices;
2. Downstream service instances are discovered through the ZooKeeper registry, so no hard-coded addresses are needed;
3. It is a sub-module of the multi-module project and is built and released together with the parent project.

## 3 Documentation Navigation

| Document | Purpose |
|---|---|
| [README.md](README.md) | 模块介绍（简体中文） |
| [README.en.md](README.en.md) | Module introduction (English, this file) |
| [../README.md](../README.md) | Backend overview (Simplified Chinese) |
| [../HELP.md](../HELP.md) | Backend operations manual: build, release, native image commands |

---

池老师出品
