# Duo Gaps String Resources & Public API Contract

> Owner: `gaps-dev` (Author B)
> Merge these `<string>` blocks verbatim into:
> - `ui/src/commonMain/composeResources/values/strings.xml`
> - `ui/src/commonMain/composeResources/values-en/strings.xml`
> - `ui/src/commonMain/composeResources/values-zh-rTW/strings.xml`
>
> All keys use the `duo_gap_*` prefix with exact 3-locale & placeholder parity (`StringCatalogParityTest` compliant).
> Existing shared keys reused by `ui/duo/gaps`: `action_cancel`, `action_close`, `action_copy`, `action_delete`, `action_retry`, `action_save`.

---

## 1. `values/strings.xml` (Simplified Chinese)

```xml
    <!-- Duo Gaps -->
    <string name="duo_gap_score_badge_value">S %1$d · %2$s</string>
    <string name="duo_gap_score_badge_insufficient">S -- · 数据不足</string>
    <string name="duo_gap_score_sheet_title">账号双维参考评分</string>
    <string name="duo_gap_score_sheet_title_user">账号双维参考评分 · %1$s</string>
    <string name="duo_gap_score_combined_label">综合参考分 (S)</string>
    <string name="duo_gap_score_stability_label">账号稳定度 (C)</string>
    <string name="duo_gap_score_anomaly_label">行为异常度 (R)</string>
    <string name="duo_gap_score_formula_note">综合分 = clamp(C - 0.6 × R, 0, 100)</string>
    <string name="duo_gap_score_days_value">有效天数：%1$s 天</string>
    <string name="duo_gap_score_detail_age">账龄分：%1$d</string>
    <string name="duo_gap_score_detail_level">等级分：%1$d</string>
    <string name="duo_gap_score_detail_stars">星尘分：%1$d</string>
    <string name="duo_gap_score_detail_milestones">历史里程碑：%1$d</string>
    <string name="duo_gap_score_detail_tenure">长期活跃加成：%1$d</string>
    <string name="duo_gap_score_detail_daily_posts">日均发帖：%1$s（偏离 +%2$d）</string>
    <string name="duo_gap_score_detail_daily_comments">日均评论：%1$s（偏离 +%2$d）</string>
    <string name="duo_gap_score_detail_daily_legs">日均鸡腿：%1$s（偏离 +%2$d）</string>
    <string name="duo_gap_score_detail_age_factor">账龄权重倍率：%1$s×</string>
    <string name="duo_gap_score_detail_combo">组合异常附加：%1$d（新号 +%2$d）</string>
    <string name="duo_gap_score_band_near_zero">近零</string>
    <string name="duo_gap_score_band_very_low">极低</string>
    <string name="duo_gap_score_band_low">低</string>
    <string name="duo_gap_score_band_mild">轻度</string>
    <string name="duo_gap_score_band_moderate">中度</string>
    <string name="duo_gap_score_band_high">高</string>
    <string name="duo_gap_score_band_very_high">极高</string>
    <string name="duo_gap_score_band_insufficient">数据不足</string>
    <string name="duo_gap_score_summary_near_zero">参考分极优，风险接近零</string>
    <string name="duo_gap_score_summary_very_low">参考分优秀，风险极低</string>
    <string name="duo_gap_score_summary_low">参考分较好，风险较低</string>
    <string name="duo_gap_score_summary_mild">参考分一般，轻度风险</string>
    <string name="duo_gap_score_summary_moderate">参考分偏低，不推荐</string>
    <string name="duo_gap_score_summary_high">参考分极低，不建议</string>
    <string name="duo_gap_score_summary_very_high">参考分处于最低档，不予推荐</string>
    <string name="duo_gap_score_summary_insufficient">资料不足，暂无法形成完整评分</string>
    <string name="duo_gap_anomaly_none">未触发异常规则</string>
    <string name="duo_gap_anomaly_slight">轻微异常</string>
    <string name="duo_gap_anomaly_moderate">中等异常</string>
    <string name="duo_gap_anomaly_marked">明显异常</string>
    <string name="duo_gap_anomaly_insufficient">数据不足</string>
    <string name="duo_gap_score_warning_high_legs">日均鸡腿变化高于 50，请结合上下文判断</string>
    <string name="duo_gap_score_warning_low_activity">日均评论不足 1 条，活跃样本较少</string>
    <string name="duo_gap_score_warning_combo">触发高频发帖与评论组合规则</string>
    <string name="duo_gap_score_disclaimer">*启发式参考，非真实安全概率；不代表交易担保或欺诈认定。</string>
    <string name="duo_gap_level_badge">Lv %1$d</string>
    <string name="duo_gap_level_unknown">Lv --</string>

    <string name="duo_gap_ruling_card_title">管理与违规记录</string>
    <string name="duo_gap_ruling_loading">正在查询管理记录…</string>
    <string name="duo_gap_ruling_empty">暂无公开管理记录</string>
    <string name="duo_gap_ruling_error">查询失败，点击重试</string>
    <string name="duo_gap_ruling_error_status">管理记录查询失败（%1$d），点击重试</string>
    <string name="duo_gap_ruling_date_unknown">日期未知</string>
    <string name="duo_gap_ruling_other_action">其他管理操作</string>
    <string name="duo_gap_ruling_reason">理由：%1$s</string>
    <string name="duo_gap_ruling_sheet_title">管理记录 · %1$s</string>
    <string name="duo_gap_ruling_refresh">刷新记录</string>

    <string name="duo_gap_fold_keyword">已收起 · 命中关键字「%1$s」</string>
    <string name="duo_gap_fold_blacklist">已收起 · 黑名单用户 %1$s</string>
    <string name="duo_gap_fold_blacklist_remark">已收起 · 黑名单用户 %1$s（%2$s）</string>
    <string name="duo_gap_fold_show">显示</string>
    <string name="duo_gap_fold_hide">收起</string>
    <string name="duo_gap_badge_friend">好友</string>
    <string name="duo_gap_badge_blacklist">黑名单</string>

    <string name="duo_gap_rules_title">增强规则与关系</string>
    <string name="duo_gap_tab_keywords">关键字规则</string>
    <string name="duo_gap_tab_filter">筛选与显示</string>
    <string name="duo_gap_tab_relations">好友与黑名单</string>
    <string name="duo_gap_keywords_enable_title">启用关键字规则</string>
    <string name="duo_gap_keywords_enable_desc">支持英文/中文逗号分隔（或关系）及 /正则/flags，始终忽略大小写。主贴与好友仅高亮，不折叠或隐藏。</string>
    <string name="duo_gap_keywords_input_label">关键字或正则表达式</string>
    <string name="duo_gap_keywords_input_hint">例如：抽奖,推广 或 /out|sold/i</string>
    <string name="duo_gap_keywords_invalid_regex">正则表达式无效，保存后将被跳过</string>
    <string name="duo_gap_keywords_type_block">屏蔽</string>
    <string name="duo_gap_keywords_type_highlight">高亮</string>
    <string name="duo_gap_keywords_mode_fold">折叠</string>
    <string name="duo_gap_keywords_mode_hide">隐藏</string>
    <string name="duo_gap_keywords_add_btn">添加规则</string>
    <string name="duo_gap_keywords_update_btn">更新规则</string>
    <string name="duo_gap_keywords_empty">还没有关键字规则</string>
    <string name="duo_gap_keywords_saved">规则已保存</string>
    <string name="duo_gap_keywords_removed">规则已删除</string>
    <string name="duo_gap_keywords_label_highlight">高亮</string>
    <string name="duo_gap_keywords_label_fold">折叠</string>
    <string name="duo_gap_keywords_label_hide">隐藏</string>

    <string name="duo_gap_low_level_title">隐藏高于当前等级的锁定帖</string>
    <string name="duo_gap_low_level_desc">仅作用于帖子列表页：当帖子所需等级高于你的当前等级时自动隐藏。</string>
    <string name="duo_gap_rel_section_behavior">关系显示与默认策略</string>
    <string name="duo_gap_rel_friends_enable">启用好友高亮与豁免</string>
    <string name="duo_gap_rel_friends_enable_desc">好友的帖子与评论不受关键字折叠/隐藏影响，仅保留高亮。</string>
    <string name="duo_gap_rel_blacklist_enable">启用黑名单处理</string>
    <string name="duo_gap_rel_blacklist_default_mode">默认黑名单模式</string>
    <string name="duo_gap_rel_show_friend_btn">显示快捷加好友按钮</string>
    <string name="duo_gap_rel_show_block_btn">显示快捷拉黑按钮</string>
    <string name="duo_gap_mode_fold">折叠</string>
    <string name="duo_gap_mode_official">官方拉黑</string>
    <string name="duo_gap_mode_mark">仅标记</string>

    <string name="duo_gap_rel_search_hint">搜索精确用户名或备注</string>
    <string name="duo_gap_rel_add_friend">添加好友</string>
    <string name="duo_gap_rel_add_blacklist">添加黑名单</string>
    <string name="duo_gap_rel_export_json">导出 JSON</string>
    <string name="duo_gap_rel_import_json">导入 JSON</string>
    <string name="duo_gap_rel_friends_header">好友（%1$d）</string>
    <string name="duo_gap_rel_blacklist_header">黑名单（%1$d）</string>
    <string name="duo_gap_rel_friends_empty">暂无好友记录</string>
    <string name="duo_gap_rel_blacklist_empty">暂无黑名单记录</string>
    <string name="duo_gap_rel_edit">编辑</string>
    <string name="duo_gap_rel_dialog_friend_title">好友备注</string>
    <string name="duo_gap_rel_dialog_blacklist_title">黑名单设置</string>
    <string name="duo_gap_rel_username_label">用户名（区分大小写）</string>
    <string name="duo_gap_rel_remark_label">备注</string>
    <string name="duo_gap_rel_userid_label">用户 ID（可选，用于同步解除官方拉黑）</string>
    <string name="duo_gap_rel_exported">已复制关系数据 JSON</string>
    <string name="duo_gap_rel_import_title">导入好友与黑名单 JSON</string>
    <string name="duo_gap_rel_import_hint">粘贴导出的 JSON（兼容旧版 hide 模式自动转为官方拉黑）</string>
    <string name="duo_gap_rel_import_merge">与现有数据合并（关闭则覆盖）</string>
    <string name="duo_gap_rel_import_confirm">导入</string>
    <string name="duo_gap_rel_import_success">已导入 %1$d 条记录</string>
    <string name="duo_gap_rel_import_failed">导入失败：JSON 格式无效</string>
    <string name="duo_gap_rel_sync_failed">本地已更新，但服务器拉黑同步失败：%1$s</string>
    <string name="duo_gap_rel_no_remark">无备注</string>
    <string name="duo_gap_rel_uid_tag">UID %1$s</string>
```

---

## 2. `values-en/strings.xml` (English)

```xml
    <!-- Duo Gaps -->
    <string name="duo_gap_score_badge_value">S %1$d · %2$s</string>
    <string name="duo_gap_score_badge_insufficient">S -- · Insufficient</string>
    <string name="duo_gap_score_sheet_title">Account Reference Score</string>
    <string name="duo_gap_score_sheet_title_user">Account Reference Score · %1$s</string>
    <string name="duo_gap_score_combined_label">Combined Score (S)</string>
    <string name="duo_gap_score_stability_label">Account Stability (C)</string>
    <string name="duo_gap_score_anomaly_label">Behavior Anomaly (R)</string>
    <string name="duo_gap_score_formula_note">Combined = clamp(C - 0.6 × R, 0, 100)</string>
    <string name="duo_gap_score_days_value">Effective days: %1$s</string>
    <string name="duo_gap_score_detail_age">Age points: %1$d</string>
    <string name="duo_gap_score_detail_level">Level points: %1$d</string>
    <string name="duo_gap_score_detail_stars">Stardust points: %1$d</string>
    <string name="duo_gap_score_detail_milestones">History milestones: %1$d</string>
    <string name="duo_gap_score_detail_tenure">Tenure bonus: %1$d</string>
    <string name="duo_gap_score_detail_daily_posts">Posts/day: %1$s (dev +%2$d)</string>
    <string name="duo_gap_score_detail_daily_comments">Comments/day: %1$s (dev +%2$d)</string>
    <string name="duo_gap_score_detail_daily_legs">Coins/day: %1$s (dev +%2$d)</string>
    <string name="duo_gap_score_detail_age_factor">Age multiplier: %1$s×</string>
    <string name="duo_gap_score_detail_combo">Combo penalty: %1$d (new +%2$d)</string>
    <string name="duo_gap_score_band_near_zero">Minimal</string>
    <string name="duo_gap_score_band_very_low">Very Low</string>
    <string name="duo_gap_score_band_low">Low</string>
    <string name="duo_gap_score_band_mild">Mild</string>
    <string name="duo_gap_score_band_moderate">Moderate</string>
    <string name="duo_gap_score_band_high">High</string>
    <string name="duo_gap_score_band_very_high">Very High</string>
    <string name="duo_gap_score_band_insufficient">Insufficient</string>
    <string name="duo_gap_score_summary_near_zero">Excellent reference score, near-zero indicator</string>
    <string name="duo_gap_score_summary_very_low">Strong reference score, very low indicator</string>
    <string name="duo_gap_score_summary_low">Good reference score, low indicator</string>
    <string name="duo_gap_score_summary_mild">Average reference score, mild indicator</string>
    <string name="duo_gap_score_summary_moderate">Low reference score, not recommended</string>
    <string name="duo_gap_score_summary_high">Very low reference score, discouraged</string>
    <string name="duo_gap_score_summary_very_high">Lowest reference band, not recommended</string>
    <string name="duo_gap_score_summary_insufficient">Not enough profile data to compute a score</string>
    <string name="duo_gap_anomaly_none">No anomaly rules triggered</string>
    <string name="duo_gap_anomaly_slight">Slight anomaly</string>
    <string name="duo_gap_anomaly_moderate">Moderate anomaly</string>
    <string name="duo_gap_anomaly_marked">Marked anomaly</string>
    <string name="duo_gap_anomaly_insufficient">Insufficient data</string>
    <string name="duo_gap_score_warning_high_legs">Daily coin rate exceeds 50; review context carefully</string>
    <string name="duo_gap_score_warning_low_activity">Under 1 comment/day; limited activity sample</string>
    <string name="duo_gap_score_warning_combo">High post and comment rate combo triggered</string>
    <string name="duo_gap_score_disclaimer">*Heuristic reference only, not a real safety probability, trade guarantee, or fraud finding.</string>
    <string name="duo_gap_level_badge">Lv %1$d</string>
    <string name="duo_gap_level_unknown">Lv --</string>

    <string name="duo_gap_ruling_card_title">Moderation Records</string>
    <string name="duo_gap_ruling_loading">Loading moderation records…</string>
    <string name="duo_gap_ruling_empty">No public moderation records</string>
    <string name="duo_gap_ruling_error">Lookup failed, tap to retry</string>
    <string name="duo_gap_ruling_error_status">Lookup failed (%1$d), tap to retry</string>
    <string name="duo_gap_ruling_date_unknown">Unknown date</string>
    <string name="duo_gap_ruling_other_action">Other moderation action</string>
    <string name="duo_gap_ruling_reason">Reason: %1$s</string>
    <string name="duo_gap_ruling_sheet_title">Moderation Records · %1$s</string>
    <string name="duo_gap_ruling_refresh">Refresh records</string>

    <string name="duo_gap_fold_keyword">Collapsed · Matched “%1$s”</string>
    <string name="duo_gap_fold_blacklist">Collapsed · Blacklisted user %1$s</string>
    <string name="duo_gap_fold_blacklist_remark">Collapsed · Blacklisted user %1$s (%2$s)</string>
    <string name="duo_gap_fold_show">Show</string>
    <string name="duo_gap_fold_hide">Collapse</string>
    <string name="duo_gap_badge_friend">Friend</string>
    <string name="duo_gap_badge_blacklist">Blocked</string>

    <string name="duo_gap_rules_title">Rules &amp; Relations</string>
    <string name="duo_gap_tab_keywords">Keywords</string>
    <string name="duo_gap_tab_filter">Filters</string>
    <string name="duo_gap_tab_relations">Relations</string>
    <string name="duo_gap_keywords_enable_title">Enable keyword rules</string>
    <string name="duo_gap_keywords_enable_desc">Comma-separated OR terms (ASCII or fullwidth) or /regex/flags, always case-insensitive. Main posts and friends are highlight-only.</string>
    <string name="duo_gap_keywords_input_label">Keyword or regex</string>
    <string name="duo_gap_keywords_input_hint">e.g. giveaway,promo or /out|sold/i</string>
    <string name="duo_gap_keywords_invalid_regex">Invalid regex pattern; it will be skipped when matching</string>
    <string name="duo_gap_keywords_type_block">Suppress</string>
    <string name="duo_gap_keywords_type_highlight">Highlight</string>
    <string name="duo_gap_keywords_mode_fold">Fold</string>
    <string name="duo_gap_keywords_mode_hide">Hide</string>
    <string name="duo_gap_keywords_add_btn">Add rule</string>
    <string name="duo_gap_keywords_update_btn">Update rule</string>
    <string name="duo_gap_keywords_empty">No keyword rules yet</string>
    <string name="duo_gap_keywords_saved">Rule saved</string>
    <string name="duo_gap_keywords_removed">Rule removed</string>
    <string name="duo_gap_keywords_label_highlight">Highlight</string>
    <string name="duo_gap_keywords_label_fold">Fold</string>
    <string name="duo_gap_keywords_label_hide">Hide</string>

    <string name="duo_gap_low_level_title">Hide posts above my level</string>
    <string name="duo_gap_low_level_desc">Post list only: hides locked threads whose required level exceeds your current rank.</string>
    <string name="duo_gap_rel_section_behavior">Display &amp; Default Policy</string>
    <string name="duo_gap_rel_friends_enable">Enable friend highlight &amp; exemption</string>
    <string name="duo_gap_rel_friends_enable_desc">Friends are never folded or hidden by keyword rules; highlight still applies.</string>
    <string name="duo_gap_rel_blacklist_enable">Enable blacklist handling</string>
    <string name="duo_gap_rel_blacklist_default_mode">Default blacklist mode</string>
    <string name="duo_gap_rel_show_friend_btn">Show quick friend button</string>
    <string name="duo_gap_rel_show_block_btn">Show quick block button</string>
    <string name="duo_gap_mode_fold">Fold</string>
    <string name="duo_gap_mode_official">Official</string>
    <string name="duo_gap_mode_mark">Mark</string>

    <string name="duo_gap_rel_search_hint">Search exact username or remark</string>
    <string name="duo_gap_rel_add_friend">Add friend</string>
    <string name="duo_gap_rel_add_blacklist">Add blocked</string>
    <string name="duo_gap_rel_export_json">Export JSON</string>
    <string name="duo_gap_rel_import_json">Import JSON</string>
    <string name="duo_gap_rel_friends_header">Friends (%1$d)</string>
    <string name="duo_gap_rel_blacklist_header">Blacklist (%1$d)</string>
    <string name="duo_gap_rel_friends_empty">No friends saved</string>
    <string name="duo_gap_rel_blacklist_empty">No blacklisted users</string>
    <string name="duo_gap_rel_edit">Edit</string>
    <string name="duo_gap_rel_dialog_friend_title">Friend Remark</string>
    <string name="duo_gap_rel_dialog_blacklist_title">Blacklist Entry</string>
    <string name="duo_gap_rel_username_label">Username (case-sensitive)</string>
    <string name="duo_gap_rel_remark_label">Remark</string>
    <string name="duo_gap_rel_userid_label">User ID (optional, for official unblock sync)</string>
    <string name="duo_gap_rel_exported">Relations JSON copied to clipboard</string>
    <string name="duo_gap_rel_import_title">Import Relations JSON</string>
    <string name="duo_gap_rel_import_hint">Paste exported JSON (legacy hide mode maps to Official)</string>
    <string name="duo_gap_rel_import_merge">Merge with existing entries (off to replace)</string>
    <string name="duo_gap_rel_import_confirm">Import</string>
    <string name="duo_gap_rel_import_success">Imported %1$d entries</string>
    <string name="duo_gap_rel_import_failed">Import failed: invalid JSON</string>
    <string name="duo_gap_rel_sync_failed">Saved locally, server block sync failed: %1$s</string>
    <string name="duo_gap_rel_no_remark">No remark</string>
    <string name="duo_gap_rel_uid_tag">UID %1$s</string>
```

---

## 3. `values-zh-rTW/strings.xml` (Traditional Chinese)

```xml
    <!-- Duo Gaps -->
    <string name="duo_gap_score_badge_value">S %1$d · %2$s</string>
    <string name="duo_gap_score_badge_insufficient">S -- · 資料不足</string>
    <string name="duo_gap_score_sheet_title">帳號雙維參考評分</string>
    <string name="duo_gap_score_sheet_title_user">帳號雙維參考評分 · %1$s</string>
    <string name="duo_gap_score_combined_label">綜合參考分 (S)</string>
    <string name="duo_gap_score_stability_label">帳號穩定度 (C)</string>
    <string name="duo_gap_score_anomaly_label">行為異常度 (R)</string>
    <string name="duo_gap_score_formula_note">綜合分 = clamp(C - 0.6 × R, 0, 100)</string>
    <string name="duo_gap_score_days_value">有效天數：%1$s 天</string>
    <string name="duo_gap_score_detail_age">帳齡分：%1$d</string>
    <string name="duo_gap_score_detail_level">等級分：%1$d</string>
    <string name="duo_gap_score_detail_stars">星塵分：%1$d</string>
    <string name="duo_gap_score_detail_milestones">歷史里程碑：%1$d</string>
    <string name="duo_gap_score_detail_tenure">長期活躍加成：%1$d</string>
    <string name="duo_gap_score_detail_daily_posts">日均發帖：%1$s（偏離 +%2$d）</string>
    <string name="duo_gap_score_detail_daily_comments">日均評論：%1$s（偏離 +%2$d）</string>
    <string name="duo_gap_score_detail_daily_legs">日均雞腿：%1$s（偏離 +%2$d）</string>
    <string name="duo_gap_score_detail_age_factor">帳齡權重倍率：%1$s×</string>
    <string name="duo_gap_score_detail_combo">組合異常附加：%1$d（新號 +%2$d）</string>
    <string name="duo_gap_score_band_near_zero">近零</string>
    <string name="duo_gap_score_band_very_low">極低</string>
    <string name="duo_gap_score_band_low">低</string>
    <string name="duo_gap_score_band_mild">輕度</string>
    <string name="duo_gap_score_band_moderate">中度</string>
    <string name="duo_gap_score_band_high">高</string>
    <string name="duo_gap_score_band_very_high">極高</string>
    <string name="duo_gap_score_band_insufficient">資料不足</string>
    <string name="duo_gap_score_summary_near_zero">參考分極優，風險接近零</string>
    <string name="duo_gap_score_summary_very_low">參考分優秀，風險極低</string>
    <string name="duo_gap_score_summary_low">參考分較好，風險較低</string>
    <string name="duo_gap_score_summary_mild">參考分一般，輕度風險</string>
    <string name="duo_gap_score_summary_moderate">參考分偏低，不推薦</string>
    <string name="duo_gap_score_summary_high">參考分極低，不建議</string>
    <string name="duo_gap_score_summary_very_high">參考分處於最低檔，不予推薦</string>
    <string name="duo_gap_score_summary_insufficient">資料不足，暫無法形成完整評分</string>
    <string name="duo_gap_anomaly_none">未觸發異常規則</string>
    <string name="duo_gap_anomaly_slight">輕微異常</string>
    <string name="duo_gap_anomaly_moderate">中等異常</string>
    <string name="duo_gap_anomaly_marked">明顯異常</string>
    <string name="duo_gap_anomaly_insufficient">資料不足</string>
    <string name="duo_gap_score_warning_high_legs">日均雞腿變化高於 50，請結合上下文判斷</string>
    <string name="duo_gap_score_warning_low_activity">日均評論不足 1 則，活躍樣本較少</string>
    <string name="duo_gap_score_warning_combo">觸發高頻發帖與評論組合規則</string>
    <string name="duo_gap_score_disclaimer">*啟發式參考，非真實安全機率；不代表交易擔保或詐欺認定。</string>
    <string name="duo_gap_level_badge">Lv %1$d</string>
    <string name="duo_gap_level_unknown">Lv --</string>

    <string name="duo_gap_ruling_card_title">管理與違規記錄</string>
    <string name="duo_gap_ruling_loading">正在查詢管理記錄…</string>
    <string name="duo_gap_ruling_empty">暫無公開管理記錄</string>
    <string name="duo_gap_ruling_error">查詢失敗，點擊重試</string>
    <string name="duo_gap_ruling_error_status">管理記錄查詢失敗（%1$d），點擊重試</string>
    <string name="duo_gap_ruling_date_unknown">日期未知</string>
    <string name="duo_gap_ruling_other_action">其他管理操作</string>
    <string name="duo_gap_ruling_reason">理由：%1$s</string>
    <string name="duo_gap_ruling_sheet_title">管理記錄 · %1$s</string>
    <string name="duo_gap_ruling_refresh">重新整理記錄</string>

    <string name="duo_gap_fold_keyword">已收起 · 命中關鍵字「%1$s」</string>
    <string name="duo_gap_fold_blacklist">已收起 · 黑名單使用者 %1$s</string>
    <string name="duo_gap_fold_blacklist_remark">已收起 · 黑名單使用者 %1$s（%2$s）</string>
    <string name="duo_gap_fold_show">顯示</string>
    <string name="duo_gap_fold_hide">收起</string>
    <string name="duo_gap_badge_friend">好友</string>
    <string name="duo_gap_badge_blacklist">黑名單</string>

    <string name="duo_gap_rules_title">增強規則與關係</string>
    <string name="duo_gap_tab_keywords">關鍵字規則</string>
    <string name="duo_gap_tab_filter">篩選與顯示</string>
    <string name="duo_gap_tab_relations">好友與黑名單</string>
    <string name="duo_gap_keywords_enable_title">啟用關鍵字規則</string>
    <string name="duo_gap_keywords_enable_desc">支援英文/中文逗號分隔（或關係）及 /正則/flags，始終忽略大小寫。主貼與好友僅高亮，不摺疊或隱藏。</string>
    <string name="duo_gap_keywords_input_label">關鍵字或正則表達式</string>
    <string name="duo_gap_keywords_input_hint">例如：抽獎,推廣 或 /out|sold/i</string>
    <string name="duo_gap_keywords_invalid_regex">正則表達式無效，儲存後將被略過</string>
    <string name="duo_gap_keywords_type_block">屏蔽</string>
    <string name="duo_gap_keywords_type_highlight">高亮</string>
    <string name="duo_gap_keywords_mode_fold">摺疊</string>
    <string name="duo_gap_keywords_mode_hide">隱藏</string>
    <string name="duo_gap_keywords_add_btn">新增規則</string>
    <string name="duo_gap_keywords_update_btn">更新規則</string>
    <string name="duo_gap_keywords_empty">還沒有關鍵字規則</string>
    <string name="duo_gap_keywords_saved">規則已儲存</string>
    <string name="duo_gap_keywords_removed">規則已刪除</string>
    <string name="duo_gap_keywords_label_highlight">高亮</string>
    <string name="duo_gap_keywords_label_fold">摺疊</string>
    <string name="duo_gap_keywords_label_hide">隱藏</string>

    <string name="duo_gap_low_level_title">隱藏高於目前等級的鎖定帖</string>
    <string name="duo_gap_low_level_desc">僅作用於帖子列表頁：當帖子所需等級高於你的目前等級時自動隱藏。</string>
    <string name="duo_gap_rel_section_behavior">關係顯示與預設策略</string>
    <string name="duo_gap_rel_friends_enable">啟用好友高亮與豁免</string>
    <string name="duo_gap_rel_friends_enable_desc">好友的帖子與評論不受關鍵字摺疊/隱藏影響，僅保留高亮。</string>
    <string name="duo_gap_rel_blacklist_enable">啟用黑名單處理</string>
    <string name="duo_gap_rel_blacklist_default_mode">預設黑名單模式</string>
    <string name="duo_gap_rel_show_friend_btn">顯示快捷加好友按鈕</string>
    <string name="duo_gap_rel_show_block_btn">顯示快捷封鎖按鈕</string>
    <string name="duo_gap_mode_fold">摺疊</string>
    <string name="duo_gap_mode_official">官方封鎖</string>
    <string name="duo_gap_mode_mark">僅標記</string>

    <string name="duo_gap_rel_search_hint">搜尋精確使用者名稱或備註</string>
    <string name="duo_gap_rel_add_friend">新增好友</string>
    <string name="duo_gap_rel_add_blacklist">新增黑名單</string>
    <string name="duo_gap_rel_export_json">匯出 JSON</string>
    <string name="duo_gap_rel_import_json">匯入 JSON</string>
    <string name="duo_gap_rel_friends_header">好友（%1$d）</string>
    <string name="duo_gap_rel_blacklist_header">黑名單（%1$d）</string>
    <string name="duo_gap_rel_friends_empty">暫無好友記錄</string>
    <string name="duo_gap_rel_blacklist_empty">暫無黑名單記錄</string>
    <string name="duo_gap_rel_edit">編輯</string>
    <string name="duo_gap_rel_dialog_friend_title">好友備註</string>
    <string name="duo_gap_rel_dialog_blacklist_title">黑名單設定</string>
    <string name="duo_gap_rel_username_label">使用者名稱（區分大小寫）</string>
    <string name="duo_gap_rel_remark_label">備註</string>
    <string name="duo_gap_rel_userid_label">使用者 ID（選填，用於同步解除官方封鎖）</string>
    <string name="duo_gap_rel_exported">已複製關係資料 JSON</string>
    <string name="duo_gap_rel_import_title">匯入好友與黑名單 JSON</string>
    <string name="duo_gap_rel_import_hint">貼上匯出的 JSON（相容舊版 hide 模式自動轉為官方封鎖）</string>
    <string name="duo_gap_rel_import_merge">與現有資料合併（關閉則覆蓋）</string>
    <string name="duo_gap_rel_import_confirm">匯入</string>
    <string name="duo_gap_rel_import_success">已匯入 %1$d 筆記錄</string>
    <string name="duo_gap_rel_import_failed">匯入失敗：JSON 格式無效</string>
    <string name="duo_gap_rel_sync_failed">本地已更新，但伺服器封鎖同步失敗：%1$s</string>
    <string name="duo_gap_rel_no_remark">無備註</string>
    <string name="duo_gap_rel_uid_tag">UID %1$s</string>
```

---

## 4. Public API Summary for Author C (`@bootstrap`)

### Package `io.github.nodyssey.duo.gaps` (`:shared`)
- `DuoHttpFetcher` (`suspend fun get(url: String, timeoutMs: Int = 10_000): DuoHttpResult`) — wire with cookie-less OkHttp client respecting proxy/DoH/ECH.
- `DuoKeyValueStore` (`suspend fun read(key: String): String?`, `suspend fun write(key: String, value: String)`) — wire with DataStore (`Preferences`).
- `DuoBlockListSync` (`suspend fun blockUser(username: String): Result<Unit>`, `suspend fun unblockUser(userId: String): Result<Unit>`) — wire with `/api/block-list/{add,del}` (default `NoOpDuoBlockListSync`).
- `DuoRulingsRepository(fetcher: DuoHttpFetcher, clock: AppClock = AppClock.System)`
  - `suspend fun fetch(username: String, forceRefresh: Boolean = false): DuoRulingsResult`
  - `suspend fun invalidate(username: String)`, `suspend fun clearCache()`
- `DuoAccountScorer`
  - `fun evaluate(input: DuoAccountMetricsInput, nowMillis: Long): DuoAccountAssessment`
  - `fun parseAccountInfoJson(rawJson: String): DuoAccountMetricsInput?`
- `DuoGapsStore(keyValueStore: DuoKeyValueStore, blockListSync: DuoBlockListSync = NoOpDuoBlockListSync, clock: AppClock = AppClock.System)`
  - Call `store.load()` once on startup (or screen launch).
  - StateFlows: `isLoaded`, `keywordFilterEnabled`, `keywordRules`, `compiledRules`, `lowLevelHideEnabled`, `relations`.
  - Helpers: `evaluateContent(text, scope, authorUsername): DuoKeywordMatchResult`, `shouldHidePostByRank(needRank, myRank): Boolean`.
  - CRUD: `setKeywordFilterEnabled`, `addOrUpdateRule`, `removeRule`, `replaceRules`, `setLowLevelHideEnabled`, `addOrUpdateFriend`, `removeFriend`, `addOrUpdateBlacklist`, `setBlacklistMode`, `removeBlacklist`, `updateRelationSettings`, `exportRelationsJson`, `importRelationsJson`, `flush`.

### Package `io.github.nodyssey.ui.duo.gaps` (`:ui`)
- `DuoScoreBadge(assessment: DuoAccountAssessment, modifier: Modifier = Modifier, showSheetOnTap: Boolean = true, username: String? = null, onClick: (() -> Unit)? = null)`
- `DuoLevelBadge(level: Int?, modifier: Modifier = Modifier)`
- `DuoScoreDetailSheet(assessment: DuoAccountAssessment, onDismiss: () -> Unit, username: String? = null)`
- `DuoRulingsCard(username: String, repository: DuoRulingsRepository, modifier: Modifier = Modifier, autoLoad: Boolean = true)`
- `DuoRulingsSheet(username: String, repository: DuoRulingsRepository, onDismiss: () -> Unit)`
- `DuoRulesScreen(store: DuoGapsStore, onBack: () -> Unit, modifier: Modifier = Modifier)`
- Feed / comment filter helpers (`DuoFeedFilter.kt`):
  - `duoShouldHidePostRow(store: DuoGapsStore, title: String, authorUsername: String?, lockLevel: Int?, myRank: Int?): Boolean`
  - `buildDuoHighlightedText(text: String, ranges: List<DuoTextRange>, highlightColorHex: String? = null): AnnotatedString`
  - `duoHighlightContainerColor(): Color`
  - `DuoKeywordFoldBar(matchedPatterns: List<String>, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier)`
  - `DuoBlacklistFoldBar(username: String, remark: String, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier)`
  - `DuoFriendBadge(remark: String = "", highlightHex: String? = null, modifier: Modifier = Modifier)`
  - `DuoBlacklistBadge(remark: String = "", modifier: Modifier = Modifier)`
  - `duoAuthorNameColor(isFriend: Boolean, isBlacklistedMarked: Boolean, friendHighlightHex: String? = null, darkTheme: Boolean = false): Color?`
