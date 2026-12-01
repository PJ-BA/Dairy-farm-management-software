package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.auth.GoogleAuthHelper
import com.example.data.model.FarmConstants
import com.example.data.model.FarmRole
import com.example.data.model.StaffProfile
import com.example.data.model.UserProfile
import com.example.notifications.FeedingReminderManager
import com.example.ui.viewmodel.DairyDashboardData
import com.example.util.FarmReportExporter
import com.example.util.ReportType

@Composable
fun SettingsScreen(
    data: DairyDashboardData,
    activeProfile: StaffProfile,
    userEmail: String,
    userName: String,
    isJoinedFarm: Boolean,
    isSaving: Boolean,
    onSwitchProfile: () -> Unit,
    onSaveStaffProfile: (StaffProfile) -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onOpenReports: () -> Unit,
    onJoinFarmByCode: (String) -> Unit,
    onLeaveJoinedFarm: () -> Unit,
    onRegenerateFarmCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val activeRole = activeProfile.farmRole
    val isFarmOwnerSettingsAllowed = activeRole.canManageFarmSettings && !isJoinedFarm

    val profile = data.profile ?: UserProfile(
        displayName = userName,
        email = userEmail,
        farmName = "${userName.ifBlank { "My" }}'s Dairy Farm"
    )

    var farmName by remember(profile.farmName) { mutableStateOf(profile.farmName) }
    var currency by remember(profile.currencySymbol) { mutableStateOf(profile.currencySymbol) }
    var milkPriceStr by remember(profile.defaultMilkPrice) { mutableStateOf(profile.defaultMilkPrice.toString()) }
    var feedingReminders by remember(profile.feedingRemindersEnabled) { mutableStateOf(profile.feedingRemindersEnabled) }
    var lowStockAlerts by remember(profile.lowStockAlertsEnabled) { mutableStateOf(profile.lowStockAlertsEnabled) }
    var dropAlerts by remember(profile.productionDropAlertsEnabled) { mutableStateOf(profile.productionDropAlertsEnabled) }
    var editingStaffProfile by remember { mutableStateOf<StaffProfile?>(null) }
    var showJoinDialog by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                feedingReminders = true
                onSaveProfile(profile.copy(feedingRemindersEnabled = true))
            }
        }
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = if (isFarmOwnerSettingsAllowed) "Settings & Staff Profiles" else "Staff Profile & Multi-Device Sync",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            // 1. Active Staff Profile & Switcher Card
            item {
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(roleAccent(activeRole).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = roleIcon(activeRole),
                                contentDescription = activeRole.title,
                                tint = roleAccent(activeRole),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = activeProfile.name.ifBlank { activeRole.title },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "${activeRole.title} • ${activeRole.subtitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Google Account: ${userEmail.ifBlank { userName.ifBlank { "Signed in" } }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onSwitchProfile,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("switch_profile_button")
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Switch Profile")
                        }
                        OutlinedButton(
                            onClick = {
                                GoogleAuthHelper.signOut(credentialManager, scope)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }

            // 1B. Multi-Device Sync & Farm Join Code
            item {
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Multi-Device Sync & Farm Join ID",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isJoinedFarm) {
                                    "Connected to ${profile.farmName}. Updates queue offline and sync automatically when online."
                                } else {
                                    "Share your Farm Join ID with staff devices so everyone syncs the same dairy ledger."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!isJoinedFarm && activeRole.canManageFarmSettings) {
                        val codeText = profile.farmJoinCode.ifBlank { "Generating..." }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "ADMIN FARM JOIN ID",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = codeText,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            letterSpacing = 3.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.testTag("settings_farm_join_code")
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(
                                        onClick = {
                                            if (profile.farmJoinCode.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(profile.farmJoinCode))
                                                Toast.makeText(
                                                    context,
                                                    "Farm ID ${profile.farmJoinCode} copied",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        enabled = profile.farmJoinCode.isNotBlank()
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Farm ID")
                                    }
                                    IconButton(
                                        onClick = {
                                            if (profile.farmJoinCode.isNotBlank()) {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        "Join ${profile.farmName} on DairyLedger using Admin Farm ID: ${profile.farmJoinCode}"
                                                    )
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, "Share Farm Join ID")
                                                )
                                            }
                                        },
                                        enabled = profile.farmJoinCode.isNotBlank()
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share Farm ID")
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRegenerateFarmCode,
                                enabled = !isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("regenerate_farm_code_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New ID")
                            }
                            FilledTonalButton(
                                onClick = { showJoinDialog = true },
                                enabled = !isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_join_farm_button")
                            ) {
                                Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Join Farm")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showJoinDialog = true },
                                enabled = !isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_join_farm_button")
                            ) {
                                Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isJoinedFarm) "Change Farm ID" else "Join with Farm ID")
                            }
                            if (isJoinedFarm) {
                                OutlinedButton(
                                    onClick = onLeaveJoinedFarm,
                                    enabled = !isSaving,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_leave_farm_button")
                                ) {
                                    Text("Use Own Farm")
                                }
                            }
                        }
                    }
                }
            }

            // 2. Admin-Only Staff Role Names & PIN Management
            if (isFarmOwnerSettingsAllowed) {
                item {
                    val staffList = data.staffProfiles.ifEmpty { defaultDisplayProfiles() }
                    SettingsCard {
                        Text("Staff Roles & Optional PINs", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Customize staff display names or add a PIN lock before switching to Admin, Cattle Handler, Inventory Manager, or Auditor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        staffList.forEach { staff ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = roleIcon(staff.farmRole),
                                        contentDescription = null,
                                        tint = roleAccent(staff.farmRole),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = staff.name.ifBlank { staff.farmRole.title },
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                            if (staff.pinCode.isNotBlank()) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Lock,
                                                    contentDescription = "PIN enabled",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = staff.farmRole.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(onClick = { editingStaffProfile = staff }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Farm Configuration (Admin only)
                item {
                    SettingsCard {
                        Text("Farm Profile", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = farmName,
                            onValueChange = { farmName = it },
                            label = { Text("Dairy Farm Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Currency Symbol", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FarmConstants.CURRENCY_OPTIONS.forEach { sym ->
                                FilterChip(
                                    selected = currency == sym,
                                    onClick = { currency = sym },
                                    label = { Text(sym) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = milkPriceStr,
                            onValueChange = { milkPriceStr = it },
                            label = { Text("Default Milk Price per Litre ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onSaveProfile(
                                    profile.copy(
                                        farmName = farmName.ifBlank { "My Dairy Farm" },
                                        currencySymbol = currency,
                                        defaultMilkPrice = (milkPriceStr.toDoubleOrNull() ?: 60.0).coerceAtLeast(0.0),
                                        feedingRemindersEnabled = feedingReminders,
                                        lowStockAlertsEnabled = lowStockAlerts,
                                        productionDropAlertsEnabled = dropAlerts
                                    )
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_farm_settings_button")
                        ) {
                            Text("Save Farm Preferences")
                        }
                    }
                }

                // 4. Notifications & Alerts (Admin only)
                item {
                    SettingsCard {
                        Text("Notifications & Alerts", style = MaterialTheme.typography.titleMedium)
                        ToggleSettingRow(
                            title = "Feeding Schedule Reminders",
                            subtitle = "Notify daily at scheduled cattle feeding times",
                            checked = feedingReminders,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !FeedingReminderManager.hasNotificationPermission(context)
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    feedingReminders = enabled
                                    onSaveProfile(profile.copy(feedingRemindersEnabled = enabled))
                                }
                            }
                        )
                        ToggleSettingRow(
                            title = "Low Feed Stock Warnings",
                            subtitle = "Highlight feeds below minimum stock threshold",
                            checked = lowStockAlerts,
                            onCheckedChange = { enabled ->
                                lowStockAlerts = enabled
                                onSaveProfile(profile.copy(lowStockAlertsEnabled = enabled))
                            }
                        )
                        ToggleSettingRow(
                            title = "Unusual Milk Drop Alerts",
                            subtitle = "Alert when an animal drops >= 20% below 7-day average",
                            checked = dropAlerts,
                            onCheckedChange = { enabled ->
                                dropAlerts = enabled
                                onSaveProfile(profile.copy(productionDropAlertsEnabled = enabled))
                            }
                        )
                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !FeedingReminderManager.hasNotificationPermission(context)
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    FeedingReminderManager.postNotification(
                                        context,
                                        999,
                                        "DairyLedger Test Alert",
                                        "Feeding reminders are active for ${farmName.ifBlank { "your farm" }}."
                                    )
                                    Toast.makeText(context, "Test notification sent", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Test Reminder Notification")
                        }
                    }
                }
            }

            // 5. Reports & Data Export (Admin & Auditor)
            if (activeRole.canManageFarmSettings || activeRole == FarmRole.AUDITOR) {
                item {
                    SettingsCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Export Farm Reports (PDF / CSV)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Generate printable PDF statements or spreadsheet CSV files for milk, feeding, and P&L.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = onOpenReports,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_reports_sheet_button")
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Report Exporter")
                        }
                    }
                }
            }

            // 6. Offline Resilience Info
            item {
                SettingsCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text("Offline Barn Entry & Cloud Sync", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Cloud Firestore persistence is enabled locally. You can log entries offline; changes synchronize automatically when connectivity returns.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    editingStaffProfile?.let { target ->
        EditStaffProfileDialog(
            staff = target,
            onDismiss = { editingStaffProfile = null },
            onSave = { updated ->
                onSaveStaffProfile(updated)
                editingStaffProfile = null
            }
        )
    }

    if (showJoinDialog) {
        JoinFarmCodeDialog(
            isSubmitting = isSaving,
            onDismiss = { showJoinDialog = false },
            onJoin = { code ->
                showJoinDialog = false
                onJoinFarmByCode(code)
            }
        )
    }
}

@Composable
private fun EditStaffProfileDialog(
    staff: StaffProfile,
    onDismiss: () -> Unit,
    onSave: (StaffProfile) -> Unit
) {
    var name by remember(staff) { mutableStateOf(staff.name) }
    var pin by remember(staff) { mutableStateOf(staff.pinCode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${staff.farmRole.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { ch -> ch.isDigit() }.take(8) },
                    label = { Text("Optional PIN (leave blank for none)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    staff.copy(
                        name = name.trim().ifBlank { staff.farmRole.title },
                        pinCode = pin.trim()
                    )
                )
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsBottomSheet(
    data: DairyDashboardData,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedType by remember { mutableStateOf(ReportType.FARM_SUMMARY) }
    val farmName = data.profile?.farmName?.ifBlank { "My Dairy Farm" } ?: "My Dairy Farm"
    val currency = data.profile?.currencySymbol ?: "₹"

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FarmReportExporter.writePdfReport(
                        outputStream = out,
                        type = selectedType,
                        farmName = farmName,
                        currency = currency,
                        milkRecords = data.milkRecords,
                        feedingRecords = data.feedingRecords,
                        transactions = data.transactions
                    )
                }
                Toast.makeText(context, "PDF report saved successfully", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to save PDF: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = FarmReportExporter.buildCsvContent(
                    type = selectedType,
                    farmName = farmName,
                    currency = currency,
                    milkRecords = data.milkRecords,
                    feedingRecords = data.feedingRecords,
                    transactions = data.transactions
                )
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "CSV report saved successfully", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to save CSV: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export & Share Farm Reports",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Choose a report dataset to save to your device or share directly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ReportType.entries.forEach { reportType ->
                val selected = selectedType == reportType
                Surface(
                    onClick = { selectedType = reportType },
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = reportType.label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selected) {
                            Text(
                                text = "Selected",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { createPdfLauncher.launch("dairy_${selectedType.fileSlug}.pdf") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_pdf_button")
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save PDF")
                }
                Button(
                    onClick = { createCsvLauncher.launch("dairy_${selectedType.fileSlug}.csv") },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_csv_button")
                ) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save CSV")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val intent = FarmReportExporter.shareTempReport(
                            context = context,
                            isPdf = true,
                            type = selectedType,
                            farmName = farmName,
                            currency = currency,
                            milkRecords = data.milkRecords,
                            feedingRecords = data.feedingRecords,
                            transactions = data.transactions
                        )
                        context.startActivity(Intent.createChooser(intent, "Share PDF Report"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share PDF")
                }
                OutlinedButton(
                    onClick = {
                        val intent = FarmReportExporter.shareTempReport(
                            context = context,
                            isPdf = false,
                            type = selectedType,
                            farmName = farmName,
                            currency = currency,
                            milkRecords = data.milkRecords,
                            feedingRecords = data.feedingRecords,
                            transactions = data.transactions
                        )
                        context.startActivity(Intent.createChooser(intent, "Share CSV Report"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share CSV")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
