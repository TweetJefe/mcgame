param([string]$Ffmpeg = 'ffmpeg')
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$art = Join-Path $project 'art'
$loading = Join-Path $art 'ui/loading'
Get-Command $Ffmpeg -ErrorAction Stop | Out-Null
New-Item -ItemType Directory -Force $loading | Out-Null

# Перезаписываются только производные ресурсы; пользовательские исходники сохраняются.
& $Ffmpeg -hide_banner -loglevel error -y -i (Join-Path $art 'sound/CursedGrid @STEYO.m4a') -vn -c:a libvorbis -q:a 5 (Join-Path $art 'sound/main_theme.ogg')
if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить музыку' }
& $Ffmpeg -hide_banner -loglevel error -y -i (Join-Path $art 'ui/loading_screen_animated.mp4') -vf 'fps=30,scale=960:536,tile=4x4' -q:v 3 -start_number 0 (Join-Path $loading 'page-%02d.jpg')
if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить заставку' }
& $Ffmpeg -hide_banner -loglevel error -y -i (Join-Path $art 'ui/main_menu/Main_menu.png') -frames:v 1 (Join-Path $art 'ui/main_menu/Main_menu_runtime.png')
if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить фон меню' }

# Полноразмерная версия заставки и страницы 4K (два кадра по каждой оси).
$loading4k = Join-Path $art 'ui/loading_4k'
$video4k = Join-Path $art 'ui/loading_screen_animated_4k.mp4'
New-Item -ItemType Directory -Force $loading4k | Out-Null
& $Ffmpeg -hide_banner -loglevel error -y -i (Join-Path $art 'ui/loading_screen_animated.mp4') -vf 'scale=3840:2160:flags=lanczos,unsharp=5:5:0.35:5:5:0' -c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p -movflags +faststart -an $video4k
if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить 4K-ролик' }
& $Ffmpeg -hide_banner -loglevel error -y -i $video4k -vf 'fps=30,tile=2x2' -q:v 3 -start_number 0 (Join-Path $loading4k 'page-%02d.jpg')
if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить 4K-страницы' }