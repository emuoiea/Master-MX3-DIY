# Quest 3 鼠标助手

适用蓝牙直连的 MX Master 3 B023。先将 Windows 配在通道 1，Quest 3 配在通道 2。

- 短按拇指手势键切回 Windows。切到 Quest 3 也用手势键，需启动 [Windows 助手](../windows)。
- 顶部键短按回车，长按听写。滚轮按下退格。
- 投屏听写需要适配版 CJIME 和 Windows 接收端，见[源码包及集成说明](../QuestVoice.zip)。

## 手动启动

配置 JDK 17、Android SDK 36、Build Tools 36.0.0 及 ANDROID_HOME，在本目录运行 build.ps1。旧版 mxinput.c 已停用，无需编译或启动。请先停止旧助手。

在 PowerShell 中将 $device 设置为 adb devices 列出的已授权头显标识，然后运行以下命令。

```powershell
adb -s $device shell mkdir -p /data/local/tmp/mx3switch
adb -s $device push build/host.jar /data/local/tmp/mx3switch/host.jar
adb -s $device shell 'CLASSPATH=/data/local/tmp/mx3switch/host.jar app_process /system/bin --nice-name=mx3host Probe'
```

保持终端打开。按 Ctrl+C 结束，重新连接鼠标。如需手动切换，可用底部 Easy-Switch 键。
