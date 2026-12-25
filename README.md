# 闪传 · 局域网传文件（CodeAssist Android 工程）

纯 Android Framework Java，无第三方依赖、无 Gradle 守护进程，可直接用 CodeAssist 在手机上打开构建 APK。

## 效果

- 打开 App 即自动启动服务和 UDP 广播发现，连同一 Wi-Fi 就自动列出附近设备，**不需要连接码、不需要服务器、不需要 Python**
- 点某台设备旁的「传文件」→ 选文件 → 直接 HTTP 发给对方
- 手机状态栏常驻通知显示 `http://本机IP:8080`，电脑或其他手机浏览器打开这个地址也能上传、下载、删除文件
- 共享文件可「打开」「分享」「删除」

## CodeAssist 构建步骤

1. 把整个 `lan-file-transfer` 文件夹拷到手机（CodeAssist 能访问的位置）
2. CodeAssist → Open Project → 选中该文件夹（`settings.gradle` 所在目录）
3. 等待 Sync 完成，运行 `:app:assembleDebug` 或直接点运行
4. 装到两台手机，连同一 Wi-Fi，打开 App 即可看到对方

## 端口

- HTTP：`8080`（`TransferService.PORT`）
- UDP 发现：`9876`（`Discovery.UDP_PORT`）

两台设备须在同一局域网，且系统未拦截局域网广播。
