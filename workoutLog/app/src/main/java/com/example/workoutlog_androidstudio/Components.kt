package com.example.workoutlog_androidstudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import com.example.workoutlog_androidstudio.onboarding.TourHost
import com.example.workoutlog_androidstudio.onboarding.TourLayer
import kotlinx.coroutines.launch

@Composable
fun TagChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(AppSurfaceVariant, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = AppTextPrimary)
    }
}

@Composable
fun StatColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = AppTextPrimary)
    }
}

@Composable
fun AppBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {

    var shouldRender by remember { mutableStateOf(visible) }
    val transitionState = remember { MutableTransitionState(false) }

    if (visible) shouldRender = true

    LaunchedEffect(visible) {
        transitionState.targetState = visible
        if (!visible) {
            delay(260)
            shouldRender = false
        }
    }

    if (!shouldRender) return

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(animationSpec = tween(260)),
                exit = fadeOut(animationSpec = tween(200)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest
                        )
                )
            }
            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight },
                    animationSpec = tween(340, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(220)),
                exit = slideOutVertically(
                    targetOffsetY = { fullHeight -> fullHeight },
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(180)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppSurface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 6.dp, bottom = 14.dp)
                            .width(40.dp)
                            .height(4.dp)
                            .background(AppBorder, RoundedCornerShape(50))
                    )
                    content()
                }
            }
            // The guided tour's highlight, when it points into this sheet.
            TourLayer(TourHost.SHEET)
        }
    }
}

@Composable
fun appTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = AppTextPrimary,
    unfocusedTextColor = AppTextPrimary,
    focusedBorderColor = AppAccent,
    unfocusedBorderColor = AppBorder,
    cursorColor = AppAccent
)

@Composable
fun LoadingOrError(
    isLoading: Boolean,
    errorMessage: String?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    when {
        isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AppAccent)
            }
        }
        errorMessage != null -> {
            Box(modifier = modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(text = errorMessage, style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
            }
        }
        else -> content()
    }
}

/** What a centre pop-up's content can call: [close] fades the pop-up and
 *  the dimmed background out first, then runs the action (Cancel, Delete...). */
class CenterPopupScope internal constructor(private val onClose: (() -> Unit) -> Unit) {
    fun close(then: () -> Unit) = onClose(then)
}

/**
 * The shared frame for every centre pop-up (delete confirmations, End workout,
 * Save past workout). It dims the whole screen behind the card, the same way
 * [AppBottomSheet] does, so the pop-up stands out. The dim fades in while the
 * card fades and grows slightly into place; closing plays it in reverse.
 * Tapping the dimmed area or pressing back calls [onDismissRequest].
 */
@Composable
fun AppCenterPopup(
    onDismissRequest: () -> Unit,
    content: @Composable CenterPopupScope.() -> Unit
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) { transitionState.targetState = true }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val popupScope = remember {
        CenterPopupScope(onClose = { then ->
            if (!closing) {
                closing = true
                transitionState.targetState = false
                scope.launch {
                    delay(200)
                    then()
                }
            }
        })
    }

    Dialog(
        onDismissRequest = { popupScope.close(onDismissRequest) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(animationSpec = tween(260)),
                exit = fadeOut(animationSpec = tween(200)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { popupScope.close(onDismissRequest) }
                        )
                )
            }
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(animationSpec = tween(220)) +
                    scaleIn(initialScale = 0.92f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(180)) +
                    scaleOut(targetScale = 0.95f, animationSpec = tween(200, easing = FastOutSlowInEasing))
            ) {
                // Swallow taps on the card so they don't reach the dim behind it.
                Box(
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                ) {
                    popupScope.content()
                }
            }
            // The guided tour's highlight, when it points into this popup.
            TourLayer(TourHost.POPUP)
        }
    }
}

@Composable
fun DeleteConfirmationPopup(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirmLabel: String = "Delete"
) {
    AppCenterPopup(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(AppSurface.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                .padding(22.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = AppTextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = { close(onCancel) }, modifier = Modifier.weight(1f)) {
                    Text(text = "Cancel", color = AppTextSecondary)
                }
                Button(
                    onClick = { close(onConfirm) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppDanger, contentColor = Color.White)
                ) {
                    Text(text = confirmLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Space a toast needs to clear the floating tab bar: the bar's 16dp gap
 *  from the bottom + its 66dp height (46dp highlight + 10dp padding each
 *  side) + 14dp breathing room. */
private val TAB_BAR_CLEARANCE = 96.dp

/** A short confirmation that slides in at the bottom-right. Pass
 *  [aboveTabBar] = true on the tab screens (Home, Workouts, Profile) so it
 *  sits above the floating tab bar instead of underneath it. */
@Composable
fun BoxScope.DeletedToast(
    visible: Boolean,
    message: String,
    tint: Color = AppSuccess,
    aboveTabBar: Boolean = false
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 20.dp, bottom = if (aboveTabBar) TAB_BAR_CLEARANCE else 32.dp),
        enter = slideInHorizontally(initialOffsetX = { fullWidth -> fullWidth }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { fullWidth -> -fullWidth }) + fadeOut()
    ) {
        Row(
            modifier = Modifier
                .shadow(elevation = 10.dp, shape = RoundedCornerShape(14.dp))
                .background(AppSurface, RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.width(18.dp).height(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = AppTextPrimary)
        }
    }
}

@Composable
fun BackChevronRow(onBack: () -> Unit, tint: Color = AppAccent, label: String? = null) {
    Row(
        modifier = Modifier.clickable(onClick = onBack),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = Icons.Filled.ChevronLeft, contentDescription = "Back", tint = tint)
        if (label != null) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = tint)
        }
    }
}
