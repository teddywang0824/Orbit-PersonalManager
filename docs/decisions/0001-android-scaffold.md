# M0.1 採用原生單模組 Android App

## 背景

第一版以 Android 為目標。使用者希望逐次閱讀小幅修改，並在已有的 API 35 模擬器上驗證離線冷啟動。規格中的實機驗證保留至有實體裝置時進行。

## 決定與影響

- 使用 Kotlin 與 Jetpack Compose，在單一 app module 提供可從桌面開啟的 Activity。原生 Android 工具鏈也能用於後續 Widget、通知與程序生命週期的裝置測試。
- 選用 Gradle Wrapper 和 Kotlin DSL，讓 Android Studio 與命令列使用同一份建置定義。各工具與套件版本依建置設定固定。
- Flutter 是可行的替代方案，使用者也有相關經驗。本切片選原生方案的理由是後續的 Android 平台整合與逐檔審查成本。兩種方案的效能差異尚未量測。
- 程式入口直接呈現靜態文字。本階段無業務資料流，待引入真實資料後再決定所需的資料與狀態管理元件。

## 工具鏈

Gradle Wrapper 8.14、Android Gradle Plugin 8.13.1、Kotlin 與 Compose compiler plugin 2.2.20。建置使用 Android Studio 隨附 JBR 21.0.5，Java/Kotlin 編譯目標為 JVM 17。依賴為 Activity Compose 1.10.1 與 Material 3 1.3.2。

本切片使用 compileSdk／targetSdk 36，暫定 minSdk 26。API 35 模擬器可用於安裝測試，最低版本及實體手機相容性仍待驗證。命令列建置與 Android Studio IDE 同步應分別驗證。
