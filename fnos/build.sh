#!/bin/bash
# 构建小米相册同步的飞牛 fnOS .fpk 安装包（自包含，无需外部工具）。
#
# 用法: fnos/build.sh <version> [platform] [outdir]
#   version   版本号（写入 manifest 与 compose 镜像 tag），如 0.21.3；可带或不带前导 v
#   platform  目标架构，x86（默认）或 arm；镜像为多架构，二者引用同一镜像
#   outdir    产物输出目录，默认为仓库根目录
#
# 产物: <appname>_<version>_<platform>.fpk
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

VERSION="${1:?用法: fnos/build.sh <version> [platform] [outdir]}"
VERSION="${VERSION#v}"
PLATFORM="${2:-x86}"
OUTDIR="${3:-$REPO_ROOT}"
mkdir -p "$OUTDIR"
OUTDIR="$(cd "$OUTDIR" && pwd)"

APPNAME="$(grep '^appname' "$SCRIPT_DIR/manifest" | awk -F'=' '{print $2}' | tr -d ' ')"
[ -n "$APPNAME" ] || { echo "ERROR: 无法从 manifest 读取 appname" >&2; exit 1; }

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

# 1. 组装 app.tgz：解压到 target（TRIM_APPDEST）的内容——docker/ 与 ui/。
APP_SRC="$WORK_DIR/app"
mkdir -p "$APP_SRC/docker"
cp "$SCRIPT_DIR/docker/docker-compose.yaml" "$APP_SRC/docker/"
# 将 compose 中的 ${VERSION} 固化为实际版本；${TRIM_SERVICE_PORT}/${TRIM_PKGVAR} 保留给运行时。
sed -i "s/\${VERSION}/${VERSION}/g" "$APP_SRC/docker/docker-compose.yaml"
cp -a "$SCRIPT_DIR/ui" "$APP_SRC/ui"
# 桌面大图标由 ICON_256 生成，避免仓库里存重复文件。
cp "$SCRIPT_DIR/ICON_256.PNG" "$APP_SRC/ui/images/256.png"
( cd "$APP_SRC" && tar -czf "$WORK_DIR/app.tgz" docker ui )

CHECKSUM="$(md5sum "$WORK_DIR/app.tgz" | cut -d' ' -f1)"

# 2. 组装 .fpk 包目录。
PKG="$WORK_DIR/package"
mkdir -p "$PKG"
cp "$WORK_DIR/app.tgz" "$PKG/app.tgz"
cp -a "$SCRIPT_DIR/cmd" "$PKG/cmd"
cp -a "$SCRIPT_DIR/config" "$PKG/config"
cp -a "$SCRIPT_DIR/wizard" "$PKG/wizard"
cp -a "$APP_SRC/ui" "$PKG/ui"
cp "$SCRIPT_DIR"/*.sc "$PKG/" 2>/dev/null || true
cp "$SCRIPT_DIR/ICON.PNG" "$PKG/ICON.PNG"
cp "$SCRIPT_DIR/ICON_256.PNG" "$PKG/ICON_256.PNG"
chmod +x "$PKG"/cmd/* 2>/dev/null || true

# 3. 生成 manifest（固化 version / platform / checksum）。
cp "$SCRIPT_DIR/manifest" "$PKG/manifest"
sed -i "s/^version .*/version         = ${VERSION}/"   "$PKG/manifest"
sed -i "s/^platform .*/platform        = ${PLATFORM}/" "$PKG/manifest"
sed -i "s/^checksum .*/checksum        = ${CHECKSUM}/" "$PKG/manifest"

# 4. 结构校验。
for f in app.tgz manifest ICON.PNG ICON_256.PNG; do
    [ -e "$PKG/$f" ] || { echo "ERROR: 打包缺少 $f" >&2; exit 1; }
done
for d in cmd config ui; do
    [ -d "$PKG/$d" ] || { echo "ERROR: 打包缺少目录 $d" >&2; exit 1; }
done

# 5. 打包为 .fpk（gzip tar）。
FPK_NAME="${APPNAME}_${VERSION}_${PLATFORM}.fpk"
( cd "$PKG" && tar -czf "$OUTDIR/$FPK_NAME" ./* )

echo "Built: $OUTDIR/$FPK_NAME ($(du -h "$OUTDIR/$FPK_NAME" | cut -f1))"
echo "$FPK_NAME"
