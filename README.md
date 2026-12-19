# Gemini Android Dynamic Island

Android 版靈動島應用程式（Kotlin），支援最多 **3 項即時動態多工顯示**（仿 iPhone 18 Pro 精簡設計）、隱私紅/橘/綠指示燈、媒體播放控制、番茄鐘、課表與桌寵。

## 如何直接編譯出 APK（免裝 Android Studio）
1. 將本專案全部檔案推送到你的 GitHub 倉庫（例如 `jin10309995/gemini-android-dynamic-island`）。
2. 開啟 GitHub 倉庫的 **Actions** 分頁，等待 `Build Android Debug APK` 跑完。
3. 在該次執行頁面的最下方 **Artifacts** 下載 `DynamicIsland-debug-apk`，解壓縮取得 `app-debug.apk` 安裝到 Android 手機即可。

## 手機首次使用設定
1. 開啟 App 後，依序授權 **無障礙服務**（懸浮顯示在挖孔與狀態列上方）與 **通知存取權**（抓取音樂、導航、外送、計時器）。
2. 利用主頁的 **垂直位置微調 (Y)** 對齊手機鏡頭挖孔。
3. 操作手勢：
   - **點一下**：開啟對應 App，或點擊側邊圓形小島將其切換為主動態。
   - **長按**：展開完整控制面板（專輯封面、切歌/暫停、進度條、快捷啟動）。
   - **向上滑**：收合回精簡膠囊（背景任務繼續執行）。
   - **左右滑動**：在最多 3 項即時動態之間輪播切換。
