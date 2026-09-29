package com.campusplug.app

import android.os.Bundle
import android.util.Patterns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth

private val Background = Color(0xFF111111)
private val CardBackground = Color(0xFF171717)
private val Purple = Color(0xFF7654C8)
private val PurpleLight = Color(0xFF9A7BE8)
private val TextPrimary = Color(0xFFF5F2FA)
private val TextSecondary = Color(0xFF99949F)
private val Border = Color(0xFF45414B)

class MainActivity : ComponentActivity() {

    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        setContent {
            MaterialTheme {
                CampusPlugAuth(
                    auth = auth,
                    onSuccess = {
                        Toast.makeText(
                            this,
                            "Welcome to Campus Plug!",
                            Toast.LENGTH_SHORT
                        ).show()

                        // TODO:
                        // Navigate to your main/home screen here.
                    }
                )
            }
        }
    }
}

@Composable
fun CampusPlugAuth(
    auth: FirebaseAuth,
    onSuccess: () -> Unit
) {
    var isCreateAccount by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {
        AnimatedContent(
            targetState = isCreateAccount,
            transitionSpec = {
                fadeIn() togetherWith fadeOut()
            },
            label = "auth_transition"
        ) { createAccount ->

            AuthScreen(
                createAccount = createAccount,
                auth = auth,
                onSwitchMode = {
                    isCreateAccount = !isCreateAccount
                },
                onSuccess = onSuccess
            )
        }
    }
}

@Composable
private fun AuthScreen(
    createAccount: Boolean,
    auth: FirebaseAuth,
    onSwitchMode: () -> Unit,
    onSuccess: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Spacer(modifier = Modifier.height(70.dp))

        // Logo
        Box(
            modifier = Modifier
                .size(70.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Purple),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "CP",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (createAccount) "Create account" else "Welcome back",
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (createAccount)
                "Join Campus Plug and connect with campus life."
            else
                "Everything campus, in one place.",
            color = TextSecondary,
            fontSize = 15.sp
        )

        Spacer(modifier = Modifier.height(38.dp))

        // Email
        AuthField(
            value = email,
            onValueChange = {
                email = it
                errorMessage = null
            },
            label = "Email",
            placeholder = "Enter your email",
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Email,
                    contentDescription = null
                )
            },
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Password
        AuthField(
            value = password,
            onValueChange = {
                password = it
                errorMessage = null
            },
            label = "Password",
            placeholder = "Enter your password",
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null
                )
            },
            trailingIcon = {
                IconButton(
                    onClick = {
                        passwordVisible = !passwordVisible
                    }
                ) {
                    Icon(
                        imageVector = if (passwordVisible)
                            Icons.Default.Lock
                        else
                            Icons.Default.Lock,
                        contentDescription = "Toggle password"
                    )
                }
            },
            visualTransformation = if (passwordVisible)
                VisualTransformation.None
            else
                PasswordVisualTransformation(),
            keyboardType = KeyboardType.Password,
            imeAction = if (createAccount)
                ImeAction.Next
            else
                ImeAction.Done
        )

        // Confirm password
        if (createAccount) {
            Spacer(modifier = Modifier.height(14.dp))

            AuthField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    errorMessage = null
                },
                label = "Confirm password",
                placeholder = "Repeat your password",
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            confirmPasswordVisible = !confirmPasswordVisible
                        }
                    ) {
                        Icon(
                            imageVector = if (confirmPasswordVisible)
                                Icons.Default.Lock
                            else
                                Icons.Default.Lock,
                            contentDescription = "Toggle password"
                        )
                    }
                },
                visualTransformation = if (confirmPasswordVisible)
                    VisualTransformation.None
                else
                    PasswordVisualTransformation(),
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            )
        }

        // Forgot password
        if (!createAccount) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Forgot password?",
                    color = PurpleLight,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable {
                        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                            errorMessage = "Enter your email first."
                            return@clickable
                        }

                        auth.sendPasswordResetEmail(email)
                            .addOnSuccessListener {
                                errorMessage = null
                            }
                            .addOnFailureListener {
                                errorMessage =
                                    it.message ?: "Unable to send reset email."
                            }
                    }
                )
            }
        }

        // Error
        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = errorMessage!!,
                color = Color(0xFFFF7777),
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Main button
        Button(
            onClick = {
                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    errorMessage = "Enter a valid email address."
                    return@Button
                }

                if (password.length < 6) {
                    errorMessage = "Password must contain at least 6 characters."
                    return@Button
                }

                if (createAccount && password != confirmPassword) {
                    errorMessage = "Passwords do not match."
                    return@Button
                }

                loading = true
                errorMessage = null

                if (createAccount) {
                    auth.createUserWithEmailAndPassword(
                        email.trim(),
                        password
                    )
                        .addOnSuccessListener {
                            loading = false
                            onSuccess()
                        }
                        .addOnFailureListener {
                            loading = false
                            errorMessage =
                                it.message ?: "Account creation failed."
                        }
                } else {
                    auth.signInWithEmailAndPassword(
                        email.trim(),
                        password
                    )
                        .addOnSuccessListener {
                            loading = false
                            onSuccess()
                        }
                        .addOnFailureListener {
                            loading = false
                            errorMessage =
                                it.message ?: "Sign in failed."
                        }
                }
            },
            enabled = !loading,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Purple,
                contentColor = Color.White
            )
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = if (createAccount)
                        "Create account"
                    else
                        "Sign in",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Divider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(Border)
            )

            Text(
                text = "  OR  ",
                color = TextSecondary,
                fontSize = 12.sp
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(Border)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Google button
    OutlinedButton(
        onClick = {
            loading = true
            errorMessage = null

            coroutineScope.launch {
                try {
                    val credentialManager = CredentialManager.create(context)

                    val googleIdOption = GetGoogleIdOption.Builder()
                        .setServerClientId(
                            context.getString(R.string.default_web_client_id)
                        )
                        .setFilterByAuthorizedAccounts(false)
                        .build()

                    val request = GetCredentialRequest.Builder()
                        .addCredentialOption(googleIdOption)
                        .build()

                    val result = credentialManager.getCredential(
                        context = context,
                        request = request
                    )

                    val credential = result.credential

                    if (
                        credential is CustomCredential &&
                        credential.type ==
                        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        val googleIdTokenCredential =
                            GoogleIdTokenCredential.createFrom(credential.data)

                        val firebaseCredential =
                            GoogleAuthProvider.getCredential(
                                googleIdTokenCredential.idToken,
                                null
                            )

                        auth.signInWithCredential(firebaseCredential)
                            .addOnSuccessListener {
                                loading = false
                                onSuccess()
                            }
                            .addOnFailureListener {
                                loading = false
                                errorMessage =
                                    it.message ?: "Google sign-in failed."
                            }
                    } else {
                        loading = false
                        errorMessage =
                            "Google sign-in was cancelled or unavailable."
                    }
                } catch (e: Exception) {
                    loading = false
                    errorMessage =
                        e.message ?: "Google sign-in failed."
                }
            }
        },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                Border
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = TextPrimary
            )
        ) {
            Text(
                text = "G",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.size(12.dp))

            Text(
                text = "Continue with Google",
                fontSize = 15.sp
            )
        }

        Spacer(modifier = Modifier.height(30.dp))

        // Switch login/register
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (createAccount)
                    "Already have an account?"
                else
                    "Don't have an account?",
                color = TextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.size(6.dp))

            Text(
                text = if (createAccount)
                    "Sign in"
                else
                    "Create one",
                color = PurpleLight,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    onSwitchMode()
                }
            )
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(label)
        },
        placeholder = {
            Text(
                text = placeholder,
                color = TextSecondary
            )
        },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        singleLine = true,
        shape = RoundedCornerShape(17.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Purple,
            unfocusedBorderColor = Border,
            focusedLabelColor = PurpleLight,
            unfocusedLabelColor = TextSecondary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = PurpleLight,
            focusedLeadingIconColor = PurpleLight,
            unfocusedLeadingIconColor = TextSecondary,
            focusedTrailingIconColor = PurpleLight,
            unfocusedTrailingIconColor = TextSecondary
        )
    )
}
