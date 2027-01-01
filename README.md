# 大老二・青桌

Android 8.0+，Kotlin／Compose 四人休閒牌局。玩法基準及使用者調整見 [實作計畫](docs/PLAN.md)。JQKA2 不合法、A2345 比 5 花色、不採顧牌，全部不計倍率與籌碼。

目前試玩版：[0.2.0 HD-2D APK](releases/Big2-v0.2.0-m8-hd2d-test.apk)。全 App 改為雨夜茶館風格，含九位像素牌友、角色姿勢、環境動態、新牌背與 icon；可選自動／完整／精簡動態。實作與隔離原則見 [HD-2D 說明](docs/HD2D_IMPLEMENTATION.md)，其他牌類可重覆使用的流程見 [HD-2D 計畫](docs/PLAN-HD2D-CARD-GAMES.md)，實機測試及限制見 [0.2.0 驗證紀錄](docs/VERIFICATION-V0.2.0.md)。

牌音、勝利、落敗效果使用原創短 WAV；音效依新牌局事件播放，可在設定或牌桌「動態」選單關閉。若要重新產生檔案，執行 `scripts/Generate-TeaSfx.ps1`。

單機與線上保留每個可操作新回合的合法牌自動預選，仍由玩家決定出牌、修改或 Pass；手動取消／改牌不會被同回合更新覆蓋。沒有可壓過的牌時顯示文字，不會由預選功能自動 Pass。前版結果見 [0.1.3 驗證紀錄](docs/VERIFICATION-V0.1.3.md)。

新版依使用者指示在 m8 驗證，未安裝至 PCCT00。先前結果見 [0.1.2 視覺與連線驗證](docs/VERIFICATION-V0.1.2.md)、[PCCT00 舊版驗證紀錄](docs/VERIFICATION-PCCT00.md)。

九位虛構人物的像素頭像可在「線上大廳 → 選擇頭像」挑選，選擇保存在本機，建房／入房時分享給同桌。房內無法直接換頭像，需離房後重選；原本的頭像編號保持一致，只同步內建素材編號，不上傳照片。HD-2D 原圖及生成提示詞見 [茶館素材](assets/hd2d/README.md)。原始人物見 [AI 頭像素材](assets/ai-avatars/README.md)、[前版視覺素材](assets/visual-refresh/README.md)。AI 身分與回合標示保留，自訂照片牌背仍優先顯示。

## 開發

需要 JDK 17、Android SDK 35。將個人的 SDK 路徑寫入未追蹤的 local.properties。

```powershell
.\gradlew.bat :game-core:test :server:test :app:assembleDebug :server:installDist
```

App、game-core、server 各司手機 UI、共用規則／AI、伺服器裁定。伺服器只傳每位玩家可見的快照，不能以手機或房主上傳的完整牌局取代伺服器裁定。

## 本機測試服務

```powershell
.\server\build\install\server\bin\server.bat
```

預設只監聽 127.0.0.1:8787；GET /health 是健康檢查，WebSocket 路徑為 /play。debug APK 的預設測試網址為 ws://127.0.0.1:8787/play，需對**選定的測試裝置**使用 ADB reverse：

```powershell
adb -s YOUR_AUTHORIZED_SERIAL reverse tcp:8787 tcp:8787
```

debug 僅允許 localhost、127.0.0.1、模擬器 10.0.2.2 的明文測試流量。release 需要 wss://，不允許全域明文或停用憑證驗證。App「設定」可填入正式服務網址。

若舊版 Android 無法使用 ADB reverse，可建置只額外允許指定區網主機的測試版：

```powershell
.\gradlew.bat '-Pbig2TestHost=192.168.1.34' :app:assembleDebug
.\scripts\Start-TestServer.ps1 -Bind '0.0.0.0'
```

本次 m8 安裝包採此區網設定，預設連到電腦 192.168.1.34:8787；需保持同區網與電腦服務運行。這個額外明文例外只存在 debug 版本。測試服務以隱藏視窗啟動，PID 與日誌放在忽略的 .android-local 目錄；請勿重複啟動佔用同一埠的服務。

本機測試服務需要此電腦保持運行，ADB reverse 在裝置離線後可能需要重設；不等於已部署的網際網路對戰服務。

## 對外部署範本

準備可用的 DNS 網域及 Docker 主機，設定 BIG2_DOMAIN 後執行 docker compose up --build -d。Caddy 處理 TLS 並轉送 WebSocket。App 服務網址為 wss://YOUR_DOMAIN/play。這是部署範本，需在實際主機驗證憑證、DNS、容量與備份；本次未購買主機／網域。

單一伺服器使用每房原子替換的 JSON journal，放在 BIG2_DATA（預設 server-data），支援事件／動作去重保存。選用 journal 是為保持首版部署簡單；尚無多節點資料庫與主備切換。程序重啟時，未結束的牌局標為系統中止、不算勝負，玩家可回房再開一局。

資料目錄含完整牌局與訪客席位憑證，僅授權服務帳號讀寫，勿放在公開網頁根目錄或提交版本控制。日誌不輸出手牌與訪客憑證。正式公開服務還需依使用規模驗證建房限制、網路防護、備份還原與成本。

## 已知的產品邊界

- 訪客身份與最近 40 局回顧留在手機，不提供跨裝置帳號找回。
- 私人邀請連結會帶入房號，玩家確認加入後才進房。
- 自選牌背只在本人手機顯示，沒有圖片上傳、聊天、排名、商城或籌碼。
- 補 AI 後會清除真人準備狀態；所有真人重新同意配置後才開局。
- 每手 30 秒。暫離／斷線回來時，當前已開始的本人回合仍由 AI 接手，下個本人回合恢復；主動放棄則不再接回本局。
- 全部真人斷線或暫離 90 秒後關房；主動放棄至無真人席位時立即關房。
- 回顧保存本人實際觀測到的畫面；斷線期間會保留公開出牌事件，但不憑空補造未觀測的本人歷史快照。

實際測試結果與未驗證項目記錄於 docs/VERIFICATION.md；未完成的實測不視為通過。
