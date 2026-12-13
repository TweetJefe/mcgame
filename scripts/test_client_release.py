"""Локальные проверки release tooling без сети, публикации или Discord сообщений."""
import contextlib
import io
import json
import os
from pathlib import Path
import shutil
import struct
import tempfile
import unittest
from unittest.mock import patch
import urllib.error
import zipfile

import package_client as package
import publish_client_release as publish


class ReleaseToolTest(unittest.TestCase):
    def test_numeric_version_from_semver_tag(self):
        self.assertEqual("1.2.3", package.app_version("v1.2.3-beta.1+build.2"))
        self.assertEqual("1.2.3", package.app_version("1.2.3"))
        for value in ("main", "v1.2", "v0.1.0", "v65536.1.0", "v1.2.3\nattack", "--help", "../../v1.2.3"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                package.app_version(value)

    def test_find_main_by_exact_entry_not_name(self):
        with tempfile.TemporaryDirectory() as temp:
            stage = Path(temp)
            with zipfile.ZipFile(stage / "runtime.jar", "w") as archive:
                archive.writestr("irrelevant.class", b"x")
            with self.assertRaises(ValueError):
                package.main_jar(stage)
            with zipfile.ZipFile(stage / "client with spaces.jar", "w") as archive:
                archive.writestr(package.MAIN_ENTRY, b"x")
            self.assertEqual("client with spaces.jar", package.main_jar(stage))
            with zipfile.ZipFile(stage / "duplicate.jar", "w") as archive:
                archive.writestr(package.MAIN_ENTRY, b"x")
            with self.assertRaises(ValueError):
                package.main_jar(stage)

    def test_stage_rejects_nonjar_local_configuration(self):
        with tempfile.TemporaryDirectory() as temp:
            stage = Path(temp)
            (stage / "local-truststore.p12").write_bytes(b"not allowed")
            with self.assertRaisesRegex(ValueError, "только обычные JAR"):
                package.main_jar(stage)

    def test_verify_requires_dependency_classpath_and_java21_runtime(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            image, stage = root / "image", root / "stage"
            app = image / "app"
            app.mkdir(parents=True); stage.mkdir()
            for name in ("main.jar", "dependency.jar"):
                (stage / name).write_bytes(b"test")
                (app / name).write_bytes(b"test")
            (image / "Cursed Grid.exe").touch()
            config = app / "Cursed Grid.cfg"
            config.write_text("app.classpath=$APPDIR/main.jar;$APPDIR/dependency.jar")
            with self.assertRaisesRegex(ValueError, "runtime"):
                package.verify_image(image, stage, "windows-x64")
            runtime = image / "runtime"
            (runtime / "lib").mkdir(parents=True)
            (runtime / "lib/modules").touch()
            (runtime / "release").write_text('JAVA_VERSION="21.0.13"')
            package.verify_image(image, stage, "windows-x64")
            config.write_text("app.classpath=$APPDIR/main.jar")
            with self.assertRaisesRegex(ValueError, "dependency.jar"):
                package.verify_image(image, stage, "windows-x64")

    def test_windows_launcher_and_window_share_the_same_icon_sizes(self):
        icons = Path(__file__).resolve().parents[1] / "client-libgdx/src/jvmMain/resources/icons"
        data = package.app_icon("windows-x64").read_bytes()
        reserved, kind, count = struct.unpack_from("<HHH", data)
        self.assertEqual((0, 1), (reserved, kind))
        sizes = set()
        for index in range(count):
            width, height, _, _, _, depth, length, offset = struct.unpack_from(
                "<BBBBHHII", data, 6 + 16 * index
            )
            size = width or 256
            sizes.add(size)
            self.assertEqual((size, 32), (height or 256, depth))
            png = data[offset:offset + length]
            self.assertEqual((size, size), struct.unpack_from(">II", png, 16))
            self.assertEqual((icons / f"cursed-grid-{size}.png").read_bytes(), png)
        self.assertEqual({16, 24, 32, 48, 64, 128, 256}, sizes)

    def test_completed_windows_package_can_report_success_on_cp1252_console(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            stage, output, java = root / "stage", root / "output", root / "jdk"
            stage.mkdir(); java.mkdir()
            (java / "release").write_text('JAVA_VERSION="21.0.13"')
            with zipfile.ZipFile(stage / "main.jar", "w") as archive:
                archive.writestr(package.MAIN_ENTRY, b"fixture")
            def create_image(command, **kwargs):
                self.assertEqual("Cursed Grid", command[command.index("--name") + 1])
                icon = Path(command[command.index("--icon") + 1])
                self.assertEqual(".ico", icon.suffix)
                self.assertEqual(b"\x00\x00\x01\x00", icon.read_bytes()[:4])
                image = Path(command[command.index("--dest") + 1]) / "Cursed Grid"
                image.mkdir()
                (image / "Cursed Grid.exe").write_bytes(b"launcher fixture")
            console = io.BytesIO()
            stream = io.TextIOWrapper(console, encoding="cp1252", errors="strict")
            with patch.object(package, "host_target", return_value=package.TARGETS["windows-x64"]), patch.object(package, "verify_image"), patch.object(package.subprocess, "run", side_effect=create_image), contextlib.redirect_stdout(stream):
                path = package.package(stage, output, "windows-x64", java)
            stream.flush()
            self.assertIn(b"Created: CursedGrid-windows-x64.zip", console.getvalue())
            self.assertTrue(path.is_file())
            with zipfile.ZipFile(path) as archive:
                self.assertIn("Cursed Grid/Cursed Grid.exe", archive.namelist())
                self.assertIn("mode=standard", archive.read("Cursed Grid/app/cursedgrid.properties").decode())
            self.assertEqual(f"{package.sha256(path)}  {path.name}", (output / (path.name + ".sha256")).read_text().strip())

    def test_mac_packages_config_before_signing_and_checks_extracted_app(self):
        for target in ("macos-arm64", "macos-x64"):
            with self.subTest(target=target), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                stage, output, java = root / "stage", root / "output", root / "jdk"
                stage.mkdir()
                java.mkdir()
                (java / "release").write_text('JAVA_VERSION="21.0.13"')
                with zipfile.ZipFile(stage / "main.jar", "w") as archive:
                    archive.writestr(package.MAIN_ENTRY, b"fixture")
                config = root / "playtest.properties"
                config.write_text("mode=playtest\n", encoding="utf-8")
                verified = []

                def run(command, check):
                    self.assertTrue(check)
                    if command[0] == "/usr/bin/ditto":
                        if command[1] == "-c":
                            Path(command[-1]).write_bytes(b"fixture")
                        else:
                            dest = Path(command[-1])
                            shutil.copytree(dest.parent / "Cursed Grid.app", dest / "Cursed Grid.app")
                    elif command[0] == "/usr/bin/codesign":
                        self.assertTrue({"--verify", "--deep", "--strict"}.issubset(command))
                        extracted = Path(command[-1])
                        self.assertEqual("extracted", extracted.parent.name)
                        verified.append(extracted)
                        if len(verified) == 1:
                            raise package.subprocess.CalledProcessError(1, command)
                    else:
                        self.assertEqual("Cursed Grid", command[command.index("--name") + 1])
                        icon = Path(command[command.index("--icon") + 1])
                        self.assertEqual(".icns", icon.suffix)
                        self.assertEqual(b"icns", icon.read_bytes()[:4])
                        source = Path(command[command.index("--input") + 1])
                        self.assertEqual(config.read_bytes(), (source / "cursedgrid.properties").read_bytes())
                        self.assertEqual((stage / "main.jar").read_bytes(), (source / "main.jar").read_bytes())
                        dest = Path(command[command.index("--dest") + 1])
                        shutil.copytree(source, dest / "Cursed Grid.app/Contents/app")

                def build():
                    return package.package(stage, output, target, java, run_runtime_smoke=True, client_config=config)

                with patch.object(package, "host_target", return_value=package.TARGETS[target]), \
                        patch.object(package.subprocess, "run", side_effect=run), \
                        patch.object(package, "verify_image"), patch.object(package, "runtime_smoke") as smoke, \
                        contextlib.redirect_stdout(io.StringIO()):
                    with self.assertRaises(package.subprocess.CalledProcessError):
                        build()
                    self.assertEqual([], list(output.iterdir()))
                    smoke.assert_not_called()
                    self.assertTrue(build().is_file())
                    smoke.assert_called_once_with(verified[-1], target, root.resolve() / (target + "-smoke"))
                    self.assertEqual([stage / "main.jar"], list(stage.iterdir()))

    def test_runtime_smoke_requires_fresh_report_from_packaged_launcher(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            reports = root / "reports with spaces"
            reports.mkdir()
            report = reports / "packaged-runtime.txt"
            report.write_text("PACKAGED_RUNTIME_SMOKE_PASSED\n")
            with patch.object(package.subprocess, "run") as run:
                with self.assertRaisesRegex(ValueError, "Launcher"):
                    package.runtime_smoke(root / "Cursed Grid.app", "macos-arm64", reports)
                self.assertFalse(report.exists(), "Предыдущий отчёт не должен скрывать сбой нового запуска")
                self.assertEqual(root / "Cursed Grid.app/Contents/MacOS/Cursed Grid", Path(run.call_args.args[0][0]))
                self.assertIn("-Dmobachess.packagedRuntimeSmoke=true", run.call_args.kwargs["env"]["JAVA_TOOL_OPTIONS"])
                self.assertNotIn("accountUiSmoke", run.call_args.kwargs["env"]["JAVA_TOOL_OPTIONS"])
            def passed(*args, **kwargs):
                report.write_text("PACKAGED_RUNTIME_SMOKE_PASSED\n")
            with patch.object(package.subprocess, "run", side_effect=passed):
                package.runtime_smoke(root / "Cursed Grid", "windows-x64", reports)

    def test_runtime_smoke_reports_timeout_as_failure(self):
        with tempfile.TemporaryDirectory() as temp:
            with patch.object(package.subprocess, "run", side_effect=package.subprocess.TimeoutExpired("launcher", 60)):
                with self.assertRaisesRegex(RuntimeError, "TimeoutExpired"):
                    package.runtime_smoke(Path(temp) / "Cursed Grid", "windows-x64", Path(temp) / "reports")

    def test_webhook_validation_rejects_non_discord_or_missing_secret(self):
        publish.validate_webhook("https://discord.com/api/webhooks/123/abc-token")
        for value in ("", "https://example.com/api/webhooks/123/secret", "http://discord.com/api/webhooks/123/token",
                      "https://discord.com.evil.example/api/webhooks/123/token", "https://discord.com/api/webhooks/123/token?thread_id=1"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                publish.validate_webhook(value)

    def test_notification_names_one_platform_and_disables_mentions(self):
        release = {"name": "@everyone `release`\n" * 100, "tag_name": "v1.2.3", "html_url": "https://github.com/o/r/releases/tag/v1.2.3"}
        self.assertEqual(set(package.TARGETS), set(publish.LABELS))
        for target, label in publish.LABELS.items():
            with self.subTest(target=target):
                url = f"https://github.com/o/r/releases/download/v1.2.3/CursedGrid-{target}.zip"
                notice = publish.notification(release, target, url)
                self.assertEqual({"parse": []}, notice["allowed_mentions"])
                embed, = notice["embeds"]
                self.assertTrue(embed["title"].startswith(f"Cursed Grid · {label} · "))
                self.assertNotIn("MobaChess", json.dumps(notice))
                self.assertLessEqual(len(embed["title"]), 256)
                self.assertNotIn("@", embed["title"])
                self.assertIn(url, embed["description"])
                self.assertEqual(1, embed["description"].count(".zip"))

    def test_old_release_title_does_not_restore_the_old_public_name(self):
        release = {"name": "MobaChess v1.2.3", "tag_name": "v1.2.3", "html_url": "https://example.invalid"}
        notice = publish.notification(release, "windows-x64", "https://example.invalid/CursedGrid-windows-x64.zip")
        self.assertEqual("Cursed Grid · Windows x64 · v1.2.3", notice["embeds"][0]["title"])

    def test_discord_rate_limit_retries_bounded_and_errors_hide_url(self):
        url = "https://discord.com/api/webhooks/123/private-token"
        error = urllib.error.HTTPError(url, 429, "limited", {"Retry-After": "2"}, None)
        response = unittest.mock.MagicMock()
        response.__enter__.return_value.status = 200
        with patch.object(publish.urllib.request, "urlopen", side_effect=[error, response]) as request, patch.object(publish.time, "sleep") as sleep:
            publish.send_discord(url, {})
            self.assertEqual(2, request.call_count)
            sleep.assert_called_once_with(2)
        error = urllib.error.HTTPError(url, 401, "bad", {}, None)
        with patch.object(publish.urllib.request, "urlopen", side_effect=error), self.assertRaises(RuntimeError) as caught:
            publish.send_discord(url, {})
        self.assertNotIn("private-token", str(caught.exception))
        self.assertNotIn(url, str(caught.exception))

    def test_each_platform_uploads_and_notifies_independently(self):
        env = {"GH_REPO": "o/r", "RELEASE_SHA": "a" * 40,
               "DISCORD_RELEASE_WEBHOOK": "https://discord.com/api/webhooks/123/private-token"}
        for target in package.TARGETS:
            with self.subTest(target=target), tempfile.TemporaryDirectory() as temp:
                directory = Path(temp)
                archive = directory / f"CursedGrid-{target}.zip"
                archive.write_bytes(b"standalone app fixture")
                check = directory / (archive.name + ".sha256")
                check.write_text(f"{package.sha256(archive)}  {archive.name}\n")
                (directory / "DO-NOT-UPLOAD.secret").write_text("local")
                assets = [{"name": path.name, "state": "uploaded", "digest": "sha256:" + package.sha256(path),
                           "browser_download_url": "https://github.com/o/r/releases/download/v1.2.3/" + path.name}
                          for path in (archive, check)]
                # Другой runner ещё загружает свою сборку.
                other = next(key for key in package.TARGETS if key != target)
                assets.append({"name": f"CursedGrid-{other}.zip", "state": "starter"})
                release = {"tag_name": "v1.2.3", "html_url": "https://github.com/o/r/releases/tag/v1.2.3", "assets": assets}
                with contextlib.ExitStack() as stack:
                    stack.enter_context(patch.dict(os.environ, env))
                    stack.enter_context(patch.object(publish, "release_info", return_value=release))
                    stack.enter_context(patch.object(publish, "resolve_tag_commit", return_value=env["RELEASE_SHA"]))
                    run = stack.enter_context(patch.object(publish.subprocess, "run"))
                    notify = stack.enter_context(patch.object(publish, "send_discord"))
                    stack.enter_context(contextlib.redirect_stdout(io.StringIO()))
                    publish.publish("v1.2.3", directory, target)
                    self.assertEqual([str(archive), str(check)], [call.args[0][4] for call in run.call_args_list])
                    notify.assert_called_once_with(env["DISCORD_RELEASE_WEBHOOK"],
                        publish.notification(release, target, assets[0]["browser_download_url"]))

                    notify.reset_mock()
                    assets[1]["digest"] = "sha256:wrong"
                    with self.assertRaisesRegex(RuntimeError, "GitHub"):
                        publish.publish("v1.2.3", directory, target)
                    notify.assert_not_called()

    def test_local_assets_reject_missing_or_invalid_checksum_for_requested_target(self):
        with tempfile.TemporaryDirectory() as temp:
            directory = Path(temp)
            (directory / "CursedGrid-windows-x64.zip").write_bytes(b"fixture")
            with self.assertRaisesRegex(ValueError, "Не хватает"):
                publish.local_assets(directory, "windows-x64")
            (directory / "CursedGrid-windows-x64.zip.sha256").write_text("mismatch")
            with self.assertRaisesRegex(ValueError, "Checksum"):
                publish.local_assets(directory, "windows-x64")

    def test_resolve_annotated_tag_outputs_commit_sha_and_version(self):
        commit = "a" * 40
        release = {"tag_name": "v1.2.3", "draft": False, "published_at": "2026-01-01"}
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp) / "outputs"
            with patch.dict(os.environ, {"GH_REPO": "o/r", "GITHUB_OUTPUT": str(output)}), patch.object(publish, "verify_main_ancestry") as gate, patch.object(publish, "gh", side_effect=[release, {"object": {"type": "tag", "sha": "b" * 40}}, {"object": {"type": "commit", "sha": commit}}]), contextlib.redirect_stdout(io.StringIO()):
                publish.resolve("v1.2.3")
                gate.assert_called_once_with(commit)
            self.assertEqual(f"tag=v1.2.3\nsha={commit}\napp_version=1.2.3\n", output.read_text())

    def test_main_gate_rejects_nonancestor_commit(self):
        with patch.object(publish.subprocess, "run", return_value=unittest.mock.Mock(returncode=1)) as run:
            with self.assertRaisesRegex(ValueError, "origin/main"):
                publish.verify_main_ancestry("a" * 40)
            self.assertEqual(["git", "merge-base", "--is-ancestor", "a" * 40, "refs/remotes/origin/main"], run.call_args.args[0])

    def test_publisher_rejects_moved_tag_before_uploads(self):
        with patch.dict(os.environ, {"GH_REPO": "o/r", "RELEASE_SHA": "a" * 40}), patch.object(publish, "release_info", return_value={}), patch.object(publish, "resolve_tag_commit", return_value="b" * 40), patch.object(publish.subprocess, "run") as upload:
            with self.assertRaisesRegex(ValueError, "перемещён"):
                publish.publish("v1.2.3", Path("unused"), "windows-x64")
            upload.assert_not_called()


if __name__ == "__main__":
    unittest.main()
