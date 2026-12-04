# CLAUDE.md — SAI(模擬姿態儀) 專案工作規則

> 共用規則見 `d:\VSC\CLAUDE.md`。規劃文件在 `docs\`，先讀 [README.md](README.md) 的索引。

## 溝通
- 一律用繁體中文；英文縮寫後面加中文說明，格式 `縮寫(中文)`。
- 只有使用者要求時才 commit／push；提交訊息用繁體中文。

## 技術約束
- Android **minSdk 22（Android 5.1）**、targetSdk 35、Kotlin；Gradle 設定比照 `d:\VSC\YTPlayer_Android`（AGP 8.5.2、Gradle 8.7、Kotlin 1.9.22）。
- 新增或升級相依套件前，先確認該版本仍支援 minSdk 22。
- 數學與判斷邏輯（`math/`、`attitude/`、`display/`）**不得依賴 Android 類別**，必須能用 JUnit 在電腦上測試。
- `AttitudeView.onDraw()` 內**不得配置新物件**（Paint、Path、String 等都要預先建立）。
- 感測器在 `onPause` 一律取消註冊。
- 符號慣例：俯仰機頭朝上為正、滾轉右翼朝下為正（見 `docs/03_姿態演算法.md`）；改慣例要同步改文件與單元測試。

## 建置與測試
- `.\gradlew.bat assembleDebug`、`.\gradlew.bat testDebugUnitTest`（需要 JDK 17）。
- 改了姿態或歸零數學，一定要跑單元測試。

## 簽署
- 金鑰在 `d:\VSC\簽署金鑰（Keystore）`：不得複製進本專案、不得寫進 `build.gradle` 或提交。

## 原創
- 儀表外觀為原創樣式，不使用任何廠牌儀表的字樣、商標或圖檔。
