package com.ryderdavid.hermes.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * The app's text input: a Material 3 filled text field (tonal `surfaceContainerHighest` container,
 * Compose `FilledTextFieldTokens.ContainerColor`) with rounded corners from the shape scale, no
 * underline, and a 2 dp ring (M3 `OutlinedTextFieldTokens.FocusOutlineWidth`) in [accent] while
 * focused, or in `error` while [isError]. Use it instead of `OutlinedTextField` everywhere.
 *
 * Shape: single-line fields are stadium pills (`extraLarge`); multi-line fields use `large`.
 * Composers that sit next to a round send button should pass `MaterialTheme.shapes.extraLarge`.
 * See openspec/changes/m3e-tonal-text-fields.
 */
@Composable
fun HermesTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = hermesTextFieldShape(MaterialTheme.shapes, singleLine, maxLines),
    accent: Color = MaterialTheme.colorScheme.primary,
    interactionSource: MutableInteractionSource? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = hermesTextFieldColors(accent)
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = fieldModifier(modifier, isError),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = mergedTextStyle(textStyle, colors, enabled, isError, focused),
        cursorBrush = SolidColor(if (isError) colors.errorCursorColor else colors.cursorColor),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = source,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        decorationBox = { inner ->
            Decoration(
                value, inner, enabled, singleLine, visualTransformation, source, isError,
                label, placeholder, leadingIcon, trailingIcon, prefix, suffix, supportingText,
                shape, colors, accent, focused,
            )
        },
    )
}

/** [HermesTextField] for callers that track selection (drafts, rename dialogs). */
@Composable
fun HermesTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = hermesTextFieldShape(MaterialTheme.shapes, singleLine, maxLines),
    accent: Color = MaterialTheme.colorScheme.primary,
    interactionSource: MutableInteractionSource? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = hermesTextFieldColors(accent)
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = fieldModifier(modifier, isError),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = mergedTextStyle(textStyle, colors, enabled, isError, focused),
        cursorBrush = SolidColor(if (isError) colors.errorCursorColor else colors.cursorColor),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = source,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        decorationBox = { inner ->
            Decoration(
                value.text, inner, enabled, singleLine, visualTransformation, source, isError,
                label, placeholder, leadingIcon, trailingIcon, prefix, suffix, supportingText,
                shape, colors, accent, focused,
            )
        },
    )
}

/** Stadium (`extraLarge`) for single-line fields, `large` for multi-line ones. */
fun hermesTextFieldShape(shapes: Shapes, singleLine: Boolean, maxLines: Int): Shape =
    if (singleLine || maxLines == 1) shapes.extraLarge else shapes.large

/** The ring around the container: error wins, then focus in [accent]; none at rest or disabled. */
fun hermesTextFieldRingColor(focused: Boolean, isError: Boolean, enabled: Boolean, accent: Color, error: Color): Color = when {
    !enabled -> Color.Transparent
    isError -> error
    focused -> accent
    else -> Color.Transparent
}

private val RingWidth = 2.dp // M3 OutlinedTextFieldTokens.FocusOutlineWidth

@Composable
private fun hermesTextFieldColors(accent: Color): TextFieldColors = TextFieldDefaults.colors(
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    cursorColor = accent,
    focusedLabelColor = accent,
)

private fun fieldModifier(modifier: Modifier, isError: Boolean): Modifier =
    modifier
        .then(if (isError) Modifier.semantics { error("Invalid input") } else Modifier)
        .defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = TextFieldDefaults.MinHeight)

private fun mergedTextStyle(style: TextStyle, colors: TextFieldColors, enabled: Boolean, isError: Boolean, focused: Boolean): TextStyle {
    val color = style.color.takeOrElse {
        when {
            !enabled -> colors.disabledTextColor
            isError -> colors.errorTextColor
            focused -> colors.focusedTextColor
            else -> colors.unfocusedTextColor
        }
    }
    return style.merge(TextStyle(color = color))
}

private inline fun Color.takeOrElse(block: () -> Color): Color = if (this != Color.Unspecified) this else block()

@Composable
private fun Decoration(
    value: String,
    inner: @Composable () -> Unit,
    enabled: Boolean,
    singleLine: Boolean,
    visualTransformation: VisualTransformation,
    source: MutableInteractionSource,
    isError: Boolean,
    label: (@Composable () -> Unit)?,
    placeholder: (@Composable () -> Unit)?,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    prefix: (@Composable () -> Unit)?,
    suffix: (@Composable () -> Unit)?,
    supportingText: (@Composable () -> Unit)?,
    shape: Shape,
    colors: TextFieldColors,
    accent: Color,
    focused: Boolean,
) {
    val container = when {
        !enabled -> colors.disabledContainerColor
        isError -> colors.errorContainerColor
        focused -> colors.focusedContainerColor
        else -> colors.unfocusedContainerColor
    }
    val ring by animateColorAsState(
        hermesTextFieldRingColor(focused, isError, enabled, accent, MaterialTheme.colorScheme.error),
        MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "hermesTextFieldRing",
    )
    TextFieldDefaults.DecorationBox(
        value = value,
        innerTextField = inner,
        enabled = enabled,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        interactionSource = source,
        isError = isError,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        shape = shape,
        colors = colors,
        container = {
            Box(Modifier.fillMaxSize().background(container, shape).border(RingWidth, ring, shape))
        },
    )
}
