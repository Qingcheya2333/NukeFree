# NukeFree

一个**完全独立、纯本地、开源**的微信 Xposed 模块复刻实现，对标 Nuke 的核心增强功能，但**没有任何服务器、登录、激活码或 VIP 限制**。所有开关保存在本模块自己的 `SharedPreferences` 中，功能开箱即用。

## 与闭源原版的区别

| 维度 | 原版 Nuke | NukeFree |
|---|---|---|
| 源码 | 闭源，GitHub 仅 README | 本仓库完整 Kotlin 源码 |
| VIP 判定 | native `syncClient` 服务端下发 `ACTIVE`+`VIP` | **不存在**，无 VIP 概念 |
| 服务器 | `guang233.com` + `nuke.pay.guang233.com` | **零网络请求** |
| 模块证明 | `libnuke_bridge.so` + Ed25519 + `.note.nksig` | 无 |
| 开发环境 | — | GitHub Actions 云端构建，无需手机/本地编译 |

## 功能清单（全部免费开放）

- 防撤回（文字 / 图片）、朋友圈防撤回
- 红包 / 转账本地提醒（不自动领取）
- 发送原图默认勾选、消息精确时间显示
- 修改聊天记录（新）：本机修改消息内容 / 时间（对应原版 premium 功能）
- 替换好友头像：按 wxid 在本机显示自定义头像（对应原版 premium 功能）
- 支付 PIN 加密存储：AES-256-GCM，密钥仅存在本机（对应原版 premium 功能）
- 自动回复、快捷短语、清理发现页入口
- 配置导出 / 导入（JSON）

## 安装

1. 从本仓库 GitHub Actions 下载构建产物 `NukeFree-release`（`app-release-unsigned.apk`）。
2. 手机安装该 APK（签名冲突时先卸载同名旧版）。
3. 在 LSPosed 中启用 NukeFree，作用域勾选「微信」。
4. 强行停止微信并重新打开；在微信首页长按右上角「+」可打开本地功能菜单，或打开 NukeFree App 主界面设置。

## 编译（云端，零本地环境）

推送到 `main` 或手动触发 `.github/workflows/build.yml`，GitHub Actions 使用 Ubuntu + JDK 17 + Gradle 8.9 自动构建并上传 APK 制品。

## 免责声明

仅用于个人学习与备份自己设备上的消息内容；不连接任何服务器，不修改微信服务器数据。使用后果自负。
