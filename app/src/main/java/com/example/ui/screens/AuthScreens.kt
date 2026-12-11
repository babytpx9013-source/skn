package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.model.FactoryDepartment
import com.example.model.RegistrationRoleOption
import com.example.ui.theme.*
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Cloud sign-in failed.")
        }
    }
}

fun signOutCloudSession(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleCloudAuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NavyDeep, NavyPrimary, SlateSurface)
                )
            )
            .systemBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_skn_factory_banner_1796981158156),
                    contentDescription = "SKN PLY & BOARDS Factory Floor",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop
                )

                Image(
                    painter = painterResource(id = R.drawable.skn_brand_logo),
                    contentDescription = "SKN PLY AND BOARDS Logo",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .padding(horizontal = 8.dp),
                    contentScale = ContentScale.Fit
                )
                Text(
                    text = "SKN LIVE • Factory Management System",
                    style = MaterialTheme.typography.titleSmall,
                    color = NavyDeep,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Connect the secure Firebase database session once on this device. Staff, Supervisors, Managers, Owners, and Admin then sign in via their dedicated SKN LIVE credentials.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted
                )

                if (errorMessage != null) {
                    Surface(
                        color = LiveRedSoft,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LiveRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = LiveRedDark,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        isLoading = true
                        errorMessage = null
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isLoading = false
                            }
                        )
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 54.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.CloudDone, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Connect Database Session", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityCodeSetupScreen(
    busy: Boolean,
    errorMessage: String?,
    onConfigureCodes: (String, String) -> Unit,
    onDisconnectCloud: () -> Unit
) {
    var ownerCode by remember { mutableStateOf("") }
    var confirmOwnerCode by remember { mutableStateOf("") }
    var adminCode by remember { mutableStateOf("") }
    var confirmAdminCode by remember { mutableStateOf("") }
    var showCodes by remember { mutableStateOf(false) }

    val codesValid = ownerCode.trim().length >= 3 &&
        ownerCode.trim() == confirmOwnerCode.trim() &&
        adminCode.trim().length >= 3 &&
        adminCode.trim() == confirmAdminCode.trim() &&
        ownerCode.trim() != adminCode.trim()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateSurface)
            .systemBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = BorderStroke(1.dp, SlateBorder),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = NavyDeep, modifier = Modifier.size(32.dp))
                    Column {
                        Text("Factory Security Setup", style = MaterialTheme.typography.headlineSmall, color = NavyDeep)
                        Text("Initialize Owner & Admin Access Codes", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                    }
                }

                Text(
                    text = "Set your company's private Owner Access Code (shared by all 4 Owners) and separate System Admin Code. Codes are salted, hashed, and locked on the backend—they cannot be read back from the app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted
                )

                OutlinedTextField(
                    value = ownerCode,
                    onValueChange = { ownerCode = it },
                    label = { Text("Set Owner Access Code *") },
                    visualTransformation = if (showCodes) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_owner_code")
                )
                OutlinedTextField(
                    value = confirmOwnerCode,
                    onValueChange = { confirmOwnerCode = it },
                    label = { Text("Confirm Owner Access Code *") },
                    visualTransformation = if (showCodes) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_confirm_owner_code")
                )

                HorizontalDivider(color = SlateBorder)

                OutlinedTextField(
                    value = adminCode,
                    onValueChange = { adminCode = it },
                    label = { Text("Set Admin Access Code *") },
                    visualTransformation = if (showCodes) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_admin_code")
                )
                OutlinedTextField(
                    value = confirmAdminCode,
                    onValueChange = { confirmAdminCode = it },
                    label = { Text("Confirm Admin Access Code *") },
                    visualTransformation = if (showCodes) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_confirm_admin_code")
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showCodes, onCheckedChange = { showCodes = it })
                    Text("Show entered access codes", style = MaterialTheme.typography.bodySmall, color = InkDark)
                }

                if (ownerCode.isNotEmpty() && adminCode.isNotEmpty() && ownerCode.trim() == adminCode.trim()) {
                    Text(
                        "Owner Code and Admin Code must be different.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LiveRedDark
                    )
                }

                if (errorMessage != null) {
                    Surface(color = LiveRedSoft, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, LiveRed)) {
                        Text(errorMessage, color = LiveRedDark, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }

                Button(
                    onClick = { onConfigureCodes(ownerCode, adminCode) },
                    enabled = !busy && codesValid,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag("setup_codes_submit_btn")
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Save Security Codes & Continue", fontWeight = FontWeight.Bold)
                    }
                }

                TextButton(onClick = onDisconnectCloud, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Switch Database Connection", color = SlateMuted)
                }
            }
        }
    }
}

enum class AuthPortalTab(val label: String) {
    STAFF_LOGIN("Staff / Mgr"),
    REGISTER("Register"),
    OWNER_LOGIN("Owner"),
    ADMIN_LOGIN("Admin")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleAuthPortalScreen(
    busy: Boolean,
    allowSelfRegistration: Boolean,
    lockoutSeconds: Int,
    errorMessage: String?,
    noticeMessage: String?,
    onClearMessages: () -> Unit,
    onEmployeeLogin: (String, String) -> Unit,
    onSelfRegister: (String, String, String, String, FactoryDepartment, RegistrationRoleOption, () -> Unit) -> Unit,
    onOwnerLogin: (String, String) -> Unit,
    onAdminLogin: (String) -> Unit,
    onDisconnectCloud: () -> Unit
) {
    var activeTab by remember { mutableStateOf(AuthPortalTab.STAFF_LOGIN) }

    // Employee Login State
    var empMobile by remember { mutableStateOf("") }
    var empPassword by remember { mutableStateOf("") }
    var showEmpPass by remember { mutableStateOf(false) }

    // Self-Registration State (Staff, Department Supervisors, Manager ONLY — never Owner/Admin)
    var regName by remember { mutableStateOf("") }
    var regMobile by remember { mutableStateOf("") }
    var regPassword by remember { mutableStateOf("") }
    var regConfirmPassword by remember { mutableStateOf("") }
    var regDept by remember { mutableStateOf(FactoryDepartment.PEELING) }
    var regRole by remember { mutableStateOf(RegistrationRoleOption.STAFF) }
    var regRoleExpanded by remember { mutableStateOf(false) }
    var showRegPass by remember { mutableStateOf(false) }

    // Owner Login State (Access Code Only — NO registration)
    var selectedOwnerLabel by remember { mutableStateOf("Owner 1") }
    var customOwnerName by remember { mutableStateOf("") }
    var ownerCode by remember { mutableStateOf("") }
    var showOwnerCode by remember { mutableStateOf(false) }

    // Admin Login State (Separate Access Code Portal)
    var adminCode by remember { mutableStateOf("") }
    var showAdminCode by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NavyDeep, NavyPrimary, SlateSurface)
                )
            )
            .systemBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.skn_brand_logo),
                        contentDescription = "SKN PLY AND BOARDS Logo",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp)
                            .padding(horizontal = 6.dp),
                        contentScale = ContentScale.Fit
                    )
                    Text(
                        text = "SKN LIVE • Secure Access Portal",
                        style = MaterialTheme.typography.labelLarge,
                        color = NavyDeep,
                        fontWeight = FontWeight.Bold
                    )
                }

                // 4 Strict Portals: Staff/Manager Login, Self-Register, Owner Code, Admin Code
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AuthPortalTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = {
                                activeTab = tab
                                onClearMessages()
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    maxLines = 1,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auth_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                if (lockoutSeconds > 0) {
                    Surface(
                        color = LiveRedSoft,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LiveRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Login temporarily locked due to failed attempts. Retry in ${lockoutSeconds}s.",
                            color = LiveRedDark,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (errorMessage != null) {
                    Surface(
                        color = LiveRedSoft,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, LiveRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            color = LiveRedDark,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (noticeMessage != null) {
                    Surface(
                        color = CompletedGreenSoft,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CompletedGreen),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = noticeMessage,
                            color = CompletedGreen,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                when (activeTab) {
                    AuthPortalTab.STAFF_LOGIN -> {
                        Text(
                            text = "Staff, Supervisors & Managers sign in using their approved mobile number and personal password.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateMuted
                        )
                        OutlinedTextField(
                            value = empMobile,
                            onValueChange = { empMobile = it.filter { ch -> ch.isDigit() || ch == '+' }.take(15) },
                            label = { Text("Registered Mobile Number") },
                            leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("login_mobile_input")
                        )
                        OutlinedTextField(
                            value = empPassword,
                            onValueChange = { empPassword = it },
                            label = { Text("Personal Password") },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            visualTransformation = if (showEmpPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showEmpPass = !showEmpPass }) {
                                    Icon(if (showEmpPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Toggle password")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("login_password_input")
                        )
                        Button(
                            onClick = { onEmployeeLogin(empMobile, empPassword) },
                            enabled = !busy && lockoutSeconds == 0 && empMobile.length >= 10 && empPassword.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("employee_login_submit_btn")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("SIGN IN", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AuthPortalTab.REGISTER -> {
                        if (!allowSelfRegistration) {
                            Surface(color = PendingOrangeSoft, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, PendingOrange)) {
                                Text(
                                    text = "Staff & Manager self-registration is currently disabled by System Admin. Contact Owner or Admin to create your account.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkDark,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        } else {
                            Surface(color = InfoBlueSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "New registrations remain PENDING until approved by an Owner or System Admin. Owner & Admin roles cannot be self-registered.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NavyDeep,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            OutlinedTextField(
                                value = regName,
                                onValueChange = { if (it.length <= 80) regName = it },
                                label = { Text("Full Name *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("register_name_input")
                            )

                            OutlinedTextField(
                                value = regMobile,
                                onValueChange = { regMobile = it.filter { ch -> ch.isDigit() || ch == '+' }.take(15) },
                                label = { Text("Mobile Number (10–15 digits) *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("register_mobile_input")
                            )

                            ExposedDropdownMenuBox(
                                expanded = regRoleExpanded,
                                onExpandedChange = { regRoleExpanded = !regRoleExpanded }
                            ) {
                                OutlinedTextField(
                                    value = regRole.label,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Select Role *") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regRoleExpanded) },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("register_role_selector")
                                )
                                ExposedDropdownMenu(
                                    expanded = regRoleExpanded,
                                    onDismissRequest = { regRoleExpanded = false }
                                ) {
                                    RegistrationRoleOption.entries.forEach { opt ->
                                        DropdownMenuItem(
                                            text = { Text(opt.label) },
                                            onClick = {
                                                regRole = opt
                                                opt.fixedDepartment?.let { fixed ->
                                                    if (fixed != FactoryDepartment.MANAGEMENT) regDept = fixed
                                                }
                                                regRoleExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            if (regRole == RegistrationRoleOption.STAFF) {
                                Text("Select Department *", style = MaterialTheme.typography.labelMedium, color = NavyDeep)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    FactoryDepartment.productionDepartments.forEach { d ->
                                        FilterChip(
                                            selected = regDept == d,
                                            onClick = { regDept = d },
                                            label = { Text(d.shortLabel, maxLines = 1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Assigned Department: ${regRole.resolveDepartment(regDept).displayName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NavySecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            OutlinedTextField(
                                value = regPassword,
                                onValueChange = { regPassword = it },
                                label = { Text("Create Password (min 6 chars) *") },
                                visualTransformation = if (showRegPass) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showRegPass = !showRegPass }) {
                                        Icon(if (showRegPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Toggle password")
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("register_password_input")
                            )

                            OutlinedTextField(
                                value = regConfirmPassword,
                                onValueChange = { regConfirmPassword = it },
                                label = { Text("Confirm Password *") },
                                visualTransformation = if (showRegPass) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("register_confirm_password_input")
                            )

                            Button(
                                onClick = {
                                    onSelfRegister(regName, regMobile, regPassword, regConfirmPassword, regDept, regRole) {
                                        regName = ""
                                        regMobile = ""
                                        regPassword = ""
                                        regConfirmPassword = ""
                                        activeTab = AuthPortalTab.STAFF_LOGIN
                                    }
                                },
                                enabled = !busy &&
                                    regName.trim().length >= 2 &&
                                    regMobile.length >= 10 &&
                                    regPassword.length >= 6 &&
                                    regPassword == regConfirmPassword,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("self_register_submit_btn")
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("SUBMIT REGISTRATION", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    AuthPortalTab.OWNER_LOGIN -> {
                        Surface(
                            color = PendingOrangeSoft,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PendingOrange),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("OWNER SECRET ACCESS GATE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                                Text(
                                    "All 4 company Owners access the Owner Dashboard using the private Owner Access Code. Self-registration is disabled for Owners.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkDark
                                )
                            }
                        }

                        Text("Select Owner Profile", style = MaterialTheme.typography.labelMedium, color = NavyDeep)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("Owner 1", "Owner 2", "Owner 3", "Owner 4").forEach { ownerSlot ->
                                FilterChip(
                                    selected = selectedOwnerLabel == ownerSlot,
                                    onClick = { selectedOwnerLabel = ownerSlot },
                                    label = { Text(ownerSlot, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = customOwnerName,
                            onValueChange = { if (it.length <= 60) customOwnerName = it },
                            label = { Text("Owner Name (Optional — defaults to $selectedOwnerLabel)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("owner_display_name_input")
                        )

                        OutlinedTextField(
                            value = ownerCode,
                            onValueChange = { ownerCode = it },
                            label = { Text("Enter Owner Access Code *") },
                            leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null) },
                            visualTransformation = if (showOwnerCode) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showOwnerCode = !showOwnerCode }) {
                                    Icon(if (showOwnerCode) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Toggle code")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("owner_code_input")
                        )

                        Button(
                            onClick = {
                                val actor = customOwnerName.trim().ifBlank { selectedOwnerLabel }
                                onOwnerLogin(actor, ownerCode)
                            },
                            enabled = !busy && lockoutSeconds == 0 && ownerCode.trim().isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = PendingOrange, contentColor = PureWhite),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("owner_login_submit_btn")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("VERIFY OWNER ACCESS", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AuthPortalTab.ADMIN_LOGIN -> {
                        Surface(
                            color = NavyDeep,
                            contentColor = PureWhite,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "ENTER YOUR ADMIN CODE",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PendingOrangeBright
                                )
                                Text(
                                    text = "Separate System Admin Control Portal for accounts, permissions, security codes, database records, and audit logs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PureWhite
                                )
                            }
                        }

                        OutlinedTextField(
                            value = adminCode,
                            onValueChange = { adminCode = it },
                            label = { Text("ENTER YOUR ADMIN CODE") },
                            leadingIcon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = null) },
                            visualTransformation = if (showAdminCode) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showAdminCode = !showAdminCode }) {
                                    Icon(if (showAdminCode) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Toggle code")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("admin_code_input")
                        )

                        Button(
                            onClick = { onAdminLogin(adminCode) },
                            enabled = !busy && lockoutSeconds == 0 && adminCode.trim().isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("admin_login_submit_btn")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Shield, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("OPEN ADMIN DASHBOARD", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                TextButton(onClick = onDisconnectCloud, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Switch Database Connection", color = SlateMuted)
                }
            }
        }
    }
}
