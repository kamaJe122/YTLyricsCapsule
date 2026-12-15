# YT 歌詞小膠囊 (YTLyricsCapsule)

專為 **Google Pixel / 原生 Android (Android 16 / 17)** 打造的免 Root 狀態列左上角同步歌詞小膠囊 App，當播放 **YouTube Music / YT Music ReVanced / YouTube** 音樂時，自動於左上角狀態列小膠囊即時跑時間軸同步歌詞。

## 核心特色

1. **雙模式小膠囊引擎（免 Root）**
   - **自訂狀態列左上角懸浮小膠囊 (`TYPE_ACCESSIBILITY_OVERLAY`)**：直接繪製於系統狀態列頂層，突破原生 96dp 寬度與字數限制，支援動態音頻波形、長句平滑捲動跑馬燈、單句卡拉 OK 進度線，可選擇「覆蓋左上時鐘（暫停音樂即恢復時鐘）」或「時鐘右側並排（自動避開中間前鏡頭挖孔）」。
   - **Android 16+ 原生即時動態膠囊 (`Live Updates` / `Promoted Ongoing` + `setShortCriticalText`)**：使用 Android 16 官方 `POST_PROMOTED_NOTIFICATIONS`、`Notification.ProgressStyle` 與 `setShortCriticalText` API，並內建 **96dp 智慧斷詞輪播演算法**，避免長句歌詞被系統截斷為僅剩圖示。
   - **雙模式協同 (`DUAL_SMART`)**：左上角狀態列顯示寬版自訂歌詞小膠囊，同時於鎖定畫面與通知抽屜置頂顯示原生 Live Update 動態歌詞進度卡。

2. **專為 YouTube Music 生態優化**
   - 原生支援 **YouTube Music 官方版**、**YT Music ReVanced / RVX**、以及 **YouTube / YouTube ReVanced**。
   - 內建 `TrackCleaner` 自動過濾 `(Official Music Video)`、`【Official MV】`、`- Topic` 與唱片公司頻道雜訊，大幅提升中文／日文／英文歌曲在 **LRCLIB** 時間軸歌詞庫的命中率，並具備本地磁碟快取。

## Pixel (Android 16 / 17) 安裝與授權步驟

1. 將編譯好的 `YTLyricsCapsule-v1.0.0.apk` 傳至手機並安裝。
2. 打開 **YT 歌詞小膠囊**：
   - 若直接安裝 APK 時 Android 16 顯示「受限制的設定 (Restricted setting)」導致無法勾選通知存取或無障礙：
     1. 點擊 App 內的 **「開啟本 App 資訊頁（解除受限制的設定）」** 按鈕。
     2. 點擊右上角 **「⋮」 → 「允許受限制的設定」** 並通過指紋/PIN 驗證。
3. 開啟 **1. 通知存取權**（用於偵測 YT Music 曲目與毫秒播放進度）。
4. 開啟 **2. 無障礙狀態列圖層**（僅用於在左上角狀態列繪製膠囊，`canRetrieveWindowContent="false"` 不讀取任何螢幕內容）。
5. 點擊 App 首頁的 **「▶ 立即在真實狀態列測試歌詞小膠囊」**，拖曳 X / Y / 寬度滑桿對齊你的 Pixel 左上角狀態列，接著打開 YouTube Music 播歌即可自動跑歌詞！

## 本地編譯指令

```bash
./gradlew assembleRelease
```
產出 APK 位於 `app/build/outputs/apk/release/app-release.apk`。
