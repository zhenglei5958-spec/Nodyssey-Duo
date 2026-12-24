# Duo Dual Side Drawers & Hot List String Resources

> Owner: `gaps-dev`
> Merge these `<string>` blocks verbatim into:
> - `ui/src/commonMain/composeResources/values/strings.xml`
> - `ui/src/commonMain/composeResources/values-en/strings.xml`
> - `ui/src/commonMain/composeResources/values-zh-rTW/strings.xml`
>
> All keys use `duo_drawer_*` or `duo_hot_*` with exact 3-locale & placeholder parity (`StringCatalogParityTest` compliant).
> Existing shared keys reused by `ui/duo/drawers`: `action_close`, `action_refresh`, `action_retry`.

---

## 1. `values/strings.xml` (Simplified Chinese)

```xml
    <!-- Duo Dual Drawers & Hot List -->
    <string name="duo_drawer_boards_title">板块导航</string>
    <string name="duo_drawer_boards_count">%1$d 个板块</string>
    <string name="duo_drawer_sort_label">排序</string>
    <string name="duo_drawer_sort_last_reply">最新回复</string>
    <string name="duo_drawer_sort_post_time">最新发布</string>
    <string name="duo_drawer_parked_header">已收纳（%1$d）</string>
    <string name="duo_drawer_front_page">综合</string>
    <string name="duo_drawer_admin_only">管理</string>
    <string name="duo_drawer_open_boards">打开板块抽屉</string>
    <string name="duo_drawer_open_hot">打开今日热榜</string>

    <string name="duo_hot_title">今日热榜</string>
    <string name="duo_hot_subtitle">基于近期公开帖子热度排序</string>
    <string name="duo_hot_tab_today">24h 热榜</string>
    <string name="duo_hot_tab_day_latest">日帖</string>
    <string name="duo_hot_tab_week">周帖</string>
    <string name="duo_hot_loading">正在计算热度榜单…</string>
    <string name="duo_hot_empty">该时间窗暂无热门帖子</string>
    <string name="duo_hot_error">热榜加载失败，点击重试</string>
    <string name="duo_hot_partial_banner">部分分页加载失败，当前为已获取帖子排行</string>
    <string name="duo_hot_unavailable">热榜数据源未就绪</string>
    <string name="duo_hot_age_minutes">%1$d分钟前</string>
    <string name="duo_hot_age_hours">%1$d小时前</string>
    <string name="duo_hot_age_days">%1$d天前</string>
    <string name="duo_hot_age_just_now">刚刚</string>
    <string name="duo_hot_rank_label">#%1$d</string>
    <string name="duo_hot_score_label">热度 %1$s</string>
    <string name="duo_hot_meta_replies">%1$d 回</string>
    <string name="duo_hot_meta_views">%1$d 阅</string>
```

---

## 2. `values-en/strings.xml` (English)

```xml
    <!-- Duo Dual Drawers & Hot List -->
    <string name="duo_drawer_boards_title">Boards</string>
    <string name="duo_drawer_boards_count">%1$d boards</string>
    <string name="duo_drawer_sort_label">Sort</string>
    <string name="duo_drawer_sort_last_reply">Latest reply</string>
    <string name="duo_drawer_sort_post_time">Newest post</string>
    <string name="duo_drawer_parked_header">Parked (%1$d)</string>
    <string name="duo_drawer_front_page">All</string>
    <string name="duo_drawer_admin_only">Admin</string>
    <string name="duo_drawer_open_boards">Open boards drawer</string>
    <string name="duo_drawer_open_hot">Open hot list</string>

    <string name="duo_hot_title">Hot List</string>
    <string name="duo_hot_subtitle">Ranked from recent public threads</string>
    <string name="duo_hot_tab_today">24h Hot</string>
    <string name="duo_hot_tab_day_latest">Day</string>
    <string name="duo_hot_tab_week">Week</string>
    <string name="duo_hot_loading">Ranking hot threads…</string>
    <string name="duo_hot_empty">No trending threads in this window</string>
    <string name="duo_hot_error">Failed to load hot list, tap to retry</string>
    <string name="duo_hot_partial_banner">Some pages failed to load; showing partial ranking</string>
    <string name="duo_hot_unavailable">Hot list source unavailable</string>
    <string name="duo_hot_age_minutes">%1$dm ago</string>
    <string name="duo_hot_age_hours">%1$dh ago</string>
    <string name="duo_hot_age_days">%1$dd ago</string>
    <string name="duo_hot_age_just_now">Just now</string>
    <string name="duo_hot_rank_label">#%1$d</string>
    <string name="duo_hot_score_label">Score %1$s</string>
    <string name="duo_hot_meta_replies">%1$d replies</string>
    <string name="duo_hot_meta_views">%1$d views</string>
```

---

## 3. `values-zh-rTW/strings.xml` (Traditional Chinese)

```xml
    <!-- Duo Dual Drawers & Hot List -->
    <string name="duo_drawer_boards_title">板塊導航</string>
    <string name="duo_drawer_boards_count">%1$d 個板塊</string>
    <string name="duo_drawer_sort_label">排序</string>
    <string name="duo_drawer_sort_last_reply">最新回覆</string>
    <string name="duo_drawer_sort_post_time">最新發布</string>
    <string name="duo_drawer_parked_header">已收納（%1$d）</string>
    <string name="duo_drawer_front_page">綜合</string>
    <string name="duo_drawer_admin_only">管理</string>
    <string name="duo_drawer_open_boards">開啟板塊抽屜</string>
    <string name="duo_drawer_open_hot">開啟今日熱榜</string>

    <string name="duo_hot_title">今日熱榜</string>
    <string name="duo_hot_subtitle">依近期公開帖子熱度排序</string>
    <string name="duo_hot_tab_today">24h 熱榜</string>
    <string name="duo_hot_tab_day_latest">日帖</string>
    <string name="duo_hot_tab_week">週帖</string>
    <string name="duo_hot_loading">正在計算熱度榜單…</string>
    <string name="duo_hot_empty">該時間窗暫無熱門帖子</string>
    <string name="duo_hot_error">熱榜載入失敗，點擊重試</string>
    <string name="duo_hot_partial_banner">部分分頁載入失敗，目前為已取得帖子排行</string>
    <string name="duo_hot_unavailable">熱榜資料來源未就緒</string>
    <string name="duo_hot_age_minutes">%1$d分鐘前</string>
    <string name="duo_hot_age_hours">%1$d小時前</string>
    <string name="duo_hot_age_days">%1$d天前</string>
    <string name="duo_hot_age_just_now">剛剛</string>
    <string name="duo_hot_rank_label">#%1$d</string>
    <string name="duo_hot_score_label">熱度 %1$s</string>
    <string name="duo_hot_meta_replies">%1$d 回</string>
    <string name="duo_hot_meta_views">%1$d 閱</string>
```

---

## 4. Public API Summary for Author C (`@bootstrap`)

Package `io.github.nodyssey.ui.duo.drawers`:

```kotlin
enum class DuoDrawerSide { NONE, LEFT_BOARDS, RIGHT_HOT }

@Stable
class DuoHomeDrawerState(initialSide: DuoDrawerSide = DuoDrawerSide.NONE) {
    val openSide: DuoDrawerSide
    val isOpen: Boolean
    suspend fun openLeft(eink: Boolean = false)
    suspend fun openRight(eink: Boolean = false)
    suspend fun close(eink: Boolean = false)
}

@Composable
fun rememberDuoHomeDrawerState(
    initialSide: DuoDrawerSide = DuoDrawerSide.NONE,
): DuoHomeDrawerState

@Composable
fun DuoHomeDualDrawerHost(
    state: DuoHomeDrawerState,
    boards: List<Board>,
    parkedBoards: List<Board>,
    selectedBoardSlug: String?,
    sort: FeedSort,
    onSelectBoard: (String?) -> Unit,
    onSelectSort: (FeedSort) -> Unit,
    hotFeedRepository: DuoHotFeedRepository?,
    onOpenPost: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDrawerProgressChange: (Float) -> Unit = {},
    content: @Composable () -> Unit,
)

@Composable
fun DuoBoardIndicatorPill(
    boardName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
)

@Composable
fun DuoHotListButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
)
```
