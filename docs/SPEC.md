# Local-first Intelligent Personal Manager

## 個人智慧生活管理系統｜產品需求與技術規格計畫書

- 文件版本：v1.0（MVP 開發基準草案）
- 日期：2026-12-04
- 目標平台：Android 手機 App；桌面小工具（Home Screen Widget）屬第一版核心功能。
- 目標使用者：單一使用者、自用為主；未來可擴充。
- 文件用途：作為產品設計、資料建模、技術選型、AI coding agent 開發與驗收的共同依據。
- 專案名稱為暫名，UI 視覺風格、程式語言、框架、套件版本均未定案。

> **核心理念：記住所有曾經想做的事情，但不要求自己完成所有曾經想做的事情。系統提供資訊與選項，使用者保有決定權。**

### 文件使用方式

- **[已確認]**：前期討論已形成共識的產品需求，不應在開發過程自行改變。
- **[建議]**：為使規格能落地而提出的初始行為、資料欄位、預設值或技術方案；可依實作驗證調整，調整時記錄理由。
- **[後續]**：不作為 MVP 交付條件，不應阻擋第一版上線。
- `MUST` 為 MVP 驗收要求；`SHOULD` 為優先採用的實作建議；`MAY` 為選用功能。本文件新增的工程細節即使列為 MUST，也屬建議的驗收基準，並非聲稱使用者已逐項確認。

## 目錄

1. 專案背景與產品定位
2. MVP 範圍與非目標
3. 領域模型與管理策略
4. 詳細功能需求
5. UI、操作流程及 Widget
6. 智慧推薦、提醒與統計演算法
7. 資料模型與資料一致性
8. 系統架構與模組介面
9. 非功能需求、安全與可靠性
10. 技術選型建議
11. 開發里程碑與交付物
12. 驗收測試計畫
13. 後續 AI 與跨裝置發展
14. 開發協作約定與待決事項
15. 參考資源

---

## 1. 專案背景與產品定位

### 1.1 問題定義

| 使用情境 | 原始問題 | 產品回應 |
|---|---|---|
| 想練習 TypingClub、讀書，但隔一段時間忘記 | 長期意圖不容易維持 | 快速捕捉、長期目標、距上次活動時間、主動提醒 |
| 找實習遇到挫折，先放著，之後忘記 | 中斷活動缺少重新啟動機制 | 推薦清單、歷史紀錄、可選的閒置提醒 |
| 做事想到哪做到哪，進度與時長不固定 | 傳統子任務和排程過於僵化 | Session 自由紀錄、不強制拆解、不強制估時 |
| 每天希望練盲打一小時，但有臨時事件 | 固定目標與真實生活有衝突 | 柔性目標、分段累積、當日略過、無欠帳 |
| 一天結束不知道時間花在哪裡 | 缺乏可回顧的活動資料 | 手動計時、補登、活動時間軸、已記錄時間統計 |
| 不想每次打開 App 才知道還有什麼事 | 管理工具本身可能被忘記 | Android 桌面小工具與本地通知 |

### 1.2 產品設計原則 [已確認]

- 使用者自主：沒有強制行程、沒有必須按順序執行的清單；提醒時間不等於執行時間。
- Capture first, organize later：只需輸入想做的事情即可建立；標籤、分類、關聯、進度策略皆選填。
- Flat structure：事項預設彼此獨立，不要求父子階層或拆解子任務。
- Flexible tracking：實際做了多少就記多少；期望量與實際量分離；未達柔性目標不產生欠帳。
- Proactive but non-intrusive：在使用者設定的條件下提醒，推薦只是選項，不擅自加入今日清單。
- Local-first：不需雲端 AI API、帳號、常時連線或 Raspberry Pi 即可完成核心工作。
- Embedded intelligence：智慧能力融入既有畫面與功能，第一版以演算法為主，不以聊天機器人為核心。
- Iterative development：以功能里程碑推進，不設定強制開發日期；實際使用後再決定自動化與模型導入。

### 1.3 成功標準 [建議]

第一版成功並非提高每日完成率，而是使用者能快速記錄想法、知道有哪些事情可能被遺忘、查看今日清單、自由略過及恢復、記錄真實活動並回顧時間分配。使用者不因未達柔性目標而收到逾期或失敗標記。核心操作不依賴 AI 與網路。功能性成功以第 12 章驗收案例判斷，不以使用時間或 streak 強制衡量。

## 2. MVP 範圍與非目標

| 模組 | 第一版交付內容 | 優先級 |
|---|---|---|
| Intention Manager | 快速新增、搜尋、編輯、暫停、恢復、完成、封存；選用標籤與關聯 | P0 |
| Policy Manager | 獨立設定追蹤、清單加入、提醒、推薦策略 | P0 |
| Daily Manager | 週期自動加入、手動加入、當日略過/恢復、部分進度與當日歷史 | P0 |
| Activity Tracker | 正向計時、倒數計時、手動補登、編輯/刪除、目標與一般活動 | P0 |
| Recommendation Engine | 閒置時間、最近進度、規則排序、手動加入或直接記錄活動 | P0 |
| Reminder Engine | 指定時間、閒置條件、延後/略過、去重、權限降級 | P0 |
| Home Screen Widget | 顯示今日待進行事項及進度、點擊進入 App、資料及跨日更新 | P0 |
| Activity Analytics | 日/週已記錄時長、活動分布、目標投入、略過與缺少紀錄區分 | P0 基本版 |
| Data Management | 本機持久化、遷移、匯出備份與可驗證的還原 | P1 工程建議 |
| Widget 進階操作 | Widget 直接略過/開始計時、單一目標小工具等 | P1 建議 |
| Embedded ML/LLM | 語意搜尋、摘要、學習偏好、生成報告 | P2 後續 |

P0 為必需核心；P1 為第一版後半或 v1.1 的品質擴充，不應阻擋核心試用；P2 不屬 MVP。第一版不強制聊天頁、不需要模型下載或模型常駐，不做手機使用情況監控、瀏覽紀錄、電腦背景追蹤、外部實習/獎學金雷達、跨裝置同步、多人帳號、雲端後端、自動規劃時間表、複雜知識圖譜或遊戲化懲罰機制。可預留清楚的介面，但不為尚未使用的服務建立空殼基礎設施。

## 3. 領域模型與管理策略

### 3.1 Intention 的定義

Intention 是使用者想做、考慮做或持續進行的事項；不等同傳統 Task。可以是興趣、探索、目標、習慣、專案或一次性任務。類型只是選用描述，不影響預設執行規則；新建時只有標題為必填。系統自動產生識別碼、建立時間及初始狀態。

[建議] 初始狀態 `ACTIVE`，預設自由紀錄、無自動加入每日清單、無主動通知、允許推薦。剛建立但尚未進行的事項應顯示「尚無活動紀錄／建立於 N 天前」，不是「N 天未做」的確定事實。不必額外經過 Inbox 整理流程；若未來加入 Inbox 亦不得阻止快速建立。

### 3.2 四種獨立策略

| 策略 | 支援內容 | MVP 預設建議 |
|---|---|---|
| TrackingPolicy | 自由紀錄、時長、累積數量、次數、完成狀態；週期或總量 | FREE，無期望量 |
| SchedulePolicy | 不自動加入、每日、每週選日；使用者可隨時手動加入 | MANUAL_ONLY |
| ReminderPolicy | 不通知、指定時間、閒置天數、截止日期提醒；可組合 | 關閉，需使用者開啟 |
| RecommendationPolicy | 允許/停用推薦、暫緩推薦至指定日期；重要程度選填 | 允許推薦，重要程度中性 |

這四種策略 MUST 獨立。設定每日一小時不必然代表自動加入每日清單；允許推薦不必然代表發送通知；不自動加入每日清單仍可設定閒置提醒；略過當日只影響該日，不修改原策略。

### 3.3 追蹤模式與目標語意

| 模式 | 衡量方式 | 例子 |
|---|---|---|
| FREE | 只需有實際活動或備註 | 尋找實習、CPU 專案 |
| DURATION | 週期內有效活動秒數加總；可無目標值 | 每天盲打 60 分鐘 |
| QUANTITY | 絕對進度或增量；明確單位 | 書籍目前第 95 / 320 頁 |
| FREQUENCY | 週期內合格活動次數 | 每週複習 3 次 |
| COMPLETION | 由使用者確認完成 | 繳交報告、送出申請 |

[建議] MVP 每個事項支援一個主要衡量模式，活動仍可附時長及文字進度；多指標（WPM、正確率等）留作擴充。`DAILY`、`WEEKLY`、`TOTAL` 或 `NONE` 代表衡量期間；只有相容的模式與期間可選。每日/每週時長或次數均為 Soft Target，不補欠帳、不自動改目標。週目標顯示週期累積進度，不推導每天應完成量。總量目標可手動標為完成，不依數值自動封存。Deadline 是獨立的實際期限，可選；期限到期可以顯示已過期，但不能將柔性目標未達標示為逾期。

### 3.4 典型組合

| 事項 | 追蹤策略 | 每日清單策略 | 提醒策略（示例） | 推薦 |
|---|---|---|---|---|
| TypingClub | 每日時長 60 分鐘 | 每天 | 19:00，尚未達標才提醒 | 允許 |
| 閱讀深度學習書籍 | 總量 320 頁或自由 | 不自動加入 | 7 天無活動（可關閉） | 允許，顯示最近頁數與閒置天數 |
| 找暑期實習 | 自由 | 不自動加入 | 14 天無活動（可關閉） | 允許 |
| 個人 AI 助理專案 | 自由、可附時長 | 不自動加入 | 不主動通知 | 允許 |

以上數值是範例，不是 App 強制預設。

### 3.5 狀態與決策分離

```mermaid
stateDiagram-v2
    [*] --> ACTIVE
    ACTIVE --> PAUSED: 暫停
    PAUSED --> ACTIVE: 恢復
    ACTIVE --> COMPLETED: 使用者確認完成
    COMPLETED --> ACTIVE: 重新開啟
    ACTIVE --> ARCHIVED: 封存
    PAUSED --> ARCHIVED: 封存
    COMPLETED --> ARCHIVED: 封存
    ARCHIVED --> ACTIVE: 明確恢復
```

長期狀態與每日狀態是不同維度。今日狀態建議以 `disposition`（OPEN/SKIPPED/CLOSED）加上衍生 `progress_state`（NO_RECORD/PARTIAL/REACHED/ACTIVITY_RECORDED）表示；兩者不可互相覆寫。CLOSED 表示使用者手動結束今日事項，不等於總目標完成；SKIPPED 即使已有部分活動也須保留實際量。暫停、完成或封存後停止新日清單與通知，但保留歷史；恢復後重新依策略產生，不追補先前日期。缺少活動紀錄不代表確定忘記。

## 4. 詳細功能需求（Functional Requirements）

### 4.1 目標與組織

| ID | 需求（MUST，除非另註） |
|---|---|
| INT-01 | 快速建立：輸入非空白標題即可儲存，無分類/期限/估時阻擋；去除首尾空白。 |
| INT-02 | 目標列表、搜尋標題與描述、檢視與編輯；同名目標允許存在，以 ID 區分。 |
| INT-03 | 支援暫停、恢復、完成、封存；不可因閒置自動變更生命週期。 |
| INT-04 | 詳情顯示最近實際活動、最近紀錄、累積時長（若有）、追蹤指標及歷史。 |
| INT-05 | 選用標籤、多標籤、獨立目標間選用關聯；不強制樹狀結構。 |
| INT-06 | 修改策略後未來行為生效；歷史日目標與活動不得被回溯改寫。今日是否套用新設定須明確選擇或顯示提示（建議預設明天生效，通知開關立即生效）。 |
| INT-07 | 封存為預設移除方式；永久刪除若實作，必須確認影響與關聯活動處理，不能默默刪除歷史。 |

### 4.2 每日清單

| ID | 需求（MUST） |
|---|---|
| DAY-01 | 依使用者 SchedulePolicy 產生當日週期事項，另支援手動加入任一有效目標。 |
| DAY-02 | 同一目標同一天只產生一筆 DailyIntention；重開 App 或 Worker 重試不重複。 |
| DAY-03 | 顯示實際進度與當日期望；無數量目標則顯示是否已有活動，可由使用者結束今日事項。 |
| DAY-04 | 今日略過：自待進行清單移除、取消當日剩餘相關提醒、保存部分進度與決策；原因選填。 |
| DAY-05 | 今日恢復：撤回當日略過/結束決策，重新評估進度與未來提醒，已達標仍維持已達標。 |
| DAY-06 | 跨日建立新狀態，略過不跨日繼承，昨日未達標不轉為欠帳；不自動加入昨日手動加入的事項。 |
| DAY-07 | 推薦事項不可被系統自動寫入今日清單；使用者可直接從推薦清單執行/記錄，也可明確加入今日。 |
| DAY-08 | 已達標、已結束、已略過可於當日歷史查閱；Widget 待進行數只計算目前可執行的 OPEN 且未達標事項。 |

### 4.3 活動紀錄與計時

| ID | 需求（MUST） |
|---|---|
| ACT-01 | 正向計時：開始、暫停、繼續、停止；停止時產生一筆活動紀錄，不需要預先設定時長。 |
| ACT-02 | 倒數計時：選擇本次時長，允許提前停止；到期提醒而非強制停止，使用者可繼續或結束（建議）。 |
| ACT-03 | 手動補登：活動名稱必填，日期預設今日，時長、起訖、進度與備註選填；允許非目標活動。 |
| ACT-04 | 可在目標詳情、今日清單、推薦清單直接紀錄；也可從活動頁新增一般活動，不強制建 Intention。 |
| ACT-05 | 未知時長以 null 表示，不填 0；有活動但無時長仍更新最近活動時間，並在統計顯示未知資料筆數。 |
| ACT-06 | 可編輯/刪除錯誤活動；重新計算相關目標與日期的統計、推薦及 Widget。避免覆寫無關歷史。 |
| ACT-07 | 同一目標當天多次練習可累計；倒數目標時長與每日期望值互相獨立。 |
| ACT-08 | 計時器切到背景、鎖屏或程序重建後仍能恢復計時狀態；不能因 UI 消失重設時間。 |
| ACT-09 | 第一版不自動擷取其他 App、網站、鍵盤、截圖或電腦活動；計時由使用者主動啟動。 |

[建議] 一次只允許一個使用者啟動的計時器；啟動另一個前詢問停止/儲存目前的。倒數通知是否有聲音可自訂。計時採持久化的開始/暫停狀態加單調時鐘，非持續背景每秒寫入。設備重啟或時鐘跳變造成不可可靠推導的時長時提示確認，不默默計入整段停機時間。

### 4.4 推薦與閒置偵測

| ID | 需求（MUST） |
|---|---|
| REC-01 | 推薦清單獨立於每日清單，顯示上次實際活動距今多久、最近紀錄、推薦理由。 |
| REC-02 | 支援至少智慧排序及最久未活動排序；其他排序為選用。 |
| REC-03 | 排除已暫停、完成、封存、停用推薦、尚在推薦暫緩期、今日略過及已在今日清單的目標（建議去重）。 |
| REC-04 | 使用者可以直接開始活動、加入今日、暫不推薦或重新檢視。忽略清單不等同拒絕。 |
| REC-05 | 記錄可用的推薦回饋與理由；不需要 ML 訓練，不能擅自修改原始目標或策略。 |
| REC-06 | 首次未活動目標同樣可推薦，但 UI 明確標示尚無紀錄；沒有證據不得宣稱使用者遺忘。 |

### 4.5 提醒與通知

| ID | 需求（MUST） |
|---|---|
| REM-01 | 每個 Intention 可獨立啟用/停用提醒，設定當地時間、適用星期與條件。 |
| REM-02 | 支援條件：無活動、尚未達到期望、固定提醒、N 天無活動；可同時啟用多種規則。 |
| REM-03 | 送出前重新檢查狀態、策略、今日 disposition、實際進度、延後及冷卻，不因舊排程已建立就直接發送。 |
| REM-04 | 通知提供開啟事項、今天先不做、稍後提醒（至少於 App 內可操作）；停止今日所有該事項的提醒。 |
| REM-05 | 避免同規則同觸發重複通知；已略過/封存後取消尚未送出的排程與已顯示的相關提醒（能取消時）。 |
| REM-06 | 權限拒絕、系統省電、延遲、重啟等情況下 App 仍可使用；顯示提醒能力狀態並提供重新設定入口。 |
| REM-07 | 預設不通知；未達柔性目標只表達目前差距或邀請，不使用責備式措辭。 |
| REM-08 | [建議] 提供全域安靜時段、非緊急提醒上限、通知群組，使用者可調整；明確期限的提醒可另設規則。 |

### 4.6 分析與資料管理

| ID | 需求 |
|---|---|
| ANA-01 | MUST 顯示每日活動時間軸、已記錄總時長、活動筆數、未知時長筆數。 |
| ANA-02 | MUST 顯示日/週的已記錄時間分布、單一目標累計及近期活動。不能把沒有紀錄的時間標為娛樂或浪費。 |
| ANA-03 | MUST 區分無紀錄、部分達標、達標、主動略過；略過和部分達標可同時成立。 |
| ANA-04 | SHOULD 顯示簡單趨勢與模板文字；以事實描述，不以完成率對使用者評分。 |
| DAT-01 | MUST 離線建立、讀取、修改及保存；App 關閉後資料保留。 |
| DAT-02 | SHOULD 提供版本化本機匯出與還原；匯入前驗證格式、資料量與關聯，失敗不破壞原資料。 |

## 5. UI、操作流程及 Widget

### 5.1 畫面資訊架構

| 頁面 | 主要內容 | 主要操作 |
|---|---|---|
| Today | 快速新增、今日清單、推薦清單、今日活動概覽 | 開始/補登、略過、恢復、加入今日 |
| Intentions | 所有目標、搜尋、狀態與選用標籤篩選 | 新增、進入詳情、暫停、封存 |
| Intention Detail | 最近活動時間、實際進度、歷史、四種策略 | 紀錄活動、設定策略、查看關聯 |
| Activity | 日/週切換、時間軸、基本統計 | 新增/編輯/刪除、開始計時 |
| Timer | 目前事項、正向/倒數模式、執行時間 | 開始、暫停、繼續、停止、儲存 |
| Settings | 通知權限、全域提醒、資料管理、外觀 | 權限導引、備份（若支援） |

不需要單獨的 AI 對話頁；推薦與分析直接嵌入既有頁面。主要語言繁體中文；英文作為程式識別字；使用者輸入不強制分類。首頁不以「未完成率」或紅色失敗標記主導。

### 5.2 Today 文字 Wireframe

```text
Today                              [設定]
12/04  星期五
[ 突然想到什麼？                 + ]

今日清單（2）
TypingClub                25 / 60 min
[開始計時]  [補登]  [今天先不做]
英文練習                   0 / 30 min
[開始計時]  [補登]  [今天先不做]

其他值得關注的事情（推薦）
閱讀深度學習書籍          5 天未活動
上次：讀到第 84 頁
[開始/記錄]  [加入今日]  [暫不推薦]
尋找實習                 14 天未活動
上次：瀏覽三家公司職缺

今日活動紀錄             25 min 已記錄
已達標／已結束／今日略過 [展開]

[首頁]       [所有目標]       [活動]
```

數據與布局均為示例，並非最終設計稿。空清單時顯示「今天沒有其他待進行事項」，並保留新增與推薦入口。

### 5.3 Widget（Android 主畫面小工具）

WID-01 MUST 顯示今日日期、待進行數量及至少數筆今日事項，時長型顯示已記錄量/期望量；空清單顯示正常空狀態。

WID-02 MUST 點擊事項可進入對應目標或活動操作，點擊標題可開 Today。不得顯示推薦事項為今日待辦。

WID-03 MUST 共用同一資料庫及 DailyManager，App 操作成功後觸發 Widget 更新；跨日、恢復 App、重啟或 Widget 新增時重算當日狀態。系統可能延遲 Widget 更新；不承諾秒級同步。建議附最後更新時間或日期，防止舊快照誤導。

WID-04 SHOULD 提供中/大尺寸清單，空間不足顯示「另有 N 項」；直接略過、快速計時與單一目標小工具是進階功能。若實作 Widget 操作，須帶目標 ID 及日期，過期畫面不可修改今天以外的事項，成功後重新載入。

### 5.4 主要使用流程

```mermaid
flowchart TD
    A[突然想到事情] --> B[只輸入標題即可儲存]
    B --> C[長期 Intention]
    C --> D{自動加入策略}
    D -->|週期符合| E[今日清單]
    D -->|不自動加入| F[推薦候選]
    F -->|使用者選擇加入| E
    F -->|直接記錄| G[Activity Session]
    E -->|開始或補登| G
    E -->|今天先不做| H[略過決策紀錄]
    H --> I[當日抑制提醒]
    G --> J[進度與時間統計]
    J --> K[更新 App 與 Widget]
    I --> K
```

### 5.5 介面設計檢查原則 [已確認]

每次新增或修改畫面後，依下列原則檢查，並把結果記錄在 `docs/design-review.md`。這些原則改寫自 [unslop](https://github.com/heydamir/unslop)（Damir Sokolovsky，CC BY 4.0）。unslop 本身是為網頁前端設計的工具，Orbit 是 Jetpack Compose App，所以不安裝它，只採用它與平台無關的檢查原則。

| 項目 | 原則 |
|---|---|
| 間距 | 所有間距、內距與尺寸都用 4dp 的倍數。同一層級的元素間距一致，以留白而不是外框來分組，邊緣要對齊。 |
| 顏色 | 用一組中性灰階加一個強調色（目前為藍綠色），不用色相漸層、發光、彩色陰影或裝飾色塊。紅色只用在錯誤與不可復原的刪除。未完成事項不使用紅色。 |
| 圖示 | 只用一套圖示，風格與線寬一致，不用 emoji 當圖示。不在文字中混用「‹ ›」之類的字元當成圖示。 |
| 介面文字 | 繁體中文為主，頁面標題也一樣。不用驚嘆號、誇大用語或評分口吻。說明文字簡短，只寫必要資訊。 |
| 字型 | 只用 Material 字級（typography），不在各處寫死字級大小。字重限制為一般、中等、半粗三種。數字的精度要符合用途：摘要顯示到分鐘，明細才顯示到秒。 |
| 版面配置 | 主要操作放在最容易點到的位置，一列最多一個主要操作。資訊層級靠字級與留白建立，不靠卡片堆疊。長文字要能完整換行，不能留下孤字。 |
| 細節 | 圓角只用少數幾個固定值，內層圓角不大於外層。標籤與狀態用低調的樣式，不需要顯示的狀態就不要顯示。 |
| 視覺 | 不放沒有資訊的裝飾圖形。避免過度使用卡片，清單優先用分隔線或留白。 |
| 動態 | 動畫只用來說明狀態改變，例如分頁指示器移動，不用會一直重複的閃爍或彈跳效果。 |

檢查時必須同時看模擬器的淺色與深色截圖，以及 Compose 程式碼中的設計 token。

## 6. 智慧推薦、提醒與統計演算法

以下初始演算法為 [建議]，不是已訓練或驗證的模型；應保持純函式、可測試與可替換。

### 6.1 閒置與重新檢視

- `last_activity_at`：由有效 ActivitySession 的實際活動日期/時間推導，非建立紀錄時間；補登過去活動不可讓它看似今日才做過。
- `last_reviewed_at`：使用者明確檢視/回應的時間；打開列表不自動更新所有事項。
- `last_reminded_at`：由送出提醒歷史推導。三種時間不能共用一欄。
- 若從未活動，以建立日作為排序參考，UI 仍顯示尚無活動紀錄。日期型閒置依使用者設定的本地日曆天計算。
- `S = min(days_since_reference / max(review_interval_days, 1), 1)`。參考預設 7 天；閒置提醒的閾值由使用者單獨設定，不必與推薦參考天數相同。
- 剛回覆「近期沒空」或設定暫緩時，不應重複提醒；仍顯示真實閒置天數。

### 6.2 推薦排序

先篩選候選事項，再計分。初始公式（無當下情境資料的 MVP）：

`score = max(0, 0.50 * staleness + 0.30 * importance + 0.20 * urgency - exposurePenalty)`

各分量限制於 0..1。重要程度選填時用 0.5；有明確期限才給 urgency，例：距截止日 `d` 天時 `U = clamp(1 - d/14, 0, 1)`，無期限為 0；逾期可維持 1 並標明期限已過。預設權重與 14 天視窗需實際試用調整。排序同分時依閒置天數降序、ID 固定排序，保證穩定。推薦不應因一筆略過推斷不喜歡；明確「暫不推薦」才影響排除。UI 建議顯示前 5 項，另提供查看全部、最久未活動排序。理由由觸發因素模板產生，例如「14 天無活動紀錄」「接近你設定的期限」，不假裝理解未提供的情境。

曝光扣分（2026-12-16 實作，ADR 0014）：推薦卡片至少一半在畫面上停留 1 秒，記一筆曝光，每個事項每天最多一筆。過去 7 天（不含今天）有曝光、且那天之後沒有互動的天數，每天扣 0.02，最多 0.10。互動指活動紀錄，或推薦上的檢視、開始、補登、加入今日、暫不推薦；互動當天及之前的曝光不再計算。只影響「智慧排序」，不影響最久未活動排序，也不顯示成理由。被看見不代表使用者做了決定，所以扣分有上限，且一有互動就歸零。

```text
recommend(now, intentions, policies, logs, dailyRows):
    eligible = filter_active_and_recommend_enabled(...)
    eligible = exclude_snoozed_skipped_and_today_members(...)
    return stable_sort(score_each(eligible, now), descending=True)
```

### 6.3 每日清單產生

```text
ensureDay(date, zone):
    transaction:
        for intention in active_intentions_at(date):
            if schedule_policy_matches(date):
                insert_if_absent(intention_id, date, policy_snapshot)
    return queryDailyState(date)
```

在首次開啟、日期變動、Worker/Widget 讀取前執行；同一日重跑不覆寫既有略過狀態。不得將推薦寫進資料表。App 多日未開時，建議以策略版本的生效日期補建必要歷史（不產生過期通知）；若無法確定歷史規則，顯示「未建立／未知」，不憑空補造。今日手動加入可重新啟用，但須明確恢復已略過的項目。

### 6.4 提醒判斷與去重

```text
onReminder(ruleId, occurrenceKey, intendedLocalDate):
    reload_latest_state()
    if expired_or_disabled_or_inactive: return
    if skipped_today_or_snoozed_or_in_cooldown: return
    if not condition_matches_actual_progress: return
    reserve_occurrence_once(occurrenceKey)
    post_notification_if_permission_available()
    record_delivery_result()
```

以 `(rule_id, occurrence_key)` 唯一限制防止多次排程；同一通知以穩定 notification ID 覆蓋避免重複。提醒系統與 Android 通知不具跨系統原子交易，應處理 reserved/pending、已送出、失敗與重試，重試前再次評估，避免重啟造成重複通知。定時提醒錯過當日或超過合理時窗時不補發；建議閒置提醒需每次冷卻（預設 24 小時以上，可調整）。延後提醒不變更活動時間及每日進度。

### 6.5 統計規則

- 今日時長：有效 Session 的實際投入秒數，排除暫停；多筆不重疊活動加總，未知值不參與。若使用者手動記錄重疊時間，標示可能重複、允許修正；不要聲稱總和為完整牆鐘時間。已知起訖區間可另提供去重的覆蓋時長。
- 跨午夜計時：有起訖的活動依本地日界分配有效片段（不含暫停）；只有日期及時長的補登歸該日，不推測起訖。
- 進度：絕對值模式取實際時間順序最新有效讀值，增量模式才加總；以穩定 ID 作同時排序。刪除最新紀錄後回退到上一個有效讀值。
- `completion_ratio = actual / target`（target > 0）。進度條可上限 100%，文字保留超額值；未知時長不能假裝為未練習。
- 次數：每筆符合規則的完成活動為一次，跨日拆片段仍只算一次（建議以開始日歸屬），重複操作不能重複計數。
- 平均：日曆期間平均與有時長紀錄日平均分開標明；未記錄日期不是已確認的 0。所有統計只代表已記錄資料。
- 歷史策略快照：調整今日/未來目標不改過去期望值。已略過日可列入全部日曆日統計，但單獨報告略過與有效記錄數。

## 7. 資料模型與資料一致性

本章提供建議的邏輯 Schema，並非要求實際建立所有獨立資料表。可將一對一策略合併為 Intention 欄位或版本化設定，但須保持策略語意獨立。SQLite/Room 是候選，其他方案需滿足相同約束。

### 7.1 Entity Relationship Diagram

```mermaid
erDiagram
    INTENTION ||--o{ POLICY_VERSION : configures
    INTENTION ||--o{ REMINDER_RULE : configures
    INTENTION ||--o{ DAILY_INTENTION : appears
    INTENTION o|--o{ ACTIVITY_SESSION : optional_link
    INTENTION ||--o{ DECISION_LOG : records
    DAILY_INTENTION o|--o{ DECISION_LOG : day_context
    ACTIVITY_SESSION ||--o{ SESSION_SEGMENT : contains
    REMINDER_RULE ||--o{ REMINDER_LOG : triggers
    INTENTION ||--o{ RECOMMENDATION_LOG : receives
    INTENTION ||--o{ INTENTION_TAG : labels
    TAG ||--o{ INTENTION_TAG : labels
    INTENTION ||--o{ INTENTION_RELATION : from
    INTENTION ||--o{ INTENTION_RELATION : to
```

`PolicyVersion` 包含 Tracking、Schedule、Recommendation 的設定版本；ReminderRule 因可能多規則而獨立。關聯為概念示意，實體欄位可以拆併。ReminderLog 如需保留已刪除規則的歷史，應採軟刪除或保存規則快照。

### 7.2 核心資料字典

資料型態為跨平台邏輯型態。ID 建議 UUID 字串；Instant 可持久化為 UTC epoch milliseconds；日期使用 ISO `YYYY-MM-DD`；本地提醒使用 `HH:mm`；時長為整數秒。`?` 代表可空值。時區使用 IANA Zone ID（如 Asia/Taipei）。SQLite 可用 INTEGER/TEXT 儲存，須定義 enum 轉換與 migration。以下未列的 created_at、updated_at 可依需要統一添加。

#### A. Intention

| 欄位 | 型態 | 說明 / 約束 |
|---|---|---|
| id | UUID | PK |
| title | String | 非空白，唯一性不要求 |
| description | String? | 動機、詳細說明 |
| type | Enum? | INTEREST/EXPLORATION/GOAL/HABIT/PROJECT/TASK；不控制策略 |
| status | Enum | ACTIVE/PAUSED/COMPLETED/ARCHIVED |
| deadline_date | LocalDate? | 真正的期限，非柔性目標；時間選用 |
| created_at | Instant | 建立時間 |
| updated_at | Instant | 修改時間 |

最近活動、檢視與提醒時間由活動/決策/通知歷史推導。若為效能快取欄位，需有失效與重算機制，不允許快取成為另一份真相。

#### B. PolicyVersion（或等價策略表）

| 欄位 | 型態 | 說明 / 約束 |
|---|---|---|
| id | UUID | PK |
| intention_id | UUID | FK，必填 |
| effective_date | LocalDate | 版本生效日；同日修改可附 version/created_at 排序 |
| tracking_mode | Enum | FREE/DURATION/QUANTITY/FREQUENCY/COMPLETION |
| metric_unit | String? | 例如 sec、page、count |
| target_value | Decimal? | 無目標則 null；若有則 >0；時長/次數為正整數 |
| period | Enum | NONE/DAILY/WEEKLY/TOTAL |
| quantity_mode | Enum? | ABSOLUTE/DELTA，僅數量追蹤使用 |
| schedule_mode | Enum | MANUAL_ONLY/DAILY/WEEKLY |
| weekdays_mask | Integer? | 週一至週日的 bitmask；週期選日不可空集合 |
| recommendation_enabled | Boolean | 是否參與推薦 |
| recommendation_snoozed_until | Instant? | 暫緩推薦 |
| importance | Integer? | 建議 1..5，null 映射中性 |
| review_interval_days | Integer? | >0，推薦計分參考；不同於通知閒置閾值 |
| created_at | Instant | 設定時間 |

工程建議：立即生效的推薦與通知控制不應因歷史目標版本預設明日生效而延後。可拆為 current preference 與歷史追蹤/週期版本，或明確指定各欄位生效規則。改變追蹤單位或模式時不得把舊指標當成新單位累加；建議新增 metric/version 或要求使用者確認轉換。

#### C. DailyIntention

| 欄位 | 型態 | 說明 / 約束 |
|---|---|---|
| id | UUID | PK |
| intention_id | UUID | FK |
| local_date | LocalDate | 唯一 `(intention_id, local_date)` |
| zone_id | String | 當日日期解讀時區 |
| policy_version_id | UUID? | 生效策略引用 |
| target_snapshot | Object? | 追蹤模式、單位、值、期間等不可變歷史資訊 |
| added_by | Enum | SCHEDULE/MANUAL；不存在 AI_AUTO |
| disposition | Enum | OPEN/SKIPPED/CLOSED |
| skip_reason | String? | 選填，最新決策原因；完整歷史見 DecisionLog |
| created_at / updated_at | Instant | 記錄時間 |

`progress_state`、`actual_value`、`remaining` 不必持久化，從有效活動、快照與決策計算。對推薦事項（未加入今日）仍需能暫不推薦；若使用者要求「今天先不做」，可用 DecisionLog 或獨立日抑制記錄，不得因此將推薦事項加入今日清單。

#### D. ActivitySession 與 SessionSegment

| 欄位 | 型態 | 說明 / 約束 |
|---|---|---|
| id | UUID | PK，計時停止重試時維持同一 ID |
| intention_id | UUID? | FK；一般生活活動可為 null |
| title | String | 活動名稱快照，目標改名不改歷史 |
| activity_date | LocalDate | 必填；跨日活動以片段計算分配 |
| zone_id | String | 建立/活動時區 |
| start_at / end_at | Instant? | 有起訖時 end >= start |
| duration_seconds | Integer? | 已知時 >=0；未知為 null |
| progress_value | Decimal? | 選填；不可用缺失值代表零 |
| progress_unit | String? | 與 progress_value 搭配 |
| progress_mode | Enum? | ABSOLUTE/DELTA |
| policy_version_id | UUID? | 指標相容性識別 |
| note | String? | 自由進度、遇到的問題、下次想做的事 |
| source | Enum | MANUAL/TIMER（後續擴充） |
| created_at / updated_at | Instant | 建立、修改時間 |
| deleted_at | Instant? | 選用軟刪除；不參與有效統計 |

`SessionSegment(id, session_id, start_at, end_at)` 保存計時有效片段；暫停期間不產生有效片段。未提供片段的手動補登可只存日期與時長。若手動起訖與輸入時長不一致，UI 要明確提示，不能悄悄任意選擇。活動先於目標建立日的補登可接受；資料仍以實際日期排序。未來自動追蹤需增加來源唯一鍵與重複合併規則。

#### E. TimerState（可用單一持久化紀錄）

`timer_id`、`intention_id?`、`title`、`mode`（STOPWATCH/COUNTDOWN）、`planned_seconds?`、`state`（RUNNING/PAUSED/STOPPED_PENDING_SAVE）、`accumulated_seconds`、`running_since_wall_time?`、`running_since_monotonic?`、`boot_marker?`、有效片段、`updated_at`。同時最多一筆活動中計時；儲存 Session 與清除 TimerState 需在同一邏輯交易中處理。設備重啟時單調時鐘不可直接延續，提示確認。

#### F. ReminderRule

| 欄位 | 型態 | 說明 / 約束 |
|---|---|---|
| id | UUID | PK |
| intention_id | UUID | FK，一對多 |
| enabled | Boolean | 使用者設定 |
| trigger_type | Enum | TIME/INACTIVITY/DEADLINE |
| local_time | LocalTime? | 指定提醒時間 |
| weekdays_mask | Integer? | 啟用日期 |
| inactivity_days | Integer? | >0，僅閒置規則 |
| condition | Enum | ALWAYS/NO_ACTIVITY/BELOW_TARGET（須與追蹤模式相容） |
| cooldown_seconds | Integer | >=0 |
| snoozed_until | Instant? | 暫緩通知，非活動更新 |
| updated_at | Instant | 排程變更參考 |

截止提醒的提前量、閒置提醒檢查時間等細節可由開發者補充，須在 UI 清楚說明；若沒有明確目標值，不允許 BELOW_TARGET 或改用 NO_ACTIVITY 並告知使用者。

#### G. DecisionLog / ReminderLog / RecommendationLog

| Entity | 建議欄位與用途 |
|---|---|
| DecisionLog | id、intention_id、daily_intention_id?、effective_date?、action、reason?、note?、occurred_at；記錄 SKIP_TODAY、RESTORE_TODAY、CLOSE_TODAY、REVIEW、PAUSE、RESUME、COMPLETE、ARCHIVE、SNOOZE 等。 |
| ReminderLog | id、rule_id、intention_id、occurrence_key、scheduled_at、sent_at?、result、response?、notification_id；唯一 `(rule_id, occurrence_key)`；保留發送/抑制/失敗資訊。 |
| RecommendationLog | id、intention_id、displayed_at、score?、algorithm_version、reason_codes、feedback?、feedback_at?；僅記錄實際展示或明確互動，避免每次重組 UI 寫入；忽略與拒絕分開。 |

三者可採一張事件表加明確型別與 payload，或分表。事件不可因當日恢復而覆蓋先前略過；若有隱私刪除需求，需明確清理對應資料。

#### H. Tag / IntentionTag / IntentionRelation / AppSettings

- Tag(id, name)：名稱非空，建議正規化後唯一；IntentionTag(intention_id, tag_id) 為複合主鍵。
- IntentionRelation(id, from_id, to_id, relation_type?, note?, created_at)：禁止自我關聯；相同方向/型別不得重複。MVP 可採無方向「相關」並將兩 ID 排序，後續再加語意關係。
- AppSettings：語言、時區/跟隨裝置設定、週起始日（建議週一）、通知全域開關、安靜時段、Widget 偏好與資料格式版本。非業務資料可用 DataStore 或等效設定儲存。

### 7.3 資料一致性與查詢

- 以持久化資料庫為唯一真相。App、Widget、通知回覆均呼叫相同 domain use cases；UI 不自行改寫另一份狀態。
- 重要索引：DailyIntention(local_date)、ActivitySession(intention_id, activity_date)、ActivitySession(activity_date)、ReminderRule(intention_id)、DecisionLog(intention_id, occurred_at)、PolicyVersion(intention_id, effective_date)。
- 略過/恢復狀態與 DecisionLog 一起提交；活動儲存/編輯/刪除與統計失效一致；UI/Widget 更新在 commit 後執行。
- 刪除策略：Intention 預設封存；引用完整性採 RESTRICT 或明確的軟刪除。不得以無提示 CASCADE 刪除活動歷史。若允許永久刪除，提供明確選擇與測試。
- 日期與時區：預設使用裝置本地時區、日界 00:00、週一為一週起點。已保存活動日期/時區不隨裝置時區改變而重新歸日；未來排程依當前設定重建。DST 不存在的時間建議移到下一合法時間；重複時段只提醒一次。所有時計來源應可注入測試。
- 以 schema migration 保留使用者資料；不可在正式環境為了修 schema 使用破壞性重建。備份格式應有版本與清楚的還原/覆寫規則。

## 8. 系統架構與模組介面

### 8.1 邏輯架構

```mermaid
flowchart TB
    UI[App UI / ViewModel] --> UC[Domain Use Cases]
    W[Home Widget] --> UC
    N[Alarm / Worker / Notification Action] --> UC
    UC --> DM[Intention / Daily / Activity Managers]
    UC --> ALG[Intelligence Layer]
    ALG --> DM
    DM --> R[Repository Interfaces]
    R --> DB[(Local Database)]
    UC --> OS[Platform Scheduler / Notification / Widget updater]
    ALG -. optional later .-> ML[Embedding / ML / Local LLM]
```

- Presentation：顯示 UI state、接受使用者事件；不持有跨程序的唯一業務狀態。
- Domain：狀態機、策略解析、每日清單、計時、活動、統計、推薦與提醒判斷；不依賴 UI 或 LLM。
- Data：資料庫、DAO、repository、交易、遷移、匯入/匯出；本機資料源為唯一真相。
- Platform：Android 排程、權限、通知、Widget、開機/時區事件、時計。透過介面注入 Domain。
- Intelligence：以規則/統計/排序為 MVP；未來模型只提供候選、摘要或建議，不可直接執行資料庫寫入或改策略。

### 8.2 建議服務契約（語言無關）

| Service / Use case | 輸入 | 輸出 / 副作用 |
|---|---|---|
| createIntention | title, optional config | 新 ID；驗證標題、儲存預設策略 |
| updatePolicy | id, changes, effective date | 新版本；重排未來提醒並重算狀態 |
| changeIntentionStatus | id, targetStatus | 合法狀態轉換、決策紀錄、取消相關提醒 |
| ensureDailyList | date, zone | 冪等建立、回傳當日投影 |
| addToToday / skipToday / restoreToday | id, date, optional reason | Daily 狀態與事件交易，更新相關提醒/Widget |
| log / update / deleteActivity | Session data or id | 驗證並寫入、失效統計快取、更新投影 |
| start / pause / resume / stopTimer | timer ID, mode, clock | 持久化計時狀態，停止時冪等存 Session |
| recommend | date, policy, history | 排序候選、理由與分數，無目標寫入 |
| evaluateReminder | rule, occurrence, now | 送出/抑制決策；通知交由平台執行 |
| summarizeActivity | date range | 統計結果、未知與重疊資訊 |
| updateWidget | widget IDs or all | 依最新資料更新桌面快照 |

建議錯誤型別：InvalidInput、NotFound、InvalidTransition、DuplicateOperation、PermissionDenied、StorageFailure、StaleAction。回傳可辨識成功/失敗；不可在資料未提交前顯示成功。

### 8.3 建議專案目錄

```text
project/
  README.md
  AGENTS.md                  # coding agent 開發規約（可採 CLAUDE.md 等）
  docs/
    SPEC.md                  # 本文件
    decisions/               # ADR：技術選擇、邊界規則及變更原因
    testing.md
  app/                       # 實際平台專案
    ui/                      # today, intentions, activity, settings
    domain/                  # models, usecases, policies, engines
    data/                    # db, dao, repository, migrations
    platform/                # scheduler, notifications, timer, widgets
    intelligence/            # ranking, analytics, optional model interfaces
    tests/
  experiments/               # 未來模型測試，可等需要時再建立
```

初期單一 App module 加 package 分層即可；不需要微服務、複雜依賴注入或多模組 Gradle，除非有實際需求。路徑依最終框架調整。

## 9. 非功能需求、安全與可靠性

| ID | 需求與驗收方式 |
|---|---|
| NFR-01 | 核心功能在飛航模式可運作；無必須登入、API key 或外部模型。 |
| NFR-02 | 資料寫入具有交易與錯誤處理；程序關閉/重啟後資料不消失。 |
| NFR-03 | 通知與 Widget 不是常駐即時畫面；清楚區分系統排程時間與實際執行時間，不宣稱 OS 限制下仍可準時送達。 |
| NFR-04 | 以事件更新、按需查詢與合理排程減少耗電；不輪詢每秒寫 DB、不持續啟動 AI。 |
| NFR-05 | 不收集其他 App、瀏覽紀錄或敏感輸入；不新增必要性不明的權限；通知可隱藏鎖屏敏感內容。 |
| NFR-06 | 預設本地 App 私有儲存；不加入第三方分析 SDK/遙測；明確設定 Android 系統備份策略，避免未經使用者同意的雲端備份。 |
| NFR-07 | 錯誤/空狀態/權限被拒/離線皆有可操作 UI；文字可讀、支援系統字級、操作具無障礙標籤，不只靠顏色區分。 |
| NFR-08 | 版本升級保留資料；不得把真實個人活動或備份提交到 Git、測試 fixture 或外部模型。 |
| NFR-09 | [建議基準] 100 個目標、10,000 筆 Session 的合成資料下，首頁/推薦查詢與一般操作不阻塞 UI；先在目標實機量測，記錄延遲與設備，不預先保證效能數字。 |
| NFR-10 | 所有業務日期/時間函式可注入 Clock/Zone，核心邏輯具單元測試；通知/Widget/計時須至少在一台實體 Android 裝置驗證。 |

### 9.1 Android 平台風險

- 週期性背景工作不是精準定時器。WorkManager 可用於非緊急檢視、跨日修復及補排程；不能承諾固定分鐘必然執行。
- 自訂提醒可評估 AlarmManager。一般提醒優先採近似排程；若需要精準提醒且符合平台與上架政策，再申請相應權限，並檢查可用性。沒有權限時降級為近似提醒且說明；通知權限拒絕仍保留首頁資訊。
- 排程須考慮重啟、系統時間與時區變更、權限撤銷、強制停止、省電限制及 OEM 差異；必要時於 App 再次開啟補重建。不得保證被強制停止後還可持續通知。
- App Widget 需主動更新；多個 Widget 共用資料但可有個別顯示設定。更新延遲不應導致錯誤寫入過期日期。
- 計時器不需要常時每秒執行背景服務；若需要持續可見的計時/通知，評估平台允許的 foreground service 或其他 API 及相應限制。先以實機測試決定。

## 10. 技術選型建議（非硬性規格）

| 方向 | 優先評估 | 替代方案 / 取捨 |
|---|---|---|
| Android App | Kotlin + Android Studio | Java 亦可；若未來確定 iOS 可評估 Flutter / Kotlin Multiplatform |
| UI | Jetpack Compose | Android Views/XML；Flutter UI 可跨平台，但 Widget/提醒仍需原生整合 |
| 架構 | MVVM/UDF + Repository，必要的 Domain Use Cases | 簡單 state holder 亦可；不必強制 Clean Architecture 全套 |
| 本地 DB | Room + SQLite | SQLDelight 或其他可靠 SQLite 封裝；需 migration、交易、查詢索引 |
| 設定儲存 | DataStore | 小型平台設定 API；不另建業務狀態真相 |
| 非同步與資料流 | Kotlin Coroutines / Flow | 依語言與框架採對應機制 |
| 排程/通知 | WorkManager、AlarmManager、Notification API | 依準時需求與權限採合適組合 |
| Widget | Jetpack Glance | RemoteViews / AppWidgetProvider；需支援資料更新及點擊 |
| 測試 | JUnit、Room integration tests、Compose UI tests、Android instrumentation | 依最終技術選型替換；核心用純函式測試 |
| 版本控制與 CI | Git、GitHub、Gradle、GitHub Actions（選用） | 本地 build/test 即可起步，CI 再加入 |
| 智慧演算法 | Kotlin 基本數學/統計/排序 | Python 可供離線實驗，不要求 App 內引入 Python |
| 未來語意模型 | multilingual embedding、ONNX Runtime Mobile / LiteRT 等 | 先測中文、模型大小、量化相容性與手機 RAM |
| 未來 LLM | llama.cpp / GGUF、LiteRT-LM 等端側推論 | Qwen 等小型量化模型是候選；不預選模型與參數量 |
| 未來伺服器 | Raspberry Pi + FastAPI 或等效方案 | 視同步、外部搜尋與運算需求再定 |

**選型建議結論：** 若只針對 Android，原生 Kotlin 是合理優先方案，因為本專案涉及 Widget、通知、計時與 OS 生命週期；但開發者應提出替代方案與最小可行性驗證，再確定工具與版本。先確認實際手機 Android 版本、RAM、API level，以及工具鏈相容性。不要將表中所有套件同時引入；僅選需要的依賴。SDK、Gradle、套件版本由實作當下確認穩定相容組合並鎖定，本文不提供未經 build 的版本號。

## 11. 開發里程碑與交付物

不指定每週或每日工期，依完成條件前進。每個階段需可獨立 build/test，避免一次由 coding agent 生成全部功能。

| 階段 | 工作 | 交付與完成條件 |
|---|---|---|
| M0 技術驗證 | 建立最小 App、實體機執行；驗證本機 DB、通知與 Widget 可行性；選定技術 | README build/run 指令、技術選型 ADR、實機測試紀錄；尚不做 LLM |
| M1 Core data | 資料表、migration、repository、Intention、策略與狀態 | 可離線新增/編輯/封存、設定選用策略；重開資料保留；核心 DB 測試 |
| M2 Daily & Activity | 今日產生、略過/恢復、手動補登、正向/倒數計時、目標進度 | Today 能完成完整日常使用循環；跨日、重試、未知時間與部分進度測試通過 |
| M3 Proactive & Widget | 自訂提醒、閒置條件、取消/去重、權限與 Widget | 實機驗證正常提醒、略過後抑制、Widget 與 App 一致及跨日更新 |
| M4 Intelligence | 規則推薦、閒置顯示、理由、推薦回饋、基本統計 | 推薦不自動加入；排序可重現；統計與活動資料一致；P0 功能齊全 |
| M5 Release & pilot | 完整回歸、修正 UX、確認備份策略、打包可安裝版本 | APK 或等效安裝產物、測試報告、使用說明、已知限制；開始自用 |
| M6 Optional enhancement | 備份還原、Widget 操作強化、根據試用導入語意/模型 | 依實際痛點另立規格，不阻擋 MVP |

### 11.1 每一階段的 Definition of Done

- 對應需求 ID 與驗收案例可追溯；非目標沒有被默默加入。
- 程式碼完成、可建置、測試已執行；未能執行的測試必須如實列出。
- 異常與空狀態處理完成；資料庫變更附 migration 或明確的開發期處理方案。
- 更新 README/ADR/測試紀錄；提交小而可審查的 Git commit（不自動 push 或使用私人資料）。
- 若存在規格歧義、平台限制或重大變更，列出影響與決策，不把暫定建議當作使用者確認。
- 有介面變更時，依 §5.5 檢查並更新 `docs/design-review.md`。

## 12. 驗收測試計畫

以下為可轉成 automated tests 與實機測試的基準。使用虛擬 Clock、測試 DB 及合成資料。任何提及通知送達時間的測試，須區分「domain 判斷正確」與「OS 實機送達」；後者受權限、省電及廠牌限制。

| Test | 關聯 | Given / When | Then |
|---|---|---|---|
| T01 | INT-01 | 只輸入「想學 Docker」 | 離線建立成功；不要求類型、標籤、期限；可於推薦候選出現 |
| T02 | INT-02/05 | 兩個同名目標，任一附多標籤 | 皆獨立可編輯；標籤非必填；關聯不改結構 |
| T03 | INT-03 | ACTIVE 目標暫停後恢復 | 暫停期間不產生新每日事項/通知；恢復不追補欠帳 |
| T04 | DAY-01/02 | TypingClub 每日 60 分鐘；同日重開多次 | 僅一筆當日事項；期望仍 60 分鐘 |
| T05 | ACT-07 | 三次練習 20、15、25 分鐘 | 當日累積 60；達標；不發未達標提醒 |
| T06 | DAY-04 | 先練 25 分鐘，再按今天先不做 | 待進行移除；25 分鐘保留；決策記錄；當日相關提醒抑制 |
| T07 | DAY-05 | T06 後恢復 | 重新出現 25/60；恢復未來提醒；略過與恢復皆有歷史 |
| T08 | DAY-06 | T06 後進入隔天 | 新目標仍 60 分鐘；昨日無欠帳；略過不繼承 |
| T09 | DAY-06/07 | 手動把書籍加入今日；隔日 | 隔日不自動加入；仍可推薦 |
| T10 | REC-01/06 | 書籍上次閱讀 7 天前；另有從未活動目標 | 顯示 7 天及最近進度；後者顯示尚無紀錄，不宣稱遺忘 |
| T11 | REC-03/04 | 推薦列表點直接記錄閱讀 | 更新活動與閒置時間；不建立 DailyIntention |
| T12 | REC-03/05 | 目標停用推薦、暫緩、封存或當日略過 | 不進入候選；使用者設定未被演算法覆寫 |
| T13 | ACT-03/05 | 補登「讀到 95 頁」，不填時長 | 頁數及最近活動更新；時間未知，不加 0 作為已知時長 |
| T14 | ACT-06 | 編輯最新頁數紀錄或刪除它 | 重新推導正確進度、時間統計、Widget |
| T15 | ACT-06/ANA-02 | 手動填寫兩筆時間區間重疊 | 警示或標示總和可能重複；不宣稱完整時間分布 |
| T16 | ACT-08 | 開始計時，切背景並暫停/恢復，模擬程序重建 | 計時狀態恢復；暫停時間不計入；停止只寫一次 |
| T17 | ACT-02 | 倒數設 60 分鐘，15 分鐘提前停止 | 保存 15 分鐘；非失敗；本次倒數不影響每日設定 |
| T18 | ACT-07/ANA-01 | 23:50 起計時 20 分鐘、無暫停 | 兩日各 10 分鐘；同一活動不被計為兩次 |
| T19 | REM-01/02 | 19:00 檢查，當日 25/60 分鐘 | 規則判定可提醒；措辭為建議；已達 60 時抑制 |
| T20 | REM-03/05 | 排程後使用者略過；系統仍傳舊 callback | 重新檢查並抑制；不產生已送出通知 |
| T21 | REM-05 | 同 occurrence 被兩個 Worker 重試 | 不重複通知；保留正確日誌 |
| T22 | REM-06 | 拒絕通知/精準排程權限 | 無崩潰；顯示限制；清單/Widget/推薦仍可用 |
| T23 | REM-06 | 重啟、時區/時間改變、跨日 | 重建合法未來排程；不發送昨日未完成提醒 |
| T24 | WID-01/02 | 放置 Widget；今日有 2 個待進行及 1 個推薦 | Widget 僅顯示今日 2 項，點擊開正確頁面 |
| T25 | WID-03 | App 內略過、補登或跨日 | 在 OS 允許更新後 Widget 反映新狀態；不維護另一份資料 |
| T26 | WID-04 | 若有直接操作，點擊昨日 Widget action | 拒絕過期動作或刷新，不改今日目標 |
| T27 | INT-06 | 每日 60 改 30 分鐘 | 過去快照仍 60；未來按生效日 30；通知開關立即生效 |
| T28 | ANA-01/03 | 一日無紀錄、一日 20 分鐘後略過 | UI 清楚區分無紀錄與部分達成+略過；不當成相同失敗 |
| T29 | DAT-01/NFR-01 | 飛航模式、程序重啟 | 核心 CRUD、計時、推薦、統計正常；資料保留 |
| T30 | NFR-02/08 | 模擬資料庫寫入失敗、schema upgrade | 不顯示虛假成功；舊資料遷移後可讀且關聯完整 |
| T31 | DAT-02 | 若實作備份，匯入損毀/錯誤版本資料 | 驗證失敗不覆蓋原資料；合法備份可還原 |
| T32 | REC-02/NFR-10 | 固定輸入、Clock，含同分候選 | 排序可重現、理由正確；零模型/零網路依賴 |

### 12.1 最小端到端使用驗收劇本

1. 建立 TypingClub（每天 60 分鐘、自動加入、19:00 條件提醒）與閱讀書籍（推薦模式、總量或自由紀錄）。
2. 主畫面 Widget 顯示 TypingClub；書籍只在推薦區，顯示尚無紀錄或上次活動時間。
3. 盲打 25 分鐘，手動補登或透過計時器；今日與 Widget 顯示 25/60。
4. 臨時有事，選擇今日略過，原因可不填；清單移除、提醒抑制、已做 25 分鐘保留。
5. 從推薦直接讀書並記錄第 95 頁，無需加入今日；下次打開看到最近活動與進度更新。
6. 跨日後 TypingClub 重新出現 0/60（此為已記錄量，不代表確定未練習）；昨日略過紀錄仍可查，無欠帳。
7. 開飛航模式、重開 App，再查看活動統計與目標歷史；核心功能正常。

完成 P0 且相關驗收通過，才視為第一版可交付。P1/P2 項目不應被誤列為必需測試（除非已實作）。

## 13. 後續 AI 與跨裝置發展

**2026-12-14 使用者確認 B＋D 方向**　以可公開發佈、資料留在個人裝置的離線 App 為基礎，開發者不收集個人行為。M4 先以本機演算法完成推薦。後續可選擇匯入模型、串接 Bot 或 API，須由使用者明確啟用並控制分享內容，失效可回退本機。M4 僅預留排序介面。參見 [決策 0009](decisions/0009-local-recommendations.md)。

### 13.1 Intelligence Layer 演進路線

| 階段 | 能力 | 觸發導入的理由 |
|---|---|---|
| Algorithm-driven（MVP） | 閒置、排序、提醒、基本統計與模板理由 | 先建立可解釋且低成本的基準 |
| Adaptive/statistical | 依明確接受/拒絕與情境資料調整推薦順序 | 累積足夠回饋，證明固定排序存在實際問題 |
| Semantic embedding | 語意搜尋、相關目標、重複候選、標籤建議 | 目標量增加，手動搜尋開始不方便 |
| Local LLM | 多筆活動摘要、工作脈絡恢復、週報文字表達 | 手動閱讀歷史成本上升，模板不足 |
| Distributed edge | 手機/PC/Pi 自主運算與同步 | 有跨裝置資料、背景搜尋或算力需求 |

可用 Logistic Regression、Learning to Rank、Contextual Bandit 等學習偏好，但須處理冷啟動、稀疏樣本、只觀察已推薦項目帶來的偏差。今日略過常代表沒時間，不等於負面偏好。不得自行修改追蹤目標、提醒時間或將推薦加入今日；只提供調整建議。

### 13.2 小型模型部署原則

- 初期無模型是正常、完整的產品形態。若要導入，先在實機測試可用 RAM、模型載入時間、推論延遲、溫度/耗電、繁中品質；不以參數量保證效果。
- Embedding 可先行，只有語意生成需求明確時才使用 LLM；可從 0.5B–3B 等 4-bit 量化候選開始，依測試升級，不要求購買新設備。
- 統計與數值由程式計算，模型只負責文字或語意；提供有限且相關的歷史資料，避免把所有個人資料放入長 prompt。
- 模型輸出可被驗證/拒絕；摘要引用來源活動，保留原始紀錄，無法確認時顯示不確定。模型版本與快取需可失效，失敗回退到最近原文或模板。
- 不把 LLM 放在通知或每日清單的必經路徑；可按需載入、非即時更新摘要，不強制常駐或使用雲端 API。
- 若未來使用模型/套件，需檢查授權、來源、相容性；禁止把真實個人紀錄上傳第三方服務而未明確同意。

### 13.3 未來自動追蹤與同步

- 自動活動追蹤另立 opt-in 權限與資料最小化規格；手動與自動紀錄須可辨別、合併去重。
- Raspberry Pi 可作本地備份、同步、定期外部搜尋；手機仍能獨立操作。跨裝置同步需處理穩定 ID、變更版本、刪除 tombstone、衝突與重試；不是第一版責任。
- 外部機會雷達需要可合法存取的資料來源、日期/連結驗證、去重與通知策略。外部搜尋需要網路，但不代表核心功能需連網。

## 14. 開發協作約定與待決事項

### 14.1 給 Codex / Claude 的開發指示

將本文件放入 `docs/SPEC.md`，並將隨附的 `AGENTS.md` 放於專案根目錄（Claude 可依工作流程另以 `CLAUDE.md` 引用規格）。以下可作首次啟動指令：

> 請先完整閱讀 docs/SPEC.md，這是本專案的需求與驗收基準。先不要一次產生所有程式碼。請依 M0 的範圍檢查既有 repository 或開發環境，提出 1–2 組可行技術選型、主要風險、最小可行性驗證方式，以及第一個實作階段的任務清單。已確認需求不可擅自更改；建議細節可調整但要記錄理由。先建立不依賴 AI、網路或伺服器的核心，保留擴充介面。各階段完成後執行可用的 build/test，列出實際結果、未驗證項目與下一步。若沒有現成程式碼，從最小可建置專案開始。禁止為了看似智慧而直接加入大型模型或雲端 API。

### 14.2 建議記錄的 Architecture Decision Records (ADR)

| 待決事項 | 預設建議 | 何時決定 |
|---|---|---|
| 平台與工具鏈 | Android 原生優先；SDK/版本未鎖 | M0 實機相容性確認 |
| App 名稱/視覺風格 | 暫名、簡潔中性、繁中 UI | UI prototype |
| 追蹤模式是否支援多指標 | MVP 一個主要指標，附文字備註 | M1 資料模型 |
| 週目標與每日清單的顯示語意 | 顯示週累積，不自動拆日配額；達標後該週後續清單視圖可隱藏 | M1/M2 |
| 新目標預設 | ACTIVE、自由、手動加入、提醒關、推薦開 | M1 |
| 自動加入策略改變 | 歷史不改；預設明日生效、可選套用今日 | M1/M2 |
| 時區 | 跟隨裝置時區，歷史保留快照 | M2 |
| 提醒精準程度 | 近似優先；如需精準才啟用對應權限 | M0/M3 |
| 全域安靜時段、冷卻、上限 | 提供可設定，數值需試用驗證 | M3 |
| 計時到期/重啟 | 到期提醒不強停；重啟不確定則確認 | M2 實機測試 |
| 推薦權重/候選數 | 0.50/0.30/0.20、首頁前 5 項 | M4 以測試與試用調整 |
| Widget 尺寸及快捷操作 | 先今日清單；直接操作 P1 | M3 |
| 備份與匯出格式 | 版本化 JSON/等價格式；不自動傳雲端 | M5/M6 |
| 量化模型/推論位置 | MVP 不部署；未來按需實測 | M6 或之後 |

### 14.3 規格維護

任何與已確認產品原則衝突的變更（例如自動排程、強迫分類、未完成欠帳、背景監控或雲端依賴）都需先由使用者決定。其他工程選擇可由開發者在清楚的 ADR 中記錄問題、候選方案、決策、原因、影響與測試。不要讓規格過時：變更需求時同步更新需求 ID、資料模型及驗收案例。模型不應自行擴大 MVP。

## 15. 參考資源

以下為 Android 技術方向的官方參考，供實作時查閱；本文並非完整 SDK 使用手冊，也未在實際手機或 Android 開發環境執行建置。

- Android Developers — App architecture recommendations: https://developer.android.com/topic/architecture/recommendations
- Android Developers — Offline-first architecture: https://developer.android.com/topic/architecture/data-layer/offline-first
- Android Developers — Schedule alarms: https://developer.android.com/develop/background-work/services/alarms
- Android Developers — Exact alarm permissions: https://developer.android.com/about/versions/14/changes/schedule-exact-alarms
- Android Developers — Glance App Widget: https://developer.android.com/develop/ui/compose/glance/create-app-widget

---

**文件結論：** 第一版是以本機資料與規則演算法驅動的 Android 個人智慧管理 App。它要能記住長期想法、顯示今日事項、主動而不過度打擾地提醒、允許當日略過、追蹤實際活動並推薦可能被忽略的目標。模型、伺服器及自動追蹤是可選的後續能力，不是完成產品的先決條件。
