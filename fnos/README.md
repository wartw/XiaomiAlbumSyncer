# 飞牛 fnOS FPK 部署

将小米相册同步打包为飞牛 fnOS 的 `.fpk` 安装包。应用以 Docker 方式运行，
直接拉取官方多架构镜像 `ghcr.io/wartw/xiaomialbumsyncer`，由飞牛的
Docker 项目（`config/resource` 中的 `docker-project`）托管容器启停。

## 安装

1. 从 [Releases](https://github.com/wartw/XiaomiAlbumSyncer/releases) 下载对应架构的
   `.fpk`（`xiaomi-album-syncer_<版本>_x86.fpk` 或 `..._arm.fpk`）。
2. 打开飞牛 fnOS「应用商店」，点击左下角「手动安装」，上传该 `.fpk`。
3. 按向导设置 Web 访问端口（默认 `8232`），完成安装。
4. 在桌面点击「小米相册同步」图标进入 Web 界面，配置小米云账号与同步任务。

> **前提**：NAS 需能匿名拉取镜像，请确保 GitHub Packages 中该镜像为 **Public**；
> 若保持私有，需在飞牛的 Docker 中先登录 GHCR。

## 数据与端口

- 下载照片：`<应用数据目录>/download` → 容器 `/app/download`
- 数据库：`<应用数据目录>/db` → 容器 `/app/db`
- Web 端口：安装向导设置，可在应用「设置」中修改；容器内固定监听 `8080`
- 卸载时默认保留数据，可在卸载向导中选择一并删除

如需把下载目录挪到更大的存储卷，可在飞牛「Docker」项目中编辑该 compose 的挂载路径。

## 本地构建

```bash
# 产出 fnos/.. 上级目录下的 xiaomi-album-syncer_<version>_x86.fpk
fnos/build.sh <version> x86 dist
fnos/build.sh <version> arm dist
```

`build.sh` 会把 compose 里的 `${VERSION}` 固化为指定版本（镜像 tag），
保留 `${TRIM_SERVICE_PORT}` / `${TRIM_PKGVAR}` 交给 fnOS 运行时解析，
计算 `app.tgz` 的 md5 写入 manifest `checksum`，并打包为 `.fpk`。

## 自动发布

`.github/workflows/fpk-publish.yml` 在推送 `v*` tag 时构建 x86 与 arm 两个 `.fpk`
并上传到对应 Release；手动触发时仅产出构建工件。镜像由 `docker-publish.yml`
在同一 tag 上构建，二者并行。

## 目录结构

```
fnos/
├── manifest                    # 应用身份信息
├── docker/docker-compose.yaml  # 运行镜像的 compose（解压到 target）
├── config/
│   ├── privilege               # 以 package 用户运行
│   └── resource                # docker-project + 端口配置
├── wizard/                     # 安装/配置/卸载向导
├── ui/                         # 桌面图标与入口配置
├── cmd/                        # 生命周期脚本（common 为共享库）
├── xiaomi-album-syncer.sc      # 端口转发声明
├── ICON.PNG / ICON_256.PNG     # 应用图标
└── build.sh                    # 打包脚本
```
