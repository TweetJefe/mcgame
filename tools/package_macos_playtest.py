"""Пакет плейтеста macOS ARM64: JAR, Java и запуск/сборка DMG на самом Mac."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tarfile
from urllib.parse import urlparse
import zipfile


def executable(archive, name, content):
    info = zipfile.ZipInfo(name)
    info.create_system = 3
    info.external_attr = (0o100755 << 16)
    archive.writestr(info, content.encode('utf-8'), compress_type=zipfile.ZIP_DEFLATED)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--backend-url', required=True)
    parser.add_argument('--java-archive', type=Path, required=True)
    parser.add_argument('--java-sha256', required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    libs = root / 'client-libgdx/build/playtest/lib'
    jars = sorted(libs.glob('*.jar'))
    if not jars or not (libs / 'client-libgdx-jvm.jar').exists():
        raise SystemExit('Сначала выполните :client-libgdx:stagePlaytest')
    uri = urlparse(args.backend_url)
    if uri.scheme != 'https' or not uri.hostname or uri.username or uri.query or uri.fragment:
        raise SystemExit('Нужен публичный HTTPS-адрес бэкенда')
    digest = hashlib.file_digest(args.java_archive.open('rb'), 'sha256').hexdigest()
    if digest.lower() != args.java_sha256.lower():
        raise SystemExit('SHA-256 архива Java не совпал')
    with tarfile.open(args.java_archive) as tar:
        home = next((name.rsplit('/bin/java', 1)[0] for name in tar.getnames() if name.endswith('/Contents/Home/bin/java')), None)
    if not home or '..' in Path(home).parts:
        raise SystemExit('Не найден macOS JDK в архиве')
    # jpackage читает зависимости из Class-Path главного JAR.
    main_jar = libs / 'client-libgdx-jvm.jar'
    staged_main = libs.parent / 'mac-client.jar'
    values = ['Manifest-Version: 1.0', 'Main-Class: org.mobachess.desktop.DesktopLauncherKt',
              'Class-Path: ' + ' '.join(j.name for j in jars if j != main_jar)]
    lines = []
    for value in values:
        while len(value.encode('utf-8')) > 70:
            lines.append(value[:70]); value = ' ' + value[70:]
        lines.append(value)
    manifest = ('\r\n'.join(lines) + '\r\n\r\n').encode('utf-8')
    with zipfile.ZipFile(main_jar) as original, zipfile.ZipFile(staged_main, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=1) as target:
        for entry in original.infolist():
            if entry.filename.upper() == 'META-INF/MANIFEST.MF':
                continue
            with original.open(entry) as src, target.open(entry, 'w') as dst:
                shutil.copyfileobj(src, dst, 1024 * 1024)
        target.writestr('META-INF/MANIFEST.MF', manifest)
    prefix = 'MobaChess-Mac-AppleSilicon/'
    bootstrap = """#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [[ "$(uname -s)" != "Darwin" ]]; then echo "Этот пакет предназначен для macOS."; exit 1; fi
if [[ "$(uname -m)" != "arm64" && "$(sysctl -n hw.optional.arm64 2>/dev/null || echo 0)" != "1" ]]; then echo "Нужен Mac с чипом Apple Silicon (M-серия)."; exit 1; fi
JAVA_HOME="$ROOT/.runtime/__HOME__"
if [[ ! -x "$JAVA_HOME/bin/java" ]]; then
  echo "Подготовка встроенной Java — один раз..."
  cd "$ROOT"
  printf '%s  %s\n' '__CHECKSUM__' 'java-macos-arm64.tar.gz' | shasum -a 256 -c -
  mkdir -p "$ROOT/.runtime"
  tar -xzf "$ROOT/java-macos-arm64.tar.gz" -C "$ROOT/.runtime"
fi
BACKEND="$(cat "$ROOT/server-url.txt")"
export JAVA_HOME
"""
    bootstrap = bootstrap.replace('__HOME__', home).replace('__CHECKSUM__', digest)
    start = """#!/bin/bash
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/runtime.sh"
cd "$ROOT"
exec "$JAVA_HOME/bin/java" -XstartOnFirstThread "-Dmobachess.backendUrl=$BACKEND" -cp "$ROOT/lib/*" org.mobachess.desktop.DesktopLauncherKt
"""
    dmg = """#!/bin/bash
set -euo pipefail
source "$(cd "$(dirname "$0")" && pwd)/runtime.sh"
mkdir -p "$ROOT/dmg"
"$JAVA_HOME/bin/jpackage" --type dmg --name "Moba Chess" --app-version 0.1.0 \
  --input "$ROOT/lib" --main-jar client-libgdx-jvm.jar \
  --main-class org.mobachess.desktop.DesktopLauncherKt --dest "$ROOT/dmg" \
  --runtime-image "$JAVA_HOME" --mac-package-identifier org.mobachess.playtest \
  --java-options '-XstartOnFirstThread' --java-options "-Dmobachess.backendUrl=$BACKEND"
open "$ROOT/dmg"
echo "DMG готов."
"""
    readme = """MOBA CHESS — ПЛЕЙТЕСТ ДЛЯ MAC APPLE SILICON

1. Распакуйте весь ZIP в отдельную папку, например на рабочем столе.
2. Откройте Start Game.command. Java уже в архиве; ставить её отдельно не нужно.
3. Зарегистрируйте свой аккаунт в игре и выберите онлайн-поиск одновременно со вторым игроком.

Для DMG: откройте Build DMG.command. Сборка выполняется на Mac;
готовый DMG появится в папке dmg и включает Java.

Если macOS просит разрешение на запуск, используйте контекстное меню → Открыть
или стандартное разрешение в «Системные настройки → Конфиденциальность и безопасность».
Если .command потерял право запуска: в Терминале выполните
chmod +x "Start Game.command" "Build DMG.command"
из папки пакета.

Адрес сервера находится в server-url.txt. Компьютер хозяина, Docker и ngrok
должны работать во время игры. Публичный доступ ведёт в обычный онлайн-матч.
Локальная песочница в этот туннель не включена.

Это пакет файлов для Mac, подготовленный на Windows. Сам DMG и запуск
на macOS должны быть проверены на настоящем Mac; здесь они не запускались.
"""
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.output, 'w', compression=zipfile.ZIP_STORED) as archive:
        for jar in jars:
            archive.write(staged_main if jar == main_jar else jar, prefix + 'lib/' + jar.name)
        archive.write(args.java_archive, prefix + 'java-macos-arm64.tar.gz')
        executable(archive, prefix + 'runtime.sh', bootstrap)
        executable(archive, prefix + 'Start Game.command', start)
        executable(archive, prefix + 'Build DMG.command', dmg)
        archive.writestr(prefix + 'server-url.txt', args.backend_url.rstrip('/'))
        archive.writestr(prefix + 'ПРОЧИТАЙ.txt', readme.encode('utf-8'))
        archive.writestr(prefix + 'build-info.json', json.dumps({'backend_url': args.backend_url, 'java_sha256': digest, 'platform': 'macos-arm64'}, indent=2))
    print(f'Пакет: {args.output} ({args.output.stat().st_size / 1024**2:.1f} MB)')


if __name__ == '__main__':
    main()
