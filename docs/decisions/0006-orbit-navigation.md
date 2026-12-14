# 四分頁導覽與預覽資料

## 決定

依 [Orbit 原型](../Orbit%20原型.html) 將四個入口放在浮動導覽列。今日與 Intentions 讀取既有 Room v3 資料。為了讓尚未實作的活動與統計頁可以試用，使用者選擇明確標示的互動預覽。Activity 與 Insights 共用 PreviewScreens.kt 的固定合成資料，不接收 DAO、ViewModel 或任何寫入回呼。範例日期固定為 2026-12-12，跨日不會混入真實今日清單。

全域「＋」與桌面 Widget 的新增入口使用同一個 Compose 面板，從預覽頁開啟時會明示資料寫入 Intentions。只有按下「記下」才寫入 Room。Widget 使用獨立 OPEN_CAPTURE action，標題與事項列維持各自的點擊目的地。

## 範圍

今日先提供手動清單和最近記下的未加入事項。尚未接上推薦、進度與略過決策，因此保留「從今日移除」語意。當 M2、M4 可提供真實資料時，須將範例來源與預覽標示一起替換，並重新驗證未知時長、日期和統計一致性。

App 外觀選擇保存在本機 SharedPreferences，只有外觀偏好，不複製業務資料。Widget 使用 Android 的日夜資源。無新依賴、資料表或權限。
