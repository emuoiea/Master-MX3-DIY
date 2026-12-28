param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$AndroidJar = "$env:ANDROID_HOME\platforms\android-35\android.jar",
    [string]$D8 = "$env:ANDROID_HOME\build-tools\35.0.0\lib\d8.jar",
    [string]$Ndk = $env:ANDROID_NDK_HOME,
    [string]$Out = "$PSScriptRoot\build"
)
$ErrorActionPreference = 'Stop'
$clang = "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe"
foreach ($file in @("$Jdk\bin\javac.exe","$Jdk\bin\java.exe",$AndroidJar,$D8,$clang)) {
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing file: $file" }
}
New-Item -ItemType Directory -Force -Path $Out | Out-Null
& $clang --target=aarch64-linux-android29 -O2 -Wall "$PSScriptRoot\mxinput.c" -o "$Out\input"
if ($LASTEXITCODE) { throw 'C build failed' }
& "$Jdk\bin\javac.exe" --release 8 -encoding UTF-8 -cp $AndroidJar -d $Out "$PSScriptRoot\Probe.java"
if ($LASTEXITCODE) { throw 'Java build failed' }
& "$Jdk\bin\java.exe" -cp $D8 com.android.tools.r8.D8 --min-api 29 --lib $AndroidJar --output "$Out\host.jar" "$Out\Probe.class"
if ($LASTEXITCODE) { throw 'D8 build failed' }
Write-Host "Built input and host.jar in $Out"
