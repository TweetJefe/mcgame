#!/usr/bin/env python3
"""Проверка существующего Release и публикация готовых архивов; без создания новых Release."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request

from package_client import APP, archive_name, app_version, sha256

LABELS = {
    "windows-x64": "Windows x64",
    "macos-arm64": "macOS Apple Silicon",
    "macos-x64": "macOS Intel",
}


def gh(*args, binary=False):
    # Вывод gh не содержит Discord webhook; subprocess не использует shell.
    result = subprocess.run(["gh", *args], check=True, capture_output=True)
    return result.stdout if binary else json.loads(result.stdout)


def repository():
    name = os.environ.get("GH_REPO") or os.environ.get("GITHUB_REPOSITORY", "")
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", name):
        raise ValueError("Задайте GH_REPO=owner/repository")
    return name


def release_info(repo, tag):
    app_version(tag)
    release = gh("api", f"repos/{repo}/releases/tags/{urllib.parse.quote(tag, safe='')}")
    if release["draft"] or not release.get("published_at"):
        raise ValueError("Требуется уже опубликованный GitHub Release")
    if release.get("immutable"):
        raise ValueError("Immutable Release запрещает добавлять assets после published; отключите immutable releases для этой схемы")
    if release["tag_name"] != tag:
        raise ValueError("Ответ Release не соответствует запрошенному tag")
    return release


def resolve_tag_commit(repo, tag):
    ref = gh("api", f"repos/{repo}/git/ref/tags/{urllib.parse.quote(tag, safe='')}")["object"]
    for _ in range(10):
        if ref["type"] == "commit":
            break
        if ref["type"] != "tag":
            raise ValueError("Release tag должен указывать на commit")
        ref = gh("api", f"repos/{repo}/git/tags/{ref['sha']}")["object"]
    if ref["type"] != "commit" or not re.fullmatch(r"[0-9a-f]{40}", ref["sha"]):
        raise ValueError("Не удалось определить commit release tag")
    return ref["sha"]


def verify_main_ancestry(sha):
    result = subprocess.run(["git", "merge-base", "--is-ancestor", sha, "refs/remotes/origin/main"],
                            cwd=Path(__file__).resolve().parents[1], capture_output=True, check=False)
    if result.returncode != 0:
        raise ValueError("Release tag commit должен принадлежать истории origin/main; нужен checkout main с fetch-depth: 0")


def resolve(tag):
    repo = repository()
    release = release_info(repo, tag)
    sha = resolve_tag_commit(repo, tag)
    verify_main_ancestry(sha)
    values = {"tag": tag, "sha": sha, "app_version": app_version(tag)}
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8") as stream:
            for key, value in values.items():
                stream.write(f"{key}={value}\n")
    print(json.dumps(values))
    return release


def local_assets(directory, target):
    if target not in LABELS:
        raise ValueError(f"Неизвестная платформа: {target}")
    archive = directory / archive_name(target)
    checksum = directory / (archive.name + ".sha256")
    if not archive.is_file() or not checksum.is_file():
        raise ValueError(f"Не хватает архива или checksum для {target}")
    expected = f"{sha256(archive)}  {archive.name}"
    if checksum.read_text(encoding="utf-8").strip() != expected:
        raise ValueError(f"Checksum не соответствует {archive.name}")
    if archive.stat().st_size >= 2 * 1024**3:
        raise ValueError(f"{archive.name} превышает лимит GitHub Release asset 2 GiB")
    return archive, checksum


def validate_webhook(url):
    parsed = urllib.parse.urlsplit(url)
    if (parsed.scheme != "https" or parsed.hostname not in {"discord.com", "discordapp.com"}
            or parsed.port is not None or not re.fullmatch(r"/api/webhooks/[0-9]+/[A-Za-z0-9_.-]+", parsed.path)
            or parsed.query or parsed.fragment):
        raise ValueError("Secret DISCORD_RELEASE_WEBHOOK должен содержать HTTPS Discord incoming webhook URL")


def notification(release, target, download_url):
    title = re.sub(r"[\x00-\x1f\x7f@`*_~|]", "", release.get("name") or release["tag_name"])[:180]
    if re.search(r"\bmoba\s*chess\b", title, re.IGNORECASE):
        title = release["tag_name"]
    return {
        "allowed_mentions": {"parse": []},
        "embeds": [{
            "title": f"{APP} · {LABELS[target]} · {title}",
            "url": release["html_url"],
            "description": f"[Скачать ZIP для {LABELS[target]}]({download_url})\n"
                           "Java уже внутри. Распакуйте архив целиком.",
        }],
    }


def send_discord(url, payload):
    validate_webhook(url)
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    for attempt in range(3):
        request = urllib.request.Request(url + "?wait=true", data=body,
                                         headers={"Content-Type": "application/json", "User-Agent": "CursedGrid-release-ci"}, method="POST")
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                if response.status not in (200, 204):
                    raise RuntimeError(f"Discord ответил HTTP {response.status}")
                return
        except urllib.error.HTTPError as error:
            # Никогда не выводить str(error), response body или secret URL.
            if error.code == 429 and attempt < 2:
                try:
                    delay = float(error.headers.get("Retry-After", "1"))
                except ValueError:
                    delay = 1
                if not 0 <= delay <= 30:
                    raise RuntimeError("Discord rate limit более 30 секунд; автоматический повтор остановлен") from None
                time.sleep(delay)
                continue
            raise RuntimeError(f"Discord HTTP {error.code}; webhook URL скрыт") from None
        except (urllib.error.URLError, TimeoutError, OSError):
            raise RuntimeError("Discord network error; delivery uncertain, webhook URL скрыт") from None


def publish(tag, directory, target):
    repo = repository()
    release_info(repo, tag)
    expected_sha = os.environ.get("RELEASE_SHA", "")
    if not re.fullmatch(r"[0-9a-f]{40}", expected_sha) or resolve_tag_commit(repo, tag) != expected_sha:
        raise ValueError("Release tag перемещён либо RELEASE_SHA не задан; assets не опубликованы")
    archive, checksum = local_assets(directory, target)
    webhook = os.environ.get("DISCORD_RELEASE_WEBHOOK", "")
    validate_webhook(webhook)  # Проверка секрета до любых upload.
    # Другие платформы могут одновременно публиковать свои файлы в тот же Release.
    for path in (archive, checksum):
        subprocess.run(["gh", "release", "upload", tag, str(path), "--repo", repo, "--clobber"], check=True)
    complete = release_info(repo, tag)
    assets = {asset["name"]: asset for asset in complete["assets"]}
    if any(path.name not in assets or assets[path.name].get("state") != "uploaded"
           or assets[path.name].get("digest") != "sha256:" + sha256(path) for path in (archive, checksum)):
        raise RuntimeError("GitHub не подтвердил все assets; Discord уведомление не отправлено")
    send_discord(webhook, notification(complete, target, assets[archive.name]["browser_download_url"]))
    print("Готовые assets прикреплены к существующему Release; одно Discord уведомление отправлено")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("resolve", "publish"))
    parser.add_argument("--tag", default=os.environ.get("RELEASE_TAG"))
    parser.add_argument("--target", choices=LABELS)
    parser.add_argument("--directory", type=Path, default=Path("release-assets"))
    args = parser.parse_args()
    if not args.tag:
        parser.error("Задайте --tag или RELEASE_TAG")
    try:
        if args.command == "resolve":
            resolve(args.tag)
        else:
            if not args.target:
                parser.error("Для publish укажите --target")
            publish(args.tag, args.directory.resolve(), args.target)
    except (ValueError, RuntimeError) as error:
        parser.exit(1, f"{error}\n")
    except subprocess.CalledProcessError:
        parser.exit(1, "GitHub CLI command failed; проверьте доступ workflow к существующему Release\n")


if __name__ == "__main__":
    main()
