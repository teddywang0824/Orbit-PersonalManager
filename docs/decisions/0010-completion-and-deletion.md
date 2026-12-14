# 0010 · 完成心得、今日右滑略過與永久刪除

2026-12-14，依 [Orbit 原型](../Orbit%20原型.html) 補齊與原生 App 的差異。對應 INT-03、INT-07、DAY-04，SPEC §8 刪除策略。

## 今日右滑略過

原型以向右滑表示「今天先不做」，原生版改為相同方向，向左滑不再觸發。確認對話框加入「臨時有事」「有點累」「改天再說」三個快速原因，原因仍為選填，可再自行修改。略過的資料行為沒有改變。

## 完成時的成果或心得

標記完成時開啟面板，可選填成果或心得，不填也能完成。Room v6 → v7 在 intentions 新增：

- `outcome TEXT NOT NULL DEFAULT ''`：完成時寫入。重新開啟會保留，再次完成時預填。
- `completed_at INTEGER`（可空）：完成時寫入裝置時間，重新開啟會清除。從完成轉為封存時保留。v7 以前已完成的事項維持空值，不猜測完成時間。

完成只能經由 `IntentionRepository.complete()`，一般的 `changeStatus` 會拒絕轉為 COMPLETED，以免略過完成時間。已完成或已封存事項的詳情頁會顯示「最終成果」。

## 永久刪除

封存仍是預設的移除方式。永久刪除放在「更多」最下方，並另開確認面板：

- 顯示活動筆數與已知時長合計。若有時長未知的紀錄，另外列出筆數，不把它算成 0。
- 有活動時讓使用者二選一，預設為「刪除事項，保留活動紀錄」：活動的 intention_id 設為 NULL，以原有標題快照成為一般活動，仍計入 Activity 與 Insights。另一個選項是「連同活動紀錄一起刪除」。
- 明確說明今日清單、策略、提醒、推薦與略過紀錄會一併刪除，且無法復原，並提供「改為封存」。
- 事項正在計時時停用刪除按鈕，並說明原因。

`IntentionDeletionDao.deletePermanently` 在同一個交易中依子表優先的順序刪除。daily_decisions 先於它所參照的 daily_snapshots，接著是 today_memberships、daily_policy_versions、intention_policies、三張提醒表和 recommendation_feedback。之後移除其他事項 related_ids 中的這個 ID，最後刪除事項本身。外鍵維持 RESTRICT，不改為 CASCADE，因此遺漏任何子表都會讓交易失敗，而不會留下孤兒資料。交易開始時若 active_timer 仍屬於這個事項，就拒絕刪除，避免計時結束時寫入不存在的事項。

交易提交後，App 會取消這個事項仍顯示的通知，並刷新 Widget 與提醒排程。

另外考慮過軟刪除（deleted_at）。不採用的原因是，使用者選擇永久刪除時期待資料真的消失，而「可以恢復的移除」已經由封存提供。

## 驗證限制

專案沒有 Robolectric 或 instrumented test，加入它需要下載依賴。因此刪除流程的單元測試以記錄呼叫順序的 fake DAO 驗證順序、計時阻擋與關聯清理。實際 SQL 與外鍵行為在模擬器上以 sqlite 讀回驗證，見 [testing.md](../testing.md)。
