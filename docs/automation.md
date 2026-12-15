# 備份、恢復與自動化（規劃中）

> 狀態：**只有設定頁介面**（設定 → 資料 → 本地備份與恢復／自動化，選項標示「規劃中」）。
> 下面的格式是提案，實作時可以調整，但要更新本文件與 ADR。對應 SPEC DAT-02、T31、NFR-06、NFR-08、§9「備份與匯出格式」。

## 原則

- 全部離線可用，預設關閉；沒有帳號、沒有 App 自己的伺服器，不會自動上傳。
- 備份檔或傳送目的地只由使用者選擇。App 不保存第三方帳號密碼；傳送用的密鑰存在 App 私有儲存。
- 外部呼叫和本機 App、桌面小工具、通知走同一組 use case（同一個資料庫交易與驗證），不另開捷徑。
- 未知時長維持 `null`，不寫成 0。沒有紀錄不等於忘記或失敗。
- 外部建議（未來的 API）只能顯示給使用者看，不可自動改策略、今日清單或提醒。

## 1. 本地備份與恢復

**建立備份**：產生 `orbit-backup-YYYYMMDD-HHMM.json`，透過 Android 分享頁（`ACTION_SEND`，FileProvider）讓使用者存到檔案、雲端硬碟或傳給自己。暫存檔分享完就刪除。

**從備份恢復**：用 `ACTION_OPEN_DOCUMENT` 選檔 → 驗證 → 顯示摘要（幾個事項、幾筆活動、備份時間）→ 使用者確認 →
在一個交易裡整批取代。任一步驟失敗都不動原資料（T31）。計時器正在跑時不恢復。

### 檔案格式（提案，version 1）

```json
{
  "format": "orbit-backup",
  "version": 1,
  "schema": 7,
  "exportedAt": "2026-12-16T09:41:00+08:00",
  "zone": "Asia/Taipei",
  "intentions": [
    { "id": 1, "title": "閱讀", "status": "ACTIVE", "description": "", "tags": ["學習"], "relatedIds": [],
      "createdAt": "2026-12-01T08:00:00Z" }
  ],
  "policies": [],
  "activities": [
    { "id": 10, "intentionId": 1, "title": "閱讀", "date": "2026-12-15",
      "start": "2026-12-15T13:00:00Z", "end": "2026-12-15T13:25:00Z", "durationSeconds": 1500,
      "note": "", "createdAt": "2026-12-15T13:25:03Z" }
  ],
  "daily": { "memberships": [], "decisions": [], "snapshots": [] },
  "reminders": { "settings": {}, "deliveries": [] },
  "settings": { "appearance": "AUTO", "dayStartMinutes": 0, "tagCatalog": [] }
}
```

- 時間一律 ISO-8601；`durationSeconds` 可為 `null`（時長未知）。
- 驗證：`format`、`version` 認得；ID 唯一；`intentionId`／`relatedIds` 指向存在的事項；數量上限（例如 10 萬筆活動）；檔案大小上限。
- 讀到較新的 `version` 時拒絕並說明，不猜測欄位。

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
