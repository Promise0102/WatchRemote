[CmdletBinding()]
param(
    [ValidateSet('Phone','Wear','Classic')][string]$Role,
    [string]$Serial,
    [string]$Adb,
    [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$releaseDir = $PSScriptRoot
if (-not (Test-Path -LiteralPath (Join-Path $releaseDir 'SHA256.txt'))) {
    $releaseDir = Join-Path (Split-Path $PSScriptRoot) 'APK'
}
$catalogue = Join-Path $releaseDir 'SHA256.txt'
if (-not (Test-Path -LiteralPath $catalogue)) { throw '请把脚本、安装包和 SHA256.txt 放在同一目录。' }

$packages = @{}
foreach ($line in Get-Content -LiteralPath $catalogue -Encoding UTF8) {
    if ($line -notmatch '^([0-9a-fA-F]{64})\s{2}([^/\\]+\.apk)$') { throw '校验清单格式异常，请重新解压安装包。' }
    $expected = $Matches[1]
    $name = $Matches[2]
    $path = Join-Path $releaseDir $name
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "缺少 $name" }
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $expected) { throw "文件校验失败，已停止。$name" }
    if ($name -match '^轻拨-手机端-v') { $packages.Phone = $path }
    elseif ($name -match '^轻拨-手表端-WearOS-v') { $packages.Wear = $path }
    elseif ($name -match '^轻拨-手表端-全安卓-v') { $packages.Classic = $path }
}
if (-not $packages.Phone -or -not $packages.Classic -or $packages.Count -notin @(2,3)) { throw '安装包不完整，请使用完整交付目录。' }
Write-Output ("{0} 个 APK 的 SHA-256 均与清单一致。" -f $packages.Count)
if ($CheckOnly) { return }
if (-not $Adb) {
    $candidates = @((Join-Path $releaseDir 'platform-tools\adb.exe'))
    if ($env:ANDROID_HOME) { $candidates += (Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe') }
    if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe') }
    $found = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($found) { $candidates += $found.Source }
    $Adb = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
}
if (-not $Adb -or -not (Test-Path -LiteralPath $Adb -PathType Leaf)) {
    throw '未找到 adb。请从 Android 官方下载 Platform-Tools，将 platform-tools 文件夹放到本目录后重试。'
}
$list = @(& $Adb devices -l)
if ($LASTEXITCODE -ne 0) { throw '无法列出设备，请检查 adb。' }
$devices = @()
foreach ($row in $list) {
    if ($row -match '^(\S+)\s+device(?:\s|$)') {
        $devices += [PSCustomObject]@{ Serial=$Matches[1]; Display=$row }
    }
}
if ($devices.Count -eq 0) {
    Write-Output '尚无已授权的设备。请连接本人的设备并在设备屏幕上确认调试授权。'
    Write-Output '如手表使用无线调试，请按随附安装说明配对并连接，在 adb devices 中显示 device 后再运行。'
    return
}
if (-not $Serial) {
    for ($n=0;$n -lt $devices.Count;$n++) { Write-Output ("[{0}]  {1}" -f ($n+1),$devices[$n].Display) }
    $choice = Read-Host '输入目标设备编号，直接回车退出'
    if ([string]::IsNullOrWhiteSpace($choice)) { return }
    if ($choice -notmatch '^\d+$' -or [int]$choice -lt 1 -or [int]$choice -gt $devices.Count) { throw '设备编号无效。' }
    $Serial = $devices[([int]$choice-1)].Serial
}
if ($Serial -cnotin $devices.Serial) { throw '指定的设备不在线或未授权。' }
function Read-QingBoProperty([string]$Property) {
    $result = & $Adb -s $Serial shell getprop $Property
    if ($LASTEXITCODE -ne 0) { throw "读取设备属性失败 $Property" }
    return ($result -join '').Trim()
}
$api = Read-QingBoProperty 'ro.build.version.sdk'
$model = Read-QingBoProperty 'ro.product.model'
if ($api -notmatch '^\d+$' -or [int]$api -lt 26) { throw "设备 Android API 为 $api，需要 26 或更高版本。" }
$features = @(& $Adb -s $Serial shell pm list features)
if ($LASTEXITCODE -ne 0) { throw '无法核对设备功能，请等系统启动后再试。' }
$isWatch = [bool]($features -match '^feature:android\.hardware\.type\.watch(=|\s*$)')
Write-Output "目标设备 $model · Android API $api · $Serial"
if (-not $Role) {
    if ($packages.Wear) {
        Write-Output '[1] 安卓手机    [2] Wear OS 手表    [3] 全安卓手表'
    } else {
        Write-Output '[1] 安卓手机（手机 1 和手机 2 都选它）    [3] 全安卓手表'
    }
    $option = Read-Host '选择设备类型，直接回车退出'
    if ([string]::IsNullOrWhiteSpace($option)) { return }
    $Role = switch ($option) { '1' {'Phone'} '2' {'Wear'} '3' {'Classic'} default {throw '请选择 1、2 或 3。'} }
}
if (-not $packages[$Role]) { throw '此安装包仅适用于安卓手机及全安卓手表。' }
if ($Role -eq 'Wear' -and -not $isWatch) { throw '此设备未声明手表特性，不能安装 Wear OS 包。全安卓手表请选 3。' }
if ($Role -eq 'Phone' -and $isWatch) { throw '检测到手表，请勿安装手机端。' }
if ($Role -eq 'Classic' -and -not ($features -match '^feature:android\.hardware\.bluetooth(=|\s*$)')) {throw '此设备未声明经典蓝牙支持。'}
$selected = $packages[$Role]
$packageName = if ($Role -eq 'Classic') { 'cn.qingbo.remote.classic' } else { 'cn.qingbo.remote' }
$launcher = if ($Role -eq 'Phone') { 'PhoneActivity' } else { 'WatchActivity' }
$component = "$packageName/cn.qingbo.remote.$launcher"
Write-Output ('准备安装 '+(Split-Path $selected -Leaf))
$confirm = Read-Host '只在所选设备安装或更新，不卸载旧应用。输入 Y 确认，其他输入退出'
if ($confirm -ne 'Y') { return }
& $Adb -s $Serial install -r --streaming ($selected.Replace('\','/'))
if ($LASTEXITCODE -ne 0) { throw '安装失败。若提示签名冲突，请先核对安装包与设备类型。本助手不会删除旧应用。' }
$installed = & $Adb -s $Serial shell pm path $packageName
if ($LASTEXITCODE -ne 0 -or -not ($installed -match '^package:')) {throw '系统尚未确认安装，请检查设备。'}
Write-Output '已确认安装。正在打开轻拨。'
& $Adb -s $Serial shell am start -n $component
if ($LASTEXITCODE -ne 0) { Write-Output '请在设备的应用列表中打开轻拨。' }
Write-Output '另一台设备请重新运行本助手。手机上的接收与无障碍权限需由你本人开启。'
