ב״ה

# Navi IME for Android (Open Edition)

**Navi 輸入法（Android 開源版）** 是一款為上海話／吳語打造的原生 Android 輸入法（支援 26 鍵 `QWERTY` / `Dvorak` 與原生九鍵 `T9`，涵蓋吳語學堂拼音、吳語協會式、錢乃榮拼音，以及獨立普通話「海派雙軌」模式與衝突安全英語識別）。

本開源倉庫完整公開了 Navi 輸入法的**核心工程架構、低延遲原生觸控手感與滑指修正、26 鍵與獨立九鍵（T9）雙引擎架構、普通話「海派雙軌」輸入模式、33,901 詞現代英語識別與 `ABC` 補全、純本地離線 `Qwen3-ASR-0.6B` 增強語音輸入與吳語音系二階段重排（`ASRConfusionRescorer`）、內建分類 Emoji 面板、Material You 動態取色與三款純向量參數化皮膚渲染、從多源上游語料建置 SQLite v4 主詞庫與九鍵 v2 詞庫到 Viterbi 整句組詞的完整管線**，可直接編譯安裝至模擬器或真機使用。

- 官方網站：https://navi.noadiah.com
- 線上詞庫：https://kasan.noadiah.com
- 更新日誌：[CHANGELOG.md](CHANGELOG.md)
- iOS 開源倉庫：https://github.com/subaruphoe/Navi-IME-iOS-oss （與本倉庫共用完全一致的 SQLite schema v4 / T9 v2 詞庫與雙端對齊音系／組字設計）

---

## 核心工程亮點

1. **極致原生鍵盤手感與低延遲多點觸控（`KeyboardKeysView` + `AndroidHapticKeyFeedback`）**
   - 原生多點觸控座標追蹤，字元鍵按下即同步先觸發線性震動（含 `< 85ms` 雙指極速連擊振幅阻尼）再非同步派發系統按鍵音（防 Binder IPC 阻塞），抬手才上屏。
   - 雙指重疊高速連打按觸點時間戳嚴格排序並合併為單次 `beginBatchEdit` / `endBatchEdit` 組字與單次查詞；單指按住支援滑指修正（Slide-to-Key）與滑出取消。
   - 正常按壓（`>= 18ms`）抬手 `0ms` 清脆回彈；支援兩層動態鄰鍵容錯（Layer 1 音節前綴交界動態吸附 + Layer 2 預算受控音節格鄰鍵／換位糾錯，支援 QWERTY 與 Dvorak）。
2. **Material Design 3 / Material You 與純向量皮膚架構（`NaviKeyboardTheme`）**
   - 內建「系統原生（Android 12+ Material You 動態取色）」「塔納赫（羊皮紙搭朱砂印泥）」與「光明節（聖殿藍釉搭九燈燭火微光）」三款純向量參數化皮膚，零點陣圖資源開銷。
   - 自適應手機緊湊 10 鍵與平板／摺疊大屏 `11.5` 單位原生 11 鍵全寬佈局（含向下輕掃 Flick-Down 快捷輸入數字與符號）。
   - 內建輕量化子集字型回退（遍黑體 `Plangothic` 子集），確保罕用吳語正字與 CJK Extension B–I 擴展漢字（如 `𡍲`、`𠲎`、`𣿂`、`𤸬`）在各廠牌 Android 系統零豆腐塊顯示。
3. **純本地離線「增強語音輸入」與非對稱吳語重排（`VoiceModelManager` + `ASRConfusionRescorer`）**
   - 採用 `AudioRecord` (`VOICE_RECOGNITION`, 16 kHz) 搭惰性 1×1 離屏 `WebView`（`WebGPU/WASM` ＋ `.part` HTTP Range 斷點續傳）於本地運行 `Qwen3-ASR-0.6B`（`Apache-2.0`）。
   - 支援鍵盤大面積指腹長按觸發、`ASRConfusionRescorer` 二階段音系混淆重排搭頂欄藍線 Mirror 就地改字；開源版僅提供完全離線本地模型，不含任何雲端金鑰／商業 API 請求。
4. **從多源語料到 `navi.sqlite`（Schema v4）＋ `navi_t9.sqlite`（Schema v2）再到即時組字的完整鏈路**
   - `Tools/lexicon/build_navi.py` 與 `build_navi_t9.py` 將上游吳語詞表、老派單字表、異寫正字法規則、支援專業領域過濾的普通話混打／反查詞表與 OpenCC 繁簡轉換編譯為雙 SQLite 詞庫。
   - `:core` 純 Kotlin/JVM 模組無 Android UI 依賴，可直接於桌面 JVM 執行完整單元測試與 `NaviCli` 終端機試打。
   - 引擎支援新派／中派／自訂 15 項口音合流、分尖團、三套正字法預設（「通用吳語」「上海話大詞典」「傳教士」）動態連動、聲調鍵（`´`）陰平過濾、自組詞記憶（LFU-Aging 水位線淘汰與退格反悔回滾），以及 Android 12+ 零系統提示橫幅（Zero-Toast）被動剪貼簿監聽。

> **關於開源版範圍**：本開源版不包含商業版中的雲端語音極速識別、地道滬語推薦欄算法、多維語義／神經網絡向量與 Emoji 推薦算法，亦移除所有內購與付費權限判斷邏輯，開箱即可直接完整編譯。

---

## 快速編譯與測試

### 環境需求
- JDK 21+
- Android SDK（API 35+）
- Python 3.10+（僅在重新建置 `navi.sqlite` 或執行詞庫腳本測試時需要）

### 1. 執行 `:core` JVM 單元測試與終端機試打
```bash
# 執行核心引擎與音系單元測試
./gradlew :core:test

# 終端機試打測試
./gradlew :core:run --args="nonhau zaonheghegho"

# 執行詞庫建置腳本單元測試
python3 -m unittest discover -s Tools/lexicon
```

### 2. 重新建置 `navi.sqlite` 與 `navi_t9.sqlite`（可選，倉庫已附帶預編譯詞庫）
```bash
python3 Tools/lexicon/build_navi.py
python3 Tools/lexicon/build_navi_t9.py
```

### 3. 編譯 Android APK
```bash
# 編譯 Debug APK（套件 ID：org.noadiah.navi.open）
./gradlew :app:assembleDebug

# 編譯未簽章基礎版 Release APK
./gradlew :app:assembleRelease
```

---

## 授權條款（License）

- **程式碼（`:core`、`:app`、`Tools/`）**：以 **[Apache License 2.0](LICENSE)** 授權開源。
- **詞庫數據（`Data/` 與編譯產物 `navi.sqlite`）**：作為獨立唯讀 SQLite 語言學資料庫分發，依各上游語料原始授權條款釋出（詳見 [`Data/LICENSE`](Data/LICENSE) 與 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)）；Navi 專案原創增補詞表（`Data/extra/`）採 `Apache-2.0 OR GPL-3.0-or-later` 雙授權。
- **內嵌擴展漢字子集字型（`app/src/main/res/font/navi_cjk_ext.ttf`）**：提取自 **Plangothic（遍黑體）**，依 **[SIL Open Font License 1.1](app/src/main/assets/OFL.txt)** 授權分發。

---

## 上游開源專案、語料與字型致謝（Credits & Attribution）

Navi 輸入法的音系轉換、上海話詞庫、詞頻校準、普通話混打反查與罕用字顯示建立在眾多優秀開源社群與語言學研究者的成果之上，特此致謝：

1. **吳語學堂新派上海話輸入方案（`NGLI/rime-wugniu_zaonhe`）**
   - 倉庫：https://github.com/NGLI/rime-wugniu_zaonhe
   - 授權：`GPL-3.0`（詞表主體與吳語學堂讀音體系基礎）
2. **吳語協會式上海話輸入方案（`wugniu/rime-yahwe_zaonhe`）**
   - 倉庫：https://github.com/wugniu/rime-yahwe_zaonhe
   - 授權：`GPL-3.0`（吳語協會式拼音轉換與正字法對照參考）
3. **Rime 吳語拼音輸入方案（`rime/rime-wugniu`）**
   - 倉庫：https://github.com/rime/rime-wugniu
   - 授權：`LGPL-3.0`（通用吳語輸入架構與早期方案基礎）
4. **Shanghainese Word Frequency v1.0（上海話口語加權詞頻數據集）**
   - 連結：https://figshare.com/articles/dataset/Shanghainese_Word_Frequency_v1_0_a_spoken-weighted_frequency_list_with_rank_uncertainty/34001649?file=69360885
   - 作者與 DOI：Verbavia（DOI: `10.6084/m9.figshare.34001649.v1`）
   - 授權：`CC0-1.0`（經由 `NGLI/rime-wugniu_zaonhe` 詞頻體系繼承，並由 Navi 團隊進一步針對輸入法整句組詞微調校準）
5. **蘇滬吳拼與老派上海話字表（`SiqYin/wugniu_suwu`）**
   - 倉庫：https://github.com/SiqYin/wugniu_suwu
   - 致謝：包含 **wuphin** 整理之詞表與 **Federico Demarco** 整理之老派上海話單字表（尖團音與中派／老派韻母分立依據）
   - 授權：`GPL-3.0`
6. **Rime 朙月拼音與八股文詞庫（`rime/rime-luna-pinyin`、`rime/rime-essay`）**
   - 倉庫：https://github.com/rime/rime-luna-pinyin 、 https://github.com/rime/rime-essay
   - 授權：`LGPL-3.0`（普通話混打與反查基礎詞頻）
7. **OpenCC 開放中文轉換（`BYVoid/OpenCC`）**
   - 倉庫：https://github.com/BYVoid/OpenCC
   - 授權：`Apache-2.0`（繁簡字形轉換表）
8. **THUOCL 清華大學開放中文詞庫**
   - 網站：http://thuocl.thunlp.org/
   - 致謝：清華大學自然語言處理與社會人文計算實驗室（領域詞條參考）
9. **Rime 霧凇拼音（`iDvel/rime-ice`）與 Wiktionary 維基詞典**
   - 倉庫與來源：https://github.com/iDvel/rime-ice （`GPL-3.0`）、https://en.wiktionary.org/ （`CC BY-SA 4.0`）
   - 致謝：常用四字成語、網絡熱詞、語言學術語及吳語實詞異寫校對參考
10. **Plangothic（遍黑體）**
    - 倉庫：https://github.com/Fitzgerald-Porthmouth-Koenigsegg/Plangothic-Project
    - 授權：`SIL Open Font License 1.1`（提供 CJK 擴展漢字子集字型回退）
11. **Qwen3-ASR-0.6B & Transformers.js / ONNX Runtime Web**
    - 模型：https://huggingface.co/onnx-community/Qwen3-ASR-0.6B-ONNX
    - 授權：`Apache-2.0`（本地離線語音識別推理）

完整法律聲明與第三方授權條款全文請參閱 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
