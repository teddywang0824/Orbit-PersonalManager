# M0.4 桌面今日清單

## 顯示資料

事項保存在 Room 的 `intentions`。另以 `today_memberships` 記錄哪一天明確加入了哪個事項，日期與事項 ID 組成主鍵。從今日移除時只刪除當日關聯。App 與 Widget 共用相同日期與查詢規則；舊版升級不會自動把既有事項加進今天。

## 平台與點擊

本次採用 Android 內建 RemoteViews 與 AppWidgetProvider。固定的標題、三列事項及空狀態能直接使用平台元件，也免去為這個切片加入 Glance 依賴。標題開啟今日清單，每個事項列的 PendingIntent 以 ID 區分目的地，同名事項也可分別開啟。

## 更新

當日關聯寫入後，才重新從 Room 查詢並發布桌面畫面。Widget 加入、App 返回前景、日期或時區變動等情境會觸發重算；跨日排程受 Android 背景執行限制。活動進度、週期事項、略過決策與 Widget 直接寫入操作留待各自的里程碑。
