# Android 測試紀錄

## 資料庫 v8：期限、最後修改、期限提醒與推薦曝光的欄位｜2026-12-16

參見[決策 0014](decisions/0014-deadline-modified-exposure-data.md)。這一片只改資料結構，介面沒有變。

- 建置與測試：144/144 通過，Lint 0 errors、8 warnings、3 hints，和上一片相同。新增 `Migration7To8Test`（4 項）：從 Room 的 `7.json` 建出合成 v7 資料庫，遷移後舊值全部不變、新欄位是 NULL、`updated_at` 沒有回填，結構和 `8.json` 一致，曝光每天一筆並受外鍵保護。`BackupFormatTest` 加 2 項：v7 備份能在 v8 讀取、曝光必須屬於備份裡的事項。`IntentionDeletionTest` 更新：永久刪除與清除全部會刪曝光。新增測試相依 `sqlite-jdbc`（只用於測試，已在離線快取）。
- 模擬器（Android 15）：在 v7 的測試資料上覆蓋安裝。升級前後比對所有事項、策略、活動、今日決定的原欄位和各表筆數，完全相同；`user_version` 8、`integrity_check` ok、`foreign_key_check` 無問題，新欄位全是 NULL、曝光表是空的。App 開啟正常，沒有當機。
- 沒有驗證：從 v6 以前連續升級到 v8（各段遷移沒有改動）、實機升級。

## 本地備份、恢復與系統備份規則｜2026-12-16

參見[決策 0013](decisions/0013-backup-restore.md)，DAT-02、T31、NFR-06。

- 建置與測試：138/138 通過，Lint 0 errors、8 warnings、3 hints（原本 Android 12+ 備份規則的警告已消失）。新增 `BackupJsonTest`（跳脫字元與數值往返、格式錯誤、重複鍵、過深巢狀）與 `BackupFormatTest`（往返保留未知時長與設定；較舊資料庫版本可讀、較新版本與格式拒絕；毀損或陌生檔案、未知資料表／欄位拒絕；事項重複、相關事項不存在、子表指向不存在事項、決定沒有快照、時長為負都拒絕；不認得的設定略過、型別錯誤拒絕）。全部是合成資料。
- 模擬器（Android 15）：
  - 建立備份：系統選擇器預設檔名 `orbit-backup-20261216-0229.json`，存到下載，顯示「備份已存好。」。拉回檔案檢查：11 張資料表（13 個事項、6 筆活動），未知時長是 `null`，外觀設定在內。
  - 毀損檔：顯示「這個檔案不能用來恢復，目前的資料沒有變動。」和原因，資料庫沒有變。
  - 修改過的備份（事項 1 改名、少一筆活動）：確認框寫「內含 13 個事項、5 筆活動紀錄」「目前的 13 個事項和 6 筆活動紀錄會被取代」。恢復後資料庫改名、活動 5 筆，`foreign_key_check` 沒有問題，事項清單立即顯示新名稱，`files/backups` 多一份恢復前副本。
  - 計時中：確認框顯示計時警告，按「恢復」沒有作用，資料不變。捨棄測試計時後，用原始備份恢復，資料回到 6 筆活動，留下兩份恢復前副本。測試用的檔案已刪除。
- 沒有驗證：真正換機的裝置轉移、Android 11 以下、恢復提醒後的實際通知時間、TalkBack、大字型。實機（Redmi Note 9 Pro）只適合測試建立備份；在實機上恢復會取代使用者的真實資料，要使用者同意後再做。

## 第一版收尾：主頁翻頁、設定資料管理、補登與計時表單｜2026-12-16

參見[決策 0012](decisions/0012-ui-redesign.md)「主頁翻頁、設定與資料管理、補登與計時表單」。

- 建置與測試：129/129 通過，Lint 0 errors、9 warnings、3 hints，和上一片相同。新增 `TimingDerivationTest`（起訖推時長含跨午夜、時長推結束或開始、保留秒數、不覆寫已填欄位、空白不猜、標籤改名不重複），以及 `IntentionDeletionTest` 的清除（只清活動、全部、計時中拒絕）與標籤改名／刪除。
- 模擬器（Android 15，360dp 寬）：四個主頁左右翻頁，導覽列都跟著換，點導覽列也會翻頁。設定頁五個區塊、主題卡、備份與自動化選單、小工具預覽、標籤頁都截圖看過，深色也看過。清除流程只開到輸入確認，按取消。補登：選事項後名稱欄位消失；時鐘選 16:49 加 25 分，結束自動填 17:14；日曆打開後取消。開始計時：選事項後可直接開始，按取消沒有建立計時。每一步都查過資料庫：活動筆數不變、沒有計時中。
- 測試中發現：在今日列上往右滑會叫出「今天先不做？」，已取消，資料庫沒有新的略過決定。一次點擊落在補登的「儲存」，因名稱空白被拒，沒有寫入。
- 沒有在模擬器驗證：實際清除資料、實際新增／改名／刪除標籤、日曆在繁中系統語言下的標題、TalkBack、大字型。備份與自動化只有介面。
- 實機：Redmi Note 9 Pro（Android 12、MIUI 14）待測。

## 介面重新設計：事項詳情翻頁、區塊與空狀態｜2026-12-16

參見[決策 0012](decisions/0012-ui-redesign.md)「事項詳情改成翻頁和區塊」。

- 建置與測試：121/121 通過，Lint 0 errors、9 warnings、3 hints，和上一片相同。沒有新增單元測試：這片只改版面。
- 模擬器（Android 15，360dp 寬）：OrbitM1Case 在概覽區往左滑兩次，依序到紀錄、策略，分頁底線跟著移動。區塊在淺色和深色都分得清楚；今日列的底色和區塊一致。沒有紀錄的事項「test」，紀錄分頁顯示空軌道圖案和說明。深色看過後改回淺色。測試只有捲動、滑動和切換分頁，沒有改資料。
- 測試中發現：在 App 還沒開好時點擊會落空。查過資料庫，那一輪的滑動沒有寫入任何略過決定。
- 沒有在模擬器驗證：活動頁和事項清單的空狀態、已完成或封存事項只有兩頁的情形、TalkBack、大字型。

## 介面重新設計：事項詳情分頁與捲動標題｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「事項詳情分成三個分頁」。

- 建置與測試：121/121 通過，Lint 0 errors、9 warnings、3 hints，和上一片相同。APK 11,500,086 bytes（debug，增量建置）。沒有新增單元測試：這片只改版面，資料和用例沒有變。
- 模擬器（Android 15，360dp 寬）：打開 OrbitM1Case，三個分頁「概覽」「紀錄 5」「策略」。往下捲時名稱淡入頂列、分頁固定在頂列下方；固定狀態下切到紀錄和策略都維持固定；捲回頁首後頂列名稱收起。深色也截圖看過，之後改回淺色。只有切換分頁和捲動，沒有改任何資料。
- 沒有在模擬器驗證：已完成或封存事項只有兩個分頁的情形、在紀錄分頁行內編輯時切換分頁、TalkBack 朗讀分頁、大字型、程序被終止後還原分頁。

## 介面重新設計：今日頁對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「今日頁對齊原型」，以及 REC-01、REC-02、REC-06、SPEC §5.5。

- 建置與測試：121/121 通過（新增 `TimerRingTest.durationLabelShowsWholeMinutesRoundedDown`：11 秒寫 0、119 秒寫 1、1,799 秒寫 29、1,800 秒寫 30，累計 150 秒寫 2 分）。Lint 0 errors、9 warnings、3 hints，和上一片相同。APK 11,471,246 bytes（debug，增量建置的 dex，之前也出現過）。
- 模擬器（Android 15，360dp 寬）：標題「週二」；OrbitM1Case 從「0.2 / 30 分」變成「0 / 30 分」，進度條仍在。推薦列三行，理由寫「尚無紀錄，建立於 3 天前」；檢視圖示打開選單，目前的排序和「不限時間」打勾。深色也截圖看過，之後改回淺色。管理策略頁的「明天生效」在分隔線上方，按取消離開，沒有存。
- 測試時誤點了一次推薦列（測試事項 id 3），App 依設計寫了一筆 `REVIEWED` 推薦回饋；沒有刪除，因為那是正常的使用紀錄。
- 沒有在模擬器驗證：「你標示為重要」那一行（模擬器上沒有設重要度的推薦事項）、切換成最久未活動或「我有 N 分鐘」後的小字、TalkBack 朗讀檢視圖示、大字型。

## 介面重新設計：新增面板對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「新增面板對齊原型」，以及 INT-01、ACT-04、SPEC §5.5。

- 建置與測試：120/120 通過，Lint 0 errors、9 warnings、3 hints（和上一片相同；移除了沒再用到的 `capture_shortcut_hint`）。APK 10,614,725 bytes（debug）。沒有新增單元測試：存檔仍走 `saveTitle(oneOff)`，這片只改文字和勾選的外觀。
- 模擬器（Android 15，360dp 寬）：按「＋」打開面板：開始計時、補登活動兩個外框按鈕，分隔線，「記下想法」、新的說明、「名稱」輸入框、一次性事項勾選列，「記下」在名稱空白時停用。點勾選列會打勾。深色也截圖看過，之後已改回淺色。兩次都按返回關掉面板，沒有存任何事項。
- 順帶發現：今日的 OrbitM1Case 寫「0.2 / 30 分」，小數分鐘留到今日頁那一片處理，已記在 design-review。
- 沒有在模擬器驗證：勾選一次性後實際存檔、TalkBack 朗讀勾選列、大字型。

## 介面重新設計：事項、活動、回顧頁對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「事項、活動、回顧頁對齊原型」，以及 INT-02、ACT-04、ACT-05、ANA-01、SPEC §5.5。

- 建置與測試：120/120 通過，Lint 0 errors、9 warnings、3 hints（和上一片相同；移除了沒再用到的 `intentions_list_swipe_hint`、`intentions_list_tag`、`activity_this_week`、`latest_note` 字串和 `TagFilter`、`ActivitySummary`）。APK 10,611,769 bytes（debug），回到上上片的大小，上一片的 11.5 MB 確實是增量建置的 dex 分檔差異。沒有新增單元測試：篩選、排序、分組和活動篩選都沿用原本的函式與測試，這片只改畫面。
- 模擬器（Android 15，360dp 寬）：
  - 事項：「進行中 14 · 暫停 0」，右上搜尋和檢視選項兩個圖示，下面一行「依最近活動的遠近分組」。檢視選項面板裡多了「全部／進行中／暫停」分段和「所有標籤／#Study」晶片。選 #Study 後說明變「依最近活動的遠近分組 · 只看#Study」，出現「重設」，檢視選項圖示多一個小點；按重設恢復。
  - 模擬器原本是緊湊密度。暫時切到清單看次要文字只剩一行：「最近活動 今天 · 已加入今日 · 0.2 / …」，之後已切回緊湊。
  - 活動：右上補登圖示；「12 月 14 日 – 20 日（本週）」，下一週箭頭停用；14、15 日下面有點，15 日有淺底；軌跡在週列下方；「12 月 15 日 週二（今天）」右側「已記錄 30 分鐘」。
  - 回顧（週）：「12 月 14 日 – 20 日」置中、下面「本週」，箭頭在兩側；七列「一 12/14」到「日 12/20」和時間軸在一個畫面內。第一次截圖時標籤寬度不夠換行，改成 bodySmall 單行後重看。
  - 深色：三個頁面都截圖看過，之後已改回淺色。這次沒有新增或修改任何資料。
- 沒有在模擬器驗證：活動頁點週標題打開的日曆、跨月的週標題（「11 月 30 日 – 12 月 6 日」）、未知時長的「· N 筆未知」、回顧的日、月、年與全部、TalkBack、大字型下週列的標籤寬度。

## 介面重新設計：事項詳情與計時對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「事項詳情與計時對齊原型」，以及 INT-04、ACT-01、ACT-02、ACT-04、DAY-04、REM-04、SPEC §5.5。

- 建置與測試：120/120 通過，Lint 0 errors、9 warnings、3 hints（和上一片相同；移除了沒再用到的 `recent_activity_at`、`remove_hint`、`last_activity` 字串和 `SmallButton`）。APK 11,484,547 bytes（debug），比上一片多約 0.9 MB，都在 debug 的 dex 檔，是增量建置的分檔差異，沒有查到新的相依；release 大小沒有量。沒有新增單元測試：這片只改畫面，計時、存檔和捨棄仍走原本的用例。
- 模擬器（Android 15，360dp 寬）：
  - OrbitM1Case 詳情：上方只有返回和 ⋯；「每天自動加入今日 · 建立於 12 月 13 日」；「投入時間 0 / 30 分」加進度條；開始計時和補登活動等寬；上次活動區塊「今天 · 不到 1 分鐘」；最近八週後面四行策略連結：每天 30 分、每天自動加入今日、7 天沒有活動時、不推薦。
  - ⋯ 選單有管理策略、計時與倒數設定、編輯、暫停、標記完成、封存、刪除；這個事項依排程加入，所以沒有加入或移除今日。
  - 從詳情開始計時：左上「計時中」，名稱下「正向計時」，232dp 環內「期望 0 / 30 分」，環下一行提示，暫停附圖示，「停止並儲存」，「捨棄這次計時」置中。
  - 切到深色後重開 App，計時仍在，今日頁有計時列；從計時列打開，暫停後左上變「已暫停」、按鈕變「繼續」。按捨棄並確認：active_timer 為 0 筆，這個事項的活動仍是 4 筆，沒有建立紀錄。之後已改回淺色。
  - 深色的詳情頁也截圖看過。
- 沒有在模擬器驗證：倒數模式與超時的「+」、沒有期望量的事項、一般活動的副標、沒有紀錄的事項的空狀態、TalkBack、大字型下計時畫面的捲動、點策略連結後打開的頁面（點擊會打開管理策略頁，這片沒有點）。

## 介面重新設計：管理策略頁對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「管理策略頁對齊原型」，以及 INT-03、INT-06、REM-01、REM-02、REC-03、REC-04。

- 建置與測試：120/120 通過，Lint 0 errors、9 warnings、3 hints（比上一片少 1 個 warning、2 個 hints：移除了含破折號的字串，日期與天數改用 `mutableIntStateOf`）。APK 10,602,005 bytes（debug）。沒有新增單元測試：存檔仍走既有的 `savePolicy()` 與驗證，這片只改畫面；摘要文字是 Composable，目前沒有 UI 測試。
- 模擬器（Android 15，360dp 寬）：
  - 打開 OrbitM1Case 的管理策略：時長、每天、期望量 30，摘要「每天 30 分」；今日清單「每天」；追蹤與清單標示「明天生效」，提醒與推薦標示「立即生效」。
  - 在草稿裡打開固定時間：出現 19:00 的時間欄、七個日期鈕、三個提醒條件；摘要即時變成「每天 19:00；7 天沒有活動時」。打開推薦後出現重要程度分段。
  - 期間改成每週：摘要變「每週 30 分」，頁尾出現「追蹤與今日清單的變更」和兩個選項。
  - 按「取消」離開；資料庫 intention_policies 仍是 DAILY、沒有固定時間、閒置 7 天、不推薦，版本表仍只有一筆，確認沒有存檔。
  - 深色：上半頁和捲動後的段落截圖看過，藥丸和分段都清楚；之後已改回淺色。
  - 第一次截深色時 App 啟動較慢，兩次點擊落在今日頁的空白處，沒有改到資料（今日清單仍是同樣三項）。
- 沒有在模擬器驗證：時間選擇器選完後的值（系統對話框）、存檔後的畫面、TalkBack 朗讀分段與藥丸、大字型下四個期間選項的寬度。

## 介面重新設計：共用元件對齊原型｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)「共用元件對齊原型」與 [design-review](design-review.md)「與原型的差異對照」，SPEC §5.5。

- 建置與測試：120/120 通過，Lint 0 errors、10 warnings、5 hints（與上一片相同）。APK 10,551,653 bytes（debug）。沒有新增單元測試：這片只改外觀和時長的顯示精度，時長格式化是 Composable，目前沒有 UI 測試。
- 模擬器（Android 15，360dp 寬，合成資料加上模擬器上原有的資料）：
  - 今日：設定鈕和開始鍵都沒有底色，開始鍵是 teal 三角形。
  - 事項、活動：篩選晶片變成細框；活動頁的搜尋是放大鏡加底線；「新增活動」「開始計時」是全圓按鈕，次要的那個是細框。
  - 活動頁本週「已記錄 30 分鐘」，之前寫「30 分鐘 6 秒」。
  - 新增面板：「開始計時」「補登活動」改成細框；輸入框的標籤在框上方。
  - 設定、事項詳情、管理策略：返回圖示和標題在同一行；詳情頁的「管理策略」「更多」是 teal 文字。
  - 深色：事項、活動兩頁截圖看過，細框和選中的晶片都看得清楚。深色是改 App 設定切的，之後已改回淺色。
  - 這次只開頁面和面板，沒有新增、修改或刪除資料。
- 沒有在模擬器驗證：TalkBack 朗讀輸入框標籤、大字型下晶片換行。

## 介面重新設計：管理策略頁、每週選日、今天就套用｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 19～21 項，以及 INT-06、DAY-01、資料模型 B。

- 建置與測試：120/120 通過，Lint 0 errors、10 warnings、5 hints（與上一片相同）。APK 11,371,520 bytes（debug）。
- 新增測試：
  - `PolicyTest.applyingTodayReplacesAChangeWaitingForTomorrow`：今天就套用時，寫入今天生效的版本，並取代先前「從明天開始」留下的明天版本；昨天以前的版本不動。
  - `TodayRepositoryTest.applyingTodayRevisesTargetButKeepsDecisionAndAddsOnlyWhenScheduledToday`：今天的列換成新的追蹤設定，但保留略過與原因。還沒在清單上時，只有新排程包含今天才加入。新排程不含今天時，手動加入的列留著，也不會被標成依排程。
  - `TodayRepositoryTest.weeklyExpectationShowsTheWeekSoFarWithoutADailyShare`：每週 300 分、週三看到「本週 60 / 300 分」，不換算每天的量，也沒有因此算成已達成。
- 沒有資料庫遷移：每週選日（`schedule_mode = WEEKLY`、`schedule_weekdays`）和版本表 `daily_policy_versions` 在之前的切片已經存在。這片只多了一個 DAO 刪除查詢和快照的 upsert。
- 模擬器（Android 15，合成資料）：
  - 管理策略改成全螢幕頁，標題下寫事項名稱。四段各自在右側標示「明天生效」或「立即生效」。淺色、深色都截圖看過；深色是改 App 設定切的，之後已改回淺色。
  - 每週選日用七個圓形日期鈕（一～日）。一天都沒選時，存檔鈕停用並顯示「請至少選擇一天」。
  - 追蹤或排程和今天使用的設定不同時，頁尾出現「從明天開始」（預設）和「今天就套用」，並各自說明影響。選今天就套用時，兩段的標示改成「今天生效」。
  - 「test」改成每週二並選今天就套用：今日清單立刻多了「test」，詳情頁寫「每週二」「今日 · 依排程」。資料庫中 daily_snapshots 多一列（scheduled = 1），版本表多一筆 2026-12-15 生效的版本（WEEKLY、星期遮罩 2）。
  - 再改一次（加上週三）後按系統返回鍵：頁面關閉，沒有存檔。
  - 測試結束時 activity_sessions 仍是 6 筆，active_timer 0 筆。
- 測試過程的副作用：App 還在啟動畫面時，我送出的點擊落在別的位置，替合成事項「OrbitM3Skip」按了今天的「加入今日」。手動加入不會延續到明天（DAY-06），沒有改到活動紀錄，所以沒有手動刪除資料庫。之後每次點擊前都先截圖確認畫面。
- 沒有在模擬器驗證：「從明天開始」存檔後隔天的畫面（用單元測試涵蓋）、TalkBack 朗讀日期鈕、大字型下七個日期鈕的寬度。

## 介面重新設計：Widget｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 18 項，以及 WID-01～04、T24～T26。

- 建置與測試：117/117 通過。Lint 0 errors、10 warnings、5 hints；比之前少 3 個 warning（移除了兩個不再使用的字串，Widget 的 URI 改用 `Uri.Builder`）。
- 新增與調整的測試（`WidgetActionTest`）：
  - `startIsRefusedForAnotherDayOrAnItemNoLongerOpen`：昨天畫的 Widget 即使事項今天仍待進行也拒絕；今天已不在待進行清單的事項也拒絕。
  - `durationUsesMinutePrecision`：「已記錄」使用分鐘精度。
  - `sizeReservesMoreLinkOnlyWhenNecessary`：每列改為 52dp、預留「更新於」一行之後，重新計算可容納的列數。
- APK：11,530,844 → 10,914,519 bytes（debug 版本；debug 版的大小每次建置會有起伏，這次變小不代表功能減少）。
- 模擬器（Android 15，桌面上原本就有一個 Widget）：
  - 標題改成「今日 · 12/15 週二」，用襯線字；下面寫「待進行 1」。今天有已知時長時會寫「待進行 N · 已記錄 X」，今天沒有紀錄，這次沒有看到。
  - 每列是名稱和次要文字（「0 / 30 分 · 2 天前」），右邊是圓形開始鍵與「略過」。最下面是「更新於 10:44」。
  - 色票改成 App 的暖色：淺色與深色都截圖看過（用 `cmd uimode night yes` 切換，之後已改回 no）。
  - 按開始鍵：App 打開並直接進入 OrbitM1Case 的計時畫面，active_timer 寫入 intention_id 9。冷啟動時計時畫面約幾秒後出現。之後已捨棄。
  - 用 `am start` 送出昨天日期（2026-12-14）的開始動作：顯示「小工具上的日期已經過了，已重新整理，沒有變更任何事項。」，沒有開始計時。
  - 送出今天日期、但不在清單上的事項 ID：顯示「這個事項今天已不在待進行清單，沒有開始計時。」，沒有開始計時。
  - 測試結束時 active_timer 0 筆、activity_sessions 仍是 6 筆。
- 沒有在模擬器驗證：
  - 「略過」：沿用原本的流程沒有改，按下會改到今天的資料，所以沒有按。
  - 「已記錄 X」的顯示、多於可顯示列數時的「另有 N 項」，以及調整 Widget 大小。
  - TalkBack 朗讀開始鍵。
- 實機未驗證，使用者決定第一版完成後再測。

## 介面重新設計第 5 片：計時畫面｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 13 項。

- 建置與測試：115/115 通過。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 新增測試（`TimerRingTest`）：
  - `durationExpectationCountsKnownTimeInThePeriodAndIgnoresUnknown`：每天 30 分的期望，今天已記 10 分加上計時 5 分，外圈填一半；超過期望時停在滿圈；時長未知與前一天的紀錄不計入。
  - `countdownUsesThisSessionAndNoExpectationMeansNoProgress`：倒數用本次時長；沒有期望量時不畫進度。
  - `frequencyExpectationKeepsItsCurrentFraction`：次數期望在計時中不會變動，顯示目前的比例。
- APK：11,314,386 → 11,530,844 bytes（debug 版本）。
- 模擬器（Android 15，先 `compile -m speed`）：
  - 從今日頁 OrbitM1Case（每天 30 分）的開始鍵開始計時：
    - 全螢幕計時畫面，事項名稱用襯線字。
    - 外圈從頂端開始填，下方寫「期望 0 / 30 分」；約一分鐘後變成「期望 1 / 30 分」。
  - 展開動畫：把模擬器的動畫倍率暫時調成 10 倍，在按下計時列約 1.2 秒時截圖，可以看到以按下位置為圓心的圓正在擴大。之後已用 `settings delete` 還原，原本就是未設定。
  - 從 ＋ 面板開始計時：面板是另一個視窗，抓不到按下的位置，所以改成淡入。
  - 倒數 1 分鐘：16 秒時外圈約四分之一，下方寫「本次 01:00」「已計時 00:16」。
  - 計時中強制關閉 App 再打開，從計時列進入，計時仍在，外圈接著前進（深色截圖）。
  - 測試用的三次計時都用「捨棄計時」清掉。資料庫 active_timer 為 0 筆、activity_sessions 仍是 6 筆，沒有新增紀錄。外觀已改回淺色。
  - 有一次在設定畫面按返回鍵，鍵盤沒有開著，於是計時畫面直接關閉。返回鍵關閉計時畫面是預期行為。
  - 計時列原本貼齊螢幕左右與狀態列，這一片加上了頁面邊距。這個問題從接手時就存在。
- 沒有在模擬器驗證：
  - 「停止並記錄」之後收起的動畫（儲存流程本身沒有改）。
  - 數量期望的外圈。
  - 畫面旋轉時的展開狀態，以及 TalkBack 朗讀外圈的描述。
- 實機未驗證，使用者決定第一版完成後再測。

## 介面重新設計第 4 片：活動頁軌跡與回顧｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 11、12 項。

- 建置與測試：112/112 通過。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 新增測試：`TodayActivityTest.hourOfDaySplitsIntervalsAndSkipsRecordsWithoutTime`。
  - 跨整點的紀錄會拆到兩個小時。
  - 只有日期和時長未知的紀錄不計入。
  - 期間以外的紀錄不計入。
  - 「每天開始於」04:00 時，小時的編號跟著位移。
- APK：10,786,226 → 11,314,386 bytes（debug 版本）。
- 模擬器（Android 15，冷開機後重新安裝，先 `compile -m speed`）：
  - **活動頁**
    - 週列下方多了所選那天的軌跡。12/13 有兩個點：08:17 一帶和 15:15。今天的軌跡只有現在時刻的直線。
    - 紀錄改成無卡片的列：時間、名稱、時長。點一筆會在原地展開卡片，顯示完整備註；按「編輯」仍打開原本的編輯面板。
  - **回顧週檢視**
    - 標題「12/14 至 12/20」用襯線字，下面寫「本週」；按上一段後變成「12/7 至 12/13」「上週」。
    - 摘要是一句話：「記下了 36 分，分在 1 天。」
    - 七條日軌道；12/13 右側顯示 36 分，沒有紀錄的日子只有基線。
    - 點 12/13 那一條會列出當天 5 筆紀錄。只有日期的兩筆沒有時刻，排在最後。
    - 第一版只列出軌道上的區段，漏了只有日期的紀錄，看截圖時發現，已修正。
  - **一天中的時段**
    - 8 點那格最高並標出「最多在 8 點到 9 點之間」，15 點有一格較矮。
    - 有說明「只計入有起訖時間的紀錄」，因為 25 分鐘那筆只有日期。
  - 深色截圖後已改回「淺色」。深色下較矮的時段長條太淡，已把透明度從 35% 提高到 50%。
- 沒有在模擬器驗證：
  - 月、年、全部檢視的時段長條，以及長條從零長高的動畫（截圖只看得到結果）。
  - 標題切換時的滑入動畫。
  - TalkBack 朗讀。
- 實機未驗證，使用者決定第一版完成後再測。

## 介面重新設計第 3 片：事項頁、最近八週與時間樹｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 8、9、10 項。

- 建置與測試：111/111 通過。Lint 0 errors、13 warnings、5 hints，與之前相同（不再使用的 `WeekEffort`、`SessionHistory` 與它們的字串已刪除）。
- 新增測試（`IntentionDistanceTest`）：
  - `distanceUsesThreeAndThirtyDaysAndPausedIsSeparate`：3 天、30 天的界線；沒有活動算「比較遠」，不是逾期；暫停另成一組。
  - `groupsRunNearToFarWithRecentFirstAndUnstartedLast`：組的順序與組內順序。
  - `recentDotsKeepUnknownDurationsAndDropOlderActivity`：56 天以外不畫；同一天合成一個點；只有未知時長的那天是空心點。
- APK：10,745,206 → 10,786,226 bytes（debug 版本）。
- 模擬器（Android 15，先 `compile -m speed`）：
  - 事項頁預設依遠近分組：「這幾天 3」「比較遠 10」，組名前的同心圓亮起對應的圈。放大鏡點開後搜尋欄展開並取得焦點，再點一次收起並清空。
  - 事項詳情：上次活動改成上下兩條線框出的區塊；「最近八週」一條線、週刻度，12/13 有一個實心點。
  - 時間樹：月份標題「2026 年 12 月」、一條直線串起三筆、最新在上；只有日期的紀錄排在當天最後。點一筆原地展開卡片、圓點放大；按「編輯」換成表單。
  - 在測試事項 OrbitM1Case 的一筆紀錄上：備註輸入 `s3check` 後儲存，資料庫的 note 變成 `s3check`，提示列出現「已更新活動紀錄 · 復原」。再改成 `s3checkX` 後立刻按「復原」，資料庫回到 `s3check`。最後用表單把備註清空並儲存，資料庫查得 `''`，已還原。
  - 第一次按「復原」太晚，提示列已消失，點到了下方的關聯事項並打開它的詳情，沒有改到任何資料。
  - 有一次在表單裡按返回鍵，離開了詳情頁（鍵盤沒有開著），未儲存的草稿依設計捨棄，資料庫沒有變動。
  - 表單欄位標籤原本「日期（YYYY-MM-DD）」「時長（分鐘或分:秒，選填）」在窄欄位裡折成兩行，已改成「日期」「時長（分）」並加上範例 placeholder。
  - 深色截圖後已改回「淺色」。深色下未亮的同心圓幾乎看不見，已改用次要文字色 35% 透明度。
- 沒有在模擬器驗證：刪除紀錄（有確認對話框，沿用原本的刪除）、改時長時移除起訖時間、畫面旋轉或程序被終止後展開狀態是否保留、事項頁的「重設」與名稱排序。
- 實機未驗證，使用者決定第一版完成後再測。

## 介面重新設計第 2 片：今日頁與導覽列｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md) 第 6、7、14、15 項。

- 建置與測試：108/108 通過。Lint 0 errors、13 warnings、5 hints，與之前相同（改版後沒用到的 `today_prompt`、`quick_record_for` 已刪除）。
- 新增測試：
  - `oneOffCompletedTodayStaysOnTodayAsDoneButNotOpen`：今天完成的一次性事項留在今日、不算待進行、不提醒；昨天完成或封存的不留。
  - `summaryCountsKnownTimeAndUnknownRecordsSeparately`：已知時長加總、未知時長只計筆數（不算 0 分）、只有日期的紀錄不放上軌跡、跨午夜的紀錄只取今天的部分。
  - `trackFollowsTheConfiguredDayStart`：每天開始於 04:00 時，軌跡從 04:00 到隔天 04:00。
  - `shortLabelKeepsEveryFact`：短版次要文字只去掉「最近活動」字樣，事實不變。
- APK：10,395,522 → 10,745,206 bytes（debug 版本，沒有縮減；增量建置的 dex 大小在兩次建置間差了約 130 KB，這個數字只供參考，不代表 release 大小）。
- 模擬器（Android 15，先 `compile -m speed`）：
  - 今日頁首：星期二、12 月 15 日，句子「今天還沒有紀錄。想做的時候，按開始就好。」，軌跡 0:00～24 與現在的直線。
  - 點軌跡打開活動頁的今天，導覽指示線滑到「活動」。
  - 推薦的 ⋯ 有加入今日、補登活動、暫不推薦與管理策略。把測試事項「test」加入今日後，用 ⋯ 選「今天到此為止」：列移到「今日已達成與略過 1 項」，群組自動展開，標題劃掉；按「恢復」回到清單。
  - 深色截圖後已改回「淺色」。
- 沒有在模擬器驗證：一次性事項的勾選動畫與取消勾選（模擬器上今日沒有一次性事項），只有資料層測試；窄螢幕的短版次要文字；系統開啟減少動態的情況。
- 實機未驗證，使用者決定第一版完成後再測。

## 介面重新設計第 1 片：設計基礎｜2026-12-15

參見[決策 0012](decisions/0012-ui-redesign.md)。

- 建置與測試：104/104 通過（只改介面）。Lint 0 errors、13 warnings、5 hints，與之前相同。新元件的 `UseOfNonLambdaOffsetOverload` 已改用 lambda 版本。
- APK：10,391,742 → 10,395,522 bytes（+3.7 KB）。沒有打包字型。
- 模擬器（Android 15 冷開機）：
  - 系統字型含 `NotoSerifCJK-Regular.ttc`，`fonts.xml` 的中文 fallback 有它。今日、事項、活動、回顧、設定的標題都是中文襯線字。
  - 外觀、密度、回顧時段改成底線分頁。深色模式截圖後已改回「淺色」。
- 一開始發現今日「今日清單」標題下方有一大段空白：右側的數量文字被擠成零寬、一字一行，把高度撐開。已改用 `SectionHeader` 的 `note`。
- 效能：冷開機後兩次切換分頁出現 ANR，主執行緒停在今日頁第一次 composition（`DailyRow`），不是死結。以 `cmd package compile -m speed` 預先編譯後比較：
  - 本片：約 3.5 秒、跳過約 100～200 幀。
  - 改回預設字型：約 5.1 秒。
  - 本片之前的版本（a3c41dc，在暫時 worktree 建置，量完已移除）：3.3～6.2 秒、跳過約 200 幀。
  - 結論：本片沒有變慢，是 debug 版本在冷開機的模擬器上本來就慢。啟動與首頁的 composition 效能可以另外改善（例如 baseline profile、release 版本測試），不屬於這一片。
- 實機未驗證，使用者決定第一版完成後再測。

## Insights 時段切換｜2026-12-15

參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)。

- 建置與測試：104/104 通過，新增 `calendarWindowsStartOnMondayAndTheFirstOfMonthOrYear`、`spanBucketsUseDaysForAWeekAndMonthsForAYear`（週一起算、3/31 往前一個月得到 2 月、年分 12 個月長條、未知時長不算成 0 分鐘）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器（當天 2026-12-14 週一）：
  - 週顯示「2026/12/14 至 12/20（本週）」，7 條每日長條，下一段停用。
  - 上一段為 12/7 至 12/13（1 小時 1 分鐘 24 秒、6 筆），再按下一段回到本週。
  - 日顯示「2026/12/14（今天）」，不顯示長條；上一段為 12/13。
  - 月顯示「2026 年 12 月（本月）」；年顯示「2026 年（今年）」與 12 條月長條。
- 年長條原本標成「10月」時會折成兩行，已改為只標數字。
- 自動化腳本在 App 還沒啟動完成時點擊，按鍵落到模擬器桌面的搜尋框，沒有輸入任何內容，按返回與 Home 離開。深色截圖後已改回「淺色」。
- 實機未驗證，手機仍未連線。

## Intentions 列動作與檢視選項｜2026-12-15

參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)。

- 建置與測試指令同上：102/102 通過（只改介面，沒有新增單元測試）；Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器：進行中的事項每列有播放鍵與「⋯」。點 OrbitM3Case 的播放鍵後立即開始正向計時（計時列顯示 00:03）。因為是測試資料，強制停止後刪除 `active_timer` 那一列，沒有產生活動紀錄。
- 「⋯」選單：已在今日清單的事項只有「補登活動」。「加入今日」只在未加入時出現。
- 「檢視選項」改為底部面板，內容是密度、排序、篩選。切到「緊湊」後，同一屏從 3 列變 5 列。`orbit_settings.xml` 記為 `intentions_compact=true`，重新開啟後保留；驗證完已改回「清單」。
- 深色模式截圖後已改回「淺色」。實機未驗證，手機仍未連線。

## 設定分組與提醒子頁面｜2026-12-15

參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)與[設計檢查](design-review.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，102/102 通過（只改介面）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器：設定頁依序為管理（意圖提醒、已結束的事項）、外觀、時間、資料、桌面小工具，第一屏就能看到管理與外觀。
- 意圖提醒子頁面包含通知權限、安靜時段、每日上限、閒置間隔、儲存與測試一次性通知。返回鍵依序回到設定、今日。
- 摘要會更新：把每日上限改為 3 並儲存，回到設定顯示「未設安靜時段 · 每日最多 3 則」；改回 0 後顯示「每日不限則數」。`reminder_settings.xml` 因此建立，內容與預設值相同。
- 「已結束的事項」入口仍能進入原本的頁面。深色模式截圖後已改回「淺色」。
- 自動化腳本一次在鍵盤狀態判斷錯誤，按鍵送到了模擬器的 Google 日曆；當時只停在歡迎畫面，按 Home 離開，沒有在日曆中做任何設定。
- 實機未驗證，手機仍未連線。

## 「＋」面板的計時與補登捷徑｜2026-12-15

對應 ACT-04、INT-01，參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，102/102 通過（這片只改介面，沒有新增單元測試）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器：在今日頁按「＋」，面板最上方出現「開始計時」與「補登活動」，下方仍是「記下想法」，標題欄位自動聚焦。
- 「開始計時」關閉面板並打開一般活動計時：活動名稱、正向計時、倒數計時。只檢查開啟，按取消離開，`active_timer` 仍為 0 筆。
- 「補登活動」打開「新增活動」，沒有事項、日期為今天。按返回離開，沒有儲存。
- 在 Intentions 分頁按「＋」也出現相同面板。深色模式截圖後已改回「淺色」。
- 實機未驗證，手機仍未連線。

## 每天開始於｜2026-12-15

對應 SPEC §529（擴充）、DAY-06、ACT-04，參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，102/102 通過。新增 `DayBoundaryTest` 6 項：凌晨歸屬、今日與下次換日、跨午夜計時的切分、改設定不移動已存活動、補登凌晨時間、日界前的提醒時間。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器（GMT）：在設定選 04:00，`orbit_settings.xml` 存為 240。以 root 關閉自動時間、把時鐘調到 12/15 01:30，今日頁與 Widget 都顯示 12/14 週一。
- 前景換日：App 保持在前景，時鐘調到 12/15 03:59:40 時顯示 12/14，04:00:12 自動換成 12/15 週二，不需要切換畫面。
- 驗證後已改回：日界 00:00、外觀「淺色」、自動時間開啟、adb 回到非 root。時鐘調到 12/15 期間，App 為 12/15 建立了 1 筆每日快照，這和真正到 12/15 時會建立的內容相同，保留未刪。
- 實機未驗證：手機在這次測試前已中斷 USB 連線，新版尚未安裝到手機。

## 今日清單顯示距上次活動｜2026-12-14

對應 REC-01、SPEC §2、DAY-03，參見[決策 0011](decisions/0011-timelog-inspired-interactions.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，96/96 通過（新增距上次活動標籤 1 項；`TodayRepositoryTest` 中兩個隔天情境的預期標籤改為附上「最近活動 昨天」）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器今日清單：OrbitM26Book 顯示「最近活動 昨天」，Orbit-M03 顯示「尚無活動紀錄」。桌面 Widget 同步顯示相同標籤。
- 已更新安裝到實機 Redmi Note 9 Pro（Android 12、MIUI 14）。實機上沒有事項，標籤未在實機上檢查，也沒有替使用者建立測試資料。

## 已結束事項移到設定｜2026-12-14

對應 INT-03、SPEC §15、§17.2，參見[決策 0010](decisions/0010-completion-and-deletion.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，95/95 通過。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器資料庫有 12 個進行中、2 個已完成、1 個封存。Intentions 顯示「向右滑可管理 · 12 項」，篩選只剩「全部／進行中／暫停」，畫面上找不到已結束的事項。
- 設定的「資料」段落出現「已結束的事項 · 已完成與封存 · 3 項」。點開後列出 OS HW3、OrbitOneOffMilk（已完成，完成於 12/14）與 test（封存），並有「清除一次性事項（2）」。
- 從已結束頁點開 OrbitOneOffMilk 進入詳情頁，按系統返回鍵依序回到已結束頁、設定、今日。第一版詳情頁會關閉設定，返回時直接跳回今日，已修正。
- 驗證過程中 adb 連線中斷重連，有一次點擊誤觸開始了測試事項 OrbitQA 的計時。這是模擬器上的測試資料，已直接清除該計時，沒有產生活動紀錄。
- 深色模式截圖後已把外觀改回「淺色」。沒有在裝置上執行清理刪除。

## Intentions 已結束區與一次性事項清理｜2026-12-14

對應 INT-03、INT-07、SPEC §15、§17.2。參見[決策 0010](decisions/0010-completion-and-deletion.md)與[設計檢查](design-review.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，95/95 通過（新增已結束排序、清理候選共 2 項）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 模擬器上預設篩選為「目前」，15 個事項中顯示 13 項，兩個已完成的事項沒有出現在主清單，各列也不再顯示「進行中」。
- 清單底部顯示「已結束 · 2 項」。展開後依完成時間列出 OS HW3 與 OrbitOneOffMilk，並標示「已完成 · 完成於 12/14」。右側顯示「清除一次性事項（2）」。
- 確認對話框列出這兩個事項的名稱，按「取消」後資料不變。**沒有在裝置上執行實際刪除**：OS HW3（#17）不是測試建立的資料，可能是使用者自己的事項。整批刪除重用了 `deletePermanently`，它已在前一輪於裝置上驗證過；交易包裝與候選條件只有單元測試涵蓋。
- 為了檢查深色模式，暫時把 App 外觀從「淺色」切換為「深色」，截圖後已改回「淺色」。

## 一次性事項直接打勾｜2026-12-14

對應 INT-01、INT-03，SPEC §25 P0「一次性事項完成機制」，參見[決策 0010](decisions/0010-completion-and-deletion.md)。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest` 成功，93/93 通過（新增 CheckOffTest 2 項）。Lint 0 errors、13 warnings、5 hints，與之前相同。
- 快速新增勾選「一次性事項」，建立 #16 OrbitOneOffMilk。intention_policies 的 tracking_mode 為 COMPLETION，另有 2026-12-15 生效的每日版本。
- 第一版以當日策略版本判斷，結果新事項當天沒有勾選框，已改為依目前儲存的策略判斷。重裝後只有 #16 顯示勾選框，其他事項沒有。
- 在 Intentions 打勾後，Room 讀回 COMPLETED 並寫入 completed_at，提示列顯示「已完成「OrbitOneOffMilk」· 復原」。第一次在提示消失後才點復原，沒有作用，符合預期；第二次在提示內點擊，讀回 ACTIVE，completed_at 為 NULL。
- 加入今日後，今日清單的列首出現勾選框。打勾後，今日待進行從 3 項變為 2 項，桌面 Widget 也更新為「待進行 2 項」。
- 尚未驗證：TalkBack 朗讀、深色模式下的勾選框外觀、實體手機。

## 原型差異：右滑略過、完成心得、永久刪除｜2026-12-14

對應 DAY-04、INT-03、INT-07，SPEC §8 刪除策略。參見[決策 0010](decisions/0010-completion-and-deletion.md)。

### 建置與升級

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest --rerun` 成功。單元測試重新執行，91/91 通過，無略過。Lint 0 errors、13 warnings、5 hints，與 M4 相同。裝置上 base.apk 與本機 APK 的 SHA-256 相同：`049062e5825376ad0109c96131515fc0148d60d47423d82bed1e084f7e92ff5f`。
- 新增測試：完成心得保留與封存（2 項）、完成必須經由 `complete()`，以及刪除流程（4 項：保留活動、一併刪除、計時阻擋、找不到事項）。
- Room v6 → v7 在裝置上執行。升級前後 12 張表的筆數與內容雜湊相同，intentions 以 v6 欄位比對。user_version 7、integrity_check ok、foreign_key_check 無結果。13 筆既有事項的 outcome 為空字串、completed_at 為 NULL。

### 模擬器操作（New_Device_API_35，GMT）

| 情境 | 實際觀察 |
|---|---|
| 右滑略過 | 向左滑沒有反應。向右滑開啟「今天先不做？」，點「有點累」會填入原因，確認後快照為 SKIPPED，原因為「有點累」。標題列顯示「向右滑可略過 · N 項」。 |
| 完成心得 | 第一次測試時按返回鍵收起鍵盤，同時關閉了面板，事項維持 ACTIVE，沒有寫入。之後輸入心得並按「標記完成」：COMPLETED，寫入 outcome 與 completed_at。詳情顯示「最終成果 · 完成於 2026 年 12 月 14 日」與心得，2 筆活動不變。 |
| 重新開啟 | 狀態變回 ACTIVE，completed_at 清為 NULL，心得保留。再次開啟完成面板時心得已預填。 |
| 刪除並保留活動 | 合成事項 #14 有 2 筆活動（25 分與時長未知），另有今日關聯、略過決策、策略、提醒啟用和推薦回饋，且 #11 關聯到它。面板顯示「2 筆活動紀錄，共 25 分鐘」。刪除後事項與 9 類子表資料都歸零。2 筆活動的 intention_id 變為 NULL，並以「一般活動」出現在 Activity，時長未知的那筆仍顯示未知。#11 的 related_ids 變回 []。 |
| 計時中刪除 | #15 計時中。第一版的提示只顯示在今日頁，詳情頁看起來沒有反應，因此改為在刪除面板內顯示「正在計時，請先停止計時再刪除」並停用按鈕。重裝後計時仍在，複驗通過，資料未變。 |
| 一併刪除 | 捨棄計時後選「連同活動紀錄一起刪除」。#15 與其活動、今日關聯、快照、提醒及回饋全部移除。 |
| 資料完整性 | 與刪除前的基準比對，只有 activity_sessions 多出 2 筆保留的一般活動，其餘各表雜湊相同。integrity_check ok，foreign_key_check 無結果。 |

### 發現的問題

1. 計時中刪除被拒時，提示只出現在今日頁（已在同輪修正）。
2. 刪除摘要原本只顯示已知時長合計，會掩蓋時長未知的紀錄。已改為加上「另有 N 筆時長未知」，這個文字只有單元建置驗證，尚未在裝置上看到。
3. 自建測試資料時誤把 `segments` 寫成 `[]`，造成 App 在解析時閃退。正常操作不會產生這種資料，但目前讀取端遇到格式錯誤的資料不會容錯。

### 待驗

- 刪除事項時，該事項的提醒通知正好顯示在通知欄的情境。
- 實體手機的手勢與 Widget 刷新。

## M4 本機推薦與 Insights｜2026-12-14

對應 REC-01～06、DAY-07、ANA-01～04、ACT-05，涵蓋 T10、T11、T12、T24、T28 的推薦與統計子情境、T29 離線冷啟動、T30 升級。參見[決策 0009](decisions/0009-local-recommendations.md)。本輪由 Claude 接手後首次驗收，程式碼未修改，僅驗證既有實作。

### 建置與升級

- `.\gradlew.bat --offline --max-workers=2 assembleDebug lintDebug testDebugUnitTest --rerun` 成功。單元測試重新執行，84/84 通過，無略過，含推薦 8 項、Insights 6 項。Lint 0 errors、13 warnings、5 hints。
- New_Device_API_35，裝置時區 GMT。原安裝為 M3 版（Room v5）。以 `install -r` 升級，安裝的 base.apk 與本機 APK SHA-256 相同：`20556cb7b5f145e854b178f30b5138d10572dc36d367b3172c51ff7b00e021bd`。
- v5 → v6 在裝置上執行。升級前後逐表依 rowid 比對 11 張既有表的筆數與內容雜湊，全部相同。intention_policies 排除新增欄後比對。user_version 6、integrity_check ok、foreign_key_check 無結果。既有 3 筆策略的 recommendation_importance 為 NULL（中性）。

### 推薦操作

升級時有 13 筆事項，今日成員為 ID 9～13（含略過的 9、已結束的 12 與 13）。推薦候選為 ID 1～8。

| 情境 | 實際觀察 |
|---|---|
| 排除與排序 | ID 9～13 均未出現。首頁五項依序為 ID 1～5：同為 2 天且重要程度中性，依 ID 排序。均顯示「2 天前記下 · 尚無活動紀錄」，未宣稱遺忘。超過五項時出現「查看全部推薦（6）」。 |
| 取消補登 | 開啟補登並選 25 分後取消，活動與回饋筆數不變。 |
| T11 從推薦補登 | ID 1 補登 25 分並寫入筆記。Room 讀回 1500 秒、MANUAL，回饋 LOGGED_ACTIVITY。ID 1 沒有今日關聯或快照，改顯示「今天已有活動紀錄」並排到最後。 |
| 今天暫不推薦 | ID 2 消失。策略寫入 snoozed_through 2026-12-14，暫緩包含今天，回饋 SNOOZED。 |
| 加入今日 | ID 3 進入今日清單，2 項變 3 項，新增 12-14 關聯，回饋 ADDED_TO_TODAY。 |
| 重要程度 | 從推薦選單的管理策略將 ID 8 設為「較高」。Room 存 5，智慧排序升為第一，理由附「你設為較重要」。 |
| 最久未活動 | 順序為 4、5、6、7、8、1，不受重要程度影響。 |
| 時間篩選 | 選 15 分鐘時，ID 1（中位數 25 分）被排除，不再出現查看全部。其他事項保留並標示「時長未知」。選 30 分鐘時 ID 1 回到清單，顯示「通常約 25 分」。 |
| T12 停用推薦 | 關閉 ID 7「允許推薦這個意圖」。Room 存 0，該項立即從推薦移除，ID 8 的重要程度不受影響。 |
| 檢視 | 點 ID 8 標題開啟詳情，回饋 REVIEWED，理由代碼 NO_ACTIVITY_RECORD、PRIORITY。 |
| 從推薦直接開始 | ID 6 啟動計時，回饋 STARTED_ACTIVITY。停止並記錄後產生一筆 29 秒 STOPWATCH，使用計時器 ID，active_timer 清空，ID 6 未加入今日。 |
| T24 Widget | 桌面顯示待進行 3 項，即原本兩項加上明確加入的 ID 3，其他推薦事項未出現。 |

### Insights 與離線

- 7 天區間為 1 小時 1 分 59 秒、8 筆活動。12/13 為 36 分 24 秒，12/14 為 25 分 35 秒，與 Room 加總一致。選取 12/14 後，投入分布列出三項及各自最近活動日期。觀察文字為「這段期間有 1 天留有活動紀錄」。
- 12/14 每日清單紀錄分別顯示「當日無活動紀錄」、「主動略過 · 當日無活動紀錄 · 0 / 30 分」、「已結束 · 已記錄活動」，三種狀態可區分（ANA-03）。
- 從 Activity 新增無關聯的 OrbitM4Unknown，時長留空。Room 存 NULL。Insights 變為 9 筆活動、1 筆時長未知，已知總時長維持 1 小時 1 分 59 秒（ACT-05、ANA-01）。
- 關閉 Wi-Fi 與行動數據，確認 Active default network 為 none。強制停止後 pidof 為空，`am start -W` 回報 COLD、Status ok、TotalTime 6833 ms。推薦保留 ID 8 的較重要排序，Insights 讀回相同數字。已恢復 Wi-Fi 與行動數據為 1/1。
- 結束時 integrity_check ok，無外鍵錯誤。共 13 筆事項、9 筆活動、7 筆今日關聯、9 筆快照（多出的 1 筆來自明確加入的 ID 3）、10 筆決策、5 筆推薦回饋（五種動作各 1 筆）。合成資料留在模擬器供查核。

### 修正與複驗（同日）

- 長條圖：`insightBuckets` 最多產生 7 組，改為所有長條平分卡片寬度，移除最小 48dp 寬度與水平捲動。這台模擬器 1080 px、密度 3，即 360dp 寬，長條區約 288dp，原本 7 × 48dp 放不下。複驗 7 天、30 天、全部三種區間，所有長條都在卡片內（x 108～972），7 天可同時看到 12/8 到 12/14 的完整標籤。[修正後](../app/build/reports/m4/fix-insights-7.png)
- 今日文字：自由紀錄型改為「今天尚無活動」，有活動則為「今天已記錄活動」。其他地方的「尚無活動紀錄」仍代表從未有活動，未變更。新增單元測試 `freeTrackingLabelSpeaksOnlyAboutTheDay`，涵蓋只有前一天活動的情況。App 今日清單與桌面 Widget 均顯示新文字。[修正後](../app/build/reports/m4/fix-today.png)
- 建置 85/85 測試通過，Lint 0 errors、13 warnings、5 hints，與修正前相同。安裝 APK SHA-256 `77f415e8a7474649512abd23ff93be0837175452714406cf1db897b29325ff6e`，以 `install -r` 保留資料。

### 發現的問題

以下 1、2 已於同日修正，見上節。

1. **Insights 長條圖預設看不到今天**　7 天的長條最小寬度合計超過卡片寬度，可以水平捲動，但預設停在最舊的一天。12/13 的標籤被截斷，今天的長條需要左滑才看得到，無障礙節點也只列到 12/13。資料本身正確。
2. **今日清單的「尚無活動紀錄」語意不清**　自由紀錄型事項當天沒有活動時顯示「尚無活動紀錄」（`DailyProgress.kt:119`）。OrbitM26Book 在 12/13 已有兩筆活動，今日仍顯示這句，容易誤解為從未進行。建議改為「今天尚無活動」或顯示上次活動。
3. **推薦與「最近記下」重複**　Today 下方的「最近記下」與推薦清單列出同樣的未加入事項（如 Orbit11New），密度偏高。屬設計取捨，留待原型對齊時決定。

### 待驗

實體手機、推薦期限權重（目前無期限欄位）、7 天暫緩跨日後重新出現、Launcher 自然跨午夜。截圖位於 app/build/reports/m4，clean 後需重新擷取：[今日推薦](../app/build/reports/m4/today.png) · [今日活動](../app/build/reports/m4/today-activity.png) · [Insights 初始](../app/build/reports/m4/insights-initial.png) · [Insights 捲動後](../app/build/reports/m4/insights-scrolled.png)

## M3 本機事項提醒與 Widget｜2026-12-13～14

對應 REM-01～07、REM-08 部分建議、WID-01～04。參見 [決策 0008](decisions/0008-intention-reminders.md)。本輪以同一版 Debug APK 整合驗收，實體手機仍待驗。

- `.\gradlew.bat --offline --max-workers=2 assembleDebug testDebugUnitTest lintDebug` 成功。69/69 通過，含 6 項提醒規則、4 項設定與 2 項 Widget 測試。Lint 0 errors、13 warnings、6 hints。新增警告為 URI 的 KTX 寫法建議。
- T19～T23、T26 部分條件以合成資料驗證，包括 25/60 與達標、無活動、閒置、安靜時段與冷卻、午夜及 DST、過期 Widget 操作。主機 SQLite 用 v5 唯一索引，兩個連線同步嘗試寫入同一提醒，10 輪均僅一筆成功。這項檢查不涵蓋 Android 在張貼與資料庫提交之間中斷。
- New_Device_API_35，以下時間為裝置 GMT。以 `install -r` 保留升級，已安裝 APK SHA-256 為 `db48ced18bd7d65ec50bf18e2f93dc246c632b79216b70768d28a11790bf4b81`。升級時 Android 記錄一次 INITIALIZATION FAILURE（start timeout），重開後可操作。Room v4 → v5，原有八表逐表讀取並合併雜湊一致，含 11 筆事項、5 筆活動，完整性 ok、無外鍵錯誤。
- 12/13 拒絕通知時可見權限與系統設定入口，從快速輸入建立 OrbitM3Case，讀回新 ID，無今日關聯或快照。管理策略設 15:55 固定提醒，Room 讀回 955。暫時授權並回前景後可見 REMINDER_ALARM，回桌面仍只列原本兩項。
- 15:56:05.209 接受張貼，晚約 65 秒。通知欄出現延後與略過兩個動作。點通知本體開啟同一 ID 的詳情，從詳情延後 15 分鐘，讀回 snoozed_until。停止今天提醒後該欄清空，出現恢復入口。恢復後手動加入今日，Widget 2 → 3 項。按該列略過，Widget 回到 2 項，Room 留下一筆 OPEN → SKIPPED，詳情顯示已略過和停止提醒。停用測試規則、還原權限後，重開仍僅一筆 SENT。
- 12/14 補驗 T20。確認 APK 雜湊相同、輸入服務就緒後，另建 OrbitM3Skip，加入今日並設定 02:26。02:23:59 可見對應鬧鐘、OPEN 及零投遞。02:24 在 Launcher 略過後變為 SKIPPED，下一次喚醒改到隔日 00:00。02:26:06 與回前景重算後的 02:26:13 均為零投遞，Android 無該標籤的通知。詳情顯示 02:24 略過。最後還原 POST_NOTIFICATION 至 ignore、停用合成規則，該事項啟用紀錄 0，完整性與外鍵檢查通過。兩筆合成事項和決策留在模擬器供查核。
- 未驗證項目包括強制重播舊廣播、直接點通知的兩個動作、等待延後再次送達、實際改時區和重啟、省電模式、實體手機及 Launcher 自然跨午夜。12/14 回前景顯示正確日期僅證明當下讀取結果。M0 實機與 Launcher 跨午夜維持待驗。M4 推薦尚未啟用，未驗證推薦與今日混合的情境。

## M2.6 找回進度與快速開始｜2026-12-13

對應 [產品願景](PRODUCT_VISION.md) 情境 A～E，覆蓋 INT-01/02/04/06、DAY-03/04、ACT-01/03/04/05/06 與 NFR-01/02/07 的相關子情境。使用原有四分頁和 Room v4。本次做的是主動瀏覽與排序，情境 D 的自動帶回、情境 E 的真實趨勢留在 M4。

### 建置和裝置

- PowerShell 執行 `.\gradlew.bat --offline --max-workers=2 assembleDebug testDebugUnitTest lintDebug`。第一輪 56 項測試通過。最後一輪 5 分 18 秒，57 項全部通過，無略過，Lint 0 errors、11 warnings、4 hints。新增測試含最近與最久未活動排序、篩選組合、未載入與無紀錄區分、舊活動補登、同名 ID 隔離、頁數回退、週次數、跨午夜及未知時長。
- `adb devices -l`、`emu avd name`、前景與輸入服務確認為 New_Device_API_35。兩輪均 `install -r`，比對本機 APK 與安裝的 base.apk 雜湊。最後一版 SHA-256 為 `5a0831ee4509f8d8b42c2b9cc0f7f908d4d450763d8ecb504be4d1f5f540b9a6`。第一輪啟動命令曾逾時，待實際出現 App 的操作節點才執行驗證，Launcher 的 Orbit Widget 不作為前景就緒判據。
- 升級前 10 筆事項、3 筆活動。依 rowid 排序比對八張業務表的內容，升級、取消補登、切排序與篩選、檢視詳情後均相同。測試使用合成資料，沒有直接修改資料庫。

### 使用者操作與資料

| 情境 | 驗證結果 |
|---|---|
| 今日概覽 | 原測試資料有 2 筆今日事項、3 筆活動，同屏可見 11 分 9 秒及逐筆時長。點記錄圖示 → 15 分 → 展開及收起其他欄位，時長仍為 15。取消後資料不變。「⋯」可開啟今天先不做、結束今日與計時設定。 |
| A、B 快速記下和直接開始 | 「＋」輸入 OrbitM26Book 並送出，只建事項。從詳情點一次「開始計時」，收起後再按開始，ID 不變。停止產生一筆 15 秒正向計時。未新增今日關聯或每日快照。 |
| 快速補登 | 同一事項點「補登活動」、選 25 分鐘、輸入 OrbitPage84 並儲存。Room 讀回 1500 秒和筆記。已知時長合計 25 分 15 秒，仍未加入今日。 |
| D 找回筆記 | 首輪發現同日先計時再補登無起訖的筆記時，筆記只在歷史出現。改為分別計算最近活動與最近一筆有文字的紀錄，保留筆記日期。 |
| 最後一版複驗 | 升級前後均為 11 筆事項與 5 筆活動。Intentions 和詳情顯示 OrbitPage84 與最近活動，詳情列出筆記日期。選最近活動時 OrbitM26Book 在 OrbitM1Case 前，選最久未活動時順序對調，尚無紀錄篩出 9 筆。原有週期篩選複驗於首輪，僅顯示 1 筆。 |
| C、E 今日選擇和活動 | 七日圖當天顯示 11 分 9 秒，點前一天顯示無紀錄。左滑後取消、快選 10 分後取消，八張表與升級前一致。合成項目 OrbitM26Book 保留給使用者檢視，沒有今日關聯和快照。 |

### 啟動與待驗

最後一版在建置工具與模擬器同時運行期間發生一次 Android 啟動無回應。事件記錄為 `failed to complete startup`，ActivityTaskManager 回報首次顯示耗時約 186 秒。另有其他應用程式出現逾時，原因仍未確定。強制停止後的一次重開指令亦逾時，隨後操作畫面恢復，可完成前述操作。

建置完成後關閉模擬器 Wi-Fi 與行動數據，確認 `Active default network: none`。強制停止再啟動，`am start -W` 回報 `Status: ok`、`LaunchState: COLD`、`TotalTime: 10060` 毫秒。Today 讀回 5 筆活動，合計 36 分 24 秒。點播放鍵啟動、確認捨棄後沒有新增活動。離線開啟 OrbitM26Book 可讀回筆記與 25 分 15 秒，八張表內容一致。Wi-Fi 和行動數據均恢復到原本的開啟狀態。此次冷啟動成功，尚不能據此排除偶發啟動問題。

這輪以 API 35 深色畫面操作。數量、次數、完成模式依單元測試和程式核對，未逐一驗證其裝置畫面。未針對所有螢幕、放大字級、實體手機或大量活動做效能驗收。M0 實體手機與 Launcher 自然跨午夜仍待驗。見[進度與截圖](progress.html)及 [ADR 0007](decisions/0007-daily-activity.md)。截圖位於 app/build/reports/m26，clean 後需重新擷取。


## M2 每日清單、活動與計時｜2026-12-13

涵蓋 INT-06、DAY-01～08、ACT-01～09 與 WID-01 的今日資料整合。事項通知的實際排程與取消、推薦清單入口、完整 Insights 分屬後續里程碑。以下均使用合成資料。

### 建置與遷移

- Windows PowerShell 執行 `.\gradlew.bat --offline --max-workers=2 assembleDebug testDebugUnitTest lintDebug` 成功，耗時 10 分 14 秒。47 項單元測試全部通過，沒有略過。Lint 0 errors、12 warnings、4 hints。相較前版多出倒數通知權限的 API 提示與日期格式範例的連字號提示。第一次在整合期間啟動的建置未編入最新重疊判斷函式，測試編譯失敗。所有檔案就緒後重跑成功。
- 以記憶體 SQLite 執行 v3 → v4 的建表和策略回填 SQL。比對 Room 匯出的 v4 欄位、外鍵、索引名稱與唯一性相符，合成策略的目標仍是 60。
- `adb devices -l`、`emu avd name`、API 與輸入服務確認為 New_Device_API_35。以 `install -r` 升級保留資料。安裝指令等候 100 秒逾時，隨後比對已安裝 base.apk 和本機 APK 的 SHA-256，兩者都是 `ca0c9770d164cbeaa4d4f623d160e6cc6d912c0e19fdd144e4cacb0898403b60`。部分 UI 樹讀取曾回空，等前景與輸入服務恢復再續測。
- 直接從 debug App 沙盒讀取 orbit.db，升級前後 intentions、today_memberships、intention_policies 分別有 10、1、1 筆。三張舊表排序後的完整內容雜湊一致。user_version 從 3 變成 4，integrity_check 為 ok，foreign_key_check 沒有違規。保留 M0 實體手機與 Launcher 自然跨午夜兩項待驗。

### 同一版 APK 的模擬器驗收

| 操作 | 實際觀察 |
|---|---|
| T04、T06、T07、DAY-08 | 原有合成策略 OrbitM1Case 每日 30 分鐘。搭配另一筆既有手動加入的合成事項，反覆重開後仍只有兩筆今日快照。從 Today 新補登 10 分鐘，Room 存入 600 秒。填寫 OrbitM2Rest 後略過，Widget 待進行 2 → 1。展開歷史恢復後回到 2，Widget 顯示 10 / 30 分。資料庫保留 OPEN → SKIPPED → OPEN 兩筆決策及原活動。 |
| ACT-03/05/06 | 從 Activity 新增 OrbitM2Unknown，無關聯且時長為 NULL，畫面顯示 1 筆時長未知。編輯成 7 分鐘後為 420 秒，確認刪除後為 0 筆。Insights 仍有預覽標記。 |
| T16 | 從 Today 開始正向計時，暫停後回桌面、強制停止再開，讀回同一個暫停中的 ID。繼續後再回桌面、強制停止重開，讀回計時中。停止後原計時 ID 只有一筆 STOPWATCH，兩段有效時間合計 65 秒，排除暫停，active_timer 清空。 |
| T17 縮時操作 | 開啟 25 分鐘倒數，Room 的本次設定為 1500 秒。提前停止後存為 COUNTDOWN 4 秒。原始每日策略及目標仍是 30 分鐘。 |
| 離線重開 | 關閉 Wi-Fi 與行動數據，確認 Active default network 為 none。強制停止重開顯示 11.1 / 30 分，Room 有 3 筆活動、2 筆快照、0 筆進行中計時。恢復兩項網路設定至原值。 |
| T05、T14 的達標重算 | 再補登 20 分鐘後，今日歷史顯示已達標 31.1 / 30 分，Widget 由 2 降至 1。從今日活動刪除剛新增的 20 分鐘，Widget 恢復 2 項並顯示 11.1 / 30 分。原來三筆活動均保留。 |
| 取消、結束與恢復 | 左滑出現確認視窗，取消後決策數仍為 2。點結束今日再恢復，新增 OPEN → CLOSED → OPEN，當日共 4 筆決策。詳情可讀回略過原因及恢復時間。 |
| 一分鐘前景倒數 | 設定 60 秒，經過 63 秒後顯示「倒數已到期」，active_timer 仍有一筆，未自動新增活動。確認捨棄後 active_timer 清空，原 3 筆活動未變，舊表雜湊仍相同。 |

### 合成時間與待驗範圍

- 單元測試覆蓋 20 + 15 + 25 分達標，25 / 60 分略過與恢復，隔日重新開始、手動加入不繼承、週目標重置、絕對進度 95 頁修改與刪除回退、單位隔離、未知時長、重疊警示、60 分鐘倒數在第 15 分鐘停止、到期繼續、重啟不確定狀態、23:50 起計時 20 分鐘分成兩日各 600 秒、跨日暫停與夏令時間。T27 有版本及快照計算測試，沒有改動模擬器系統日期。
- 未做實體手機、實際鎖屏及裝置重啟、背景倒數通知實際送達、真實跨午夜與跨時區、所有裝置尺寸和字級的驗收。T13～T15 的頁數與重疊情境以單元測試為主。M3 需以正式提醒驗證抑制與恢復，M4 再驗證推薦及統計。次日生效已實作，未提供追溯套用到今日。
- 測試畫面見[進度頁](progress.html)，截圖保存在本機 app/build/reports/m2，執行 clean 會移除。驗收未直接寫入裝置資料庫，原有三張表內容保留。M2 的三筆合成活動與當日決策保留供重看。技術選擇見 [ADR 0007](decisions/0007-daily-activity.md)。

## 四分頁 UI 與預覽隔離｜2026-12-13

依 [Orbit 原型](Orbit%20原型.html) 與使用者選定的預覽方式，涵蓋 INT-01/02、DAY-01 的手動加入、WID-01/02/03 與 T01、T24、T25 的相關子情境。Room 維持 v3。Activity 與 Insights 僅驗介面及範例互動，ACT、ANA 尚未驗收。

在 Windows 執行 `.\gradlew.bat --offline assembleDebug testDebugUnitTest lintDebug` 成功。最終版建置 3 分 29 秒，24 個既有單元測試通過，無略過。Lint 0 errors、10 warnings、4 hints。兩輪皆使用 `install -r` 安裝至 New_Device_API_35，未清除資料。

| 測試 | 實際觀察 |
|---|---|
| 首輪四分頁 | 浮動導覽可到達四頁。預覽固定顯示「預覽 · 範例資料」。外觀可切深色、返回和改為自動。 |
| 首輪 Widget 與快速新增 | 桌面「＋」開啟記下想法。儲存 OrbitUXDemo，事項從 9 到 10，今日關聯仍 2。手動加入後桌面可點入同筆詳情，從今日移除後保留原事項，關聯由 3 回到 2。標題開啟今日，Intentions 右滑開啟策略。 |
| 最終版 | 加入底部淡出、調整 Widget 列高和 App 圖示，修正活動篩選後的日總量。安裝後重驗四分頁、預覽與深色設定。初次啟動曾逾時，等前景及 UI 樹就緒後繼續。 |
| 預覽隔離複驗 | 僅在兩個預覽頁切換。Insights 7 天為 7 小時 40 分、30 天為 9 小時 50 分、全部為 13 小時 5 分。Activity 範例日從全部 55 分鐘切至獨立活動 30 分鐘。每一步都比較排序後三張表查詢結果的 SHA-256，五次均相同，維持 10 筆事項、1 筆今日關聯、1 筆策略。 |

最終版第一次整體操作在切換外觀後找不到設定入口而中斷，當時前景為 Insights。原先兩筆今日關聯中，ID 7 的 2026-12-13 關聯已不在，原事項仍在。無法據此判定是哪個操作造成，未自行還原。上表預覽隔離是此後獨立重測結果。最終版尚未重跑整段 Widget 新增、右滑管理與返回自動外觀，實體機、Launcher 實際跨午夜刷新、系統深色 Widget 也待驗。

[今日](../app/build/reports/orbit-ui/today.png) · [列表](../app/build/reports/orbit-ui/list.png) · [活動](../app/build/reports/orbit-ui/activity.png) · [統計](../app/build/reports/orbit-ui/insights.png) · [深色統計](../app/build/reports/orbit-ui/insightsDark.png) · [快速新增](../app/build/reports/orbit-ui/capture.png) · [深色設定](../app/build/reports/orbit-ui/settingsDark.png) · [首輪 Widget](../app/build/reports/orbit-ui/widget.png) · [導覽決策](decisions/0006-orbit-navigation.md)

### 與原型的功能差異

- 今日的「最近記下」按新增順序取出未加入今日的進行中事項。推薦、活動進度、略過與恢復、今日歷史尚未接上。「從今日移除」只移除關聯。
- 事項支援狀態、搜尋、標籤篩選與管理策略。近期活動、閒置、重要程度及智慧排序、完成心得、永久刪除均未提供。依 SPEC 保留封存及恢復。
- 尚未提供真實的計時、補登、編輯活動、統計和略過分析。週期、正式提醒、推薦只保存設定。設定頁提供測試提醒和 Widget 使用說明，未提供原型內嵌的互動 Widget。桌面 Widget 可新增和開啟事項，尚無進度、計時、直接略過。

## M1 核心資料與策略整合驗收｜2026-12-13

對應 INT-01、INT-02、INT-03、INT-05、INT-07 的封存、DAT-01、NFR-01/02/08，以及 WID-02/03 的狀態更新。涵蓋 T01、T02、T03、T24、T25、T29、T30 的 M1 子情境。INT-06 與 T27 的生效日、歷史目標快照等到 M2 啟用每日策略再驗。

執行 `.\gradlew.bat --offline assembleDebug testDebugUnitTest lintDebug` 成功。24 項單元測試全過，含事項 Repository 12 項、列表篩選 4 項、策略 6 項、今日 2 項。Lint 0 errors、16 warnings、3 hints。警告包含未使用的舊字串、Compose 標籤清單型別、日期範例排版及既有工具與平台提示。

### 升級與離線操作

1. 主機記憶體 SQLite 從 Room v1 匯出結構建立同名合成資料，依序執行程式中的 v1→v2、v2→v3 SQL，中途加入今日關聯。資料保留，三張表的欄位、外鍵與索引均與 v3 匯出結構一致。這一步不含 Android Room 開檔。
2. New_Device_API_35 使用 `install -r` 覆蓋安裝同一份 APK。升級前確認 v2，兩筆既有合成事項 ID 7、8 都已加入 2026-12-13。離線開啟後確認 v3，兩筆 ID、標題、建立時間、狀態及兩筆關聯不變，integrity_check 回報 ok，foreign_key_check 無結果。
3. 只輸入 OrbitM1Case 建立新事項，本次 ID 9。從「所有事項」進入「更多」→「編輯資料」，儲存描述 SyntheticM1、標籤 Study、關聯 Orbit11New（本次 ID 8）。SQLite 確認指向正確 ID。
4. 設每日時長 30 分鐘，仍是手動加入、無提醒、允許推薦，未自行加入今日。手動加入後 Widget 顯示 3 項，點入新事項並暫停後降至 2 項。恢復後原當日關聯仍在，完成、重新開啟、封存均查到對應狀態。
5. 強制停止確認程序已結束，離線冷啟動 COLD、Status ok。搜尋描述並選封存可找到該項，詳情與策略讀回描述、標籤、關聯和 30 分鐘。恢復後從今日移除，保留原事項。
6. 再把加入方式改成每日、閒置提醒 7 天、關閉推薦。重開面板及 SQLite 確認 30 分鐘仍在、清單 DAILY、閒置 7、推薦 0。今日仍需手動加入。兩次自動操作未找到推薦開關，改為先切開關再輸入天數後成功。測試後 Wi-Fi 和行動數據已還原 1/1，保留合成測試事項。

操作前舊版有觸控輸入逾時對話框，選擇等待後恢復。升級後也遇到啟動逾時，確認前景、UI 樹及資料庫就緒才繼續。尚未定位逾時原因。未在裝置直接從 v1 升級，未在裝置注入寫入故障。M0 實體機、Launcher 實際跨午夜刷新仍待驗。自動執行策略、正式通知和推薦不屬本輪。

[列表](../app/build/reports/m1/list.png) · [補充資料](../app/build/reports/m1/details.png) · [策略](../app/build/reports/m1/policy.png) · [加入今日](../app/build/reports/m1/widgetActive.png) · [暫停](../app/build/reports/m1/widgetPaused.png) · [封存搜尋](../app/build/reports/m1/search.png) · [重開讀回](../app/build/reports/m1/readPolicy.png) · [策略選項](../app/build/reports/m1/options.png)

## M1.1 詳情編輯標題｜2026-12-13

涵蓋 INT-02 的同名編輯、DAT-01、NFR-01/02、WID-02/03，對應 T02、T24、T25、T29、T30 的相關子情境。Room 保持 v2，沿用 v1→v2 migration。本次為 v2 覆蓋安裝，未重跑 v1 遷移。

執行 `.\gradlew.bat --offline assembleDebug testDebugUnitTest lintDebug` 成功。10 項單元測試通過（事項 8、今日 2），Lint 0 errors、11 warnings、1 hint。新增的 4 項測試驗證修剪與同名隔離、拒絕空白、更新失敗傳遞及找不到 ID。明確指定 Kotlin 註解位置後再跑相同指令成功，APK 封裝與測試為 UP-TO-DATE。

在 New_Device_API_35 以舊版離線建立兩筆 Orbit11QA，只加入其中一筆至今日。以 `install -r` 安裝新版，確認前景與無預設網路後，從今日清單進入「更多」→「編輯標題」。以下 ID 為本次 SQLite 唯讀查詢結果，重測請使用新合成資料。

| ID | 原標題 | 儲存後 | created_at（前後相同） | 今日關聯（前後相同） |
|---|---|---|---|---|
| 7 | Orbit11QA | Orbit11QA | 1797130469085 | 無 |
| 8 | Orbit11QA | Orbit11New | 1797130477981 | 2026-12-13 一筆 |

- 兩筆均維持 ACTIVE。輸入前後帶空格的新標題，儲存後已修剪。輸入草稿後取消、系統返回均保留原資料。只輸入空格時，UI 樹的可點擊容器為停用，實際點按後面板仍開啟且資料未變。
- Pixel Launcher 顯示新標題及待進行 1 項，點擊該列開啟新標題詳情並可見「從今日移除」。強制停止並確認程序結束後離線冷啟動，今日及已儲存清單均顯示新標題，SQLite 讀回相同兩筆與關聯。已恢復 Wi-Fi／行動數據至 1/1。
- 升級初次啟動遇到 Android 程序啟動逾時，回到 Launcher。重試時曾出現 am start 等候逾時，等前景與 UI 樹實際就緒後完成驗收，最後一次冷啟動回報 COLD、Status ok。未定位初次逾時原因。
- 寫入失敗只以測試 DAO 驗證，未在裝置製造儲存故障。實體手機、Launcher 實際跨午夜刷新仍待驗。

[編輯面板](../app/build/reports/m11/edit.png) · [改名後詳情](../app/build/reports/m11/detail.png) · [桌面 Widget](../app/build/reports/m11/widget.png) · [冷啟動](../app/build/reports/m11/reopen.png)

## Today 原生介面移植

已以 `gradlew.bat --offline assembleDebug testDebugUnitTest lintDebug` 建置。6 項單元測試通過；Lint 有 0 個錯誤、19 個警告與 1 個提示。新增的 3 個警告為改版後未使用的字串。

以 `install -r` 安裝至 New_Device_API_35，保留既有資料。新版首頁可見週一至週日的日期列、金色當日標記、標題輸入及已儲存區；今日數量為 0。[原生首頁截圖](../app/build/reports/style-port/app-empty.png)

重試驗收通過。模擬器輸入服務恢復後，以 install -r 安裝新版。透過首頁輸入 OrbitQA 並以鍵盤完成鍵儲存（Room ID 6）；Pixel Launcher Widget 維持 0 項。明確加入今日後，Widget 顯示 1 項及正確標題；點事項列開啟詳情，點標題返回今日畫面。於 App 移除後，Widget 回到 0 項，SQLite 仍保留 ID 6，今日關聯為 0。此前一次輸入操作未觸發儲存，已直接核對成功寫入的資料列再繼續測試。[新版今日畫面](../app/build/reports/style-port/app-one.png) · [新版桌面 Widget](../app/build/reports/style-port/widget-one.png)

## M1 前的 Today 首頁設計確認

[離線互動原型](today-prototype.html) · [實測畫面](today-prototype-preview.png)。使用 Edge 操作輸入框、儲存與加入／移除按鈕，結果如下。

| 操作 | 已儲存事項 | 今日清單／Widget 預覽 |
|---|---|---|
| 開啟原型，嘗試全空白標題 | 無資料，儲存按鈕停用 | 0／0 |
| 輸入「想學 Docker」並儲存 | 找得到該標題與「加入今日」按鈕 | 0／0 |
| 明確加入今日，再儲存「想讀書」 | 保留兩筆 | 1／1，兩處都只顯示「想學 Docker」 |
| 從今日移除「想學 Docker」 | 仍保留兩筆 | 0／0 |

390 px 寬度下，各狀態皆無水平溢出。此測試驗證瀏覽器原型的互動行為；使用者是否能自在找到下一步，留待本人試用確認。Android 原生實作的既有驗收見 M0.4。

## M0.4 基本桌面 Widget

2026-12-12 在 New_Device_API_35 的 Pixel Launcher 透過小工具選擇器放置「今日清單」。以 install -r 升級後保留舊資料，離線操作正常。執行 gradlew.bat --offline assembleDebug testDebugUnitTest lintDebug 成功，6 個單元測試通過，Lint 0 個錯誤、16 個警告、1 個提示。

| 操作 | 結果 |
|---|---|
| 首次放置；再只儲存 Orbit-M04-Excluded-1238 | 日期 2026-12-12，待進行 0 項，顯示「今天沒有待進行事項」。新事項未出現在 Widget。 |
| App 明確加入資料 ID 3 和 1 | 桌面顯示 2 項，名稱與 Room 相符；未加入的 ID 4 仍被排除。 |
| 點選桌面標題與兩個事項列 | 標題開啟今日清單；兩列分別開啟 Orbit-M03-20261212T0422Z 和 Orbit-M02-20261212T1119 的詳情。 |
| App 依序移除 ID 1、3 | 桌面先只剩 ID 3，再回到空清單。SQLite 確認 intentions 的 ID 1–4 均保留，today_memberships 為 0 筆。已還原 Wi-Fi／行動數據為 1/1。 |

[空清單](../app/build/reports/widget-launcher/03-widget-empty.png) · [兩個今日事項](../app/build/reports/widget-launcher/08-widget-two.png) · [點擊開啟詳情](../app/build/reports/widget-launcher/09-detail-second.png) · [移除後空清單](../app/build/reports/widget-launcher/11-widget-empty-again.png) · [設計決策](decisions/0004-basic-widget.md)

涵蓋 WID-01–03 及 T24、T25 的基本顯示、手動變更、點擊子情境。跨日日期計算有單元測試，Launcher 實際跨午夜更新、實體裝置與後續時長進度、推薦去重、略過及補登仍待驗證。

## M0.3 一次性本機提醒

2026-12-12，New_Device_API_35（emulator-5554）。以 `gradlew.bat --offline assembleDebug lintDebug testDebugUnitTest` 建置成功。4 項既有 Room repository 測試通過；Lint 0 errors、12 個既有 warnings。提醒的允許／拒絕路徑另以 Android 系統實際操作驗收。

| 條件 | 操作與觀察 |
|---|---|
| 離線、允許通知 | 飛航 1、Wi-Fi 0、行動數據 0、無預設網路。從 App 點「開啟通知權限」並在系統提示中允許，當時沒有測試排程或通知。點「排程一次測試提醒」後回到桌面，系統約 11.3 秒後出現一筆「本機測試提醒」（ID 1，頻道 test_reminders）。 |
| 拒絕與再試 | 重設測試權限後，在系統提示兩次選擇拒絕。App 顯示權限說明，設定入口可開啟 Android 通知設定。查得待送測試提醒及目前張貼的 App 通知皆為 0。 |
| 拒絕後仍可操作事項 | 透過 UI 離線儲存 Orbit-M03-20261212T0422Z；Room ID 3，created_at 1797049510965，ACTIVE。強制停止且 pidof 為空，從桌面冷啟動後，UI 與 SQLite 均讀回相同資料。M0.2 的 ID 1 仍在。 |

已還原網路設定（飛航 0、Wi-Fi／行動數據 1/1）並確認預設網路重新連線；通知權限還原為尚未授權。模擬器啟動畫面曾延遲，已等畫面就緒後核對。涵蓋 REM-06、NFR-03 與 T22 的通知部分；實體手機、休眠下的延遲、各廠牌省電行為均待實測。

[裝置紀錄](../app/build/reports/m03-device.txt) · [允許提示](../app/build/reports/m03-permission.png) · [通知欄](../app/build/reports/m03-notification.png) · [拒絕後畫面](../app/build/reports/m03-denied.png) · [離線讀回](../app/build/reports/m03-room-reopen.png)

## M0.2 標題輸入、儲存與讀回

需求範圍為 INT-01、DAT-01 的離線新增和保存，以及 T01、T29 對應情境。資料庫使用 [Room v1 schema](../app/schemas/com.orbit.personalmanager.data.IntentionDatabase/1.json)；設計理由見 [M0.2 儲存決策](decisions/0002-room-capture.md)。

四個 repository 單元測試使用合成資料與測試用 DAO，覆蓋去除首尾空白、拒絕全空白、同名事項獨立，以及寫入失敗向上傳遞。真實 Room 檔案的資料保存以模擬器跨程序測試驗證。

2026-12-12 驗收：`assembleDebug` 成功；`:app:testDebugUnitTest :app:lintDebug` 建置成功。單元測試報告 4 項通過，Lint 0 errors、12 warnings。重跑使用 Gradle 的既有測試結果。

1. 以 ADB 安裝至 New_Device_API_35（emulator-5554）。Wi-Fi 與行動數據由 1/1 改為 0/0，確認沒有預設網路。
2. 在畫面輸入並儲存合成標題 `Orbit-M02-20261212T1119`。以 run-as 和 sqlite3 唯讀查詢 orbit.db，取得 ID 1，符合標題的資料共 1 筆。
3. 強制停止後 pidof 回傳空值（exit 1）。從桌面圖示重開，待清單完成載入後，UI 顯示同一標題；資料庫再次查得相同 ID 與筆數。首次擷取 UI 過早未取得畫面樹，已重跑完整冷啟動驗收。
4. 已還原網路 1/1。[重開後截圖](../app/build/reports/m02-screen.png)。

## M0.1

## 建置與封裝

Windows、JBR 21.0.5，在根目錄執行：

```powershell
.\gradlew.bat --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

- 結果為 BUILD SUCCESSFUL。首次執行耗時 12 分 16 秒，包含依賴取得與建置。
- Debug APK 為 8,726,100 bytes，SHA-256 為 `5215C789A38002FDC39F210546F3588B90C16C25E0BF51DBB85C36C3036E19CE`。
- 封裝內容驗證：applicationId 為 `com.orbit.personalmanager`，啟動入口為 `.MainActivity`，minSdk 26、targetSdk 36，沒有 INTERNET 權限。
- 單元測試任務為 NO-SOURCE。目前唯一的使用流程以裝置測試驗證。
- Lint 有 0 個錯誤及 8 個警告。其中 6 項為新版工具或套件提示，另有 1 項應用圖示、1 項 Android 12+ 備份規則提示。此版使用系統預設圖示；Manifest 設定 allowBackup=false。引入實際個人資料時應複查備份與裝置轉移行為。

## API 35 離線冷啟動

- ADB 辨識 `emulator-5554`，AVD 名稱 `New_Device_API_35`、API 35，安裝指令 `adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk` 回報 Success。
- 關閉 Wi-Fi 與行動數據後讀回 wifi_on=0、mobile_data=0、Active default network: none。強制停止 com.orbit.personalmanager 後以 pidof 確認沒有程序。
- 從 Pixel Launcher 應用程式清單點選「個人管理」，前景視窗為 com.orbit.personalmanager.MainActivity。截圖顯示「個人管理」及「M0.1 離線啟動測試」。結果通過。[本機驗收截圖](../app/build/reports/m01-screen.png) 位於建置產物目錄，可在重新驗收時擷取。
- 還原 Wi-Fi 與行動數據，讀回值均為 1。測試準備期間模擬器的 input 系統服務曾暫時無法使用，恢復後完成上述測試。

## 驗收範圍

本切片覆蓋 NFR-01 的離線啟動前置條件。T29 的資料保存與業務功能，以及 M0 的通知、Widget、實體裝置驗收仍待後續切片。Android Studio IDE 同步、實體裝置效能與其他 Android 版本尚未測試。

