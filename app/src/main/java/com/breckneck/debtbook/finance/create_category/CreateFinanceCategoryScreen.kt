package com.breckneck.debtbook.finance.create_category

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.breckneck.debtbook.core.ui.components.buttonPressScale
import com.breckneck.debtbook.core.ui.components.rememberButtonInteractions
import com.breckneck.debtbook.finance.categoryGlyph
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleFilterChip
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.LocalFullHeightSheet
import com.breckneck.debtbook.core.ui.components.BubbleSheetLayout
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.BubbleTextFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.spacing
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.create_category.model.emojiGroups
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.categoryColorList
import kotlinx.coroutines.launch
import org.orbitmvi.orbit.compose.collectAsState

private val errorEnterAnimation: EnterTransition = expandVertically() + fadeIn(tween(200))
private val errorExitAnimation: ExitTransition = shrinkVertically() + fadeOut(tween(150))


@Composable
fun CreateFinanceCategoryScreen(
    vm: CreateFinanceCategoryViewModel,
    hostInsets: PaddingValues,
    onBackClick: () -> Unit
) {
    val state by vm.collectAsState()
    com.breckneck.debtbook.core.navigation.RouteBackHandler(enabled = state.saving) {}

    CreateFinanceCategoryContent(
        state = state,
        hostInsets = hostInsets,
        onBackClick = onBackClick,
        onNameChange = vm::onNameChange,
        onImageSelected = vm::onImageSelected,
        onColorSelected = vm::onColorSelected,
        onSaveClick = vm::onSaveClick,
        onRetry = vm::loadCategory,
        onSelectMatch = vm::onSelectMatch,
    )
}

@Composable
fun CreateFinanceCategoryContent(
    state: CreateFinanceCategoryState,
    onBackClick: () -> Unit,
    onNameChange: (String) -> Unit,
    onImageSelected: (image: Int) -> Unit,
    onColorSelected: (color: String) -> Unit,
    onSaveClick: () -> Unit,
    hostInsets: PaddingValues = PaddingValues(0.dp),
    onRetry: () -> Unit = {},
    onSelectMatch: (FinanceCategory) -> Unit = {},
) {
    val title = if (state.editing) R.string.finance_edit_category else R.string.create_new_category
    if (state.loading || state.loadFailed) {
        com.breckneck.debtbook.core.navigation.RouteLoadingScreen(
            hostInsets, title, onBackClick,
            failed = state.loadFailed, onRetry = onRetry,
        )
        return
    }
    val spacing = MaterialTheme.spacing
    val reuse = !state.editing && state.matches.isNotEmpty()
    val nameError = if (state.isNameErrorVisible) stringResource(R.string.youmustentername) else null
    var choosingAppearance by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(0.dp),
        topBar = { BubbleTopBar(stringResource(title), onBackClick, hostInsets, backEnabled = !state.saving) },
        bottomAction = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                if (state.saveFailed) Text(stringResource(R.string.save_failed_retry), color = bubbleColors().danger)
                if (!reuse) {
                    BubbleButton(
                        onClick = {
                            if (state.categoryName.isNotBlank()) focus.clearFocus()
                            onSaveClick()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.saving && state.matches.isEmpty(),
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.finance_save_category), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
        ) {
            BubbleGroup(Modifier.padding(spacing.space16)) {
                BubbleTextFieldRow(Icons.Outlined.Edit, stringResource(R.string.name), rememberTextFieldState(state.categoryName),
                    "", !state.saving, nameError, { it.length <= 60 }, onNameChange,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                AnimatedVisibility(visible = !reuse, enter = errorEnterAnimation, exit = errorExitAnimation) {
                    Column {
                        HorizontalDivider(color = bubbleColors().border)
                        BubbleListRow(
                            modifier = Modifier.clickable(enabled = !state.saving, role = Role.Button) {
                                focus.clearFocus()
                                choosingAppearance = true
                            }.padding(12.dp),
                            leading = { CategoryPreview(state.selectedImage, state.selectedColor) },
                            trailing = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = bubbleColors().muted) },
                        ) {
                            Text(stringResource(R.string.category_appearance), color = bubbleColors().ink)
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = state.matches,
                contentKey = { it.isNotEmpty() },
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "Matching category",
            ) { matches ->
                if (matches.isNotEmpty()) {
                    CategoryNameMatch(
                        matches = matches,
                        type = state.financeCategoryState,
                        editing = state.editing,
                        enabled = !state.saving && state.matches.isNotEmpty(),
                        onSelect = onSelectMatch,
                        modifier = Modifier.padding(horizontal = spacing.space16, vertical = spacing.space8),
                    )
                }
            }
        }
    }
    if (choosingAppearance && !reuse) {
        CategoryAppearanceSheet(
            state.selectedImage, state.selectedColor, onImageSelected, onColorSelected,
            onDismiss = { choosingAppearance = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryAppearanceSheet(
    image: Int?,
    color: String?,
    onImageSelected: (Int) -> Unit,
    onColorSelected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pendingImage by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingColor by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedImage = pendingImage ?: image
    val selectedColor = pendingColor ?: color
    val initial = emojiGroups.indexOfFirst { image in it.emojis }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf<Int?>(initial) }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) target = null }
    val active by remember {
        derivedStateOf {
            target ?: if (!list.canScrollForward && list.canScrollBackward) emojiGroups.lastIndex
            else list.firstVisibleItemIndex
        }
    }
    BubbleBottomSheet(onDismiss = onDismiss, scrollState = null) { enabled, close ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxHeight < 448.dp
            BubbleSheetLayout(
                verticalPadding = 8.dp,
                gap = 10.dp,
                header = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BubbleSheetHeader(stringResource(R.string.category_appearance), close, enabled = enabled, floating = LocalFullHeightSheet.current)
                        EmojiGroupTabs(active, enabled) { index ->
                            target = index
                            scope.launch { list.animateScrollToItem(index) }
                        }
                    }
                },
                footer = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!compact) CategoryPalette(selectedColor) { if (enabled) pendingColor = it }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CategoryPreview(selectedImage, selectedColor)
                            if (compact) {
                                Box(Modifier.weight(1f)) {
                                    CategoryPalette(selectedColor) { if (enabled) pendingColor = it }
                                }
                            }
                            BubbleButton(
                                onClick = {
                                    pendingImage?.let(onImageSelected)
                                    pendingColor?.let(onColorSelected)
                                    close()
                                },
                                modifier = if (compact) Modifier else Modifier.weight(1f),
                                enabled = enabled,
                            ) { Text(stringResource(R.string.category_appearance_done)) }
                        }
                    }
                },
            ) { padding ->
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().testTag("categoryIcons"),
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(emojiGroups.size, key = { emojiGroups[it].labelResId }) { index ->
                        val group = emojiGroups[index]
                        BubbleSectionTitle(stringResource(group.labelResId))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp, end = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            group.emojis.forEach { icon ->
                                CategoryImageItem(icon, selectedImage == icon, { if (enabled) pendingImage = icon })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiGroupTabs(active: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    val tabs = rememberLazyListState(initialFirstVisibleItemIndex = active)
    LaunchedEffect(active) {
        val layout = tabs.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == active }
        if (item == null || item.offset < 0 || item.offset + item.size > layout.viewportEndOffset) {
            tabs.animateScrollToItem(active)
        }
    }
    LazyRow(
        state = tabs,
        modifier = Modifier.fillMaxWidth().testTag("emojiGroups"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(emojiGroups.size) { index ->
            BubbleFilterChip(
                label = stringResource(emojiGroups[index].labelResId),
                selected = active == index,
                enabled = enabled,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun CategoryPalette(selectedColor: String?, onSelect: (String) -> Unit) {
    val gap = 8.dp
    val diameter = 48.dp
    val initialIndex = categoryColorList.indexOf(selectedColor).coerceAtLeast(0)
    val scroll = rememberScrollState(with(LocalDensity.current) { (diameter + gap).roundToPx() * initialIndex })
    val selected = remember { BringIntoViewRequester() }
    LaunchedEffect(selectedColor) {
        if (selectedColor in categoryColorList) selected.bringIntoView()
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        categoryColorList.forEachIndexed { index, hex ->
            CategoryColorItem(
                colorHex = hex,
                label = stringResource(R.string.finance_color, index + 1),
                isSelected = selectedColor == hex,
                onClick = { onSelect(hex) },
                modifier = Modifier.size(diameter).then(
                    if (selectedColor == hex) Modifier.bringIntoViewRequester(selected) else Modifier,
                ),
            )
        }
    }
}

@Composable
private fun CategoryNameMatch(
    matches: List<FinanceCategory>,
    type: FinanceCategoryState,
    editing: Boolean,
    enabled: Boolean,
    onSelect: (FinanceCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val archived = matches.first().archived
    val message = when {
        !editing && archived && matches.size == 1 ->
            stringResource(R.string.finance_name_match_archived, matches.first().localizedName())
        !editing && archived -> stringResource(R.string.finance_name_matches_archived)
        type == FinanceCategoryState.EXPENSE -> stringResource(R.string.finance_expense_name_taken)
        else -> stringResource(R.string.finance_income_name_taken)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (editing) MaterialTheme.colorScheme.error else bubbleColors().muted,
        )
        if (!editing) {
            BubbleGroup {
                matches.forEachIndexed { index, category ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    val name = category.localizedName()
                    val action = when {
                        !archived -> stringResource(R.string.finance_use_matching_category, name)
                        matches.size > 1 -> stringResource(R.string.finance_restore_matching_category_named, name)
                        else -> stringResource(R.string.finance_restore_and_use_category)
                    }
                    BubbleListRow(
                        Modifier.clickable(enabled = enabled, role = Role.Button) { onSelect(category) }
                            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        leading = { CategoryBadge(category, Modifier.size(32.dp)) },
                    ) { Text(action, style = MaterialTheme.typography.titleSmall, color = bubbleColors().ink) }
                }
            }
        }
    }
}

@Composable
private fun CategoryPreview(selectedImage: Int?, selectedColor: String?) {
    val colors = bubbleColors()
    val background by animateColorAsState(
        selectedColor?.let { Color(it.toColorInt()) } ?: colors.fill, tween(180), label = "Category color",
    )
    Box(Modifier.size(34.dp).background(background, bubbleBadgeShape), contentAlignment = Alignment.Center) {
        AnimatedContent(targetState = selectedImage, transitionSpec = {
            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
        }, label = "Category icon") { image ->
            Text(image?.let { categoryGlyph(it) } ?: "◇", color = colors.ink)
        }
    }
}

@Composable
private fun CategoryImageItem(
    image: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val emojiString = remember(image) { categoryGlyph(image) }

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = tween(200),
        label = "imageScale"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isSelected)
            MaterialTheme.colorScheme.primary
        else
            MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(200),
        label = "imageBorder"
    )

    val interactions = rememberButtonInteractions()
    Surface(
        interactionSource = interactions,
        onClick = onClick,
        modifier = modifier.buttonPressScale(interactions)
            .size(48.dp).semantics { selected = isSelected }
            .scale(scale),
        shape = CircleShape,
        color = if (isSelected)
            bubbleColors().mint
        else
            bubbleColors().paper,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = borderColor
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = emojiString,
                fontSize = 22.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CategoryColorItem(
    colorHex: String,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val parsedColor = remember(colorHex) { Color(colorHex.toColorInt()) }
    val checkTint = remember(parsedColor) {
        if (parsedColor.luminance() > 0.4f) Color.Black else Color.White
    }

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.15f else 1f,
        animationSpec = tween(200),
        label = "colorScale"
    )

    val interactions = rememberButtonInteractions()
    Surface(
        interactionSource = interactions,
        onClick = onClick,
        modifier = modifier.buttonPressScale(interactions)
            .semantics { contentDescription = label; selected = isSelected }
            .scale(scale),
        shape = CircleShape,
        color = parsedColor,
        border = if (isSelected) BorderStroke(
            width = 2.5.dp,
            color = MaterialTheme.colorScheme.onSurface
        ) else null
    ) {
        if (isSelected) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Preview(name = "Empty (light)")
@Preview(name = "Empty (dark)", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CreateFinanceCategoryPreviewEmpty() {
    DebtBookTheme(dynamicColor = false) {
        CreateFinanceCategoryContent(
            state = CreateFinanceCategoryState.initial(),
            onBackClick = {},
            onNameChange = {},
            onImageSelected = {},
            onColorSelected = {},
            onSaveClick = {}
        )
    }
}

@Preview(name = "Filled (light)")
@Preview(name = "Filled (dark)", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CreateFinanceCategoryPreviewFilled() {
    DebtBookTheme(dynamicColor = false) {
        CreateFinanceCategoryContent(
            state = CreateFinanceCategoryState.initial().copy(
                categoryName = "Food",
                selectedImage = 0x1F37D,
                selectedColor = "#A5D6A7"
            ),
            onBackClick = {},
            onNameChange = {},
            onImageSelected = {},
            onColorSelected = {},
            onSaveClick = {}
        )
    }
}

@Preview(name = "Validation error")
@Composable
private fun CreateFinanceCategoryPreviewError() {
    DebtBookTheme(dynamicColor = false) {
        CreateFinanceCategoryContent(
            state = CreateFinanceCategoryState.initial().copy(
                isNameErrorVisible = true,
            ),
            onBackClick = {},
            onNameChange = {},
            onImageSelected = {},
            onColorSelected = {},
            onSaveClick = {}
        )
    }
}
