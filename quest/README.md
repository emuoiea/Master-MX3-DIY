# Quest 3 回切助手（实验版）

适用于 **Windows 通道 1、Quest 3 蓝牙通道 2** 的 MX Master 3。头显端只负责回切到通道 1、连接提示、临时接管顶部键并设置固定刻度。这里提供 USB 调试会话版，未包含自启动、语音输入或后台授权工具。原型曾在实机运行，公开版已隔离编译，尚未在头显复测。

## 1. 准备环境

- Windows x64、JDK 17、Android SDK Platform 35、Build Tools 35.0.0、Platform Tools（adb 已加入 PATH）、Android NDK r27d。
- 已完成配对的鼠标、可用的头显控制器以及已开启开发者模式且允许这台电脑进行 USB 调试的 Quest 3。无需开启无线调试。不要与旧版 MX3 Switch 同时运行。
- 本例使用 Android 的蓝牙 HID Host 非公开接口、输入设备独占读取和虚拟鼠标转发。系统版本、权限或固件不同都可能导致失败。仅适用蓝牙设备 046D:B023，输入名称 MX Master 3 Mouse，蓝牙名称 MX Master 3，HID++ 功能索引 09 / 0A / 0D 分别对应按键、主机切换和滚轮。请勿同时连接多只同型号鼠标。遇到权限错误请停止，勿降低系统安全设置。

## 2. 在电脑上编译

进入本目录，使用 PowerShell。以下变量指向本机实际安装目录，路径仅作示例。

~~~powershell
$env:JAVA_HOME = 'C:\Tools\jdk-17'
$env:ANDROID_HOME = 'C:\Tools\Android\Sdk'
$env:ANDROID_NDK_HOME = 'C:\Tools\android-ndk-r27d'
.\build.ps1
~~~

成功后得到 build/input 和 build/host.jar。编译不需要连接设备。若 SDK 目录结构不同，可以向 build.ps1 传入 -AndroidJar 和 -D8 指定对应的 jar 文件。

## 3. 部署到指定头显

连接 USB，先运行以下命令。只选择明确属于目标头显且状态为 device 的序列号。不要把真实序列号贴到公开讨论区。

~~~powershell
adb devices -l
$serial = Read-Host 'Quest 3 serial'
function Invoke-QuestAdb {
    if (!$serial -or $serial -notmatch '^[a-zA-Z0-9._:-]+$') { throw 'Check serial' }
    $model = adb -s $serial shell getprop ro.product.model
    if ($LASTEXITCODE -or "$model".Trim() -ne 'Quest 3') { throw 'Wrong device' }
    adb -s $serial @args
    if ($LASTEXITCODE) { throw 'ADB command failed' }
}
~~~

**逐行执行，有错误就停。** 首次部署使用独立目录。如果目录已经存在，请先查明来源，勿覆盖已有文件。

~~~powershell
Invoke-QuestAdb shell mkdir /data/local/tmp/mx3diy
Invoke-QuestAdb push .\build\input /data/local/tmp/mx3diy/input
Invoke-QuestAdb push .\build\host.jar /data/local/tmp/mx3diy/host.jar
Invoke-QuestAdb shell chmod 700 /data/local/tmp/mx3diy/input
Invoke-QuestAdb shell chmod 444 /data/local/tmp/mx3diy/host.jar
~~~

## 4. 启动与测试

保持 USB 连接，在同一个 PowerShell 窗口里单独执行下一条命令。再次使用时只需要重新定义上面的序列号和函数，再启动即可。

~~~powershell
Invoke-QuestAdb shell -tt 'CLASSPATH=/data/local/tmp/mx3diy/host.jar app_process /system/bin Probe'
~~~

1. 等待 HID ready。将鼠标切到通道 2，松开所有按键，看到 READY 后检查头显指针、普通点击和拖动。系统可能不展示 VR 通知。
2. 静止鼠标，左右键先后间隔小于 120 毫秒，按齐后在 0.8 秒内松开任一键即可回切。先按哪一边均可。按住满 0.8 秒取消。等待第二个按键可能让普通按下动作略有延迟。
3. channel 1 queued true 仅表示请求进入队列。检查电脑上的鼠标是否实际可用。没有响应时，短按底部 Easy-Switch 手动选择通道 1。

## 5. 停止与恢复

在运行窗口按 Enter 退出，等待命令行返回。助手退出会释放输入设备并销毁虚拟鼠标。若顶部键仍无响应，关闭再打开鼠标电源后重连。固定刻度设置可能保留，按需用原有鼠标工具恢复原滚轮设置。异常断线后如无法确认进程已退出，保存头显内工作并重启头显，此版不会自启。

仅在确认助手已退出、以下文件由本次部署生成后执行清理。目录若还有其他文件会保留。

~~~powershell
Invoke-QuestAdb shell rm -f /data/local/tmp/mx3diy/input /data/local/tmp/mx3diy/host.jar /data/local/tmp/mx3diy/lock
Invoke-QuestAdb shell rmdir /data/local/tmp/mx3diy
~~~

最后按原来的偏好恢复 USB 调试设置。公开反馈时请省略设备标识、蓝牙地址、个人路径和完整日志。
