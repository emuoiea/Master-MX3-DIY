$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
$jar="$env:ANDROID_HOME\platforms\android-36\android.jar"
$bt="$env:ANDROID_HOME\build-tools\36.0.0"
New-Item -ItemType Directory -Force build/host,build/ime | Out-Null
javac --release 17 -encoding UTF-8 -cp $jar -d build/host Probe.java Voice.java Buttons.java
if($LASTEXITCODE){throw "host compile"}
jar cf build/mouse.jar -C build/host .
if($LASTEXITCODE){throw "host jar"}
& "$bt/d8.bat" --min-api 30 --lib $jar --output build/host.jar build/mouse.jar
if($LASTEXITCODE){throw "host D8"}

