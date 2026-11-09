package com.sparecode.app.ui.auth

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import com.sparecode.app.ui.components.LoopingVideo
import com.sparecode.app.ui.components.enterUp
import com.sparecode.app.ui.components.rememberAppeared
import com.sparecode.app.ui.theme.Tangerine
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparecode.app.R
import com.sparecode.app.ui.components.AppTextField
import com.sparecode.app.ui.components.PrimaryButton
import com.sparecode.app.ui.components.SecondaryButton
import com.sparecode.app.ui.theme.LocalExtraColors

@Composable
fun AuthScreen(vm: AuthViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extra = LocalExtraColors.current
    var isSignUp by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(extra.heroStart, extra.heroEnd, MaterialTheme.colorScheme.background))),
    ) {
        LoopingVideo(R.raw.bg_signin, Modifier.fillMaxSize())
        // Keeps the headline readable over the brightest frames of the video.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.2f)),
            ),
        )
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 72.dp, bottom = 64.dp),
            ) {
                val logoScale by animateFloatAsState(
                    if (rememberAppeared(100)) 1f else 0.4f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                    label = "logo",
                )
                Box(
                    Modifier.size(64.dp).graphicsLayer { scaleX = logoScale; scaleY = logoScale; alpha = (logoScale - 0.4f) / 0.6f }
                        .background(Color.White.copy(alpha = 0.16f), MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size(72.dp)) }
                Spacer(Modifier.height(28.dp))
                Text("Unused coupons,", style = MaterialTheme.typography.displaySmall, color = Color.White, modifier = Modifier.enterUp(1, stepMillis = 120))
                Text("new owners.", style = MaterialTheme.typography.displaySmall, color = Tangerine, modifier = Modifier.enterUp(2, stepMillis = 120))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Sell the vouchers you won't use before they expire. Buy the ones you need for less.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.enterUp(3, stepMillis = 120),
                )
            }

            Surface(
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                color = MaterialTheme.colorScheme.background,
                // Springs up over the video; its rounded corners overlap the hero.
                modifier = Modifier.fillMaxWidth().offset(y = (-32).dp).enterUp(4, distance = 160.dp, stepMillis = 120),
            ) {
                Column(
                    Modifier.navigationBarsPadding().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("Sign in", "Create account").forEachIndexed { i, label ->
                            SegmentedButton(
                                selected = isSignUp == (i == 1),
                                onClick = { isSignUp = i == 1; vm.clearMessages() },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                                colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.primaryContainer),
                            ) { Text(label) }
                        }
                    }

                    SecondaryButton(
                        "Continue with Google",
                        onClick = { vm.signInWithGoogle(context) },
                        enabled = !busy,
                        leading = {
                            Icon(painterResource(R.drawable.ic_google), null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                        },
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
                        Text(
                            "or with email", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
                    }

                    AnimatedVisibility(isSignUp) {
                        AppTextField(
                            name, { name = it }, "Full name",
                            imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.Words,
                            contentType = ContentType.PersonFullName,
                        )
                    }
                    AppTextField(
                        email, { email = it }, "Email", keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next, autoCorrect = false,
                        contentType = if (isSignUp) ContentType.NewUsername + ContentType.EmailAddress else ContentType.Username + ContentType.EmailAddress,
                    )
                    val canSubmit = email.isNotBlank() && password.isNotBlank() && !busy
                    val submit = { if (isSignUp) vm.signUp(name, email, password) else vm.signIn(email, password) }
                    AppTextField(
                        password, { password = it }, "Password",
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        keyboardActions = KeyboardActions(onDone = { if (canSubmit) submit() }),
                        autoCorrect = false,
                        contentType = if (isSignUp) ContentType.NewPassword else ContentType.Password,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        supportingText = if (isSignUp) "At least 8 characters" else null,
                        trailing = {
                            TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") }
                        },
                    )

                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    notice?.let { Text(it, color = extra.success, style = MaterialTheme.typography.bodyMedium) }

                    PrimaryButton(
                        if (isSignUp) "Create account" else "Sign in",
                        onClick = { if (isSignUp) vm.signUp(name, email, password) else vm.signIn(email, password) },
                        loading = busy,
                        enabled = email.isNotBlank() && password.isNotBlank(),
                    )

                    if (!isSignUp) {
                        TextButton(onClick = { vm.resetPassword(email) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("Forgot password?")
                        }
                    }

                    val termsUrl = stringResource(R.string.terms_url)
                    val privacyUrl = stringResource(R.string.privacy_policy_url)
                    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold))
                    Text(
                        buildAnnotatedString {
                            append("By continuing you agree to our ")
                            withLink(LinkAnnotation.Url(termsUrl, linkStyle)) { append("Terms") }
                            append(" and ")
                            withLink(LinkAnnotation.Url(privacyUrl, linkStyle)) { append("Privacy Policy") }
                            append(".")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }
}
