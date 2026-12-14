package com.daniyal.alienencryption.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniyal.alienencryption.ui.KeyPillStatus
import com.daniyal.alienencryption.ui.ToastMessage
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily

@Composable
fun AlienButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = false,
  compact: Boolean = false,
  enabled: Boolean = true,
  tag: String = "",
) {
  val c = LocalAlienColors.current
  val shape = RoundedCornerShape(12.dp)
  val minHeight = if (compact) 42.dp else 48.dp
  val hPad = if (compact) 12.dp else 18.dp
  val fontSize = if (compact) 14.sp else 15.sp
  val taggedModifier =
    modifier
      .minimumInteractiveComponentSize()
      .defaultMinSize(minHeight = minHeight)
      .let { if (tag.isNotEmpty()) it.testTag(tag) else it }

  if (primary) {
    Button(
      onClick = onClick,
      enabled = enabled,
      shape = shape,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = c.ac,
          contentColor = c.ai,
          disabledContainerColor = c.ac.copy(alpha = 0.55f),
          disabledContentColor = c.ai.copy(alpha = 0.7f),
        ),
      contentPadding = PaddingValues(horizontal = hPad, vertical = 8.dp),
      modifier = taggedModifier,
    ) {
      Text(
        text = text,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  } else {
    OutlinedButton(
      onClick = onClick,
      enabled = enabled,
      shape = shape,
      border = BorderStroke(1.dp, c.ln),
      colors =
        ButtonDefaults.outlinedButtonColors(
          containerColor = c.sf,
          contentColor = c.tx,
          disabledContainerColor = c.sf.copy(alpha = 0.6f),
          disabledContentColor = c.tx.copy(alpha = 0.5f),
        ),
      contentPadding = PaddingValues(horizontal = hPad, vertical = 8.dp),
      modifier = taggedModifier,
    ) {
      Text(
        text = text,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun AlienTextLinkButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  tag: String = "",
) {
  val c = LocalAlienColors.current
  TextButton(
    onClick = onClick,
    enabled = enabled,
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    colors =
      ButtonDefaults.textButtonColors(
        contentColor = c.ac,
        disabledContentColor = c.ac.copy(alpha = 0.5f),
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .defaultMinSize(minHeight = 36.dp)
        .let { if (tag.isNotEmpty()) it.testTag(tag) else it },
  ) {
    Text(
      text = text,
      fontFamily = VazirmatnFontFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = 14.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun AlienField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  readOnly: Boolean = false,
  singleLine: Boolean = false,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  masked: Boolean = false,
  blurred: Boolean = false,
  fontFamily: FontFamily = VazirmatnFontFamily,
  fontSizeSp: Int = 16,
  letterSpacingSp: Float = 0f,
  textColor: Color? = null,
  borderColorOverride: Color? = null,
  minHeight: Dp = 52.dp,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  tag: String = "",
) {
  val c = LocalAlienColors.current
  var focused by remember { mutableStateOf(false) }
  val focusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current
  val targetBorderColor =
    when {
      focused -> c.ac
      borderColorOverride != null -> borderColorOverride
      else -> c.ln
    }
  val borderColor by animateColorAsState(
    targetValue = targetBorderColor,
    animationSpec = tween(150),
    label = "field_border_color",
  )
  val borderWidth by animateDpAsState(
    targetValue = if (focused) 1.5.dp else 1.dp,
    animationSpec = tween(150),
    label = "field_border_width",
  )

  BasicTextField(
    value = value,
    onValueChange = onValueChange,
    readOnly = readOnly,
    singleLine = singleLine,
    maxLines = maxLines,
    visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
    textStyle =
      TextStyle(
        color = textColor ?: c.tx,
        fontFamily = fontFamily,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        letterSpacing = letterSpacingSp.sp,
      ),
    cursorBrush = SolidColor(c.ac),
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    modifier =
      modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = minHeight)
        .focusRequester(focusRequester)
        .onFocusChanged { focused = it.isFocused }
        .let { if (tag.isNotEmpty()) it.testTag(tag) else it },
    decorationBox = { innerTextField ->
      Box(
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
        modifier =
          Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .clip(RoundedCornerShape(12.dp))
            .background(c.fd)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .let { boxMod ->
              if (!readOnly) {
                boxMod.pointerInput(focusRequester) {
                  detectTapGestures {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                  }
                }
              } else {
                boxMod
              }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
      ) {
        if (value.isEmpty()) {
          Text(
            text = placeholder,
            color = c.mu.copy(alpha = 0.78f),
            fontFamily = fontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.45f).sp,
          )
        }
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .let { if (blurred && !focused && value.isNotEmpty()) it.blur(5.dp) else it },
        ) {
          innerTextField()
        }
      }
    },
  )
}

@Composable
fun ActiveKeyBanner(
  statusLabel: String,
  isReady: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val accentColor by animateColorAsState(
    targetValue = if (isReady) c.ok else c.ac,
    animationSpec = tween(180),
    label = "banner_accent",
  )
  val bannerBorderColor by animateColorAsState(
    targetValue = if (isReady) c.ok.copy(alpha = 0.55f) else c.ac.copy(alpha = 0.65f),
    animationSpec = tween(180),
    label = "banner_border",
  )
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = c.fd,
    border = BorderStroke(1.dp, bannerBorderColor),
    modifier =
      modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .testTag("active_key_banner"),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.16f)),
      ) {
        Icon(
          imageVector = Icons.Rounded.Key,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(16.dp),
        )
      }
      Text(
        text = statusLabel,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = c.mu,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
fun AlienSwitchRow(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  title: String,
  description: String,
  modifier: Modifier = Modifier,
  tag: String = "",
) {
  val c = LocalAlienColors.current
  val trackColor by animateColorAsState(if (checked) c.ac else c.tr, label = "track")
  val thumbOffset by animateDpAsState(
    targetValue = if (checked) 18.dp else 0.dp,
    animationSpec = spring(),
    label = "thumb",
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .toggleable(
          value = checked,
          role = Role.Switch,
          interactionSource = remember { MutableInteractionSource() },
          indication = ripple(),
          onValueChange = onCheckedChange,
        )
        .minimumInteractiveComponentSize()
        .padding(vertical = 6.dp, horizontal = 2.dp)
        .let { if (tag.isNotEmpty()) it.testTag(tag) else it },
  ) {
    Box(
      modifier =
        Modifier
          .size(width = 44.dp, height = 26.dp)
          .clip(CircleShape)
          .background(trackColor)
          .padding(3.dp),
    ) {
      Box(
        modifier =
          Modifier
            .offset(x = thumbOffset)
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.White),
      )
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
      )
      Text(
        text = description,
        color = c.mu,
        fontFamily = VazirmatnFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
      )
    }
  }
}

data class SegTabItem<T>(
  val id: T,
  val title: String,
  val subtitle: String,
  val testTag: String,
)

@Composable
fun <T> AlienSegmentedTabs(
  items: List<SegTabItem<T>>,
  selectedId: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  compactStack: Boolean = false,
) {
  val c = LocalAlienColors.current
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = c.fd,
    border = BorderStroke(1.dp, c.ln),
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items.forEach { item ->
        val selected = item.id == selectedId
        val bg by animateColorAsState(
          targetValue = if (selected) c.ac else Color.Transparent,
          animationSpec = tween(180),
          label = "seg_tab_bg",
        )
        val fg by animateColorAsState(
          targetValue = if (selected) c.ai else c.mu,
          animationSpec = tween(180),
          label = "seg_tab_fg",
        )
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            (if (compactStack) Modifier.weight(1f) else Modifier)
              .defaultMinSize(minHeight = 44.dp)
              .clip(RoundedCornerShape(9.dp))
              .background(bg)
              .clickable(
                role = Role.Tab,
                onClick = { onSelect(item.id) },
              )
              .padding(horizontal = if (compactStack) 6.dp else 16.dp, vertical = 8.dp)
              .testTag(item.testTag),
        ) {
          if (compactStack) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = item.title,
                color = fg,
                fontFamily = VazirmatnFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (item.subtitle.isNotEmpty()) {
                Text(
                  text = item.subtitle,
                  color = fg.copy(alpha = if (selected) 0.9f else 0.85f),
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 11.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          } else {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = item.title,
                color = fg,
                fontFamily = VazirmatnFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
              )
              if (item.subtitle.isNotEmpty()) {
                Text(
                  text = item.subtitle,
                  color = fg.copy(alpha = if (selected) 0.9f else 0.85f),
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 12.sp,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun KeyStatusPill(
  status: KeyPillStatus,
  notSetLabel: String,
  invalidLabel: String,
  readyLabel: String,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val (label, color) =
    when (status) {
      KeyPillStatus.NOT_SET -> notSetLabel to c.mu
      KeyPillStatus.INVALID -> invalidLabel to c.er
      KeyPillStatus.READY -> readyLabel to c.ok
    }
  val borderColor =
    when (status) {
      KeyPillStatus.NOT_SET -> c.ln
      KeyPillStatus.INVALID -> c.er
      KeyPillStatus.READY -> c.ok
    }
  Box(
    modifier =
      modifier
        .clip(CircleShape)
        .border(1.dp, borderColor, CircleShape)
        .padding(horizontal = 10.dp, vertical = 2.dp),
  ) {
    Text(
      text = label,
      color = color,
      fontFamily = VazirmatnFontFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = 12.sp,
    )
  }
}

@Composable
fun DashedFileZone(
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val strokeColor = c.ln
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .drawBehind {
          drawRoundRect(
            color = strokeColor,
            style =
              Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f),
              ),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
          )
        }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 20.dp)
        .testTag("drop_zone_button"),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = title,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = subtitle,
        color = c.mu,
        fontFamily = VazirmatnFontFamily,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
fun AlienToastOverlay(
  toast: ToastMessage?,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  AnimatedVisibility(
    visible = toast != null,
    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
    exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 2 },
    modifier = modifier,
  ) {
    if (toast != null) {
      Box(
        modifier =
          Modifier
            .widthIn(max = 360.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(if (toast.isError) c.er else c.ac),
      ) {
        Text(
          text = toast.text,
          color = c.ai,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
      }
    }
  }
}

@Composable
fun BusyOverlayWrapper(
  busy: Boolean,
  content: @Composable () -> Unit,
) {
  val c = LocalAlienColors.current
  Box {
    Box(modifier = if (busy) Modifier.alpha(0.68f) else Modifier) {
      content()
    }
    AnimatedVisibility(
      visible = busy,
      enter = fadeIn(tween(140)),
      exit = fadeOut(tween(140)),
      modifier = Modifier.matchParentSize(),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .matchParentSize()
            .let { mod ->
              if (busy) {
                mod.pointerInput(Unit) {
                  awaitPointerEventScope {
                    while (true) {
                      awaitPointerEvent().changes.forEach { it.consume() }
                    }
                  }
                }
              } else {
                mod
              }
            },
      ) {
        Surface(
          shape = CircleShape,
          color = c.sf,
          border = BorderStroke(1.dp, c.ln),
          shadowElevation = 6.dp,
        ) {
          CircularProgressIndicator(
            color = c.ac,
            strokeWidth = 3.dp,
            modifier = Modifier.padding(14.dp).size(26.dp),
          )
        }
      }
    }
  }
}

@Composable
fun AlienFooter(modifier: Modifier = Modifier) {
  val c = LocalAlienColors.current
  Text(
    text = "Made With ❤️ by Daniyal",
    color = c.mu,
    fontFamily = VazirmatnFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    textAlign = TextAlign.Center,
    modifier =
      modifier
        .fillMaxWidth()
        .padding(top = 18.dp, bottom = 6.dp)
        .testTag("app_footer_credit"),
  )
}
