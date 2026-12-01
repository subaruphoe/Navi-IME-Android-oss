package org.noadiah.navi.open.core

import java.util.Locale

/**
 * 滬語（`wuu`）繁簡國際化（i18n）對應表。
 * App 與鍵盤自身 UI 文案跟隨「設定 → App → 介面字形」（`NaviSettingsKey.appScript`），
 * 與打字候選「輸出字形」（`NaviSettingsKey.script`）完全脫鉤。
 */
object NaviI18n {
    val uiTable: Map<String, String> = mapOf(
        // Tab 與導航標題
        "認得認得儂个拼音" to "认得认得侬个拼音",
        "看拼音" to "看拼音",
        "跳過" to "跳过",
        "輔音" to "辅音",
        "元音" to "元音",
        "開始" to "开始",
        "試打" to "试打",
        "詞庫" to "词库",
        "設定" to "设定",
        "正字法" to "正字法",
        "口音" to "口音",
        "專業領域詞庫" to "专业领域词库",

        // 安裝引導頁 (SetupGuideView)
        "Navi 輸入法" to "Navi 输入法",
        "「Navi」從希伯來閑話來，伊隻詞是「先知」个意思。" to "「Navi」从希伯来闲话来，伊只词是「先知」个意思。",
        "照各人自家个文字，講各人自家屋裏向个閑話。" to "照各人自家个文字，讲各人自家屋里向个闲话。",
        "以斯帖記1:22 / 8:9" to "以斯帖记1:22 / 8:9",
        "打開「設定」" to "打开「设定」",
        "打開系統鍵盤設定" to "打开系统键盘设定",
        "設定 → 一般 → 鍵盤 → 鍵盤" to "设定 → 通用 → 键盘 → 键盘",
        "系統設定 → 語言搭輸入法 → 螢幕鍵盤" to "系统设定 → 语言搭输入法 → 屏幕键盘",
        "新增鍵盤" to "新增键盘",
        "加鍵盤" to "加键盘",
        "揀「Navi IME」" to "拣「Navi IME」",
        "揀「Navi 輸入法」" to "拣「Navi 输入法」",
        "開啟「Navi IME」開關" to "开启「Navi IME」开关",
        "揀預設輸入法" to "拣预设输入法",
        "揀選輸入法" to "拣选输入法",
        "（可選）允許完全取用" to "（可选）允许完全访问",
        "開啟觸覺回饋搭用戶記憶同步" to "开启触觉反馈搭用户记忆同步",
        "開啟觸覺回饋、剪貼簿搭用戶記憶同步" to "开启触觉反馈、剪贴板搭用户记忆同步",
        "權限搭隱私" to "权限搭隐私",
        "全程離線打字，零收集個人隱私；複製文字會自動記到鍵盤剪貼簿。" to "全程离线打字，零收集个人隐私；复制文字会自动记到键盘剪贴板。",
        "先揀字形偏好" to "先拣字形偏好",
        "已新增 Navi 鍵盤" to "已新增 Navi 键盘",
        "Navi 鍵盤添加好哉" to "Navi 键盘添加好哉",
        "已切換到 Navi IME" to "已切换到 Navi IME",
        "接落來" to "接落来",
        "下一步" to "下一步",
        "上一步" to "上一步",
        "從其他 App 貼上" to "从其他 App 贴上",
        "從別他 App 貼上" to "从别他 App 贴上",
        "設定 → App → Navi → 從其他 App 貼上 → 揀「允許」，跨 App 複製文字自動記入剪貼簿" to "设定 → App → Navi → 从其他 App 贴上 → 拣「允许」，跨 App 复制文字自动记入剪贴板",
        "設定 → App → Navi → 從別他 App 貼上 → 揀「允許」，跨 App 拷貝文字自動記到剪貼簿裏向" to "设定 → App → Navi → 从别他 App 贴上 → 拣「允许」，跨 App 拷贝文字自动记到剪贴板里向",
        "好哉" to "好哉",
        "開始使用" to "开始使用",
        "引導頁重新來過" to "引导页重新来过",
        "轉到 Navi IME" to "转到 Navi IME",
        "轉到 Navi 輸入法" to "转到 Navi 输入法",
        "撳牢隨便啥个輸入框 " to "揿牢随便啥个输入框 ",
        " 揀 Navi IME" to " 拣 Navi IME",
        " 揀 Navi 輸入法" to " 拣 Navi 输入法",
        "到設定裏向開啟" to "到设定里向开启",

        // 試打與詞庫瀏覽 (OtherTabs)
        "試試隨便打打字..." to "试试随便打打字...",
        "漢字、拼音或釋義" to "汉字、拼音或释义",

        // 設定頁主選單 (SettingsView)
        "輸入" to "输入",
        "拼音方案" to "拼音方案",
        "輸出字形" to "输出字形",
        "介面字形" to "界面字形",
        "圖標" to "图标",
        "創世記" to "创世记",
        "青海波" to "青海波",
        "分尖團" to "分尖团",
        "打法" to "打法",
        "入聲韻尾" to "入声韵尾",
        "跟牢方案" to "跟牢方案",
        "自家揀入聲韻尾後，打字搭拼音顯示儕會得改成功儂歡喜个。" to "自家拣入声韵尾后，打字搭拼音显示侪会得改成功侬欢喜个。",
        "錢拼容錯" to "钱拼容错",
        "ou 搭 au 容錯" to "ou 搭 au 容错",
        "sh 搭 z 容錯" to "sh 搭 z 容错",
        "fh 搭 v 容錯" to "fh 搭 v 容错",
        "擦音簡打" to "擦音简打",
        "擦音簡打：ts 打 tz、tsh 打 ts（譬如 早 tzau、草 tsau）。" to "擦音简打：ts 打 tz、tsh 打 ts（譬如 早 tzau、草 tsau）。",
        "擦音簡打：ts / tsh / zh 用 tz / ts / z 打（譬如 早 tzau、草 tsau、尋 zin）" to "擦音简打：ts / tsh / zh 用 tz / ts / z 打（譬如 早 tzau、草 tsau、寻 zin）",
        "擦音簡打：ts / tsh / zh 用 tz / ts / z 打（譬如 早 tzau、草 tsau、尋 zin）。" to "擦音简打：ts / tsh / zh 用 tz / ts / z 打（譬如 早 tzau、草 tsau、寻 zin）。",
        "鼻介音簡打" to "鼻介音简打",
        "鼻介音簡打：gn- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 gnan、元 gnoe、女 gnu）" to "鼻介音简打：gn- 后头好省脱介音 -i-，全拼照样好打（譬如 娘 gnan、元 gnoe、女 gnu）",
        "鼻介音簡打：gn- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 gnan、元 gnoe、女 gnu）。" to "鼻介音简打：gn- 后头好省脱介音 -i-，全拼照样好打（譬如 娘 gnan、元 gnoe、女 gnu）。",
        "鼻介音簡打：ny- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 nyan、元 nyoe、女 nyu）" to "鼻介音简打：ny- 后头好省脱介音 -i-，全拼照样好打（譬如 娘 nyan、元 nyoe、女 nyu）",
        "鼻介音簡打：ny- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 nyan、元 nyoe、女 nyu）。" to "鼻介音简打：ny- 后头好省脱介音 -i-，全拼照样好打（譬如 娘 nyan、元 nyoe、女 nyu）。",
        "鼻介音簡打：nyuoe 好省脫介音 -u-，全拼照樣好打（譬如 元 nyoe、軟 nyoe）" to "鼻介音简打：nyuoe 好省脱介音 -u-，全拼照样好打（譬如 元 nyoe、软 nyoe）",
        "鼻介音簡打：nyuoe 好省脫介音 -u-，全拼照樣好打（譬如 元 nyoe、軟 nyoe）。" to "鼻介音简打：nyuoe 好省脱介音 -u-，全拼照样好打（譬如 元 nyoe、软 nyoe）。",
        "鼻音省略" to "鼻音省略",
        "鼻音省略：gni- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 gn 照普通字母分詞" to "鼻音省略：gni- 好简打做 ni-（譬如 人 nin、娘 nian、女 niu），开启后 gn 照普通字母分词",
        "鼻音省略：gni- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 gn 照普通字母分詞。" to "鼻音省略：gni- 好简打做 ni-（譬如 人 nin、娘 nian、女 niu），开启后 gn 照普通字母分词。",
        "鼻音省略：nyi- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 ny 照普通字母分詞" to "鼻音省略：nyi- 好简打做 ni-（譬如 人 nin、娘 nian、女 niu），开启后 ny 照普通字母分词",
        "鼻音省略：nyi- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 ny 照普通字母分詞。" to "鼻音省略：nyi- 好简打做 ni-（譬如 人 nin、娘 nian、女 niu），开启后 ny 照普通字母分词。",
        "鍵盤佈局" to "键盘布局",
        "九鍵" to "九键",
        "選拼音" to "选拼音",
        "分隔" to "分隔",
        "重輸" to "重输",
        "聲調撳鈕" to "声调揿钮",
        "強制打聲調" to "强制打声调",
        "儂好撳「´」來指定陰平調个字。" to "侬好揿「´」来指定阴平调个字。",
        "開啓聲調撳鈕之後，弗好再用 mh- / nh- / lh- 打次濁轉清个字，假使要指定，儂需要撳聲調撳鈕" to "开启声调揿钮之后，弗好再用 mh- / nh- / lh- 打次浊转清个字，假使要指定，侬需要揿声调揿钮",
        "開啓聲調撳鈕之後，弗好再用 mh- / nh- / lh- 打次濁轉清个字，假使要指定，儂需要撳聲調撳鈕。" to "开启声调揿钮之后，弗好再用 mh- / nh- / lh- 打次浊转清个字，假使要指定，侬需要揿声调揿钮。",
        "增強糾錯" to "增强纠错",
        "增強糾錯開啓个辰光會得動態調整鍵盤響應。" to "增强纠错开启个辰光会得动态调整键盘响应。",
        "在輸入框裏向顯示拼音" to "在输入框里向显示拼音",
        "撳牢 Enter 強制換行" to "揿牢 Enter 强制换行",
        "詞庫兼容吳語學堂拼音搭吳語協會式。默認弗分尖團，用新派口音。輸入弗分聲調。" to "词库兼容吴语学堂拼音搭吴语协会式。默认弗分尖团，用新派口音。输入弗分声调。",
        "普通話" to "普通话",
        "普通話切換" to "普通话切换",
        "混打漢語拼音" to "混打汉语拼音",
        "普通話候選顯示上海話讀音" to "普通话候选显示上海话读音",
        "儂好撳" to "侬好揿",
        "進入普通話輸入模式，撳" to "进入普通话输入模式，揿",
        "來看完整个上海閑話發音。" to "来看完整个上海闲话发音。",
        "候選顯示普通話釋義" to "候选显示普通话释义",
        "開啟後好直接打普通閑話全拼（譬如 xihuan），候選會畀儂上海話講法（歡喜）。" to "开启后好直接打普通闲话全拼（譬如 xihuan），候选会畀侬上海话讲法（欢喜）。",
        "開啟後好直接打普通閑話全拼，候選會畀儂上海話講法。" to "开启后好直接打普通闲话全拼，候选会畀侬上海话讲法。",
        "用字搭記憶" to "用字搭记忆",
        "打字記憶" to "打字记忆",
        "記憶概覽" to "记忆概览",
        "記牢个詞彙" to "记牢个词汇",
        "上下文搭配" to "上下文搭配",
        "暫時嘸沒記錄" to "暂时呒没记录",
        "上一趟雲端備份" to "上一趟云端备份",
        "暫時嘸沒備份" to "暂时呒没备份",
        "Google 雲端備份" to "Google 云端备份",
        "自動備份到 Google 雲端" to "自动备份到 Google 云端",
        "豪燥備份到 Google 雲端" to "豪燥备份到 Google 云端",
        "從 Google 雲端恢復記憶" to "从 Google 云端恢复记忆",
        "開啟自動備份後，儂打字記牢个常用詞搭上下文搭配會透過 Android Backup 服務自動同步到 Google 雲端。換手機或重裝 App 後好一鍵恢復。" to "开启自动备份后，侬打字记牢个常用词搭上下文搭配会透过 Android Backup 服务自动同步到 Google 云端。换手机或重装 App 后好一键恢复。",
        "檔案導入搭導出" to "文件导入搭导出",
        "導出打字記憶到檔案…" to "导出打字记忆到文件…",
        "從檔案導入打字記憶…" to "从文件导入打字记忆…",
        "導出个 JSON 備份檔好存到 Google Drive 或分享畀別个設備，隨時再導入回來。" to "导出个 JSON 备份档好存到 Google Drive 或分享畀别个设备，随时再导入回来。",
        "揀恢復方式" to "拣恢复方式",
        "揀導入方式" to "拣导入方式",
        "合併到現有記憶（推薦）" to "合并到现有记忆（推荐）",
        "覆蓋現有記憶" to "覆盖现有记忆",
        "合併會保留本地搭備份裏向个全部詞條，並取最高詞頻；覆蓋會用備份完全替換本地記憶。" to "合并会保留本地搭备份里向个全部词条，并取最高词频；覆盖会用备份完全替换本地记忆。",
        "記牢个詞條" to "记牢个词条",
        "打字个辰光，儂好撳牢記憶來个候選字來刪脫伊。" to "打字个辰光，侬好揿牢记忆来个候选字来删脱伊。",
        "刪脫" to "删脱",
        "左滑詞條好單獨揩脫記錯个詞。" to "左滑词条好单独揩脱记错个词。",
        "已備份到 Google 雲端" to "已备份到 Google 云端",
        "已從 Google 雲端恢復打字記憶" to "已从 Google 云端恢复打字记忆",
        "已導出打字記憶備份" to "已导出打字记忆备份",
        "已導入打字記憶備份" to "已导入打字记忆备份",
        "備份檔案格式弗正確，無法解析打字記憶。" to "备份文件格式弗正确，无法解析打字记忆。",
        "備份檔案格式弗正確，嘸沒辦法解析打字記憶。" to "备份文件格式弗正确，呒没办法解析打字记忆。",
        "Google 雲端裏向暫時嘸沒尋着打字記憶備份。" to "Google 云端里向暂时呒没寻着打字记忆备份。",
        "揩脫打字記憶" to "揩脱打字记忆",
        "確認要揩脫打字記憶伐？" to "确认要揩脱打字记忆伐？",
        "揩脫後，記牢个常用詞頻搭自組詞儕會清空，弗好恢復。" to "揩脱后，记牢个常用词频搭自组词侪会清空，弗好恢复。",
        "取消" to "取消",
        "打字記憶會記牢儂揀過个詞搭自組詞。" to "打字记忆会记牢侬拣过个词搭自组词。",
        "回饋" to "反馈",
        "外觀" to "外观",
        "樣式" to "样式",
        "鍵盤皮膚" to "键盘皮肤",
        "系統原生" to "系统原生",
        "塔納赫" to "塔纳赫",
        "跟牢 Material You 系統配色，乾淨清爽" to "跟牢 Material You 系统配色，干净清爽",
        "跟牢 Material You 系統配色，乾淨清爽。" to "跟牢 Material You 系统配色，干净清爽。",
        "跟牢 iOS Liquid Glass，乾淨清爽" to "跟牢 iOS Liquid Glass，干净清爽",
        "跟牢 iOS Liquid Glass，乾淨清爽。" to "跟牢 iOS Liquid Glass，干净清爽。",
        "素雅古卷羊皮紙，配書卷襯線搭朱砂印章" to "素雅古卷羊皮纸，配书卷衬线搭朱砂印章",
        "素雅古卷羊皮紙，配書卷襯線搭朱砂印章。" to "素雅古卷羊皮纸，配书卷衬线搭朱砂印章。",
        "官方網站" to "官方网站",
        "隱私權政策" to "隐私权政策",
        "使用條款" to "使用条款",
        "預覽色調" to "预览色调",
        "跟牢系統" to "跟牢系统",
        "淺色" to "浅色",
        "深色" to "深色",
        "清空" to "清空",
        "調皮膚需要扗系統設定裏向開啟「允許完全取用」，鍵盤擴展再好讀到儂揀个外觀。" to "调皮肤需要扗系统设定里向开启「允许完全访问」，键盘扩展再好读到侬拣个外观。",
        "按鍵放大氣泡" to "按键放大气泡",
        "觸覺回饋" to "触觉反馈",
        "按鍵聲" to "按键声",
        "搭界信息" to "搭界信息",
        "版本" to "版本",
        "版權" to "版权",
        "聯絡電郵" to "联络电邮",
        "詞庫網址" to "词库网址",
        "開源搭詞庫致謝" to "开源搭词库致谢",
        "上海吳語拼音輸入方案" to "上海吴语拼音输入方案",
        "吳語協會式上海話輸入法" to "吴语协会式上海话输入法",
        "Rime 吳語·上海話輸入方案" to "Rime 吴语·上海话输入方案",
        "上海話口語加權詞頻表" to "上海话口语加权词频表",
        "吳拼詞庫搭蘇滬詞表" to "吴拼词库搭苏沪词表",
        "Rime 明月拼音搭八股文語料" to "Rime 明月拼音搭八股文语料",
        "Rime 霧凇拼音語料" to "Rime 雾凇拼音语料",
        "AOSP 英文詞頻表" to "AOSP 英文词频表",
        "OpenCC 開放中文轉換" to "OpenCC 开放中文转换",
        "THUOCL 清華開放中文詞庫" to "THUOCL 清华开放中文词库",
        "Plangothic 遍黑體擴展字型 (SIL OFL 1.1)" to "Plangothic 遍黑体扩展字型 (SIL OFL 1.1)",
        "箇隻 app 獻畀阿拉姆媽，\n讓我張嘴巴講上海閑話个人。\n\n感謝：\n吳語學堂\n吳語協會\n錢乃榮先生\n吳飛得 Federico Demarco\n交關別他貢獻詞表、權重咾啥个人\n\n還有在許箇𡍲个儂\n交所有歡喜上海閑話个人\n\nTikkun Olam \u2721\uFE0E" to
            "箇只 app 献畀阿拉姆妈，\n让我张嘴巴讲上海闲话个人。\n\n感谢：\n吴语学堂\n吴语协会\n钱乃荣先生\n吴飞得 Federico Demarco\n交关别他贡献词表、权重咾啥个人\n\n还有在许箇𡍲个侬\n交所有欢喜上海闲话个人\n\nTikkun Olam \u2721\uFE0E",

        // 枚舉標題 (NaviSettings)
        "吳語學堂拼音" to "吴语学堂拼音",
        "吳語協會式" to "吴语协会式",
        "錢乃榮方案" to "钱乃荣方案",
        "新派口音" to "新派口音",
        "中派口音" to "中派口音",
        "自訂" to "自订",

        // 口音與正字法二級選單 (AccentSettingsView / OrthographySettingsView)
        "口音預設" to "口音预设",
        "正字法預設" to "正字法预设",
        "通用吳語" to "通用吴语",
        "上海話大詞典" to "上海话大词典",
        "傳教士" to "传教士",
        "新派合流" to "新派合流",
        "約一弗分" to "约一弗分",
        "-iaq 搭 -iq 合併" to "-iaq 搭 -iq 合并",
        "-iaq 搭 -iq 合併。" to "-iaq 搭 -iq 合并。",
        "月肉弗分" to "月肉弗分",
        "-iuq 搭 -ioq 合併" to "-iuq 搭 -ioq 合并",
        "-iuq 搭 -ioq 合併。" to "-iuq 搭 -ioq 合并。",
        "格割弗分" to "格割弗分",
        "-aq 搭 -eq 合併" to "-aq 搭 -eq 合并",
        "-aq 搭 -eq 合併。" to "-aq 搭 -eq 合并。",
        "齊其弗分" to "齐其弗分",
        "zhi- 搭 ji- 合併" to "zhi- 搭 ji- 合并",
        "zhi- 搭 ji- 合併。" to "zhi- 搭 ji- 合并。",
        "zi- 搭 ji- 合併" to "zi- 搭 ji- 合并",
        "zi- 搭 ji- 合併。" to "zi- 搭 ji- 合并。",
        "乾官弗分" to "干官弗分",
        "-oe 搭 -uoe 合併" to "-oe 搭 -uoe 合并",
        "-oe 搭 -uoe 合併。" to "-oe 搭 -uoe 合并。",
        "中派合流" to "中派合流",
        "衣煙弗分" to "衣烟弗分",
        "-i 搭 -ie 合併，譬如「衣」「煙」、「梯」「天」" to "-i 搭 -ie 合并，譬如「衣」「烟」、「梯」「天」",
        "-i 搭 -ie 合併，譬如「衣」「煙」、「梯」「天」。" to "-i 搭 -ie 合并，譬如「衣」「烟」、「梯」「天」。",
        "八百弗分" to "八百弗分",
        "-aeq 搭 -aq 合併（協會 -aeh / -ah），譬如「八」「百」" to "-aeq 搭 -aq 合并（协会 -aeh / -ah），譬如「八」「百」",
        "-aeq 搭 -aq 合併，譬如「八」「百」" to "-aeq 搭 -aq 合并，譬如「八」「百」",
        "-aeq 搭 -aq 合併，譬如「八」「百」。" to "-aeq 搭 -aq 合并，譬如「八」「百」。",
        "打黨弗分" to "打党弗分",
        "-an 搭 -aon 合併，譬如「打」「黨」" to "-an 搭 -aon 合并，譬如「打」「党」",
        "-an 搭 -aon 合併，譬如「打」「黨」。" to "-an 搭 -aon 合并，譬如「打」「党」。",
        "連讀搭方言擴展" to "连读搭方言扩展",
        "國骨弗分" to "国骨弗分",
        "-oq 搭 -ueq 合併，譬如「國」「骨」" to "-oq 搭 -ueq 合并，譬如「国」「骨」",
        "-oq 搭 -ueq 合併，譬如「國」「骨」。" to "-oq 搭 -ueq 合并，譬如「国」「骨」。",
        "流音容錯" to "流音容错",
        "「地上」「衣裳」裏向 zaon 弱化做 laon" to "「地上」「衣裳」里向 zaon 弱化做 laon",
        "「地上」「衣裳」裏向 zaon 弱化做 laon。" to "「地上」「衣裳」里向 zaon 弱化做 laon。",
        "弱化容錯" to "弱化容错",
        "脣音容錯" to "唇音容错",
        "來蘭弗分" to "来兰弗分",
        "-e 搭 -ae 合併，譬如「來」「蘭」" to "-e 搭 -ae 合并，譬如「来」「兰」",
        "-e 搭 -ae 合併，譬如「來」「蘭」。" to "-e 搭 -ae 合并，譬如「来」「兰」。",
        "司書弗分" to "司书弗分",
        "-y 搭 -yu 合併，譬如「司」「書」" to "-y 搭 -yu 合并，譬如「司」「书」",
        "-y 搭 -yu 合併，譬如「司」「書」。" to "-y 搭 -yu 合并，譬如「司」「书」。",
        "容許 v- 搭 w- 有條件弗分，譬如「舞 wu」「吳 vu」「維 we」" to "容许 v- 搭 w- 有条件弗分，譬如「舞 wu」「吴 vu」「维 we」",
        "容許 v- 搭 w- 有條件弗分，譬如「舞 wu」「吳 vu」「維 we」。" to "容许 v- 搭 w- 有条件弗分，譬如「舞 wu」「吴 vu」「维 we」。",
        "「謝謝」「好像」裏向 zhia 弱化做 ya" to "「谢谢」「好像」里向 zhia 弱化做 ya",
        "「謝謝」「好像」裏向 zhia 弱化做 ya。" to "「谢谢」「好像」里向 zhia 弱化做 ya。",
        "「謝謝」「好像」裏向 zia 弱化做 ya" to "「谢谢」「好像」里向 zia 弱化做 ya",
        "「謝謝」「好像」裏向 zia 弱化做 ya。" to "「谢谢」「好像」里向 zia 弱化做 ya。",
        "蘇州口音" to "苏州口音",
        "擦音後 -oe 搭 -e 有條件合併，譬如「歲 se」「最 tse」「脆 tshe」" to "擦音后 -oe 搭 -e 有条件合并，譬如「岁 se」「最 tse」「脆 tshe」",
        "擦音後 -oe 搭 -e 有條件合併，譬如「歲 se」「最 tse」「脆 tshe」。" to "擦音后 -oe 搭 -e 有条件合并，譬如「岁 se」「最 tse」「脆 tshe」。",

        // 領域詞庫包與下載管理 (DomainLexiconsView)
        "嘸沒開啟" to "呒没开启",
        "下載型拓展詞庫" to "下载型拓展词库",
        "下載" to "下载",
        "下載裏向…" to "下载里向…",
        "全部下載" to "全部下载",
        "揩脫詞庫包" to "揩脱词库包",
        "遠端詞庫伺服器" to "远端词库服务器",
        "詞庫託管位址（CDN / GitHub）" to "词库托管地址（CDN / GitHub）",
        "按需下載並開啟特定領域个拓展詞彙包（含藥品名稱、宗教、人名、電腦、科技、商業、法律、語言學、網絡熱詞），開啟後會解鎖對應个專業詞條並拉高候選排序。" to "按需下载并开启特定领域个拓展词汇包（含药品名称、宗教、人名、电脑、科技、商业、法律、语言学、网络热词），开启后会解锁对应个专业词条并拉高候选排序。",
        "按需下載並開啟特定領域个拓展詞彙包（含藥品名稱、宗教、人名、電腦、科技、商業、法律），開啟後會解鎖對應个專業詞條並拉高候選排序。" to "按需下载并开启特定领域个拓展词汇包（含药品名称、宗教、人名、电脑、科技、商业、法律），开启后会解锁对应个专业词条并拉高候选排序。",
        "宗教" to "宗教",
        "佛教、基督宗教、猶太教、道教、伊斯蘭教搭傳統術數詞彙" to "佛教、基督宗教、犹太教、道教、伊斯兰教搭传统术数词汇",
        "佛教、基督宗教、猶太教、道教、伊斯蘭教搭傳統術數詞彙。" to "佛教、基督宗教、犹太教、道教、伊斯兰教搭传统术数词汇。",
        "人名" to "人名",
        "古今歷史名人、學者、作家搭上海文化人物" to "古今历史名人、学者、作家搭上海文化人物",
        "古今歷史名人、學者、作家搭上海文化人物。" to "古今历史名人、学者、作家搭上海文化人物。",
        "電腦" to "电脑",
        "軟硬體、寫程序、網路、系統搭資料庫" to "软硬件、写程序、网络、系统搭数据库",
        "軟硬體、寫程序、網路、系統搭資料庫。" to "软硬件、写程序、网络、系统搭数据库。",
        "科技" to "科技",
        "人工智能、半導體、航太、理化生醫搭現代工程" to "人工智能、半导体、航天、理化生医搭现代工程",
        "人工智能、半導體、航太、理化生醫搭現代工程。" to "人工智能、半导体、航天、理化生医搭现代工程。",
        "商業" to "商业",
        "金融、財經、貿易、會計、投資搭企業管理" to "金融、财经、贸易、会计、投资搭企业管理",
        "金融、財經、貿易、會計、投資搭企業管理。" to "金融、财经、贸易、会计、投资搭企业管理。",
        "法律" to "法律",
        "民商法、刑法、打官司、法條術語搭司法實務" to "民商法、刑法、打官司、法条术语搭司法实务",
        "民商法、刑法、打官司、法條術語搭司法實務。" to "民商法、刑法、打官司、法条术语搭司法实务。",
        "藥品" to "药品",
        "中西藥名、抗生素、慢病藥、靶向藥搭常用醫療術語" to "中西药名、抗生素、慢病药、靶向药搭常用医疗术语",
        "中西藥名、抗生素、慢病藥、靶向藥搭常用醫療術語。" to "中西药名、抗生素、慢病药、靶向药搭常用医疗术语。",
        "語言學" to "语言学",
        "語音、音系、漢語音韻、方言調查搭句法語義術語" to "语音、音系、汉语音韵、方言调查搭句法语义术语",
        "語音、音系、漢語音韻、方言調查搭句法語義術語。" to "语音、音系、汉语音韵、方言调查搭句法语义术语。",
        "網絡熱詞" to "网络热词",
        "網路流行語、衝浪熱梗、職場黑話搭二次元詞彙" to "网络流行语、冲浪热梗、职场黑话搭二次元词汇",
        "網路流行語、衝浪熱梗、職場黑話搭二次元詞彙。" to "网络流行语、冲浪热梗、职场黑话搭二次元词汇。",
        "按需下載並開啟特定領域个拓展詞彙包（含藥品名稱、宗教、人名、電腦、科技、商業、法律、語言學、網絡熱詞），開啟後會解鎖對應个專業詞條並拉高候選排序。" to "按需下载并开启特定领域个拓展词汇包（含药品名称、宗教、人名、电脑、科技、商业、法律、语言学、网络热词），开启后会解锁对应个专业词条并拉高候选排序。",

        // 虛詞意義類別與標籤
        "在（處所／進行）" to "在（处所／进行）",
        "這（近指）" to "这（近指）",
        "那（遠指）" to "那（远指）",
        "疑問代詞" to "疑问代词",
        "位置" to "位置",
        "量詞" to "量词",
        "否定" to "否定",
        "助詞" to "助词",
        "人稱代詞" to "人称代词",
        "給予" to "给予",
        "{gheq}（量詞）" to "{gheq}（量词）",
        "{gheq}（所屬）" to "{gheq}（所属）",
        "{laon}（上面）" to "{laon}（上面）",
        "{leq/laq}" to "{leq/laq}",

        // 鍵盤與剪貼簿字串
        "選定" to "选定",
        "上海閑話" to "上海闲话",
        "確認" to "确认",
        "換行" to "换行",
        "搜尋" to "搜索",
        "前往" to "前往",
        "傳送" to "发送",
        "完成" to "完成",
        "下一個" to "下一个",
        "下一隻" to "下一只",
        "繼續" to "继续",
        "加入" to "加入",
        "路線" to "路线",
        "分詞" to "分词",
        "揩脫" to "揩脱",
        "下隻鍵盤" to "下只键盘",
        "收起候選" to "收起候选",
        "展開候選" to "展开候选",
        "返回工具列" to "返回工具列",
        "繁簡切換" to "繁简切换",
        "剪貼簿" to "剪贴板",
        "管理剪貼簿" to "管理剪贴板",
        "鉚牢" to "铆牢",
        "亨不冷打" to "亨不冷打",
        "取消鉚牢" to "取消铆牢",
        "複製記錄" to "复制记录",
        "暫時嘸沒鉚牢內容" to "暂时呒没铆牢内容",
        "撳記錄旁邊个鉚釘，常用文字就會永遠留扗箇𡍲。" to "揿记录旁边个铆钉，常用文字就会永远留扗箇𡍲。",
        "加鉚牢內容" to "加铆牢内容",
        "編輯鉚牢內容" to "编辑铆牢内容",
        "儲存" to "保存",
        "複製" to "复制",
        "編輯" to "编辑",
        "已複製到剪貼簿" to "已复制到剪贴板",
        "輸入要永遠鉚牢个常用文字（譬如地址、電郵、簽名）…" to "输入要永远铆牢个常用文字（譬如地址、电邮、签名）…",
        "鉚牢个內容永遠保存，揩脫複製記錄也弗會刪脫。" to "铆牢个内容永远保存，揩脱复制记录也弗会删脱。",
        "揩脫複製記錄" to "揩脱复制记录",
        "確認要揩脫複製記錄伐？" to "确认要揩脱复制记录伐？",
        "複製記錄會全部清空；鉚牢个內容會保留，弗會揩脫。" to "复制记录会全部清空；铆牢个内容会保留，弗会揩脱。",
        "撳一記複製，左滑好鉚牢或揩脫。" to "揿一记复制，左滑好铆牢或揩脱。",
        "收起鍵盤" to "收起键盘",
        "關閉" to "关闭",
        "暫時嘸沒複製記錄" to "暂时呒没复制记录",
        "複製過个文字會自動記扗箇𡍲，撳一記就好貼進輸入框。" to "复制过个文字会自动记扗箇𡍲，揿一记就好贴进输入框。",
        "系統攔牢跨 App 貼上，撳箇𡍲到「設定 → 從其他 App 貼上」揀「允許」" to "系统拦牢跨 App 贴上，揿箇𡍲到「设定 → 从其他 App 贴上」拣「允许」",
        "系統攔牢自動讀取，撳右邊載入，或撳箇𡍲到設定揀「允許」" to "系统拦牢自动读取，揿右边载入，或揿箇𡍲到设定拣「允许」",
        "打拼音或貼漢字速查…" to "打拼音或贴汉字速查…",
        "反查" to "反查",
        "反查普通話" to "反查普通话",
        "打漢語拼音..." to "打汉语拼音...",
        "漢語拼音" to "汉语拼音",
        "表情" to "表情",
        "顏文字" to "颜文字",
        "常用" to "常用",
        "笑面孔搭人" to "笑面孔搭人",
        "動物搭自然" to "动物搭自然",
        "喫食搭茶水" to "吃食搭茶水",
        "活動" to "活动",
        "出行搭地方" to "出行搭地方",
        "物事" to "物事",
        "符號" to "符号",
        "旗幟" to "旗帜",
        "貼上" to "贴上",
        "查" to "查",
        "嘸沒尋着搭界詞條" to "呒没寻着搭界词条"
    )

    val functionWordVariantTable: Map<String, String> = mapOf(
        // {leq he}
        "扗許" to "扗许",
        "勒海" to "勒海",
        "垃壗" to "垃𡋤",
        "勒壗" to "勒𡋤",
        "在許" to "在许",
        "來海" to "来海",
        "辣海" to "辣海",
        // {leq ke}
        "扗居" to "扗居",
        "勒該" to "勒该",
        "垃垓" to "垃垓",
        "垃該" to "垃该",
        "在居" to "在居",
        "扗該" to "扗该",
        "來該" to "来该",
        "辣蓋" to "辣盖",
        // {leq/laq}
        "在" to "在",
        "扗" to "扗",
        "勒" to "勒",
        "垃" to "垃",
        "辣" to "辣",
        // {leq laq}
        "垃拉" to "垃拉",
        "勒拉" to "勒拉",
        "在扗" to "在扗",
        "辣辣" to "辣辣",
        // {leq laon}
        "扗丄" to "扗丄",
        "勒浪" to "勒浪",
        "拉浪" to "拉浪",
        "來浪" to "来浪",
        "辣浪" to "辣浪",
        "垃埌" to "垃埌",
        // {geq}（近指）
        "箇" to "箇",
        "搿" to "搿",
        "嗰" to "嗰",
        "格" to "格",
        // {e}（遠指）
        "埃" to "埃",
        "哀" to "哀",
        // {gha li}（疑問代詞）
        "何裏" to "何里",
        "阿里" to "阿里",
        "嚡裏" to "嚡里",
        // {taeq}（位置） & {laon}（上面）
        "𡍲" to "𡍲",
        "搭" to "搭",
        "墶" to "垯",
        "丄" to "丄",
        "浪" to "浪",
        "埌" to "埌",
        // {gheq}（量詞／所屬）
        "個" to "個",
        "个" to "个",
        // 否定
        "弗" to "弗",
        "勿" to "勿",
        "覅" to "覅",
        "嫑" to "嫑",
        "嘸沒" to "呒没",
        "嘸末" to "呒末",
        // 助詞
        "伐" to "伐",
        "𠲎" to "𠲎",
        "否" to "否",
        "哇" to "哇",
        "咾" to "咾",
        "嘮" to "唠",
        "末" to "末",
        "麼" to "么",
        // 人稱代詞
        "儂" to "侬",
        "𡢿" to "𡢿",
        "阿拉" to "阿拉",
        "我拉" to "我拉",
        "㑚" to "㑚",
        "倷" to "倷",
        "伊" to "伊",
        "佢" to "佢",
        "渠" to "渠",
        // 給予
        "撥" to "拨",
        "畀" to "畀"
    )

    fun text(traditionalKey: String, script: ScriptOutput): String = when (script) {
        ScriptOutput.TRADITIONAL -> traditionalKey
        ScriptOutput.SIMPLIFIED -> uiTable[traditionalKey] ?: traditionalKey
    }

    private fun defaultPreferredLanguages(): List<String> {
        val loc = Locale.getDefault()
        val tag = loc.toLanguageTag()
        return if (tag.isNotEmpty()) listOf(tag) else emptyList()
    }

    /** 依系統語言列表決定首次安裝時的預設 App 介面字形（簡體環境預設 `SIMPLIFIED`，其餘預設 `TRADITIONAL`）。 */
    fun currentAppScript(
        preferredLanguages: List<String> = defaultPreferredLanguages()
    ): ScriptOutput {
        for (lang in preferredLanguages) {
            val lower = lang.lowercase(Locale.ROOT).replace('_', '-')
            if (lower.contains("hans") || lower == "zh-cn" || lower.startsWith("zh-cn-") || lower == "zh-sg" || lower.startsWith("zh-sg-")) {
                return ScriptOutput.SIMPLIFIED
            }
            if (lower.contains("hant") || lower == "zh-tw" || lower.startsWith("zh-tw-") ||
                lower == "zh-hk" || lower.startsWith("zh-hk-") || lower == "zh-mo" || lower.startsWith("zh-mo-")
            ) {
                return ScriptOutput.TRADITIONAL
            }
        }
        return ScriptOutput.TRADITIONAL
    }

    /** 讀取當前持久化的 App／鍵盤 UI 介面字形（「設定 → App → 介面字形」，未設定時依系統簡繁預設，與打字「輸出字形」完全脫鉤）。 */
    fun loadAppScript(
        store: KeyValueStore = NaviSettingsStore.defaults,
        preferredLanguages: List<String> = defaultPreferredLanguages()
    ): ScriptOutput {
        val raw = store.getString(NaviSettingsKey.appScript)
        if (raw == ScriptOutput.TRADITIONAL.rawValue) return ScriptOutput.TRADITIONAL
        if (raw == ScriptOutput.SIMPLIFIED.rawValue) return ScriptOutput.SIMPLIFIED
        return currentAppScript(preferredLanguages)
    }

    /** 寫入用戶扗「設定 → App → 介面字形」揀定的介面字形（不改動打字「輸出字形」`NaviSettingsKey.script`）。 */
    fun setAppScript(
        script: ScriptOutput,
        store: KeyValueStore = NaviSettingsStore.defaults
    ) {
        store.setString(NaviSettingsKey.appScript, script.rawValue)
    }

    /** 取得 App／鍵盤顯示名稱基準鍵（預設 `"Navi 輸入法"`）。 */
    fun appDisplayNameKey(
        bundleDisplayName: String? = null
    ): String {
        if (bundleDisplayName?.trim() == "Navi IME") {
            return "Navi IME"
        }
        return "Navi 輸入法"
    }

    /** 取得跟隨指定字形的 App／鍵盤顯示名稱（預設繁體 `"Navi 輸入法"`／簡體 `"Navi 输入法"`）。 */
    fun appDisplayName(
        script: ScriptOutput,
        bundleDisplayName: String? = null
    ): String = text(appDisplayNameKey(bundleDisplayName), script)

    fun functionWordVariant(canonicalVariant: String, script: ScriptOutput): String = when (script) {
        ScriptOutput.TRADITIONAL -> canonicalVariant
        ScriptOutput.SIMPLIFIED -> functionWordVariantTable[canonicalVariant] ?: canonicalVariant
    }

    data class VariantPair(val canonical: String, val display: String)

    fun displayVariants(group: FunctionWordGroup, script: ScriptOutput): List<VariantPair> {
        val seenDisplay = mutableSetOf<String>()
        val result = mutableListOf<VariantPair>()
        for (canonical in group.variants) {
            val display = functionWordVariant(canonical, script)
            if (seenDisplay.add(display)) {
                result.add(VariantPair(canonical, display))
            }
        }
        return result
    }
}
