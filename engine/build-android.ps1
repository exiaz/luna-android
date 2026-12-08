# Builds luna-mornye for Android arm64-v8a and x86_64 and stages libluna_mornye.so into app/src/sideload/jniLibs.
param(
    [string]$NdkPath = "",
    [string]$LibClangPath = ""
)
$ErrorActionPreference = 'Stop'

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$root = Split-Path -Parent $here

if (-not $NdkPath) {
    $ndkRoot = "D:\Android\Sdk\ndk"
    if (-not (Test-Path $ndkRoot)) { throw "Android NDK not found under $ndkRoot" }
    $latest = Get-ChildItem $ndkRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $latest) { throw "No NDK version directory found under $ndkRoot" }
    $NdkPath = $latest.FullName
}

$ndkBin = Join-Path $NdkPath "toolchains\llvm\prebuilt\windows-x86_64\bin"
if (-not (Test-Path $ndkBin)) { throw "NDK LLVM bin not found: $ndkBin" }
$ndkSysroot = (Join-Path $NdkPath "toolchains\llvm\prebuilt\windows-x86_64\sysroot") -replace '\\','/'
$ndkClangVerDir = Get-ChildItem (Join-Path $NdkPath "toolchains\llvm\prebuilt\windows-x86_64\lib\clang") -Directory | Sort-Object Name -Descending | Select-Object -First 1
$ndkClangInclude = (Join-Path $ndkClangVerDir.FullName "include") -replace '\\','/'

if ($LibClangPath) {
    $env:LIBCLANG_PATH = $LibClangPath
} elseif (-not $env:LIBCLANG_PATH -and (Test-Path "C:\Program Files\LLVM\bin\libclang.dll")) {
    $env:LIBCLANG_PATH = "C:\Program Files\LLVM\bin"
}

$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = Join-Path $ndkBin "aarch64-linux-android26-clang.cmd"
$env:CC_aarch64_linux_android = $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER
$env:AR_aarch64_linux_android = Join-Path $ndkBin "llvm-ar.exe"
$env:RANLIB_aarch64_linux_android = Join-Path $ndkBin "llvm-ranlib.exe"
$env:BINDGEN_EXTRA_CLANG_ARGS_aarch64_linux_android = "--sysroot=$ndkSysroot -isystem $ndkClangInclude --target=aarch64-linux-android26"

$env:CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER = Join-Path $ndkBin "x86_64-linux-android26-clang.cmd"
$env:CC_x86_64_linux_android = $env:CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER
$env:AR_x86_64_linux_android = Join-Path $ndkBin "llvm-ar.exe"
$env:RANLIB_x86_64_linux_android = Join-Path $ndkBin "llvm-ranlib.exe"
$env:BINDGEN_EXTRA_CLANG_ARGS_x86_64_linux_android = "--sysroot=$ndkSysroot -isystem $ndkClangInclude --target=x86_64-linux-android26"

$env:RUSTFLAGS = "-C link-arg=-Wl,-z,max-page-size=16384"

Push-Location $here
try {
    foreach ($pair in @(
        @{ Target = "aarch64-linux-android"; Abi = "arm64-v8a" },
        @{ Target = "x86_64-linux-android"; Abi = "x86_64" }
    )) {
        Write-Host "Building luna-mornye for $($pair.Target)..."
        cargo build --release --target $pair.Target
        if ($LASTEXITCODE -ne 0) { throw "cargo build failed for $($pair.Target)" }
        $src = Join-Path $here "target\$($pair.Target)\release\luna-mornye"
        $dstDir = Join-Path $root "app\src\sideload\jniLibs\$($pair.Abi)"
        New-Item -ItemType Directory -Force -Path $dstDir | Out-Null
        $dst = Join-Path $dstDir "libluna_mornye.so"
        Copy-Item $src $dst -Force
        $sizeMb = [math]::Round((Get-Item $dst).Length / 1MB, 2)
        Write-Host "Staged $dst ($sizeMb MB)"
    }
} finally {
    Pop-Location
}
