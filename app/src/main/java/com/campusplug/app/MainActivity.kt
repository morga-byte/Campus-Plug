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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DividerDefaults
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.TextButton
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
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue

private val Background = Color(0xFF0B0F14)
private val CardBackground = Color(0xFF151B24).copy(alpha = 0.72f)
private val Purple = Color(0xFF4F8CFF)
private val PurpleLight = Color(0xFF7AA7FF)
private val TextPrimary = Color(0xFFF5F2FA)
private val TextSecondary = Color(0xFF99949F)
private val Border = Color(0xFF45414B)
private val GlassBorder = Color.White.copy(alpha = 0.12f)

class MainActivity : ComponentActivity() {

    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        setContent {
            var showHome by remember { mutableStateOf(false) }
            var showCampusSelection by remember {
                mutableStateOf(auth.currentUser != null)
            }
            var selectedCampus by remember { mutableStateOf("") }
            var checkingCampus by remember { mutableStateOf(auth.currentUser != null) }

            LaunchedEffect(auth.currentUser?.uid) {
                val uid = auth.currentUser?.uid

                if (uid == null) {
                    checkingCampus = false
                } else {
                    FirebaseFirestore.getInstance()
                        .collection("users")
                        .document(uid)
                        .get()
                        .addOnSuccessListener { document ->
                            val campus = document.getString("university")

                            if (!campus.isNullOrBlank()) {
                                selectedCampus = campus
                                showCampusSelection = false
                                showHome = true
                            } else {
                                showCampusSelection = true
                            }

                            checkingCampus = false
                        }
                        .addOnFailureListener {
                            showCampusSelection = true
                            checkingCampus = false
                        }
                }
            }

            MaterialTheme {
                when {
                    checkingCampus -> {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = Background
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = PurpleLight
                                )
                            }
                        }
                    }

                    showHome -> {
                        CampusPlugHome(
                            auth = auth,
                            selectedCampus = selectedCampus,
                            onLogout = {
                                auth.signOut()
                                showHome = false
                                showCampusSelection = false
                            }
                        )
                    }

                    showCampusSelection -> {
                        CampusSelectionScreen(
                            onCampusSelected = { campus ->
                                selectedCampus = campus

                                auth.currentUser?.uid?.let { uid ->
                                    FirebaseFirestore.getInstance()
                                        .collection("users")
                                        .document(uid)
                                        .set(
                                            mapOf(
                                                "university" to campus,
                                                "universityId" to campus
                                            ),
                                            SetOptions.merge()
                                        )
                                }

                                showCampusSelection = false
                                showHome = true
                            }
                        )
                    }

                    else -> {
                        CampusPlugAuth(
                            auth = auth,
                            onSuccess = {
                                Toast.makeText(
                                    this,
                                    "Welcome to Campus Plug!",
                                    Toast.LENGTH_SHORT
                                ).show()
                                showCampusSelection = true
                            }
                        )
                    }
                }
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


data class CampusListing(
    val id: String = "",
    val title: String = "",
    val price: Double = 0.0,
    val category: String = "",
    val description: String = "",
    val location: String = "",
    val campus: String = "",
    val crossUniversity: Boolean = false,
    val sellerName: String = ""
)

@Composable
fun CampusPlugHome(
    auth: FirebaseAuth,
    selectedCampus: String,
    onLogout: () -> Unit
) {
    var showSellScreen by remember { mutableStateOf(false) }
    var listings by remember { mutableStateOf(emptyList<CampusListing>()) }

    DisposableEffect(Unit) {
        val listener = FirebaseFirestore.getInstance()
            .collection("listings")
            .whereArrayContains("visibleToUniversities", selectedCampus)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    listings = snapshot.documents.map { doc ->
                        CampusListing(
                            id = doc.id,
                            title = doc.getString("title") ?: "",
                            price = doc.getDouble("price") ?: 0.0,
                            category = doc.getString("category") ?: "",
                            description = doc.getString("description") ?: "",
                            location = doc.getString("location") ?: "",
                            campus = doc.getString("sellerUniversityId") ?: "",
                            crossUniversity = doc.getBoolean("crossUniversity") ?: false,
                            sellerName = doc.getString("sellerName") ?: "Student"
                        )
                    }
                }
            }

        onDispose { listener.remove() }
    }

    if (showSellScreen) {
        SellItemScreen(
            auth = auth,
            selectedCampus = selectedCampus,
            onBack = { showSellScreen = false },
            onPublished = { showSellScreen = false }
        )
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Text(
                text = "Campus Plug",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Text(
                text = "Everything campus, in one place.",
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = { showSellScreen = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Purple.copy(alpha = 0.82f)
                ),
                shape = RoundedCornerShape(18.dp),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 6.dp,
                    pressedElevation = 2.dp
                )
            ) {
                Text("Sell an Item")
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Marketplace",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (listings.isEmpty()) {
                Text(
                    text = "No products listed yet.\nBe the first to sell something!",
                    color = TextSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(listings) { listing ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp)),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = CardBackground
                            ),
                            border = BorderStroke(
                                1.dp,
                                GlassBorder
                            ),
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = 8.dp
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp)
                            ) {
                                Text(
                                    text = listing.category.uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PurpleLight
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = listing.title,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = "KSh ${"%.0f".format(listing.price)}",
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PurpleLight
                                )

                                if (listing.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = listing.description,
                                        fontSize = 14.sp,
                                        color = TextSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                Divider(
                                    color = Border
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Seller: ${listing.sellerName}",
                                        fontSize = 13.sp,
                                        color = TextSecondary
                                    )

                                    if (listing.location.isNotBlank()) {
                                        Text(
                                            text = listing.location,
                                            fontSize = 13.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            TextButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Log out")
            }
        }
    }
}

@Composable
fun SellItemScreen(
    auth: FirebaseAuth,
    selectedCampus: String,
    onBack: () -> Unit,
    onPublished: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val db = FirebaseFirestore.getInstance()
    val user = auth.currentUser

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            TextButton(onClick = onBack) {
                Text("← Back")
            }

            Text(
                text = "Sell an Item",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(18.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Product name") },
                placeholder = { Text("e.g. Samsung Galaxy A16") },
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = price,
                onValueChange = { price = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Price (KSh)") },
                placeholder = { Text("e.g. 18500") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Category") },
                placeholder = { Text("Phones, Fashion, Books, Gaming...") },
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Description") },
                placeholder = { Text("Describe the item") },
                minLines = 3
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Campus / Location") },
                placeholder = { Text("e.g. Karatina University") },
                singleLine = true
            )

            if (error != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = error!!,
                    color = Color.Red
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    val numericPrice = price.toDoubleOrNull()

                    when {
                        user == null -> error = "You must be logged in."
                        title.isBlank() -> error = "Enter the product name."
                        numericPrice == null || numericPrice < 0 -> error = "Enter a valid price."
                        category.isBlank() -> error = "Enter a category."
                        description.isBlank() -> error = "Enter a description."
                        location.isBlank() -> error = "Enter the campus/location."
                        else -> {
                            loading = true
                            error = null

                            val listing = hashMapOf(
                                "title" to title.trim(),
                                "price" to numericPrice,
                                "category" to category.trim(),
                                "description" to description.trim(),
                                "location" to location.trim(),
                                "sellerUniversityId" to selectedCampus,
                                "visibleToUniversities" to listOf(selectedCampus),
                                "crossUniversity" to false,
                                "sellerId" to user.uid,
                                "sellerName" to (
                                    user.displayName?.takeIf { it.isNotBlank() }
                                        ?: user.email
                                        ?: "Student"
                                ),
                                "sellerEmail" to (user.email ?: ""),
                                "createdAt" to FieldValue.serverTimestamp()
                            )

                            db.collection("listings")
                                .add(listing)
                                .addOnSuccessListener {
                                    loading = false
                                    onPublished()
                                }
                                .addOnFailureListener {
                                    loading = false
                                    error = it.message ?: "Could not publish listing."
                                }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Purple
                )
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = Color.White
                    )
                } else {
                    Text("Publish Listing")
                }
            }
        }
    }
}

@Composable
fun CampusSelectionScreen(
    onCampusSelected: (String) -> Unit
) {
    val campuses = listOf(
        "University of Nairobi",
        "Kenyatta University",
        "Jomo Kenyatta University of Agriculture and Technology",
        "Moi University",
        "Egerton University",
        "Maseno University",
        "Technical University of Kenya",
        "Dedan Kimathi University of Technology",
        "Strathmore University",
        "United States International University - Africa",
        "Mount Kenya University",
        "Karatina University",
        "JKUAT",
        "Kisii University",
        "Masinde Muliro University of Science and Technology",
        "Technical University of Mombasa",
        "University of Eldoret",
        "Pwani University",
        "Chuka University",
        "Meru University of Science and Technology",
        "South Eastern Kenya University",
        "Laikipia University",
        "Kabarak University",
        "Daystar University",
        "Catholic University of Eastern Africa",
        "Africa International University",
        "Kenya Methodist University",
        "Riara University",
        "Zetech University",
        "Amref International University",
        "KCA University",
        "Co-operative University of Kenya",
        "Multimedia University of Kenya",
        "Technical University of Kenya",
        "University of Embu",
        "Murang'a University of Technology",
        "Kaimosi Friends University",
        "Rongo University",
        "Taita Taveta University",
        "Tom Mboya University",
        "Kirinyaga University",
        "Garissa University",
        "Alupe University",
        "Bomet University College",
        "Tharaka University",
        "KAG East University",
        "Other"
    )

    var selectedCampus by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    val filteredCampuses = campuses.filter {
        it.contains(searchQuery, ignoreCase = true)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(60.dp))

            Text(
                text = "Campus Plug",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Choose your campus",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "We'll show you listings and services around your campus.",
                fontSize = 15.sp,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        CardBackground,
                        RoundedCornerShape(16.dp)
                    ),
                placeholder = {
                    Text(
                        "Search your university",
                        color = TextSecondary
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CardBackground,
                    unfocusedContainerColor = CardBackground,
                    focusedBorderColor = Purple.copy(alpha = 0.65f),
                    unfocusedBorderColor = GlassBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = PurpleLight
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredCampuses) { campus ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedCampus = campus
                            },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selectedCampus == campus) {
                                Purple.copy(alpha = 0.22f)
                            } else {
                                CardBackground
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (selectedCampus == campus) Purple else GlassBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selectedCampus == campus) "✓" else "○",
                                fontSize = 22.sp,
                                color = PurpleLight
                            )

                            Spacer(modifier = Modifier.width(14.dp))

                            Text(
                                text = campus,
                                fontSize = 16.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    if (selectedCampus.isNotBlank()) {
                        onCampusSelected(selectedCampus)
                    }
                },
                enabled = selectedCampus.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Purple
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Continue",
                    modifier = Modifier.padding(vertical = 6.dp),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
