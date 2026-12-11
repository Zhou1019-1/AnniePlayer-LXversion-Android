# um_crypto → Android arm64 交叉编译 + 落盘
#
# 用法（在任意目录）：powershell -ExecutionPolicy Bypass -File .\build-android.ps1
#
# 产物：app/src/main/jniLibs/arm64-v8a/libumcrypto.so
# 说明：Kotlin 侧 System.loadLibrary("umcrypto") 直接加载，无需 C++ 包装层。
#       SONAME 必须固定，16KB 页对齐是 Android 15+ 的硬性要求。
$ErrorActionPreference = "Stop"

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$outDir = Join-Path $here "..\..\app\src\main\jniLibs\arm64-v8a"
$outSo = Join-Path $outDir "libumcrypto.so"

$localCargoHome = if ($env:ANNIE_CARGO_HOME) { $env:ANNIE_CARGO_HOME } elseif (Test-Path "D:\Rust\cargo") { "D:\Rust\cargo" } else { "" }
$localRustupHome = if ($env:ANNIE_RUSTUP_HOME) { $env:ANNIE_RUSTUP_HOME } elseif (Test-Path "D:\Rust\rustup") { "D:\Rust\rustup" } else { "" }
if ($localCargoHome) {
    $env:CARGO_HOME = $localCargoHome
    if ($localRustupHome) { $env:RUSTUP_HOME = $localRustupHome }
    $env:PATH = "$env:CARGO_HOME\bin;$env:PATH"
}

if (-not (Get-Command cargo -ErrorAction SilentlyContinue)) {
    if (Test-Path $outSo) {
        $kb = [math]::Round((Get-Item $outSo).Length / 1KB)
        Write-Warning ("cargo not found; reusing the committed libumcrypto.so ({0} KB). " -f $kb +
            "Install Rust (https://rustup.rs) to rebuild from source.")
        exit 0
    }
    throw ("Rust toolchain not found (https://rustup.rs) and no committed libumcrypto.so " +
        "to fall back to.")
}

$ndk = $null
foreach ($candidate in @(
        $env:ANDROID_NDK_HOME,
        "D:\ANSSDK\ndk\27.1.12297006",
        (Join-Path $env:LOCALAPPDATA "Android\Sdk\ndk\27.1.12297006"))) {
    if ($candidate -and (Test-Path $candidate)) { $ndk = $candidate; break }
}
if (-not $ndk) {
    throw ("NDK 27.1.12297006 not found. Set ANDROID_NDK_HOME, or install it under " +
        "%LOCALAPPDATA%\Android\Sdk\ndk\.")
}

$clang = Join-Path $ndk "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android21-clang.cmd"
if (-not (Test-Path $clang)) { throw "找不到 NDK clang：$clang" }

$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang
$env:RUSTFLAGS = "-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-z,common-page-size=16384 -C link-arg=-Wl,-soname,libumcrypto.so"

Push-Location $here
try {
    & rustup target add aarch64-linux-android
    & cargo build --release --target aarch64-linux-android -p umcrypto-jni
    if ($LASTEXITCODE -ne 0) { throw "cargo build 失败（exit=$LASTEXITCODE）" }
} finally {
    Pop-Location
}

$so = Join-Path $here "target\aarch64-linux-android\release\libumcrypto.so"
if (-not (Test-Path $so)) { throw "没找到 cargo 产物：$so" }

New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Copy-Item $so $outSo -Force

$kb = [int]((Get-Item $outSo).Length / 1KB)
Write-Host ("copied -> {0} ({1} KB)" -f $outSo, $kb)
