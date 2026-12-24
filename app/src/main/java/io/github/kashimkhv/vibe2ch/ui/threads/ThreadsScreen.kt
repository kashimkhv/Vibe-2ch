package io.github.kashimkhv.vibe2ch.ui.threads

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import io.github.kashimkhv.vibe2ch.domain.ThreadSort
import io.github.kashimkhv.vibe2ch.domain.model.Attachment
import io.github.kashimkhv.vibe2ch.domain.model.ThreadSummary
import io.github.kashimkhv.vibe2ch.ui.components.dvachShadow
import io.github.kashimkhv.vibe2ch.ui.components.dvachTopAppBarColors
import io.github.kashimkhv.vibe2ch.ui.components.AttachmentThumbsRow
import io.github.kashimkhv.vibe2ch.ui.components.DvachScrollbar
import io.github.kashimkhv.vibe2ch.ui.components.PrefetchThumbnails
import io.github.kashimkhv.vibe2ch.ui.components.rememberWallClock
import io.github.kashimkhv.vibe2ch.ui.components.EmptyBox
import io.github.kashimkhv.vibe2ch.ui.components.ErrorBox
import io.github.kashimkhv.vibe2ch.ui.components.HtmlText
import io.github.kashimkhv.vibe2ch.ui.components.LoadingBox
import io.github.kashimkhv.vibe2ch.util.filesLabel
import io.github.kashimkhv.vibe2ch.util.formatCount
import io.github.kashimkhv.vibe2ch.util.formatPostTime
import io.github.kashimkhv.vibe2ch.util.postsLabel
import io.github.kashimkhv.vibe2ch.util.postsPerHourExactLabel
import io.github.kashimkhv.vibe2ch.util.postsPerHourLabel
import io.github.kashimkhv.vibe2ch.util.THUMBNAIL_LIST_BASE_SIDE_DP
import io.github.kashimkhv.vibe2ch.util.listThumbnailSide
import io.github.kashimkhv.vibe2ch.util.stripHtml
import io.github.kashimkhv.vibe2ch.util.thumbnailRowGap

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ThreadsScreen(
    onBack: () -> Unit,
    onThreadClick: (boardId: String, boardName: String, threadNum: Int) -> Unit,
    onOpenMedia: (Attachment) -> Unit = {},
    /** Создать новый тред на этой доске: открывает форму поста. */
    onCreateThread: () -> Unit = {},
    viewModel: ThreadsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Треды в выбранном порядке; сам список в состоянии всегда движковый.
    val threads = state.orderedThreads
    var sortDialog by remember { mutableStateOf(false) }
    // Одно время на всю ленту: относительные подписи обновляются вместе.
    val nowMillis = rememberWallClock(state.relativeDates)

    // Открыли просмотрщик картинки прямо из ленты. Вернувшись оттуда, тред
    // никто не читал и не бампал, поэтому тихий refresh на возврате не нужен:
    // он переставил бы карточки по свежему бампу и сбил место прокрутки.
    var returningFromMedia by rememberSaveable { mutableStateOf(false) }

    // Плейлист просмотрщика общий на приложение. Возврат из галереи в список
    // не должен влиять на тред, который откроют позже: забываем, до чего
    // долистали, — прокрутка к «последнему файлу» нужна только в треде.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.discardMediaSwipe()
        if (shouldQuietRefreshOnResume(returningFromMedia)) {
            // Возврат из треда (и из настроек): тихо подтягиваем первую
            // страницу — счётчики постов, порядок по бампу, умершие треды.
            // Спиннера и ошибок тут нет: при сбое лента остаётся прежней.
            scope.launch { viewModel.refreshQuietly() }
        }
        returningFromMedia = false
    }

    // Обновление — это новая лента с первой страницы, поэтому сначала наверх:
    // иначе список остался бы на прежней позиции и сразу догрузил бы всё обратно.
    val refreshFromTop: () -> Unit = {
        scope.launch { listState.scrollToItem(0) }
        viewModel.refresh()
    }

    // Бесконечная лента: страница догружается, когда до конца остаётся
    // пара карточек, — без кнопок «вперёд/назад» и без ожидания у пустого места.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                if (lastVisible >= threads.size - LOAD_MORE_PREFETCH) {
                    viewModel.loadMore()
                }
            }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = dvachTopAppBarColors(),
                // Шапка чуть выступает над списком — как app bar в старом Material.
                modifier = Modifier.dvachShadow(),
                title = {
                    Column {
                        Text("/${state.boardId}/", fontFamily = FontFamily.Monospace)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.boardName.isNotBlank()) {
                                Text(
                                    text = state.boardName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    // Имя ужимается первым: активность доски должна
                                    // остаться видимой при длинном названии.
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            state.postsPerHour?.let { rate ->
                                Text(
                                    text = buildString {
                                        if (state.boardName.isNotBlank()) append(" · ")
                                        // «≈» — только у своей оценки по странице:
                                        // число движка считается по всей доске.
                                        if (state.postsPerHourIsEstimate) {
                                            append("≈ ")
                                            append(postsPerHourLabel(rate))
                                        } else {
                                            append(postsPerHourExactLabel(rate))
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { sortDialog = true }) {
                        Icon(
                            Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Сортировка тредов",
                            // Выбранный порядок, отличный от движкового, видно по цвету:
                            // список уже отсортирован, и это не должно быть сюрпризом.
                            tint = if (state.sort != ThreadSort.BUMP) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = onCreateThread) {
                        Icon(Icons.Default.Add, contentDescription = "Создать тред")
                    }
                    IconButton(onClick = refreshFromTop) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (state.isLoading && state.threads.isNotEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            when {
                state.isLoading && state.threads.isEmpty() -> LoadingBox()
                state.error != null && state.threads.isEmpty() ->
                    ErrorBox(message = state.error.orEmpty(), onRetry = viewModel::refresh)
                state.threads.isEmpty() -> EmptyBox("На доске пока нет тредов")
                // Всё, что было на доске, скрыто: пустой экран без подсказки
                // выглядел бы как сломанная загрузка.
                threads.isEmpty() -> EmptyBox(
                    "Все треды на доске скрыты. Вернуть их можно в настройках — " +
                        "раздел «Лента», пункт «Скрытые треды».",
                )
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    // Превью следующих карточек грузим заранее: при быстром флинге
                    // список успевает уехать раньше, чем картинки попросят сами.
                    PrefetchThumbnails(
                        listState = listState,
                        urlsOf = { index ->
                            threads.getOrNull(index)?.attachments
                                ?.take(THUMBNAILS_IN_LIST)
                                ?.map { it.thumbnailUrl }
                                .orEmpty()
                        },
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items = threads, key = { it.num }) { thread ->
                            ThreadCard(
                                thread = thread,
                                listThumbnailScalePercent = state.listThumbnailScalePercent,
                                enlargeFewListThumbnails = state.enlargeFewListThumbnails,
                                autoRevealSpoilers = state.autoRevealSpoilers,
                                cropThumbnails = state.cropThumbnails,
                                thumbnailBackground = state.thumbnailBackground,
                                textMargins = state.textMarginsDp.dp,
                                relativeDates = state.relativeDates,
                                nowMillis = nowMillis,
                                onClick = {
                                    onThreadClick(thread.boardId, state.boardName, thread.num)
                                },
                                onHide = { viewModel.hide(thread) },
                                onOpenAttachment = { file ->
                                    viewModel.prepareMedia(thread, file)
                                    returningFromMedia = true
                                    onOpenMedia(file)
                                },
                            )
                        }
                        item(key = "threads-footer") {
                            ListFooter(
                                isLoadingMore = state.isLoadingMore,
                                loadMoreError = state.loadMoreError,
                                canGoNext = state.canGoNext,
                                onRetry = { viewModel.loadMore(force = true) },
                            )
                        }
                    }

                    // Полоса прокрутки поверх списка: правый край экрана.
                    DvachScrollbar(
                        state = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (sortDialog) {
        ThreadSortDialog(
            sort = state.sort,
            ascending = state.sortAscending,
            onSelect = { sort, ascending ->
                viewModel.setSort(sort, ascending)
                // Порядок поменялся — список переставляется целиком: остаться
                // на прежней позиции значило бы показать середину нового порядка.
                scope.launch { listState.scrollToItem(0) }
            },
            onReset = {
                viewModel.setSort(ThreadSort.BUMP)
                sortDialog = false
            },
            onDismiss = { sortDialog = false },
        )
    }
}

/** Сколько карточек остаётся до конца, когда начинается догрузка. */
private const val LOAD_MORE_PREFETCH = 3

/**
 * Нужно ли тихо обновлять ленту при возврате на экран. Возврат из просмотрщика
 * картинок, открытого из ленты, не обновляет список: тред не открывали, и
 * перестановка по бампу только сбила бы место прокрутки.
 */
internal fun shouldQuietRefreshOnResume(returningFromMedia: Boolean): Boolean = !returningFromMedia

/** Низ списка: спиннер догрузки, кнопка повтора после ошибки или «конец списка». */
@Composable
private fun ListFooter(
    isLoadingMore: Boolean,
    loadMoreError: String?,
    canGoNext: Boolean,
    onRetry: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
    ) {
        when {
            loadMoreError != null -> TextButton(onClick = onRetry) {
                Text("Не удалось загрузить — повторить")
            }
            isLoadingMore -> CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(26.dp),
            )
            !canGoNext -> Text(
                text = "Конец списка",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> Text(
                text = "Загружаем ещё…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Сколько превью ОП-поста показывать в списке; остальные — в плашке «+N». */
private const val THUMBNAILS_IN_LIST = 4

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadCard(
    thread: ThreadSummary,
    listThumbnailScalePercent: Int,
    enlargeFewListThumbnails: Boolean,
    autoRevealSpoilers: Boolean,
    cropThumbnails: Boolean,
    thumbnailBackground: Boolean,
    textMargins: Dp,
    relativeDates: Boolean,
    nowMillis: Long,
    onClick: () -> Unit,
    onHide: () -> Unit,
    onOpenAttachment: (Attachment) -> Unit,
) {
    val plainComment = remember(thread.commentHtml) { stripHtml(thread.commentHtml) }
    val subject = thread.subject.trim()
    val showSubject = subject.isNotBlank() && !plainComment.startsWith(subject, ignoreCase = true)
    var menuOpen by remember { mutableStateOf(false) }

    // Строка списка — плоская, во всю ширину, с разделителем снизу:
    // карточек со скруглением в старом Material не было.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                )
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Шапка карточки: слева имя ОП-поста, справа дата и номер треда —
            // так же, как в шапке поста в самом треде.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = thread.name.ifBlank { "Аноним" },
                    style = MaterialTheme.typography.labelLarge,
                    // Имя в карточке — ник ОП-поста. В самом треде он тоже
                    // жирный: это структурное выделение, а не настройка роли.
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(
                        text = formatPostTime(
                            timestampSeconds = thread.timestamp,
                            fallback = thread.date,
                            relative = relativeDates,
                            nowMillis = nowMillis,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Text(
                        text = thread.num.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Превью ОП-поста — тот же компонент, что и в треде: квадратные ячейки,
            // картинка заполняет их целиком или вписывается — по настройке.
            // В списке показываем не больше четырёх (остальные в плашке «+N»),
            // иначе карточка занимает весь экран. Размер ячейки один на все
            // карточки: его задаёт настройка, а вписывается ряд за счёт
            // промежутка (крупный масштаб переносит превью на вторую строку,
            // но размер остаётся прежним). Если вложений меньше трёх, ячейка
            // вдвое крупнее — одинокая картинка не оставляет полстроки пустой.
            if (thread.attachments.isNotEmpty()) {
                BoxWithConstraints {
                    val side = listThumbnailSide(
                        baseDp = THUMBNAIL_LIST_BASE_SIDE_DP,
                        percent = listThumbnailScalePercent,
                        fileCount = thread.attachments.size,
                        enlargeFew = enlargeFewListThumbnails,
                    )
                    val visible = minOf(thread.attachments.size, THUMBNAILS_IN_LIST)
                    val gap = thumbnailRowGap(
                        sideDp = side,
                        availableDp = maxWidth.value.toInt(),
                        visible = visible,
                    )
                    AttachmentThumbsRow(
                        files = thread.attachments,
                        side = side.dp,
                        maxVisible = THUMBNAILS_IN_LIST,
                        gap = gap.dp,
                        crop = cropThumbnails,
                        background = thumbnailBackground,
                        onClick = onOpenAttachment,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showSubject) {
                    Text(
                        text = thread.subject.ifBlank { "Без темы" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            start = textMargins,
                            end = textMargins,
                        ),
                    )
                }
                HtmlText(
                    html = thread.commentHtml,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    linksEnabled = false,
                    autoRevealSpoilers = autoRevealSpoilers,
                    modifier = Modifier.padding(
                        start = textMargins,
                        end = textMargins,
                    ),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = postsLabel(thread.postsCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (thread.filesCount > 0) {
                        Text(
                            text = filesLabel(thread.filesCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (thread.views > 0) {
                        Text(
                            text = "${formatCount(thread.views)} просм.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (thread.isSticky || thread.isEndless) {
                        // Иконка как у закреплённых досок: цветом темы, вместо
                        // ещё одной текстовой метки в начале строки.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                // Бамп-лимит — тоже закреп, но по другой причине:
                                // тред набрал лимит постов и больше не бампает.
                                text = if (thread.isEndless) "бамп-лимит" else "закреплён",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (thread.isClosed) {
                        Text(
                            text = "закрыт",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        // Долгое нажатие на карточку: контекстное меню из одного действия.
        // Скрытый тред пропадает из ленты доски, но остаётся в базе — вернуть
        // его можно в настройках («Лента» → «Скрытые треды»).
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Скрыть тред") },
                leadingIcon = {
                    Icon(Icons.Default.VisibilityOff, contentDescription = null)
                },
                onClick = {
                    menuOpen = false
                    onHide()
                },
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}
