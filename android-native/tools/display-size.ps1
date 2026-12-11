param(
  [Parameter(Position = 0)][string]$Preset = "list",
  [string]$Serial = "",
  [string]$Adb = "D:\ANSSDK\platform-tools\adb.exe"
)

if (-not $Serial) {
  $Serial = ((& $Adb devices) | Select-Object -Skip 1 | Where-Object { $_ -match "device$" } | Select-Object -First 1) -replace "\s+device$", ""
}

if (-not $Serial) {
  "没有已连接的设备"
  exit 1
}

$presets = [ordered]@{
  "phone"  = @{ size = "reset";          density = "reset"; label = "363x800dp 原状" }
  "compact"= @{ size = "reset";          density = "640";   label = "318x700dp 小屏" }
  "large"  = @{ size = "reset";          density = "500";   label = "407x896dp 大屏手机" }
  "fold"   = @{ size = "reset";          density = "302";   label = "674x1483dp 展开折叠屏" }
  "tab600" = @{ size = "reset";          density = "339";   label = "600x1322dp 平板宽(无黑边)" }
  "tab800" = @{ size = "1920x3072";      density = "384";   label = "800x1280dp 平板比例 16:10" }
  "land"   = @{ size = "3072x1920";      density = "384";   label = "1280x800dp 平板横屏" }
}

function Invoke-Wm([string]$arg) {
  & $Adb -s $Serial shell "wm $arg" | Out-Null
}

function Get-Dp {
  $raw = & $Adb -s $Serial shell "wm size; wm density"
  $w = 0; $h = 0; $d = 0
  foreach ($line in $raw) {
    if ($line -match 'Override size:\s*(\d+)x(\d+)') { $w = [int]$Matches[1]; $h = [int]$Matches[2] }
    elseif ($line -match 'Physical size:\s*(\d+)x(\d+)') { if ($w -eq 0) { $w = [int]$Matches[1]; $h = [int]$Matches[2] } }
    if ($line -match 'Override density:\s*(\d+)') { $d = [int]$Matches[1] }
    elseif ($line -match 'Physical density:\s*(\d+)') { if ($d -eq 0) { $d = [int]$Matches[1] } }
  }
  if ($d -gt 0 -and $w -gt 0) {
    [pscustomobject]@{
      Size    = "${w}x${h}"
      Density = $d
      Dp      = "{0}x{1}dp" -f [math]::Round($w * 160 / $d), [math]::Round($h * 160 / $d)
    }
  }
}

if ($Preset -eq "list") {
  foreach ($k in $presets.Keys) {
    "{0,-8} {1}" -f $k, $presets[$k].label
  }
  "--- 当前 ---"
  Get-Dp | Format-List
  return
}

if ($Preset -like "raw:*") {
  $spec = $Preset.Substring(4)
  if ($spec -notmatch '^(\d+x\d+)@(\d+)$') {
    "raw 用法: raw:1920x3072@384   或  raw:reset@339"
    exit 1
  }
  $sizeArg = $Matches[1]
  $densityArg = $Matches[2]
  if ($sizeArg -ne "reset") {
    Invoke-Wm "size $sizeArg"
  } else {
    Invoke-Wm "size reset"
  }
  Invoke-Wm "density $densityArg"
  Start-Sleep -Milliseconds 700
  "预设: raw:$spec"
  Get-Dp | Format-List
  return
}

if (-not $presets.Contains($Preset)) {
  "未知预设: $Preset"
  foreach ($k in $presets.Keys) { "  $k  $($presets[$k].label)" }
  "  raw:WxH@DPI  任意尺寸，例 raw:1920x3072@384 / raw:reset@339"
  exit 1
}

$p = $presets[$Preset]
Invoke-Wm "size $($p.size)"
Invoke-Wm "density $($p.density)"
Start-Sleep -Milliseconds 700
"预设: $Preset  $($p.label)"
Get-Dp | Format-List
