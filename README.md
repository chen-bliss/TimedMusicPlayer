# Timed Music Player

基于 Java Swing 的定时音乐播放器。支持本地文件夹与流媒体、每日定时、开机自启与系统托盘常驻。可在 Windows、macOS、Linux 上运行。

[English README](README_EN.md)

## 功能特点

- 本地音频：MP3、WAV、AIFF/AIF、AU、MIDI
- 流媒体 URL 播放（可单独设置时长）
- 每日定时播放，可选择仅工作日触发
- **开机自启**：关机重启后自动拉起程序并恢复定时；若错过设定时间且在 2 小时内，会自动补播
- **强制不关机**：设置定时后可选阻止自动睡眠/休眠，屏幕仍可正常熄屏；退出应用时恢复原电源选项
- **系统托盘常驻**：关闭窗口后隐藏到托盘（Windows 右下角，macOS 顶部菜单栏），右键可控制播放
- 随机播放、跳过下一首、暂停/继续（PCM 格式）
- 音量滑块、淡出停止、倒计时与状态栏
- 中英文界面语言切换（自动/中文/English），并优化中文字体、窗口居中与控制区布局
- 配置自动保存/加载
- 命令行参数，便于脚本化

## 运行要求

- JRE 11 或更高版本
- Windows / macOS / Linux（需图形桌面以使用托盘）
- 依赖库（已置于 `lib/`）：JLayer、jaudiotagger、org.json

## 快速开始

### 从源码构建

```bash
chmod +x build.sh
./build.sh
java -jar dist/TimedMusicPlayer.jar
```

发行包内还提供：
- `run.sh`（Linux）
- `run.bat`（Windows）
- `run-mac.command`（macOS，可双击）

### macOS 说明

1. 安装 JRE 11+（如 Temurin / Zulu）
2. 解压发行包，双击 `run-mac.command`，或在终端执行：
   ```bash
   java -jar TimedMusicPlayer.jar
   ```
3. 若系统拦截未签名应用，可在“系统设置 → 隐私与安全性”中允许运行
4. 托盘图标出现在**屏幕顶部菜单栏**（不是右下角）
5. 开启“开机自启”后，会写入 `~/Library/LaunchAgents/com.timedmusicplayer.app.plist`

### 图形界面要点

1. 添加音乐文件夹或流媒体，设置定时时间  
2. 勾选 **开机自启**，这样关机后再开机仍会自动运行并到点播放  
3. 设置定时后可选择 **强制不关机**（可熄屏）；手动退出时会提示仍有定时任务，并恢复电源选项  
4. 关闭窗口即可常驻托盘；从托盘菜单选择“退出”才会真正结束进程  

### 命令行

```bash
java -jar TimedMusicPlayer.jar [参数]
```

| 参数 | 说明 |
|------|------|
| `-f, --folder <path>` | 添加音乐文件夹 |
| `-s, --stream <url,duration>` | 添加流媒体与时长（秒） |
| `-t, --time <HH:mm>` | 每日定时（24 小时制） |
| `-d, --duration <seconds>` | 本地音乐总时长 |
| `-v, --volume <0-100>` | 音量百分比 |
| `--shuffle` | 随机播放 |
| `--weekdays` | 定时仅工作日触发 |
| `--play` | 启动后立即播放 |
| `--autostart` | 开机自启模式（托盘 + 补播） |
| `--minimized` | 启动后隐藏到托盘 |
| `-h, --help` | 帮助 |

## 开机自启与关机补播

| 平台 | 实现方式 |
|------|----------|
| Windows | 启动文件夹中的 `TimedMusicPlayer.bat` |
| macOS | LaunchAgent：`com.timedmusicplayer.app` |
| Linux | `~/.config/autostart/TimedMusicPlayer.desktop` |

启用条件：请先用 `build.sh` 打出 `TimedMusicPlayer.jar` 再勾选开机自启（开发态 class 目录无法写入可靠启动项）。

补播规则：开机后若今天的定时已过，且迟到不超过 **120 分钟**，且通过工作日检查，则立即播放一次；否则等待下一次定时。

## 配置文件

与 jar 同目录的 `config.json` 保存文件夹、流媒体、音量、定时、开机自启偏好等。

## 强制不关机说明

| 平台 | 行为 |
|------|------|
| Windows | 阻止系统睡眠，并临时将待机/休眠超时设为永不；**不修改**显示器关闭时间；退出后恢复原超时 |
| macOS | `caffeinate -i` 阻止空闲睡眠，允许显示器休眠 |
| Linux | `systemd-inhibit --what=sleep` 阻止挂起，允许熄屏 |

退出应用或取消定时、取消勾选时，都会解除该状态并恢复原先策略。

## 更新日志

### v2.3.0

- 新增中英文界面语言切换并保存偏好
- 修复托盘中文方块字、窗口居中/裁切与控制按钮挤不下的问题

### v2.2.0

- 定时后可选强制不关机（可熄屏）
- 退出时提示仍有定时任务，并恢复电源选项

### v2.1.0

- 跨平台开机自启（Windows / macOS / Linux）
- 关机错过定时后的宽限补播
- 托盘常驻与品牌图标（窗口与托盘）
- macOS `run-mac.command` 与文档说明

### v2.0.0

- 代码审计清理与音量、暂停、下一首、淡出、工作日定时等

### v1.0

- 初始版本

## 许可证

[MIT License](LICENSE)
