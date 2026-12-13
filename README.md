# 电池切换 App（battery-switch-app）

多路电池切换板 v3 的安卓 App：蓝牙配网、添加设备、查看状态、修改设置。
家里没有 Home Assistant 服务器也能用——App 通过蓝牙配网，之后在局域网里直接和设备通信；
靠近设备时也可以只用蓝牙查看和设置。

配套硬件/固件仓库：[battery-switch-v3](https://github.com/25283531/battery-switch-v3)

## 功能

- **添加设备**：蓝牙扫描 `BatterySwitch-XXXX` → 连接 → 填家里 WiFi（自动预填手机当前 WiFi 名）→
  发送配网信息 → 等设备连上 WiFi 并返回 IP → 保存到设备列表。MQTT（Home Assistant）为可选高级项，不填不影响使用。
- **设备状态**：5 组电池电压（充电中 / 供电中 / 待报废标记）、适配器状态与电压、充电/放电电流、
  负载/充电母线电压、今日发电/用电。局域网连通时还有日/周/月/年电量统计与太阳能供电占比、电池健康异常次数。
  优先走局域网，局域网不通时可蓝牙连接查看，自动刷新。
- **设置**：适配器接入/退出电压、充满电压、充电禁入电压、每组最短充电时间、设备名称、
  MQTT 可选配置、清除待报废标记、重启、恢复出厂。蓝牙或局域网都能改。
- **电池报废预警**：某组电池多次容量/电压严重不符时固件标记「待报废」并停止给它充电，
  App 里红色提示；更换电池后可在设置里清除标记。
- **云端远程（可选）**：注册/登录云端账号（bat.250886.xyz）并把设备绑定到账号后，
  手机不在家里也能远程看状态、改设置（指令排队，设备约 20 秒内生效）、看日/周/月历史电量图表
  与适配器供电占比。连接优先级：局域网 → 云端 → 蓝牙，界面会标明当前通道。
  不登录账号时本地模式（蓝牙/局域网）完整可用。登录 token 存在 DataStore（应用私有目录）。

## 设备协议

与固件约定（详见固件仓库 `docs/PROTOCOL.md`）：

- 蓝牙广播名 `BatterySwitch-XXXX`，服务 `7A3B0001-4C5D-4E6F-8A9B-0C1D2E3F4A5B`
  - `…0002` 配网（写 JSON：ssid/pass/mqtt_*/device_name）
  - `…0003` 状态（读+通知，紧凑 JSON）
  - `…0004` 设置（读+写 JSON，密码不回读）
  - `…0005` 命令（写 JSON：clear_scrap / clear_scrap_all / reboot / factory_reset）
  - `…0006` 信息（读+通知：fw/mac/ip/wifi/ssid/name）
- 局域网 HTTP：`GET /api/state`、`GET/POST /api/settings`、`POST /api/cmd`，mDNS `<设备名>.local`

## 构建与签名（正式版）

正式版 APK 由 GitHub Actions 构建并签名，产物在 workflow 的 artifact
`battery-switch-app-release` 里（`battery-switch-app-release.apk`）。

签名密钥**不在仓库里**：keystore 以 base64 存在 GitHub Actions Secrets
（`KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`），
workflow 运行时解码到临时目录，`app/build.gradle.kts` 从环境变量读取签名信息。
密钥文件原件由作者本地保管备份——**丢了密钥，以后的新版 App 就无法覆盖安装到已装手机上**，
必须妥善备份 keystore 文件和密码。

本地构建正式版（需要 JDK 17 + Android SDK 34）：

```bash
export KEYSTORE_PATH=/path/to/battery-switch-release.keystore
export KEYSTORE_PASSWORD=******
export KEY_ALIAS=battery-switch
export KEY_PASSWORD=******
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

不设环境变量时 `assembleRelease` 产出未签名包，`assembleDebug` 可直接调试。

## 技术栈

Kotlin + Jetpack Compose（Material 3），minSdk 26，targetSdk 34，版本 1.0.0。
设备列表用 DataStore 本地保存；蓝牙用系统 BLE API；局域网用 HttpURLConnection，无第三方网络库。
