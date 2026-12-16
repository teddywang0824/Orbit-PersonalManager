# 0014 期限、最後修改與推薦曝光：資料庫 v8

日期：2026-12-16
狀態：已採納（2026-12-16）。這一片只加欄位和資料表；介面、提醒、推薦扣分和排序在之後的切片完成，並補在本文件。

## 背景

1.0.0 之後還沒完成的四項功能都需要新的資料：

- 事項的期限：`RecommendationInput.deadline` 已經存在，但沒有地方保存期限，所以從來沒有傳值。
- 期限提醒：要記住「提前幾天」。
- 推薦曝光：推薦卡片真的出現在畫面上時要記一筆，之後才能降低「一直出現卻沒有互動」的事項。
- 事項依重要程度排序時，用「最後修改」當次要依據，詳情也要顯示「最後修改 …」。

把四項的欄位一次加好，只遷移一次，備份格式也只變一次。

## 決定

| 位置 | 欄位或資料表 | 說明 |
|---|---|---|
| `intentions` | `deadline_date TEXT NULL` | 本地日期 `YYYY-MM-DD`，可以清除。只是使用者自己給的時間點，不是義務；介面不會出現「逾期」「失敗」等字。 |
| `intentions` | `updated_at INTEGER NULL` | 使用者最後修改事項的時間（epoch 毫秒）。舊資料保持 NULL，**不用 `created_at` 回填**，因為那會把「從沒改過」說成「建立當天改過」。介面在沒有值時不顯示。 |
| `intention_policies` | `deadline_reminder_days INTEGER NULL` | 期限前幾天提醒；0 是當天。NULL 表示關閉，也是預設值。 |
| 新表 `recommendation_exposures` | `intention_id`、`local_date`、`shown_at` | 主鍵 `(intention_id, local_date)`，所以每個事項每天最多一筆；外鍵指向 `intentions`，刪除時 RESTRICT，另有 `local_date` 索引。被看見不等於使用者做了決定。 |

- 遷移 `7 → 8` 只有 `ALTER TABLE … ADD COLUMN` 和 `CREATE TABLE`，既有資料一個值都不變。SQL 放在 `SchemaV8`，Room 的 `Migration` 和 JVM 測試執行的是同一份。
- 永久刪除事項與「清除全部資料」會先刪掉曝光紀錄，避免外鍵擋住刪除。
- 備份格式仍是 version 1，資料表清單多了 `recommendation_exposures`。v7 的備份在 v8 可以恢復：缺少的欄位是 NULL，缺少的資料表是空的。

## 測試方式

`Migration7To8Test` 用 Room 匯出的 `7.json` 建出 v7 資料庫，放入合成資料，執行遷移後檢查：

- 每個舊值不變（包括未知時長的 NULL、一般活動沒有事項），新欄位是 NULL，`updated_at` 沒有被回填。
- 結果的每張表、欄位型別、NOT NULL 與索引和 Room 產生的 `8.json` 一致。
- 同一事項同一天的第二筆曝光被拒絕，不存在的事項也被拒絕，有曝光的事項不能直接刪除。

為了在 JVM 執行真正的 SQLite，加入測試相依 `org.xerial:sqlite-jdbc:3.41.2.2`。只用於測試，不進 APK；Room 編譯器本來就用這個版本，所以離線建置不需要另外下載。

## 沒有採用

- **把期限放在 `intention_policies`**：期限描述的是事項本身，和追蹤、提醒等策略分開，也不該跟著每日策略版本走。
- **`updated_at` 用觸發器自動更新**：狀態改變、加入今日、計時都會碰到事項列，但不都算「使用者修改事項」。哪些操作要更新時間，由切片 5 在用例裡明確決定。
- **曝光每次出現都記一筆**：只需要知道「這幾天有沒有出現」，每天一筆就夠，也讓資料量有上限。
