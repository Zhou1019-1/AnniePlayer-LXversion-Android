$ErrorActionPreference = 'Stop'

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$target = 'aarch64-linux-android'
$artifact = Join-Path $here "target\$target\release\libusbdac.so"
$out = Join-Path $here '..\..\app\src\main\jniLibs\arm64-v8a\libusbdac.so'

if (-not $env:CARGO_HOME) { $env:CARGO_HOME = 'D:\Rust\cargo' }
if (-not $env:RUSTUP_HOME) { $env:RUSTUP_HOME = 'D:\Rust\rustup' }
if (-not $env:ANDROID_NDK_HOME) {
    $candidate = 'D:\ANSSDK\ndk\27.1.12297006'
    if (Test-Path $candidate) { $env:ANDROID_NDK_HOME = $candidate }
}

$cargo = Join-Path $env:CARGO_HOME 'bin\cargo.exe'
if (-not (Test-Path $cargo)) {
    $resolved = Get-Command cargo -ErrorAction SilentlyContinue
    if ($resolved) { $cargo = $resolved.Source }
}

if ($cargo -and (Test-Path $cargo)) {
    if (-not $env:ANDROID_NDK_HOME -or -not (Test-Path $env:ANDROID_NDK_HOME)) {
        throw "ANDROID_NDK_HOME is not set and no default NDK was found."
    }
    Push-Location $here
    try {
        & $cargo ndk -t arm64-v8a build --release -p usbdac-jni
        if ($LASTEXITCODE -ne 0) { throw "cargo ndk failed with exit code $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
    if (-not (Test-Path $artifact)) { throw "artifact missing: $artifact" }
    Copy-Item $artifact $out -Force
    Write-Host "libusbdac.so -> $out"
    exit 0
}

throw "cargo not found: libusbdac.so is not committed, so Rust must be installed to build the app."
