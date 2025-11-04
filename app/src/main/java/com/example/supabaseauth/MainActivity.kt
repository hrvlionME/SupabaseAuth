package com.example.supabaseauth

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.example.supabaseauth.ui.theme.SupabaseCourseTheme
import com.example.supabaseauth.ui.theme.black
import com.example.supabaseauth.ui.theme.blue
import com.example.supabaseauth.ui.theme.darkBlue
import com.example.supabaseauth.ui.theme.darkGray
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.util.UUID

/* ---------------------------------------------------------- */
/*  Data model (profiles)                                     */
/* ---------------------------------------------------------- */

@Serializable
data class Profile(
    val id: String,
    val username: String? = null,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

/* ---------------------------------------------------------- */
/*  Activity                                                  */
/* ---------------------------------------------------------- */

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SupabaseCourseTheme {
                val context = LocalContext.current
                val authManager = remember { AuthManager(context) }

                var userEmail by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(Unit) {
                    userEmail = authManager.getCurrentUserEmail()
                }

                if (userEmail != null) {
                    LoggedInScreen(
                        email = userEmail!!,
                        userId = authManager.getCurrentUserId().orEmpty(),
                        onLogout = {
                            runBlocking { authManager.logout() }
                            userEmail = null
                        }
                    )
                } else {
                    RegisterScreen(
                        authManager = authManager,
                        onAuthSuccess = {
                            userEmail = authManager.getCurrentUserEmail()
                        }
                    )
                }
            }
        }
    }
}

/* ---------------------------------------------------------- */
/*  UI: Screens + Widgets                                     */
/* ---------------------------------------------------------- */

@Composable
fun RegisterScreen(
    authManager: AuthManager,
    onAuthSuccess: () -> Unit
) {
    var emailValue by remember { mutableStateOf("") }
    var passwordValue by remember { mutableStateOf("") }

    var emailError by remember { mutableStateOf<String?>(null) }
    var passError by remember { mutableStateOf<String?>(null) }
    var infoLine by remember { mutableStateOf<String?>(null) }

    var isSigningUp by remember { mutableStateOf(false) }
    var isLoggingIn by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    fun isValidEmail(s: String): Boolean =
        android.util.Patterns.EMAIL_ADDRESS.matcher(s).matches()

    fun validateFields(): Boolean {
        emailError = when {
            emailValue.isBlank() -> "Email is required"
            !isValidEmail(emailValue) -> "Invalid email format"
            else -> null
        }
        passError = when {
            passwordValue.isBlank() -> "Password is required"
            passwordValue.length < 6 -> "Minimum 6 characters"
            else -> null
        }
        return emailError == null && passError == null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(black),
        contentAlignment = Alignment.TopCenter
    ) {
        Gradient()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .padding(top = 110.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RegisterHeader()

            Spacer(modifier = Modifier.height(40.dp))

            /* Google Sign-In */
            GoogleSignInButton(
                enabled = !isSigningUp && !isLoggingIn && !isGoogleLoading,
                loading = isGoogleLoading,
            ) {
                infoLine = null
                isGoogleLoading = true
                authManager.loginGoogleUser()
                    .onEach { result ->
                        isGoogleLoading = false
                        when (result) {
                            is AuthResponse.Success -> {
                                infoLine = "Logged in with Google!"
                                onAuthSuccess()
                            }
                            is AuthResponse.Error -> {
                                infoLine = result.message ?: "Google login failed"
                            }
                        }
                    }
                    .launchIn(scope)
            }

            /* Divider "Or" */
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 30.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.2f))
                )
                Text(
                    text = "Or",
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.2f))
                )
            }

            /* Email */
            Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                Text("Email", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                TextField(
                    value = emailValue,
                    onValueChange = { emailValue = it; emailError = null },
                    placeholder = {
                        Text("john.doe@example.com", color = Color.White.copy(alpha = 0.7f))
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = TextFieldDefaults.colors(
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = darkGray,
                        unfocusedContainerColor = darkGray
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                emailError?.let {
                    Text(it, color = Color(0xFFFF6B6B), style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            /* Password */
            Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                Text("Password", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                TextField(
                    value = passwordValue,
                    onValueChange = { passwordValue = it; passError = null },
                    placeholder = {
                        Text("Enter your password", color = Color.White.copy(alpha = 0.7f))
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(10.dp),
                    colors = TextFieldDefaults.colors(
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = darkGray,
                        unfocusedContainerColor = darkGray
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                passError?.let {
                    Text(it, color = Color(0xFFFF6B6B), style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(modifier = Modifier.height(35.dp))

            /* Sign up */
            Button(
                onClick = {
                    if (!validateFields()) return@Button
                    infoLine = null
                    isSigningUp = true
                    authManager.signUpWithEmail(emailValue.trim(), passwordValue.trim())
                        .onEach { result ->
                            isSigningUp = false
                            when (result) {
                                is AuthResponse.Success -> {
                                    infoLine = "Registered successfully!"
                                    onAuthSuccess()
                                }
                                is AuthResponse.Error -> {
                                    infoLine = result.message ?: "Registration failed"
                                }
                            }
                        }
                        .launchIn(scope) // <-- use scope
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSigningUp && !isLoggingIn && !isGoogleLoading
            ) {
                if (isSigningUp) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.Black
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(text = "Sign up", color = Color.Black, modifier = Modifier.padding(vertical = 4.dp))
            }

            Spacer(modifier = Modifier.height(16.dp))

            /* Log in */
            Button(
                onClick = {
                    if (!validateFields()) return@Button
                    infoLine = null
                    isLoggingIn = true
                    authManager.signInWithEmail(emailValue.trim(), passwordValue.trim())
                        .onEach { result ->
                            isLoggingIn = false
                            when (result) {
                                is AuthResponse.Success -> {
                                    infoLine = "Logged in!"
                                    onAuthSuccess()
                                }
                                is AuthResponse.Error -> {
                                    infoLine = result.message ?: "Login failed"
                                }
                            }
                        }
                        .launchIn(scope) // <-- use scope
                },
                colors = ButtonDefaults.buttonColors(containerColor = blue),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSigningUp && !isLoggingIn && !isGoogleLoading
            ) {
                if (isLoggingIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(text = "Log in", color = Color.White)
            }

            /* Info line */
            infoLine?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(it, color = Color.White.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun GoogleSignInButton(
    enabled: Boolean,
    loading: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled
    ) {
        Image(
            painter = painterResource(R.drawable.ic_google),
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text = "Sign In With Google", color = Color.White, modifier = Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun RegisterHeader() {
    Text("Create An Account", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(8.dp))
    Text("Enter your personal data to create an account", style = MaterialTheme.typography.bodyMedium, color = Color.White)
}

@Composable
fun Gradient() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.35f)
            .background(Brush.verticalGradient(listOf(blue, darkBlue, black)))
    )
}

@Composable
fun LoggedInScreen(
    email: String,
    userId: String,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val authManager = remember { AuthManager(context) }

    var profile by remember { mutableStateOf<Profile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(userId) {
        loading = true
        error = null
        try {
            authManager.ensureMyProfileExists()
            profile = authManager.fetchMyProfile()
        } catch (e: Exception) {
            error = e.localizedMessage ?: "Failed to load profile"
        } finally {
            loading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(black),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color.White)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text("Welcome!", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text("Email: $email", color = Color.White)
                Text("User ID: $userId", color = Color.White)

                Spacer(Modifier.height(20.dp))

                if (error != null) {
                    Text(error!!, color = Color(0xFFFF6B6B))
                }

                ElevatedCard(
                    colors = CardDefaults.elevatedCardColors(containerColor = darkGray),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Profile (profiles)", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("username: ${profile?.username ?: "—"}", color = Color.White)
                        Text("full_name: ${profile?.fullName ?: "—"}", color = Color.White)
                        Text("avatar_url: ${profile?.avatarUrl ?: "—"}", color = Color.White)
                        Text("updated_at: ${profile?.updatedAt ?: "—"}", color = Color.White)
                    }
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = {
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                profile = authManager.fetchMyProfile()
                            } catch (e: Exception) {
                                error = e.localizedMessage
                            } finally {
                                loading = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = blue),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Refresh Profile", color = Color.White)
                }

                Spacer(Modifier.height(28.dp))

                Button(
                    onClick = onLogout,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Log out", color = Color.White)
                }
            }
        }
    }
}

/* ---------------------------------------------------------- */
/*  Auth + Profiles helper layer                              */
/* ---------------------------------------------------------- */

sealed interface AuthResponse {
    data object Success : AuthResponse
    data class Error(val message: String?) : AuthResponse
}

class AuthManager(private val context: Context) {

    private val supabase = createSupabaseClient(
        supabaseUrl = "https://dzkydltpsdagkogridvv.supabase.co",
        supabaseKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImR6a3lkbHRwc2RhZ2tvZ3JpZHZ2Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3NjIwMTYxNjMsImV4cCI6MjA3NzU5MjE2M30.nrJMl4sziM6SG1_ojJCvlJdvj3e_5KL5P_mKxEXJ3FM"
    ) {
        install(Auth)
        install(Postgrest) // <-- required for PostgREST
    }

    suspend fun logout() {
        try {
            supabase.auth.signOut()
        } catch (_: Exception) { /* ignore */ }
    }

    fun getCurrentUserEmail(): String? = try {
        runBlocking { supabase.auth.currentUserOrNull() }?.email
    } catch (_: Exception) { null }

    fun getCurrentUserId(): String? = try {
        runBlocking { supabase.auth.currentUserOrNull() }?.id
    } catch (_: Exception) { null }

    fun signUpWithEmail(emailValue: String, passwordValue: String): Flow<AuthResponse> = flow {
        try {
            supabase.auth.signUpWith(Email) {
                email = emailValue
                password = passwordValue
            }
            emit(AuthResponse.Success)
        } catch (e: Exception) {
            emit(AuthResponse.Error(e.localizedMessage))
        }
    }

    fun signInWithEmail(emailValue: String, passwordValue: String): Flow<AuthResponse> = flow {
        try {
            supabase.auth.signInWith(Email) {
                email = emailValue
                password = passwordValue
            }
            emit(AuthResponse.Success)
        } catch (e: Exception) {
            emit(AuthResponse.Error(e.localizedMessage))
        }
    }

    private fun createNonce(): String {
        val rawNonce = UUID.randomUUID().toString()
        val bytes = rawNonce.toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun loginGoogleUser(): Flow<AuthResponse> = flow {
        val hashedNonce = createNonce()

        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId("126830705559-r9pj6q8p69rl2rhp9v1p8ps9vm6pghn1.apps.googleusercontent.com")
            .setNonce(hashedNonce)
            .setAutoSelectEnabled(false)
            .setFilterByAuthorizedAccounts(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val credentialManager = CredentialManager.create(context)

        try {
            val result = credentialManager.getCredential(context, request)
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(result.credential.data)
            val googleIdToken = googleIdTokenCredential.idToken

            supabase.auth.signInWith(IDToken) {
                idToken = googleIdToken
                provider = Google
            }
            emit(AuthResponse.Success)
        } catch (e: Exception) {
            Log.e("google", e.localizedMessage ?: "Google sign-in failed")
            emit(AuthResponse.Error(e.localizedMessage))
        }
    }

    /* ---------------- Profiles helpers ---------------- */

    /** Ensure the logged-in user has a row in `profiles`. Safe to call multiple times. */
    suspend fun ensureMyProfileExists(defaultUsername: String? = null) {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return
        val existing = fetchMyProfile()
        if (existing == null) {
            val newRow = Profile(
                id = uid,
                username = defaultUsername
            )
            withContext(Dispatchers.IO) {
                supabase.from("profiles").upsert(newRow) {
                    onConflict = "id"
                    ignoreDuplicates = false
                }
            }
        }
    }

    /** Fetch current user's profile or null if missing. */
    suspend fun fetchMyProfile(): Profile? {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return null
        return withContext(Dispatchers.IO) {
            supabase.from("profiles")
                .select {
                    filter { eq("id", uid) }
                }
                .decodeSingleOrNull<Profile>()
        }
    }

    /** Update any subset of fields. */
    suspend fun updateMyProfile(
        username: String? = null,
        fullName: String? = null,
        avatarUrl: String? = null
    ): Boolean {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return false
        val patch = buildMap<String, Any> {
            username?.let { put("username", it) }
            fullName?.let { put("full_name", it) }
            avatarUrl?.let { put("avatar_url", it) }
        }
        if (patch.isEmpty()) return true

        return try {
            withContext(Dispatchers.IO) {
                supabase.from("profiles")
                    .update(patch) {
                        filter { eq("id", uid) }
                    }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
