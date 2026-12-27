# 0.1.2 視覺與連線驗證

日期：2026-12-27。依使用者指定，只操作 m8；PCCT00 未安裝、未操作。本版包含六張新增的虛構成人寫實頭像（共九張可選）、大老二 icon、翡翠綠牌桌及金紋牌背。所有設計原圖使用 ChatGPT 內建 image_gen 產生，未使用外部生圖服務；完整提示詞與原圖位於 assets/visual-refresh。

## 最終安裝包

- `releases/Big2-v0.1.2-m8-visual-test.apk`
- versionName 0.1.2／versionCode 3，minSdk 26、targetSdk 35。
- SHA-256：`a41bf0e4f365f7d8c9c32029d3a4eed2ac0dda24d0a1186a1bcc2d823de14f64`
- 以 `install -r` 更新，不移除 App、不清除資料。拉回 m8 實際 base.apk，雜湊與上述發布檔一致。

## 自動檢查

`gradlew --offline :game-core:test :server:test :server:installDist` 成功：EngineTest 8、HubTest 6、WireTest 1，共 15 項，0 failures／errors。

新增測試確認主客雙方收到相同頭像、重連與後端重啟保留頭像、舊訊息省略欄位預設為首張、無效編號不能建房或占席。四個獨立 WebSocket 的完整牌局測試也加入不同頭像編號的同步斷言。

最終 `:app:assembleDebug :app:lintDebug` 成功。Lint 報告 0 errors、20 warnings，包含版本、SDK、備份設定、KTX 與 icon 資源建議，尚非零警告版本。

## m8 實機觀察

裝置重新辨識為 m8／htc_m8，Android 8.1.0、1080×1920、density 480，ADB 192.168.1.18:5555。每次操作使用指定序號及新 UI dump 的節點範圍。

| 項目 | 實際結果 |
| --- | --- |
| 頭像選擇 | 九個頭像在選擇器內完整顯示；選取第九張後大廳更新，重啟 App 後仍顯示牌友 9。未逐一點選全部九張。 |
| 同桌同步 | m8 建立私人房，獨立 WebSocket 測試客戶端選第 4 張入房。對方快照收到主客 avatar `[8,3]`，m8 牌桌也實際顯示客戶端選擇的年輕男性肖像。索引從 0 起算。 |
| 線上開局 | m8＋獨立測試客戶端＋2 AI，雙方準備後開局；m8 收到手牌、回合及桌面，AI 標示仍可見。此項不是四名真人實測，也未完成整場線上牌局。 |
| 新牌桌 | 橫向顯示翡翠綠桌布與金邊；在實機發現桌邊裝飾經過文字後，為頂部與底部資訊列加深色底，最終版已重裝並目視確認。 |
| 新牌背 | 「我的牌背」顯示金紋預覽；最終單機桌面對手席旁也顯示小牌背。測試時未使用自訂照片，未覆蓋個人圖片。 |
| 單機互動 | 最終 APK 進入三 AI 對局，使用提示選中順子並出牌，自己的手牌由 13 張減至 8 張，其他 AI 接續出牌；按鈕及選牌仍可使用。未在這次測試打完整場單機牌局。 |
| App icon | m8 應用程式列表內已目視確認撲克牌、黑桃 2 與「大老二」字樣。此 launcher 外框呈白色圓底；其他 launcher 的遮罩外觀未逐一測試。 |
| 日誌 | 檢查當次擷取的 logcat 尾端，未發現 FATAL EXCEPTION 或本 App ANR。不是長時間穩定性或效能驗證。 |

測試後端在原有房間數為零時更新為新版，監聽本機區網 192.168.1.34:8787；不代表已部署網際網路服務。測試客戶端與私人房已結束，手機保留可續玩的單機對局。

## 證據與範圍

實機 XML、截圖與拉回的安裝包保存在忽略的 `.android-local`，不提交可能包含手機資訊的畫面。相關截圖：`m8-v012-avatar-picker.png`、`m8-v012-online-table.png`、`m8-v012-card-back.png`、`m8-v012-launcher-icon.png`、`m8-v012-final-table.png`、`m8-v012-after-action.png`。

未重新測量 FPS、jank、耗電、長時間溫度、其他字體大小／launcher／手機。未重新驗證圖片上傳裁切流程；自訂照片牌背沿用既有功能與檔案優先順序。未將圖示的吸引力視為已證明的下載轉換成效。
