# 備份、恢復與自動化

> 狀態：**本地備份與恢復已實作**（設定 → 資料 → 本地備份與恢復，見 [決策 0013](decisions/0013-backup-restore.md)）。
> 自動化（第 2、3 節）仍然只有介面，選項標示「規劃中」，格式是提案。對應 SPEC DAT-02、T31、NFR-06、NFR-08、§9「備份與匯出格式」。

## 原則

- 全部離線可用，預設關閉；沒有帳號、沒有 App 自己的伺服器，不會自動上傳。
- 備份檔或傳送目的地只由使用者選擇。App 不保存第三方帳號密碼；傳送用的密鑰存在 App 私有儲存。
- 外部呼叫和本機 App、桌面小工具、通知走同一組 use case（同一個資料庫交易與驗證），不另開捷徑。
- 未知時長維持 `null`，不寫成 0。沒有紀錄不等於忘記或失敗。
- 外部建議（未來的 API）只能顯示給使用者看，不可自動改策略、今日清單或提醒。

## 1. 本地備份與恢復

**建立備份**：用系統的「建立文件」選位置（`ACTION_CREATE_DOCUMENT`），預設檔名 `orbit-backup-YYYYMMDD-HHMM.json`。

**從備份恢復**：用 `ACTION_OPEN_DOCUMENT` 選檔 → 驗證 → 顯示摘要（備份時間、事項與活動數、目前會被取代的數量）→ 使用者確認 → 在一個交易裡整批取代。任一步驟失敗都不動原資料（T31）。計時進行中時不恢復。恢復前會在 App 私有儲存留一份目前資料（`files/backups/pre-restore-*.json`，保留三份）。

### 檔案格式（version 1）

資料表的直接傾印：欄位名稱和值都和 Room 資料庫一致（時間是 epoch 毫秒、日期是 `YYYY-MM-DD`、列舉是名稱字串、`tags`／`related_ids` 是 JSON 字串）。

```json
{
  "format": "orbit-backup",
  "version": 1,
  "schema": 8,
  "exportedAt": 1797388247147,
  "zone": "Asia/Taipei",
  "app": "1.0.0",
  "tables": {
    "intentions": [
      { "id": 1, "title": "閱讀", "created_at": 1796000000000, "status": "ACTIVE", "description": "",
        "tags": "[\"學習\"]", "related_ids": "[]", "outcome": "", "completed_at": null,
        "deadline_date": null, "updated_at": null }
    ],
    "activity_sessions": [
      { "id": "31e1…", "intention_id": 1, "title": "閱讀", "local_date": "2026-12-15", "zone_id": "Asia/Taipei",
        "duration_seconds": null, "start_millis": null, "end_millis": null, "note": "時長未知", "source": "MANUAL", "…": "…" }
    ]
  },
  "preferences": {
    "appearance": { "theme": { "type": "string", "value": "DARK" } },
    "orbit_settings": { "day_start_minutes": { "type": "int", "value": 180 } },
    "tags": { "catalog": { "type": "stringSet", "value": ["學習", "運動"] } }
  }
}
```

- 資料表依父到子的順序：`intentions`、`intention_policies`、`daily_policy_versions`、`today_memberships`、`daily_snapshots`、`daily_decisions`、`activity_sessions`、`reminder_activations`、`reminder_day_states`、`reminder_deliveries`、`recommendation_feedback`、`recommendation_exposures`（v8 起）。`active_timer` 不備份。
- 設定只包含允許清單：外觀、一天的開始、事項清單的緊湊模式、提醒的安靜時段／每日上限／間隔、標籤目錄。
- `duration_seconds` 可為 `null`（時長未知）。
- **相容性**：之後的版本必須能讀 version 1。v7 的備份（沒有期限、最後修改、期限提醒和曝光）在 v8 可以恢復，缺少的部分是空值（[決策 0014](decisions/0014-deadline-modified-exposure-data.md)）。資料庫升級新增欄位時，舊備份缺少的欄位用預設值；讀到較新的 `version` 或 `schema` 時拒絕，請使用者先更新 App。
- 驗證規則見 [決策 0013](decisions/0013-backup-restore.md)。

### Android 系統備份

Android 12 以上換機時的裝置轉移會帶走資料庫與設定；Google 雲端備份目前排除，之後開啟的方法寫在決策 0013。

## 2. 用連結呼叫（URL）

Android intent filter `orbit://`，每次呼叫都由 App 前景處理並顯示結果（snackbar），不在背景默默改資料。

| 連結 | 作用 |
| --- | --- |
| `orbit://capture?title=買書` | 記下一個想法（只要標題） |
| `orbit://timer/start?intention=1` | 開始計時；`intention` 省略時是一般活動 |
| `orbit://timer/stop` | 停止目前計時並存成活動 |
| `orbit://log?intention=1&minutes=25&date=2026-12-15&start=13:00` | 補登活動；`minutes` 省略表示時長未知 |
| `orbit://open/today`、`orbit://open/intention?id=1` | 開啟頁面 |

參數錯誤時不寫入，回報原因。重複點擊用與小工具相同的防重複機制。

## 3. 自動傳送（Webhook）

使用者填入 `https://` 網址與可選的密鑰。觸發：活動儲存後、或每天固定時間送出當天摘要。WorkManager 排程，失敗會重試並在設定頁顯示最後狀態；網路不在時延後，不丟資料也不阻擋 App。

```http
POST https://example.com/orbit
Content-Type: application/json
X-Orbit-Signature: sha256=<HMAC(密鑰, body)>

{ "format": "orbit-event", "version": 1, "type": "activity.saved", "sentAt": "2026-12-16T09:41:00+08:00",
  "activity": { "id": 10, "intentionId": 1, "title": "閱讀", "date": "2026-12-15", "durationSeconds": 1500 } }
```

`type` 另有 `daily.summary`（當天各事項的實際投入與今日清單決定）。伺服器回 2xx 才算送達。

## 4. 未來願景

- 讓使用者接上自己選的 API（例如自架的模型服務），送出匿名化摘要、取回建議。建議和本機推薦一樣只是列表，需要使用者自己按下才會加入今日或改策略。
- Raspberry Pi 等本機裝置做定期備份或同步（SPEC §11），需要穩定 ID、tombstone 與衝突處理，另立規格。
