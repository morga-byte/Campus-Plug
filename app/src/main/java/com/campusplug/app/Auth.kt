package com.campusplug.app

import android.util.Patterns
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

@Composable
fun CampusPlugAuth(auth: FirebaseAuth, onSuccess: () -> Unit) {
    var createAccount by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize().glassBackdrop(), color = androidx.compose.ui.graphics.Color.Transparent) {
        AnimatedContent(
            targetState = createAccount,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "auth_mode"
        ) { create ->
            AuthForm(
                createAccount = create,
                auth = auth,
                onSwitch = { createAccount = !createAccount },
                onSuccess = onSuccess
            )
        }
    }
}

private fun friendly(msg: String?): String = when {
    msg == null -> "Something went wrong. Try again."
    msg.contains("supplied auth credential", true) ||
        msg.contains("password is invalid", true) ||
        msg.contains("no user record", true) -> "Wrong email or password."
    msg.contains("already in use", true) -> "That email already has an account. Sign in instead."
    msg.contains("network", true) -> "No internet connection. Check your data and try again."
    else -> msg
}

@Composable
private fun AuthForm(
    createAccount: Boolean,
    auth: FirebaseAuth,
    onSwitch: () -> Unit,
    onSuccess: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun submit() {
        val e = email.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
            error = "Enter a valid email address."
            return
        }
        if (password.length < 6) {
            error = "Use a password with at least 6 characters."
            return
        }
        if (createAccount && password != confirm) {
            error = "The two passwords don't match."
            return
        }
        loading = true
        error = null
        val task = if (createAccount) {
            auth.createUserWithEmailAndPassword(e, password)
        } else {
            auth.signInWithEmailAndPassword(e, password)
        }
        task
            .addOnSuccessListener {
                if (createAccount) {
                    auth.currentUser?.sendEmailVerification()
                    toast("Check your email to verify your address.")
                }
                loading = false
                onSuccess()
            }
            .addOnFailureListener {
                loading = false
                error = friendly(it.message)
            }
    }

    fun googleSignIn() {
        loading = true
        error = null
        scope.launch {
            try {
                val manager = CredentialManager.create(context)
                val option = GetGoogleIdOption.Builder()
                    .setServerClientId(context.getString(R.string.default_web_client_id))
                    .setFilterByAuthorizedAccounts(false)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(option)
                    .build()
                val result = manager.getCredential(context = context, request = request)
                val cred = result.credential

                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val google = GoogleIdTokenCredential.createFrom(cred.data)
                    val firebase = GoogleAuthProvider.getCredential(google.idToken, null)
                    auth.signInWithCredential(firebase)
                        .addOnSuccessListener {
                            loading = false
                            onSuccess()
                        }
                        .addOnFailureListener {
                            loading = false
                            error = friendly(it.message)
                        }
                } else {
                    loading = false
                    error = "Google sign-in was cancelled."
                }
            } catch (e: Exception) {
                loading = false
                error = friendly(e.message)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(48.dp))
        LogoMark(52.dp)
        Spacer(Modifier.height(28.dp))
        Text(
            if (createAccount) "Create your account" else "Sign in",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            letterSpacing = (-0.5).sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (createAccount) "Buy and sell with students on your campus."
            else "Pick up where you left off.",
            color = TextSecondary,
            fontSize = 15.sp
        )
        Spacer(Modifier.height(30.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Email") },
            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password") },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(if (showPassword) "Hide" else "Show", color = PurpleLight, fontSize = 13.sp)
                }
            },
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (createAccount) ImeAction.Next else ImeAction.Done
            ),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )

        if (createAccount) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Confirm password") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors()
            )
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    if (!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                        error = "Type your email above first, then tap Forgot password."
                    } else {
                        auth.sendPasswordResetEmail(email.trim())
                            .addOnSuccessListener {
                                Toast.makeText(context, "Reset link sent. Check your email.", Toast.LENGTH_LONG).show()
                            }
                            .addOnFailureListener { error = friendly(it.message) }
                    }
                }) { Text("Forgot password?", color = PurpleLight, fontSize = 13.sp) }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error!!,
                color = Danger,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Danger.copy(alpha = 0.12f))
                    .padding(12.dp)
            )
        }

        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            text = if (createAccount) "Create account" else "Sign in",
            onClick = { submit() },
            modifier = Modifier.fillMaxWidth(),
            loading = loading
        )

        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(1.dp).background(Border))
            Text("  or  ", color = TextSecondary, fontSize = 12.sp)
            Box(Modifier.weight(1f).height(1.dp).background(Border))
        }
        Spacer(Modifier.height(20.dp))

        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(shape)
                .border(1.dp, Border, shape)
                .clickable(enabled = !loading) { googleSignIn() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("G", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.width(12.dp))
            Text("Continue with Google", color = TextPrimary, fontSize = 15.sp)
        }

        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                if (createAccount) "Already have an account?" else "New to Campus Plug?",
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (createAccount) "Sign in" else "Create an account",
                color = PurpleLight,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onSwitch() }
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}
