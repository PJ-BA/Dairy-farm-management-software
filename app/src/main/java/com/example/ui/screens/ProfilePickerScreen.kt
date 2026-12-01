package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.auth.GoogleAuthHelper
import com.example.data.model.FarmRole
import com.example.data.model.StaffProfile
import com.example.ui.theme.AmberWarm
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.SagePrimary

internal fun defaultDisplayProfiles(): List<StaffProfile> = listOf(
    StaffProfile(id = "admin", name = "Farm Admin", role = FarmRole.ADMIN.name),
    StaffProfile(id = "cattle_handler", name = "Cattle Handler", role = FarmRole.CATTLE_HANDLER.name),
    StaffProfile(id = "inventory_manager", name = "Inventory Manager", role = FarmRole.INVENTORY_MANAGER.name),
    StaffProfile(id = "auditor", name = "Farm Auditor", role = FarmRole.AUDITOR.name)
)

internal fun roleIcon(role: FarmRole): ImageVector = when (role) {
    FarmRole.ADMIN -> Icons.Rounded.AdminPanelSettings
    FarmRole.CATTLE_HANDLER -> Icons.Rounded.Pets
    FarmRole.INVENTORY_MANAGER -> Icons.Rounded.Inventory2
    FarmRole.AUDITOR -> Icons.Rounded.AccountBalanceWallet
}

internal fun roleAccent(role: FarmRole): Color = when (role) {
    FarmRole.ADMIN -> EmeraldDeep
    FarmRole.CATTLE_HANDLER -> SagePrimary
    FarmRole.INVENTORY_MANAGER -> AmberWarm
    FarmRole.AUDITOR -> ProfitGreen
}

@Composable
fun ProfilePickerScreen(
    farmName: String,
    userEmail: String,
    profiles: List<StaffProfile>,
    onSelectProfile: (StaffProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val displayList = remember(profiles) {
        profiles.ifEmpty { defaultDisplayProfiles() }
    }
    var pendingPinProfile by remember { mutableStateOf<StaffProfile?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = farmName.ifBlank { "DairyLedger Farm" },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Who is working today?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Choose a staff profile to unlock its assigned dairy farm tools. You can switch profiles anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(displayList, key = { it.id }) { profile ->
                StaffProfileChoiceCard(
                    profile = profile,
                    isActive = false,
                    onClick = {
                        if (profile.pinCode.isNotBlank()) {
                            pendingPinProfile = profile
                        } else {
                            onSelectProfile(profile)
                        }
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = userEmail.ifBlank { "Google Account" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { GoogleAuthHelper.signOut(credentialManager, scope) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("picker_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }

    pendingPinProfile?.let { target ->
        PinEntryDialog(
            profile = target,
            onDismiss = { pendingPinProfile = null },
            onUnlocked = {
                pendingPinProfile = null
                onSelectProfile(target)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleSwitchModalSheet(
    profiles: List<StaffProfile>,
    activeProfileId: String?,
    onDismiss: () -> Unit,
    onSelectProfile: (StaffProfile) -> Unit
) {
    val displayList = remember(profiles) {
        profiles.ifEmpty { defaultDisplayProfiles() }
    }
    var pendingPinProfile by remember { mutableStateOf<StaffProfile?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Switch Staff Profile",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Each role sees and edits only its assigned farm module.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            displayList.forEach { profile ->
                StaffProfileChoiceCard(
                    profile = profile,
                    isActive = profile.id == activeProfileId,
                    onClick = {
                        if (profile.id == activeProfileId) {
                            onDismiss()
                        } else if (profile.pinCode.isNotBlank()) {
                            pendingPinProfile = profile
                        } else {
                            onSelectProfile(profile)
                            onDismiss()
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    pendingPinProfile?.let { target ->
        PinEntryDialog(
            profile = target,
            onDismiss = { pendingPinProfile = null },
            onUnlocked = {
                pendingPinProfile = null
                onSelectProfile(target)
                onDismiss()
            }
        )
    }
}

@Composable
private fun StaffProfileChoiceCard(
    profile: StaffProfile,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val role = profile.farmRole
    val accent = roleAccent(role)

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.large
            )
            .testTag("profile_card_${role.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = roleIcon(role),
                    contentDescription = role.title,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = profile.name.ifBlank { role.title },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (profile.pinCode.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "PIN protected",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = role.title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
                Text(
                    text = role.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isActive) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Active profile",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun PinEntryDialog(
    profile: StaffProfile,
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text("Enter PIN for ${profile.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "This ${profile.farmRole.title} profile is protected with a PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.take(12)
                        error = null
                    },
                    label = { Text("Staff PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_pin_input")
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pinInput.trim() == profile.pinCode.trim()) {
                        onUnlocked()
                    } else {
                        error = "Incorrect PIN. Try again."
                    }
                },
                modifier = Modifier.testTag("confirm_pin_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
