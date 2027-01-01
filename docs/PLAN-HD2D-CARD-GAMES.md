# 可重用計畫：牌類遊戲的 HD-2D 全面改造

這份計畫給接手的工程 agent 使用。目標是讓既有牌類 App 換成一致、有角色反應的 HD-2D 表現，同時讓畫面動畫永遠跟著已確認的牌局走，不反過來驅動牌局。請依目標 repo 的技術、資產工具、AI／真人協定與使用者已選規則調整路徑；不可把本案的大老二規則硬套到其他牌類遊戲。

本案的參考實作在 [HD-2D 實作說明](HD2D_IMPLEMENTATION.md)、[素材提示詞與尺寸](../assets/hd2d/README.md)、[逐項驗收](VERIFICATION-V0.2.0.md)。

## 目標成果

- 牌桌具備場景前後層、可讀牌面和清晰的輪到誰狀態；選單、房間、練習、設定、戰績與牌桌共用同一美術語言。
- 玩家能依真人或 AI 牌友的固定身份選角色；角色在思考、出牌、Pass、勝負與閒置時用姿勢反應，對手牌始終隱藏。
- 發牌、出牌、場景與角色演出是純顯示層，重連、更新、逾時、換人及使用者快速操作都不改變既有遊戲結果。
- 使用者能選自動、完整和精簡動態；自動模式依實際耗時降載，App 暫停時停止演出。
- 有可重跑的素材匯出、測試指令、裝置證據、效能比較與回退紀錄。

## 決策邊界

- **先讀既有專案。** 確認 UI 技術、minSdk、目前場景版面、遊戲狀態來源、事件是否有序號、AI 資料能看到哪些牌、玩家／角色 ID、回顧資料，以及是否有自訂牌背。除非使用者同意或既有架構無法滿足要求，不更換技術或遊戲協定。
- **先定一份「遊戲觀測介面」。** 動畫只能讀取目前玩家可見的 authoritative snapshot 與公開事件；不得從整副牌、AI 私有資訊或未驗證客戶端訊息推測角色動作。
- **視覺角色跟玩家身份綁定。** 先定 ID 到角色表，確認玩家換頭像、重連、替補 AI、AI 位次變動的身份語意，再生成圖像。不可用座位索引當永久角色 ID，除非現有產品明確如此定義。
- **牌面內容優先可讀。** Rank、花色、剩牌數、玩家名稱、輪到誰、操作按鈕使用原生文字／向量元件。圖像裝飾不能遮住牌面或替伺服器結果做推斷。
- **效能驗收依目標裝置。** 先在同裝置同畫面取得原版基線，再測 HD-2D；記錄 refresh rate、渲染耗時、輸入到下一次 draw、PSS、溫度、電量、測試樣本和操作負載。動畫計時器更新率不能代替實際 FPS。若工具只能取得稀疏 FrameMetrics，清楚標記這項限制。
- **使用內建圖像生成工具。** 角色、場景、牌背和 icon 都用使用者指定的圖像生成工具產生；工程腳本只作裁切、縮放、格式轉換與打包，不用程式拼圖來冒充原創美術。

## 階段 0：收集現況與可驗收目標

1. 找出所有畫面、共用按鈕與卡牌元件，檢查直向／橫向、系統列、視窗尺寸、字級縮放和最窄支援裝置。
2. 畫出一回合資料流：伺服器／本機 Engine → UI state → 已確認事件 → 畫面；標出斷線、回到前景、快照重送、逾時代打、遊戲結束和 rematch。
3. 在原版同一台實機跑一組可重複工作負載：首頁冷啟動、牌桌靜止、角色有動作、連續選牌取消、開關設定、退背景重返。保存版本、APK hash、畫面、logcat、記憶體與 frame/input 原始數據。
4. 寫出支援範圍、必須保留的交互、可用素材工具與授權來源。把未取得的基線項目標為未知，不以新舊不同 workload 的數字聲稱有改善。

**階段完成條件：**可說明每種角色資料從哪裡來、何時算是一個新遊戲動作、背景返回時要不要演出，以及用哪個裝置比較效能。

## 階段 1：定美術系統與角色名冊

先只產生一張橫向牌桌概念稿，核准後才產人物群像和正式素材。建立 `角色名冊.md`，一列一位角色，欄位固定如下：

| 欄位 | 內容 |
| --- | --- |
| `characterId` | 穩定 ID，與既有玩家選角資料對照 |
| `seatRole` | 本人預設、可選玩家、AI 預設、主持／觀戰裝飾等產品角色，不混同玩法席位 |
| `identitySeed` | 年齡層、髮型、臉部特徵、衣服主色及辨識物 |
| `silhouette` | 20% 尺寸下仍辨認的髮型／眼鏡／配件輪廓 |
| `personality` | 只影響表情幅度、反應節奏和小動作，不影響玩法或勝率 |
| `poseSet` | 支援的共用姿勢分類及個別缺省姿勢 |
| `assetFiles` | 原始圖、atlas、portrait、版本及匯出檔 |

把人物差異分成三層：

1. **身份層：**性別呈現、年齡感、膚色、臉形、髮型、眼鏡／鬍子、服飾色塊；九人陣容要有外輪廓與配色差異。
2. **個性層：**穩重、活潑、沉著、緊張等中性性格；只能調整同一姿勢中的眼神、肩膀、微笑和演出時間，不能造成冒犯或暗示牌力。
3. **座位層：**本人／左手／對家／右手是版面相對位置，不是角色身份。鏡頭換位時由相對 seat 算畫面位置，但角色資產由穩定 ID 取得。

讓全角色共用同一畫幅、光源、色板、像素密度、鏡頭高度、身體占比與坐姿 baseline。先生成身份參考圖，再逐角色生成動作圖集；每次以已核准的 style frame、角色身份圖及 pose sheet 為明確參考，並說清楚每個 reference 的職責。替換一位人物只改身份描述，不重寫構圖、姿勢、色彩規則與輸出尺寸。

## 牌類角色動作分類

角色動作分為「待機表演」與「遊戲事件反應」兩大類。角色的表演分類採以下穩定語意，跨撲克、麻將與其他牌類保持一致；每個遊戲可省略不適用動作，但不要讓同一動作 ID 在不同遊戲代表不同語意。

| 類別 | ID 建議 | 觸發依據 | 角色畫面 | 不應暗示 |
| --- | --- | --- | --- | --- |
| 待機／持牌 | `idle` | 角色在座且沒有近期事件 | 持牌、平常眼神、偶爾眨眼、極輕呼吸 | 暗牌點數、下一手策略 |
| 思考 | `think` | authoritative turn 指向本人角色，尚未收到新動作 | 看桌面、摸下巴、短暫移視線；不可卡住按鈕 | 手上是否有大牌、AI 在算到什麼 |
| 出牌 | `play` | 新增已接受、公開的出牌事件 | 抽牌／伸手／落桌；牌背朝上或牌面只畫公開牌 | 尚未被公開的手牌 |
| Pass | `pass` | 新增已接受的 pass 事件 | 平和舉手、示意過牌或收手 | 羞辱玩家、輸贏確定或暗牌品質 |
| 被壓／回應 | `respond`（可選） | 新公開牌覆蓋桌面，不等同 pass | 短促看牌、收手、注意力轉到桌面 | 私下推知角色的牌力 |
| 領出／發牌 | `deal` | authoritative new hand / match start | 發牌飛入各座、整理手牌 | 偷看或在螢幕上露出其他玩家牌面 |
| 勝利 | `win` | snapshot 結果確認該角色 winner | 開心但短、抬手、點頭 | 遊戲結果尚未確認時預先慶祝 |
| 落敗 | `loss` | snapshot 確認其他人勝出 | 小幅遺憾、放鬆或收牌 | 羞辱、暴怒、牌局發生中就認定輸 |
| 收手／回到待機 | `recover` | 一次短演出結束 | 回到持牌 baseline | 重新觸發出牌或 Pass |
| 無操作權／替補 | `away`、`bot_control`（狀態覆蓋） | snapshot 的 online/temporary/control 欄位 | 代打徽章、離席姿勢或較中性的 idle | 偽造真人正在操作 |

`respond`、`away`、`bot_control` 是可選動畫資產分類；若既有 snapshot 無相應可信欄位，只呈現既有文字狀態。時間到、回合改變、AI 接手屬遊戲狀態，絕不可由美術 timer 自行製造。

聲音沿用同一事件分類：已接受的 `play` 播一聲短牌音；authoritative `win`／`loss` 各播一次結果音。音效開關獨立保存；快照重送、重連補歷史、重組、返回前景或關閉角色動畫不能重播聲音。

### 共用角色圖集契約

- MVP 建議 4 欄 × 2 列，依 row-major 固定為：`idle`, `blink`, `think`, `play`, `pass`, `win`, `loss`, `recover`。
- 所有格使用同大小 cell、同一個底部 waist baseline、同一鏡頭、同一照明、頭部大小和手持牌位置。每格四邊保留一致安全空間，手與牌不得穿越隔壁 cell。
- 每格只放角色與她／他的背面卡牌。背景全透明；不要桌子、椅背、道具落影、UI、文字、數字或水印。
- 第 0 格作為回到待機的 canonical reference。blink 改眼皮；think 改視線和一隻手；play 伸臂；pass 露掌；win 與 loss 調整頭肩手勢；recover 對齊 idle 身體 baseline。
- 圖集需實際生成八個不同姿勢；不能以同一張圖交給動畫播放。blink、recover 可在真實需求下共用近似姿態，但該 cell 仍要與動畫前後無明顯位移。
- 角色希望更生動時先豐富上述姿勢的 4×2 畫格與節奏。要增加新動作時新增 `pose schema` 版本並遷移所有角色，不可只為某一位改格子順序。

## 圖像生成提示詞模板

以下模板交給指定圖像生成工具。第一次先生成角色身份參考圖；通過後，把該角色圖和已批准的風格圖作 reference，再按 ID 逐一生成同一張 sprite atlas。不要假設文字提示就能保住角色身份。

```text
Create a production game character sprite atlas for [GAME_TITLE].
Output exactly FOUR equal columns by TWO equal rows, 8 cells total, on a genuinely transparent background.

REFERENCE USE:
- Reference 1 is the approved global HD-2D pixel-art style, lighting, pixel scale and framing.
- Reference 2 is the approved character identity sheet. Use ONLY [IDENTITY_CELL]. Preserve this exact fictional adult's face, age, skin tone, hairstyle, clothing and accessories in all cells.
- Reference 3, when provided, is the canonical pose atlas. Preserve its cell geometry, baseline, scale and row-major action meanings.

CHARACTER IDENTITY: [AGE PRESENTATION], [FACE], [HAIR], [CLOTHING], [DISTINCT ACCESSORY].
Keep this same person, outfit, palette and body proportions in every cell. Distinguish them from the other playable fictional characters by [SILHOUETTE DIFFERENCE].

CAMERA AND BODY: front-facing seated adult, waist-up, hands and forearms visible, fixed camera and focal length. No table, chair, scenery, extra characters or props. Center one complete figure in each cell with identical waist baseline, head size and generous equal safe margins. Hands and card fan remain inside their cell and do not touch its border.

ROW-MAJOR POSE CONTRACT:
0 idle: relaxed, eyes open, holding a small fan of jade-gold card BACKS.
1 blink: same pose and baseline as cell 0, eyes closed only.
2 think: thoughtful eyes toward the table, one hand near chin, other holding cards.
3 play: extend a hand toward the viewer as if placing one card; any card faces away or stays hidden.
4 pass: calm open palm to signal pass, other hand holds cards.
5 win: warm modest celebration, raise the free hand, happy face.
6 loss: mild disappointment, lowered shoulders, restrained shrug.
7 recover: friendly return to the exact idle body baseline and card position.

STYLE: handcrafted dimensional pixel art, crisp deliberate visible pixels, warm lantern rim light and cool teal fill, consistent pixel density, readable silhouette at small phone size. Match reference 1; no photorealistic skin or painterly blur.

HARD EXCLUSIONS: no text, labels, letters, rank numbers, suit faces, logos, watermark, borders, grid lines, scenery, shadows extending to adjacent cells, extra arms, or altered identity. One wide sprite atlas only.
```

如果模型把透明底輸出成色塊、把姿勢混到一格、角色跨格、手牌正面可見或各格比例漂移，這張圖直接重生；不要在匯出腳本中用 chroma key 粗略去背來隱藏失敗。

### 靜態肖像模板

```text
Using the approved identity reference for [CHARACTER_ID], create a square 1:1 portrait of exactly the same adult fictional character. Head and shoulders, centered face, same hair/clothes/accessory, same HD-2D pixel style and warm/cool lighting. Transparent or clean low-detail background matching app portrait masks. Do not include cards, hands, writing, borders, labels or watermark. Must remain recognizable at 40 dp.
```

若 portrait 可由 atlas 0 格安全裁切且實機小尺寸可辨識，可重用該格；若會裁斷頭髮、眼鏡或臉部，就單獨生成肖像，不把小尺寸問題延到 UI 再修。

## 素材數量、命名與匯出

以產品陣容數量建立逐一檢查清單。常見設定：`actors/character_00.png` 到 `character_N.png`；每人一份原圖、一份 atlas、一份 portrait。場景各有 menu portrait 與 game landscape；還有 card back、app icon、角色名冊、提示詞、生成日期、工具、輸出尺寸和來源 reference ID。

輸出範例：

```text
assets/hd2d/
  README.md                   # 本輪工具、提示詞與匯出表
  cast-roster.md              # 穩定 ID、視覺身份、玩家映射
  prompts/                    # 每個生圖工作流的實際提示詞
  character_00.png            # 原始透明 4x2 圖集
  ...
app/src/main/res/drawable-nodpi/hd_actor_0.png  # 視情況匯出 640x320
app/src/main/res/drawable-nodpi/hd_portrait_0.png
app/src/main/res/drawable-nodpi/hd_room.jpg
app/src/main/res/drawable-nodpi/hd_foyer.jpg
app/src/main/res/drawable-nodpi/hd_back.jpg
```

匯出前寫明原圖 dimensions、cell 邊界和 alpha；用 nearest-neighbour 保留像素邊緣。逐格檢查透明、方向、裁切、相鄰格越界、角色 baseline 和不同裝置實際大小；在至少一個深色背景與一個淺色背景合成檢查 halo。將實際打包總 bytes、每位角色 ARGB 解碼 bytes、需同時解碼的角色數記入報告。不要用壓縮後 PNG bytes 當執行記憶體數字。

## 階段 2：場景和牌面分層

先完成共用色、字型、邊框、卡片、按鈕、modal、portrait crop 及 `MotionMode` token。做一個直向 menu scene 和一個橫向 game scene：

```text
背景繪圖（Image／靜態背景）
  → 低對比遮罩，保文字對比
  → 可動場景特效（雨、霧、光，只作 decoration）
  → 桌面／牌面／牌堆（資訊層）
  → 角色／玩家資訊／倒數（狀態層）
  → 可觸控的原生控制、dialog、keyboard 與 accessibility
```

- 遊戲桌面由 UI／Canvas 繪製，不烘焙進房間背景；如此角色與手牌能在多螢幕尺寸重排。
- 角色外觀先立 identity sheet，再縮成實際 40–100dp 檢查眼睛、手勢和服裝 silhouette。背景做 9:16 與 16:9 的獨立構圖，預留低對比文字區。
- 牌面資料仍以既有數值和 Compose／原生 UI 繪製，對比度、觸控面積、橫向手牌捲動和大字體先於光影。
- 九格頭像選擇只改既有 avatar index 與顯示素材。同步時只傳已規定的 ID；不可為了顯示新圖把照片上傳或角色圖片寫進伺服器。
- 玩家本機自訂牌背優先保留；確認它在自己的牌與對手背牌位置都如何顯示。角色手中的小扇牌是裝飾，不能冒充玩家所選牌背。

## 階段 3：事件動畫接線

建立獨立的視覺 `SceneState`：gameId、已消費事件游標、當前角色 pose 及短期 deal/card-flight 狀態。它只讀快照，永遠不向 ViewModel 發遊戲指令。

### 事件到畫面流程

1. 首次進入某 gameId：把當前事件長度設成 cursor，畫當前狀態，不重播以前動作。
2. 同 gameId 的新快照：僅在事件 sequence／revision 前進時取新事件；重複快照不重播。
3. 同次更新若來多筆歷史：消費整批事件，只呈現最新的一筆可演事件，丟棄 reset marker，避免重連後長隊列逐筆飛牌。
4. 角色 id 依事件 seat 對到穩定 roster；事件玩家已離開時顯示中性狀態，不補造角色身份。
5. 勝負只在 authoritative winner 到達後進入 `win`／`loss`。本人的選牌和按鈕即刻更新，動畫不當作 lock。
6. 背景時取消動畫工作、清除尚未播出的臨時 event。重返 foreground 時以當前 snapshot 重同步 cursor；可操作性依原本連線規則決定。
7. reduced、classic、系統停用動畫、低動態偏好或 lifecycle stopped 均可立即把 pose snap 到最終畫面，仍保留姓名、牌數、結果與按鈕。

每個動畫測試都要證明「改動只有顯示 state」。例如 snapshot 更新到 `play` 後，卡牌已從本人手牌移除、按鈕依新 turn 更新，出牌牌背可繼續滑動；不等 450ms 飛行完才改遊戲結果。

## 階段 4：動態模式與自動降載

提供：

| 模式 | 建議畫面行為 |
| --- | --- |
| 自動 | 依實機 frame cost 在高／中／低動態間變化；不要用刻意降低的 sprite animation tick 當作 GPU 過載 |
| 完整 | 最豐富雨霧光影、blink／呼吸與出牌飛行；使用者可隨時關閉 |
| 精簡 | 靜態或很慢呼吸，移除大量粒子與非必要 flight；保持角色狀態和玩法資訊 |

以可單測的純策略物件管理 window、P95、降級門檻、連續健康窗口回升和上／下限。避免單一慢 frame 就反覆跳級。Preference 存在獨立的 appearance namespace，不能混入遊戲 save、玩家身份或桌面 snapshot。音效音量／啟用狀態另存同一個外觀 namespace；短音用 Android SoundPool 預載、限 stream，避免每個事件建立 player。

基線後再定門檻，將採樣數、過載比例與回升 delay 寫入報告。若 `FrameMetrics` 不支援某 API 版本，就用經驗證的等價來源或固定中等動態；不可使用未量測的 view recomposition 數冒稱 frame time。debug 可加同 state 經典外觀對照、debug-only metrics file 和 logcat tag；release 不輸出玩家手牌、身份 token 或無必要 telemetry。

## 階段 5：自動測試、裝置流程與覆蓋率

### 自動測試最低項目

- 品質預算持續過載降級、持續健康才回升、idle／低 sprite tick 不誤判；mode preference 不修改玩法 state。
- 同 revision snapshot 不重播；新局重置 cursor；重連消費現存事件；多事件 batch 只播最新有效動作。
- pose mapping 覆蓋全部分類，winner 尚未確認不顯示 win/loss，AI／temporary 標籤照快照。
- UI mode dialog 打開和關閉時保留 selected cards、turn token、原本的 BACK／返回行為。
- 音效檔為有效且短的 PCM/WAV，play、win、loss 對應事件各播一次；關閉音效後立即靜音；重複快照及重新進入已結束牌局不重播結果音。

### 實機測試順序

1. 重新列舉 ADB，選擇明確核准設備；所有命令固定帶 `-s SERIAL`，不得因多台裝置同時連線而靠預設選擇。
2. 以新 hierarchy 文字、content description、clickable ancestor、enabled 和 bounds 找控制；每次點擊前刷新 hierarchy，不沿用陳舊座標。
3. 各頁至少檢查：menu、public/private lobby、wait room、local table、online table、avatar picker、card back、七項教學、record detail、settings、rules、dialog／系統返回。
4. 牌桌至少兩局：AI 單機自然結束；一真人訪客＋AI 房的同局 online 雙端 winner 與 gameId 對照。若第二 client 是程式，標成 protocol client，不宣稱雙實機真人。
5. 本人回合先選牌再切動態模式，確認 selection 與手動修改保留；再切背景、重連、逾時，確認動畫清除或重同步不覆蓋遊戲控制權。
6. 實際測自訂牌背時，用專用 fixture 圖；先檢查玩家既有自訂檔，有檔就備份與還原，無檔記錄 no custom file，不能拿「預設牌背顯示」當照片 upload 測試。
7. 20 分鐘 soak 要明確寫成「停止出牌的 rendering／selection 持續測試」或「實際多人遊戲 soak」。每分鐘記錄時長與測試狀態；開始、中段、結束取 PSS、gfx/frame、電池溫度和 Crash/ANR log。結束畫面與玩家存檔可恢復。
8. 最後用 release-like signed APK 安裝覆蓋；查 installed version、簽章、APK hash、設定 persistence、資料保存和 logcat。高風險或尚未能測的項目標為未驗證。

本 repo 的 `scripts/Build-DeviceTests.ps1`、`scripts/device-tests/TeaUiTest.java`、`scripts/device-tests/AutoPeer.java` 可當本案範例；其他工程需把 package、minAPI、UI labels、服務登入、玩法操作與輸出欄位改成目標 App，先在測試裝置驗證 dump path。舊版 Android UIAutomator 可能只適合作 debug QA；若專案有現成 AndroidX UIAutomator instrumentation，優先沿用。

### 驗收報告表

```text
App/version/commit/APK SHA-256:
音效：play/win/loss 檔案、大小、聲音開關、重播／重連測試:
裝置/Android/resolution/density/refresh rate:
原版基線日期與工作負載:
HD-2D 測試日期與工作負載:
角色／pose atlas 實際數量、匯出bytes、同時解碼估計:
單機結果／winner:
公開或私人房配置、client 數、對照 gameId+winner:
動態 mode 保留 selection:
P95 input callback→draw: original / classic / reduced / auto（樣本數及限制）
渲染耗時 P50/P90/P95、觀測到的刷新節奏與取樣數:
PSS 起始／中段／結束、電池溫度、電量、Crash/ANR:
20 分鐘 soak 實際覆蓋與未覆蓋的畫面:
自訂牌背 fixture／既有資料是否保存:
檢查結果：通過、失敗、未驗證分欄:
Git commit/push 狀態:
```

## 其他 agent 執行指令模板

把下段和目標 repo 的具體路徑、受支援設備、imagegen 可用性及使用者定案一起交給下一個 agent：

```text
請照 docs/PLAN-HD2D-CARD-GAMES.md 完成既有牌類 App 的 HD-2D 視覺改造。

先檢查目前 checkout、AGENTS.md、既有畫面架構、規則和網路狀態來源。沿用原 UI 技術、角色 ID、玩家權限與牌局協定。開始前提出此 repo 的實作分段、可核對的基線和任何會改變使用者範圍的問題；已定項不要重問。

人物是遊戲內可識別的真人／AI 化身。先列出 roster 和穩定 ID mapping，再以指定的 ChatGPT image_gen 生成人物身份參考圖、核准風格後生產每人 4x2 pose atlas 和實際小尺寸肖像。沿用文件的 row-major pose contract：idle、blink、think、play、pass、win、loss、recover。把「角色身份差異」「人物個性表演」「相對座位」分開；不能讓不同角色漂移風格，不能改遊戲規則，不可展示對手暗牌。

場景、人物、牌背與 launcher 遵循同一美術系統。牌點／花色仍清晰可讀，自訂牌背仍按既有產品優先序呈現。每個動畫只讀取 authority 已接受的 snapshot/public event；重複、重連、逾時、background/foreground 不重播舊動作也不延後既有輸入。

完成單元測試、當前全套既有測試、所有主要頁面檢查、單機與線上自然結果、模式切換保留選牌、基線對照和經核准實機測試。實際驗收資料照「驗收報告表」填寫，未知標未驗證。保留必要的原圖、角色名冊、實際提示詞、可重跑匯出 script、signed 或 debug APK hash、文件和程式碼；不要把私有裝置資料提交到 repo。最後 review diff、commit 與使用者明確要求的發佈步驟。
```

## 交付與回退

交付時包含角色名冊、每個資產的真實來源提示詞與 reference、可重跑匯出腳本、可測動畫策略、debug 對照入口、版本 APK/hash、驗收報告和 commit。回退保留原簽章，產生更高 versionCode 的簡化視覺包，覆蓋安裝。不得靠解除安裝或清除資料回退。若原版本核心和伺服器完全相同，回退只重置視覺資產、Compose 版面、動畫 clock／listener 及 motion preferences；不用把功能性 bug 修正一起丟掉。
