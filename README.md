<p align="center">
  <img src="docs/assets/orbit-icon.svg" width="112" alt="Orbit 圖示">
</p>

<h1 align="center">Orbit</h1>

<p align="center">
  <b>Your goals. Your pace. Your orbit.</b><br>
  記得自己想做什麼，中斷之後也能找回上次的進度。
</p>

<p align="center">
  <a href="https://github.com/teddywang0824/Orbit-PersonalManager/releases/latest"><img src="https://img.shields.io/github/v/release/teddywang0824/Orbit-PersonalManager?label=%E4%B8%8B%E8%BC%89&color=3a9b84" alt="最新版本"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0 以上">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 與 Jetpack Compose">
  <img src="https://img.shields.io/badge/%E9%9B%A2%E7%B7%9A-%E7%84%A1%E5%B8%B3%E8%99%9F%E3%80%81%E7%84%A1%E9%9B%B2%E7%AB%AF-172A3A" alt="離線、無帳號、無雲端">
</p>

<p align="center">
  <img src="docs/assets/screenshot-today.png" width="24%" alt="今日頁">
  <img src="docs/assets/screenshot-items.png" width="24%" alt="事項頁">
  <img src="docs/assets/screenshot-detail.png" width="24%" alt="事項詳情">
  <img src="docs/assets/screenshot-timer.png" width="24%" alt="計時畫面">
</p>

Orbit 是一個離線的個人管理 App。只要輸入名稱就能記下想做的事，每天自己決定要做哪些；沒做完不會累積成欠帳，略過也不算失敗。資料只存在手機上，不需要帳號、網路或 AI 模型。

- **下載**：到 [Releases](https://github.com/teddywang0824/Orbit-PersonalManager/releases/latest) 下載 APK。
- **第一次使用**：請看[使用說明與已知限制](docs/USER_GUIDE.md)。
- **設計原則**：[產品願景與五個日常情境](docs/PRODUCT_VISION.md)；功能與驗收基準見[產品規格](docs/SPEC.md)。

## 功能一覽

| | |
| --- | --- |
| **今日清單** | 每天或每週幾天自動加入，也能手動加入。可以「今天先不做」，已做的進度會保留，明天重新開始。 |
| **計時與補登** | 正向計時、倒數、事後補登。時長不知道就留空，不會被當成 0 分鐘。 |
| **推薦** | 依多久沒碰、最近進度和重要程度，提醒你有哪些事可以回來看看。推薦不會自己變成今日事項。 |
| **提醒** | 固定時間或很久沒活動時提醒，可以只在還沒達到期望時才提醒，也有安靜時段和每日上限。 |
| **回顧** | 依日、週、月、年查看投入時間，「主動略過」、「部分達成」和「沒有紀錄」分開顯示。 |
| **桌面小工具** | 直接看今天待進行的事項，開始計時或略過。 |
| **備份與恢復** | 存成一個 JSON 檔，可以放在手機或 Google 雲端硬碟。 |

<p align="center">
  <img src="docs/assets/screenshot-insights.png" width="24%" alt="回顧頁">
  <img src="docs/assets/screenshot-activity.png" width="24%" alt="活動頁">
  <img src="docs/assets/screenshot-widget.png" width="22%" alt="桌面小工具">
</p>

<p align="center"><sub>畫面中的事項與紀錄都是示範資料。</sub></p>

## 開發說明

以下各節記錄每個階段的功能細節與驗證方式。

## 管理事項

底部導覽從左至右為今日、事項、活動、回顧，右側是快速新增。

事項清單可以依遠近分組、重要程度、最近活動、最久未活動、建立時間或名稱排序。「重要程度」照各事項推薦設定裡的高、中性、低排，未設定算中性。事項詳情會顯示「最後修改」日期（改標題、描述、標籤、相關事項、期限、狀態或策略時更新）；1.0.0 留下來、之後沒改過的事項不顯示。

## 今天的安排與活動

「管理策略」的追蹤與清單規則預設從明天開始。可選每天或指定星期自動加入。今天臨時想做的事可從 Intentions 手動加入。每日目標只看當天的進度，週目標從週一累計，未達目標不會轉成隔天的欠款。自訂提醒、推薦與今日清單各自獨立。

- 在今日事項按「記錄」可補登，或按「計時」開始正向或倒數計時。點標題進入詳情可查看活動與今日決策。
- 點「今天先不做」或向右滑，確認後會保留進度。沒有數量目標也可按「結束今日」。展開今日歷史可恢復。手動加入的待進行事項也能在詳情選「從今日移除」，這個動作不記為略過。
- 一次性事項（例如買東西）：快速新增時勾選「一次性事項」，或在管理策略把追蹤方式設為「完成」，Intentions 與今日清單就會出現勾選框，點一下即完成，提示列可按「復原」。
- 「＋」面板可以直接開始計時或補登活動，不用先選事項，記成一般活動。
- 設定的「每天開始於」可以把一天的開始延到凌晨 1～6 點，晚睡時凌晨的活動仍算前一天。只影響之後的紀錄與今日畫面，已記錄的活動日期不變。
- 今日清單與 Widget 上，今天還沒有活動的事項會顯示距上次活動多久，例如「最近活動 3 天前」，只陳述時間、不計算連續天數。
- Intentions 每列右側的播放鍵會直接開始計時；「⋯」可加入今日或補登活動。右上「檢視選項」可切換清單或緊湊密度、排序與篩選，密度會記住。
- Intentions 只顯示進行中與暫停的事項。已完成和封存的事項收在「設定 → 已結束的事項」，可以從那裡重新開啟、恢復，或用「清除一次性事項」一次刪除已完成且沒有活動紀錄的一次性事項（會先確認）。
- 在詳情「更多」標記完成時可選填成果或心得，完成後詳情顯示完成日期與最終成果，重新開啟會保留心得。封存是預設的移除方式；「刪除事項…」會先列出活動筆數與時長，可選擇保留活動（改為一般活動）或一併刪除，計時中無法刪除。詳見[完成與刪除決策](docs/decisions/0010-completion-and-deletion.md)。
- Activity 顯示本機活動。按「新增活動」可不關聯事項，時長留空會保留為未知。點紀錄可編輯或刪除。跨午夜的活動只存一筆，按起始時區的當地午夜分配時長。
- 計時器可收起、暫停、繼續。倒數到期後繼續計時，按「停止並記錄」才保存活動。若開啟通知，Android 可能延後送達倒數提示。裝置重啟使時間無法確認時，可繼續計時或保存可確認的部分。

從任何分頁按「＋」都能新增事項。今日右上角的設定可切換自動、淺色和深色，桌面 Widget 跟隨 Android 系統外觀。詳見 [M2 資料與計時決策](docs/decisions/0007-daily-activity.md)。

## M4 本機推薦與 Insights

- 今日的「你可能想回來看看」列出最多五項，能展開全部。點標題看詳情，或直接計時和補登。只有按「加入今日」才會出現在今日清單及 Widget。
- 點「智慧排序」可改按最久未活動排列，或選 15、30、60 分鐘的空檔。已知時長依中位數篩選，未知仍保留。事項旁的「⋯」可暫緩今天或七天。從 Intentions 的「管理策略」調整重要程度、停用推薦或清空暫緩日期。
- Insights 可切換日、週（週一開始）、月、年或全部，用左右箭頭看上一段或回到目前時段。週以每日長條、月以約四天一段、年以每月長條呈現；點圖表查看該日或區間的投入分布與每日進度。未知時長另列，重疊紀錄可能重複加總。點事項可回詳情。
- 推薦與統計皆在本機計算，沒有開發者遙測。日後可選的模型匯入、Bot 或 API 尚未啟用。詳見 [B＋D 決策與資料邊界](docs/decisions/0009-local-recommendations.md)。

## 找回進度與快速開始

- Today 先顯示最多三個待進行項目，可展開其餘項目。每列的記錄圖示開啟補登，播放鍵直接開始正向計時。「⋯」可選計時與倒數設定、今天先不做或結束今日。向右滑仍可略過，可點選常見原因或自行填寫，確認前可取消。今日活動旁也能直接補登一般活動。
- Intentions 的排序與篩選可選最近活動、最久未活動或建立時間。可只看週期性事項或尚無紀錄的想法。活動順序以實際日期為準，沒有紀錄的項目排在兩種活動排序的最後。這些操作不改變今日清單。
- 詳情顯示上次紀錄與對應的追蹤資訊。時長型可點最近七日的任一天查看當天紀錄。選「開始計時」不用先加入今日，時鐘圖示可設定倒數。有計時器時再按開始，會開啟現有計時器。
- 補登可點選 10、15、25 或 30 分鐘再儲存，或自行輸入。時長和起訖都留空代表未知。展開其他欄位可調整日期、關聯、名稱和起訖。只有儲存才寫入。

## 編輯事項標題

點選今日清單、所有事項或 Widget 的事項列，在詳情頁選「更多」→「編輯標題」。修改後按「儲存變更」，或按「取消」放棄草稿。全空白無法儲存。改名保留建立時間與今日清單關聯，同名的其他事項不受影響。

使用瀏覽器開啟[開發流程與進度](docs/progress.html)，即可離線查看各切片的驗收狀態。

## 期限

- 事項的「⋯ → 編輯資料」可以選填期限，詳情會寫「期限 12/20 · 還有 4 天」；過了只寫「已過期限」，不改變任何紀錄。期限接近時，推薦也會參考它。
- 管理策略的提醒區可以開啟「期限提醒」：期限當天，或期限前 1、3、7 天，在事項的提醒時間（沒有時是 09:00）提醒一次。預設關閉。詳見 [決策 0014](docs/decisions/0014-deadline-modified-exposure-data.md)。

## 備份與恢復

- 設定 → 資料 → 本地備份與恢復：「建立備份」選擇存放位置，產生 `orbit-backup-YYYYMMDD-HHMM.json`；「從備份恢復」會先檢查檔案，顯示備份內和手機上目前的事項與活動數，確認後才整批取代。檔案有問題時不會改動任何資料；計時進行中時不能恢復。
- App 不會自動上傳。Android 12 以上換新手機時的裝置轉移會帶走資料；Google 雲端備份目前關閉。格式與相容規則見 [docs/automation.md](docs/automation.md)，決策見 [0013](docs/decisions/0013-backup-restore.md)。

## 在 Windows 建置

在 PowerShell 開啟專案根目錄。以下路徑對應本機 Android Studio 安裝位置，可依電腦調整。環境變數只套用到目前的 PowerShell 工作階段。

```powershell
$env:JAVA_HOME = 'D:\androidDeveloper\Android\Android Studio\jbr'
$env:ANDROID_HOME = 'D:\androidDeveloper\Android\SDK'
.\gradlew.bat assembleDebug
```

首次建置可能需要下載 Gradle 與 Android 套件。成功後，APK 位於 `app\build\outputs\apk\debug\app-debug.apk`。

日常在手機上使用時，建議改裝正式版：`.\gradlew.bat assembleRelease`，APK 位於 `app\build\outputs\apk\release\app-release.apk`。debug 版的介面明顯較慢（翻頁、冷啟動）。正式版用本機 debug 金鑰簽名，可以直接覆蓋 debug 版並保留資料，但不能用 `run-as` 讀資料庫，也不是上架用的簽名。見[決策 0015](docs/decisions/0015-release-build-and-paging.md)。

## 安裝與離線冷啟動

1. 在 Android Studio 的 Device Manager 啟動 `New_Device_API_35`，等待桌面出現。
2. 執行下列命令。請將序號換成裝置清單的實際值，核對 AVD 名稱與 API 35 後再安裝。

```powershell
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
& $adb devices -l
$serial = 'emulator-5554'
& $adb -s $serial emu avd name
& $adb -s $serial shell getprop ro.build.version.sdk
& $adb -s $serial install -r app\build\outputs\apk\debug\app-debug.apk
```

3. 記下模擬器原本的 Wi-Fi 和行動數據狀態。在 Android 設定中關閉兩者，確認裝置已離線。
4. 在 App 輸入一個容易辨識的合成標題並儲存。確認清單出現後，執行 `& $adb -s $serial shell am force-stop com.orbit.personalmanager`。可用 `& $adb -s $serial shell pidof com.orbit.personalmanager` 確認程序已結束。
5. 從桌面應用程式清單點選「Orbit」，確認先前的標題仍出現在清單。恢復原本的網路狀態。

各切片的實測證據見[測試紀錄](docs/testing.md)。專案工具鏈見 [M0.1 建置決策](docs/decisions/0001-android-scaffold.md)。

## M3 事項提醒

從「設定」查看通知權限、安靜時段、每日上限及閒置間隔。從事項詳情進入「管理策略」，啟用定時提醒、選擇本地時間與星期，可選固定、當天沒有活動紀錄或低於目標。也可同時啟用閒置 N 天提醒，每日中午檢查。新事項預設不通知。Android 可能延後送達。

點通知可回到詳情，也能延後約 15 分鐘或今天先不做。桌面 Widget 的「略過」保留決策和既有進度，停止該事項當日提醒。沒有加入今日的事項可以只停止今天的提醒。[排程及資料庫決策](docs/decisions/0008-intention-reminders.md)

## 測試本機提醒

從「今日」右上角進入設定，在測試提醒區允許通知，再主動排程一次測試提醒。可返回 Android 桌面並展開通知欄查看結果。Android 的近似排程允許系統延後送達；請保留排程時間及實際張貼時間供核對。

在系統設定關閉此 App 的通知，返回 App 查看權限狀態，並離線新增一個合成標題。強制停止後重開，確認事項依然可讀。[M0.3 提醒設計](docs/decisions/0003-local-test-reminder.md)

## 驗證基本桌面 Widget

1. 在 Pixel Launcher 長按桌面空白處，開啟小工具選擇器，找到「Orbit」的「今日」並放到桌面。記下當前待進行數 N，包含排程和手動加入的事項。
2. 在 App 儲存兩個不同的合成標題，僅將其中一個明確加入今日。返回桌面後，待進行數應增加至 N + 1。若超過三筆，請從今日頁查看完整清單。
3. 點選 Widget 標題開啟今日清單，返回桌面再點事項列，應開啟該事項的畫面。在 App 將該事項從今日移除，桌面應回到原來數量 N，原始事項仍可在 App 查到。
