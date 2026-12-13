#!/usr/bin/env python3
"""Упаковка staging клиента в приложение с Java 21; только стандартная библиотека."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import plistlib
import re
import shutil
import subprocess
import tempfile
import zipfile

APP = "Cursed Grid"
ARCHIVE_PREFIX = APP.replace(" ", "")
ICON_DIR = Path(__file__).resolve().parents[1] / "packaging" / "icons"
MAIN_CLASS = "org.mobachess.desktop.DesktopLauncherKt"
MAIN_ENTRY = MAIN_CLASS.replace(".", "/") + ".class"
TARGETS = {"windows-x64": ("Windows", "x86_64"), "macos-arm64": ("Darwin", "aarch64"), "macos-x64": ("Darwin", "x86_64")}


def archive_name(target):
    return f"{ARCHIVE_PREFIX}-{target}.zip"


def app_icon(target):
    return ICON_DIR / ("CursedGrid.icns" if target.startswith("macos") else "CursedGrid.ico")


def host_target():
    arch = {"amd64": "x86_64", "arm64": "aarch64"}.get(platform.machine().lower(), platform.machine().lower())
    return platform.system(), arch


def app_version(tag):
    match = re.fullmatch(r"v?([0-9]+)\.([0-9]+)\.([0-9]+)(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?", tag)
    if not match:
        raise ValueError("Release tag должен иметь вид v1.2.3, допустимы -prerelease и +metadata")
    parts = tuple(int(part) for part in match.groups())
    if not 1 <= parts[0] <= 65535 or any(part > 65535 for part in parts[1:]):
        raise ValueError("Для Windows/macOS major должен быть 1..65535, остальные части 0..65535")
    return ".".join(map(str, parts))


def main_jar(stage):
    files = sorted(stage.iterdir())
    if not files or any(p.is_symlink() or not p.is_file() or p.suffix != ".jar" for p in files):
        raise ValueError("Staging должен содержать только обычные JAR-файлы stagePlaytest")
    candidates = []
    for path in files:
        with zipfile.ZipFile(path) as archive:
            if MAIN_ENTRY in archive.namelist():
                candidates.append(path.name)
    if len(candidates) != 1:
        raise ValueError(f"Ожидался один JAR с {MAIN_ENTRY}, найдено: {len(candidates)}")
    return candidates[0]


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def image_paths(image, target):
    if target.startswith("macos"):
        return image / "Contents/app", image / "Contents/MacOS" / APP
    return image / "app", image / (APP + ".exe")


def verify_image(image, stage, target):
    app_dir, launcher = image_paths(image, target)
    config = (app_dir / (APP + ".cfg")).read_text(encoding="utf-8")
    # Проверяем не только наличие файлов: каждый dependency JAR обязан быть в classpath launcher.
    classpath = "\n".join(line for line in config.splitlines() if line.startswith("app.classpath="))
    for jar in stage.glob("*.jar"):
        if not (app_dir / jar.name).is_file() or jar.name not in classpath:
            raise ValueError(f"Launcher classpath не содержит dependency {jar.name}")
    runtime = image / ("Contents/runtime/Contents/Home" if target.startswith("macos") else "runtime")
    if not (runtime / "lib/modules").is_file() or not (runtime / "release").is_file():
        raise ValueError("Приложение не содержит bundled Java runtime")
    if 'JAVA_VERSION="21.' not in (runtime / "release").read_text(encoding="utf-8"):
        raise ValueError("Встроенный runtime должен быть Java 21")
    if not launcher.is_file():
        raise ValueError("Не создан нативный launcher")
    if target.startswith("macos") and "-XstartOnFirstThread" not in config:
        raise ValueError("macOS launcher должен включать -XstartOnFirstThread")
    if target.startswith("macos"):
        info = plistlib.loads((image / "Contents/Info.plist").read_bytes())
        icon = image / "Contents/Resources" / info["CFBundleIconFile"]
        if info["CFBundleName"] != APP or icon.read_bytes() != app_icon(target).read_bytes():
            raise ValueError("Название или значок приложения macOS не соответствуют релизу")
    return launcher


def smoke(image, target, report_dir):
    _, launcher = image_paths(image, target)
    report_dir.mkdir(parents=True, exist_ok=True)
    capture = report_dir / "packaged-account.png"
    capture.unlink(missing_ok=True)
    env = os.environ.copy()
    # Только дочерний процесс: никакой адрес платформы или truststore в дистрибутив не записывается.
    env["JAVA_TOOL_OPTIONS"] = ('-Dmobachess.accountUiSmoke=true -Dmobachess.backendUrl=https://example.invalid '
                                f'-Dmobachess.capture="{capture.as_posix()}"')
    options = {"creationflags": subprocess.CREATE_NO_WINDOW} if os.name == "nt" else {}
    with (report_dir / "packaged-smoke.log").open("w", encoding="utf-8") as log:
        subprocess.run([str(launcher)], env=env, cwd=report_dir, stdout=log, stderr=subprocess.STDOUT,
                       check=True, timeout=180, **options)
    if not capture.is_file() or capture.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("Packaged launcher не создал контрольный кадр экрана аккаунта")


def runtime_smoke(image, target, report_dir):
    """Проверка launcher/JVM/JNI/ресурсов без зависимости от OpenGL на hosted runner."""
    _, launcher = image_paths(image, target)
    report_dir.mkdir(parents=True, exist_ok=True)
    report = report_dir / "packaged-runtime.txt"
    report.unlink(missing_ok=True)
    env = os.environ.copy()
    env["JAVA_TOOL_OPTIONS"] = ('-Dmobachess.packagedRuntimeSmoke=true '
                                f'-Dmobachess.runtimeSmokeReport="{report.as_posix()}"')
    options = {"creationflags": subprocess.CREATE_NO_WINDOW} if os.name == "nt" else {}
    log_path = report_dir / "packaged-runtime.log"
    try:
        with log_path.open("w", encoding="utf-8") as log:
            subprocess.run([str(launcher)], env=env, cwd=report_dir, stdout=log, stderr=subprocess.STDOUT,
                           check=True, timeout=60, **options)
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
        raise RuntimeError(f"Runtime smoke failed ({type(error).__name__}); см. {log_path}") from error
    if not report.is_file() or report.read_text(encoding="utf-8").strip() != "PACKAGED_RUNTIME_SMOKE_PASSED":
        raise ValueError(f"Launcher не подтвердил проверку Java/JNI/ресурсов; см. {log_path}")


def package(stage, output, target, java_home, run_smoke=False, version="1.0.0",
            run_runtime_smoke=False, client_config=None):
    version = app_version(version)
    stage, output, java_home = stage.resolve(), output.resolve(), java_home.resolve()
    if host_target() != TARGETS[target]:
        raise ValueError(f"Нужен нативный runner {TARGETS[target]}, найден {host_target()}")
    release = (java_home / "release").read_text(encoding="utf-8")
    if 'JAVA_VERSION="21.' not in release:
        raise ValueError("Для production packaging требуется JDK 21")
    jar = main_jar(stage)
    public_config = (client_config.read_text(encoding="utf-8") if client_config is not None
                     else "mode=standard\nbackendUrl=\ntelegramBotUrl=\n")
    output.mkdir(parents=True, exist_ok=True)
    archive_path = output / archive_name(target)
    if archive_path.exists():
        raise FileExistsError(f"Архив уже существует: {archive_path}; выберите пустой output")
    with tempfile.TemporaryDirectory(prefix="client-image-", dir=output.parent) as temp:
        destination = Path(temp)
        macos = target.startswith("macos")
        package_input = stage
        if macos:
            # jpackage подписывает .app при создании. Включаем настройки до подписи,
            # не меняя общий staging Gradle и не добавляя в него локальные файлы.
            package_input = destination / "input"
            package_input.mkdir()
            for path in stage.glob("*.jar"):
                shutil.copyfile(path, package_input / path.name)
            (package_input / "cursedgrid.properties").write_text(public_config, encoding="utf-8")
        executable = java_home / "bin" / ("jpackage.exe" if os.name == "nt" else "jpackage")
        command = [str(executable), "--type", "app-image", "--name", APP, "--app-version", version,
                   "--vendor", APP, "--icon", str(app_icon(target)),
                   "--input", str(package_input), "--dest", str(destination),
                   "--main-jar", jar, "--main-class", MAIN_CLASS, "--add-modules", "ALL-MODULE-PATH"]
        command += ["--java-options", "-Dmobachess.clientConfig=$APPDIR/cursedgrid.properties"]
        if macos:
            command += ["--java-options", "-XstartOnFirstThread", "--mac-package-identifier", "org.mobachess.client"]
        subprocess.run(command, check=True)
        image = destination / (APP + (".app" if macos else ""))
        if macos:
            # Проверяем именно тот ZIP, который скачают игроки, включая вложенный runtime.
            packed = destination / archive_path.name
            extracted = destination / "extracted"
            subprocess.run(["/usr/bin/ditto", "-c", "-k", "--sequesterRsrc", "--keepParent", str(image), str(packed)], check=True)
            subprocess.run(["/usr/bin/ditto", "-x", "-k", str(packed), str(extracted)], check=True)
            image = extracted / image.name
            subprocess.run(["/usr/bin/codesign", "--verify", "--deep", "--strict", "--verbose=2", str(image)], check=True)
        app_dir, _ = image_paths(image, target)
        config_path = app_dir / "cursedgrid.properties"
        if macos:
            if config_path.read_text(encoding="utf-8") != public_config:
                raise ValueError("Конфигурация в архиве macOS отличается от заданной")
        else:
            app_dir.mkdir(parents=True, exist_ok=True)
            config_path.write_text(public_config, encoding="utf-8")
        verify_image(image, stage, target)
        if run_runtime_smoke:
            runtime_smoke(image, target, output.parent / (target + "-smoke"))
        if run_smoke:
            smoke(image, target, output.parent / (target + "-smoke"))
        if macos:
            packed.rename(archive_path)
        else:
            with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
                for path in sorted(image.rglob("*")):
                    if path.is_file():
                        archive.write(path, path.relative_to(image.parent))
    (output / (archive_path.name + ".sha256")).write_text(f"{sha256(archive_path)}  {archive_path.name}\n", encoding="utf-8")
    print(f"Created: {archive_path.name}")
    return archive_path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--output", type=Path)
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--app-version", default="1.0.0", help="Числовая версия или semver release tag")
    parser.add_argument("--client-config", type=Path,
                        help="Публичная конфигурация клиента, например config/client-playtest.properties")
    checks = parser.add_mutually_exclusive_group()
    checks.add_argument("--smoke", action="store_true", help="Графический запуск; требуется рабочий OpenGL")
    checks.add_argument("--runtime-smoke", action="store_true", help="Проверить packaged Java/JNI/ресурсы без графического окна")
    args = parser.parse_args()
    if args.java_home is None:
        parser.error("Задайте JAVA_HOME или --java-home с JDK 21")
    package(args.project / "client-libgdx/build/playtest/lib", args.output or args.project / "build/client-release",
            args.target, args.java_home, args.smoke, args.app_version, args.runtime_smoke,
            args.client_config)


if __name__ == "__main__":
    main()
