# HD-2D 雨夜茶館實作

本次依使用者核准的全 App 改造計畫實作。保留 Kotlin／Compose、Android 8.0、共用規則與伺服器架構。驗證結果另見 [0.2.0 驗證紀錄](VERIFICATION-V0.2.0.md)。

可供其他 repo／agent 重覆執行的完整規劃流程見 [牌類遊戲 HD-2D 可重用計畫](PLAN-HD2D-CARD-GAMES.md)。

## 畫面範圍

首頁、大廳、等候房、單機／線上牌桌、頭像選擇、牌背裁切、新手練習、戰績回顧、規則、設定使用同一茶館色系、切角面板與按鈕。橫向牌桌採雨夜室內背景、獨立翡翠桌面、三個有深度排列的像素角色；直向功能頁採茶館門廳背景。

ChatGPT 內建 image_gen 產生九位虛構角色的八姿勢透明圖集、兩個場景、牌背及 icon。角色編號維持 0–8，不改訪客身份或頭像同步協定。所有原圖與提示詞保存在 [素材目錄](../assets/hd2d/README.md)，工程匯出可重跑 `scripts/Export-Hd2dAssets.ps1`。角色呈現眨眼、思考、出牌、Pass、勝利、落敗與收手，搭配呼吸、雨線、霧與暖光，以及非互動的發牌／出牌移動。三種原創 PCM 音效由可重跑的 `scripts/Generate-TeaSfx.ps1` 合成；短牌聲跟已接受的出牌事件播放，勝負提示只在 authoritative 結果切換時各播一次。

牌面點數與花色仍以清晰的原生文字繪製。玩家自選照片牌背仍優先顯示；角色圖集內持有的示意牌背是固定裝飾，實際目前牌背另顯示在剩牌數旁。AI 與暫時代打標示、輪到誰、剩牌數及 Pass 狀態都取自既有快照。回顧維持既有文字與已觀測畫面，不補造舊局頭像或暗牌。

## 不影響牌局的界線

- `AppModel.kt`、`game-core`、`server` 的遊戲實作沒有修改；規則、AI、出牌合法性與線上裁定使用原本程式。
- `SceneEvents` 只消費已接受的公開事件，依 gameId 和事件數去重。進入／恢復畫面時消費目前歷史，後續新事件才演出；一次收到多筆時只演最後一筆，不補播積壓動作。
- 動畫狀態只有顯示用途，不呼叫出牌、Pass 或連線命令。牌局快照與按鈕立即更新，不等待動畫結束。所有裝飾層無點擊處理且清除無意義的無障礙語意。
- 保留每個可操作新回合的合法牌預選，玩家同回合取消／改牌不被覆蓋。牌桌「動態」以對話框開啟，不離開牌桌、不改選牌；離開、返回、規則及紀錄仍沿用原生流程。
- 圖集在 IO dispatcher 解碼，每個在場角色使用一張 640×320 圖集。三張原始 ARGB 圖集約 2.34 MiB；這不是整體 App 或 GPU 記憶體數字。

## 動態與生命週期

設定與牌桌均可選「自動／完整／精簡」，並可獨立關閉遊戲音效，設定保存在 `tea-appearance`，不修改遊戲存檔。完整使用約 33ms 場景時鐘；平衡約 66ms；精簡約 180ms 並關閉雨霧及牌張飛行。這是更新間隔，不是宣稱實測達到對應 FPS。角色本身採較慢的逐格姿勢播放。

自動模式以 Android FrameMetrics 的實際渲染耗時判斷：每 120 筆取 P95，連續兩窗超過 33.3ms 降一級；連續六窗低於 24ms 才回升。刻意較慢的像素動畫頻率不作為過載指標。完整／精簡手動選擇不被自動策略覆蓋。App 進入背景會停場景時鐘與演出；系統停用動畫時使用靜態姿勢，恢復時不補播歷史。

debug 版本保留「經典畫面（比較測試）」開關，用同一遊戲狀態比較呈現成本；release 不提供此開關。debug 的 `tea-metrics.txt` 僅記錄渲染耗時、渲染節奏與輸入 callback 到下一次 draw 的時間，無手牌、訪客憑證或個人資料。callback→draw 不等於觸控硬體到螢幕發光延遲。

## 可重複驗證與回退

先執行 `:game-core:test :server:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。動畫策略四項測試涵蓋過載／回升、低頻不誤判、事件去重、重連同步與批次事件。

`scripts/Build-DeviceTests.ps1` 使用已安裝 SDK 的舊版 UIAutomator 建立本機 QA jar，不安裝額外 App。選定經使用者授權的實機，推到 `/data/local/tmp` 後執行：

```powershell
adb -s AUTHORIZED_SERIAL push .android-local/tea-ui-tests.jar /data/local/tmp/tea-ui-tests.jar
# 本人回合；不出牌，30 次選牌／取消
adb -s AUTHORIZED_SERIAL shell uiautomator runtest /data/local/tmp/tea-ui-tests.jar -c 'com.jchuang.big2.tools.TeaUiTest#testBenchmark' -e count 30
# 新局開始後，使用 App 已挑選的牌／Pass，直到自然結束
adb -s AUTHORIZED_SERIAL shell uiautomator runtest /data/local/tmp/tea-ui-tests.jar -c 'com.jchuang.big2.tools.TeaUiTest#testPlay' -e seconds 600
# 單機本人回合，20 分鐘渲染與反覆選牌，不改牌局
adb -s AUTHORIZED_SERIAL shell uiautomator runtest /data/local/tmp/tea-ui-tests.jar -c 'com.jchuang.big2.tools.TeaUiTest#testSoak' -e seconds 1200
```

工具每次依新 UI hierarchy 的文字、描述、clickable 父節點及 enabled／bounds 操作；不假設固定手機座標。輸出及截圖留在被 Git 忽略的 `.android-local`。`AutoPeer.java` 是線上驗證用訪客，只收到自己的手牌，使用現有 Decision API 選牌，不擁有伺服器完整牌局。

回退時保留原簽章，將先前已知正常的呈現程式重新建置成更高 versionCode 後覆蓋安裝；不得為了降版而解除安裝或清除玩家資料。0.1.3 歷史 APK 只供基線參考，不可直接以降版旗標覆蓋測試中的存檔。
