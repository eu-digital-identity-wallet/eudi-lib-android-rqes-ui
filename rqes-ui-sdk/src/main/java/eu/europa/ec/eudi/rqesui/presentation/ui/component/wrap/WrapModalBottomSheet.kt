/*
 * Copyright (c) 2025 European Commission
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.europa.ec.eudi.rqesui.presentation.ui.component.wrap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.europa.ec.eudi.rqesui.infrastructure.theme.values.divider
import eu.europa.ec.eudi.rqesui.presentation.architecture.ViewEvent
import eu.europa.ec.eudi.rqesui.presentation.entities.ModalOptionUi
import eu.europa.ec.eudi.rqesui.presentation.extension.throttledClickable
import eu.europa.ec.eudi.rqesui.presentation.ui.component.AppIcons
import eu.europa.ec.eudi.rqesui.presentation.ui.component.preview.PreviewTheme
import eu.europa.ec.eudi.rqesui.presentation.ui.component.preview.ThemeModePreviews
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.HSpacer
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.SIZE_SMALL
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.SPACING_LARGE
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.SPACING_MEDIUM
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.SPACING_SMALL
import eu.europa.ec.eudi.rqesui.presentation.ui.component.utils.VSpacer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val defaultBottomSheetPadding: PaddingValues = PaddingValues(
    all = SPACING_LARGE.dp
)

private val bottomSheetDefaultBackgroundColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerLowest

private val bottomSheetDefaultTextColor: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface

/**
 * Remembers the state of a [WrapModalBottomSheet] that starts hidden and opens fully expanded,
 * never partially expanded. Opts in to Material3's experimental sheet state, as
 * [WrapModalBottomSheet] does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberWrapModalBottomSheetState(): SheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
)

/**
 * Closes the sheet with its animation. A touch interrupts that animation and would bring the sheet
 * back, so [onHidden] is called in that case too.
 *
 * @param onHidden Removes the sheet from the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun SheetState.hide(coroutineScope: CoroutineScope, onHidden: () -> Unit) {
    coroutineScope.launch { hide() }.invokeOnCompletion { onHidden() }
}

/**
 * A sheet that is opened. It is shown in full also when the animation that closed it before was
 * interrupted, because the [sheetState] then still says that the sheet is open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WrapModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState,
    shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    dragHandle: @Composable (() -> Unit) = { BottomSheetDefaultHandle() },
    sheetContent: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        dragHandle = dragHandle,
        content = sheetContent,
    )
    if (sheetState.hasExpandedState) {
        LaunchedEffect(sheetState) { sheetState.show() }
    }
}

@Composable
internal fun GenericBaseSheetContent(
    title: String,
    bodyContent: @Composable ColumnScope.() -> Unit,
    buttonsContent: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .wrapContentHeight()
            .background(color = bottomSheetDefaultBackgroundColor)
            .fillMaxWidth()
            .padding(defaultBottomSheetPadding)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                color = bottomSheetDefaultTextColor
            )
        )

        VSpacer.Small()
        bodyContent()

        buttonsContent?.let { content ->
            VSpacer.Medium()
            content.invoke()
        }
    }
}

internal data class BottomSheetTextData(
    val title: String,
    val message: String,
    val positiveButtonText: String? = null,
    val negativeButtonText: String? = null,
)

@Composable
internal fun DialogBottomSheet(
    textData: BottomSheetTextData,
    onPositiveClick: () -> Unit = {},
    onNegativeClick: () -> Unit = {},
) {
    with(textData) {
        GenericBaseSheetContent(
            title = title,
            bodyContent = {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = bottomSheetDefaultTextColor
                    )
                )
                VSpacer.Large()

                Row {
                    negativeButtonText?.let {
                        WrapButton(
                            buttonConfig = ButtonConfig(
                                type = ButtonType.SECONDARY,
                                onClick = { onNegativeClick.invoke() }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = negativeButtonText
                            )
                        }
                    }

                    HSpacer.Small()

                    positiveButtonText?.let {
                        WrapButton(
                            buttonConfig = ButtonConfig(
                                type = ButtonType.PRIMARY,
                                onClick = { onPositiveClick.invoke() }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = positiveButtonText
                            )
                        }
                    }
                }
            }
        )
    }
}

@Composable
internal fun <T : ViewEvent> BottomSheetWithOptionsList(
    textData: BottomSheetTextData,
    options: List<ModalOptionUi<T>>,
    onIndexSelected: (Int) -> Unit,
    onPositiveClick: () -> Unit = {},
    onNegativeClick: () -> Unit = {}
) {
    if (options.isNotEmpty()) {
        with(textData) {
            GenericBaseSheetContent(
                title = title,
                bodyContent = {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = bottomSheetDefaultTextColor
                        )
                    )
                    VSpacer.Medium()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.Top,
                        horizontalAlignment = Alignment.Start
                    ) {
                        OptionsList(
                            optionItems = options,
                            indexSelected = onIndexSelected
                        )
                    }
                },
                buttonsContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SPACING_SMALL.dp)
                    ) {
                        textData.negativeButtonText?.let { safeNegativeButtonText ->
                            WrapButton(
                                modifier = Modifier.weight(1f),
                                buttonConfig = ButtonConfig(
                                    type = ButtonType.SECONDARY,
                                    onClick = onNegativeClick
                                )
                            ) {
                                Text(
                                    text = safeNegativeButtonText,
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            textData.positiveButtonText?.let { safePositiveButtonText ->
                                WrapButton(
                                    modifier = Modifier.weight(1f),
                                    buttonConfig = ButtonConfig(
                                        type = ButtonType.PRIMARY,
                                        onClick = onPositiveClick
                                    )
                                ) {
                                    Text(
                                        text = safePositiveButtonText,
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun <T : ViewEvent> OptionsList(
    optionItems: List<ModalOptionUi<T>>,
    indexSelected: (Int) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(SPACING_SMALL.dp)
    ) {
        itemsIndexed(optionItems) { index, item ->

            OptionListItem(
                item = item,
                onIndexSelected = {
                    indexSelected(index)
                }
            )

            if (index < optionItems.lastIndex) {
                VSpacer.Small()
                HorizontalDivider(
                    thickness = 1.dp,
                )
            }
        }
    }
}

@Composable
private fun <T : ViewEvent> OptionListItem(
    item: ModalOptionUi<T>,
    onIndexSelected: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SIZE_SMALL.dp))
            .background(bottomSheetDefaultBackgroundColor)
            .semantics {
                item.radioButtonSelected?.let { selected = it }
            }
            .throttledClickable(role = item.radioButtonSelected?.let { Role.RadioButton }) {
                onIndexSelected()
            }
            .padding(
                horizontal = SPACING_SMALL.dp,
                vertical = SPACING_MEDIUM.dp
            ),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = item.title,
            style = MaterialTheme.typography.bodyLarge.copy(
                color = bottomSheetDefaultTextColor
            )
        )

        item.trailingIcon?.let {
            WrapIcon(
                modifier = Modifier.wrapContentWidth(),
                iconData = item.trailingIcon,
                customTint = MaterialTheme.colorScheme.primary
            )
        }

        item.radioButtonSelected?.let {
            WrapRadioButton(
                isSelected = it
            )
        }
    }
}

@Composable
private fun BottomSheetDefaultHandle() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bottomSheetDefaultBackgroundColor)
            .padding(vertical = SPACING_MEDIUM.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        WrapIcon(
            iconData = AppIcons.HandleBar,
            customTint = MaterialTheme.colorScheme.divider
        )
    }
}

@ThemeModePreviews
@Composable
private fun DialogBottomSheetPreview() {
    PreviewTheme {
        DialogBottomSheet(
            textData = BottomSheetTextData(
                title = "Title",
                message = "Message",
                positiveButtonText = "OK",
                negativeButtonText = "Cancel"
            )
        )
    }
}

private data object DummyEventForPreview : ViewEvent

@ThemeModePreviews
@Composable
private fun BottomSheetWithOptionsListPreview() {
    PreviewTheme {
        BottomSheetWithOptionsList(
            textData = BottomSheetTextData(
                title = "Title",
                message = "Message",
                positiveButtonText = "Done",
                negativeButtonText = "Cancel"
            ),
            options = buildList {
                addAll(
                    listOf(
                        ModalOptionUi(
                            title = "Option 1",
                            event = DummyEventForPreview
                        ),
                        ModalOptionUi(
                            title = "Option 2",
                            event = DummyEventForPreview,
                            radioButtonSelected = false
                        ),
                        ModalOptionUi(
                            title = "Option 3",
                            event = DummyEventForPreview,
                            radioButtonSelected = true
                        ),
                    )
                )
            },
            onIndexSelected = {}
        )
    }
}

@ThemeModePreviews
@Composable
private fun BottomSheetDefaultHandlePreview() {
    PreviewTheme {
        BottomSheetDefaultHandle()
    }
}