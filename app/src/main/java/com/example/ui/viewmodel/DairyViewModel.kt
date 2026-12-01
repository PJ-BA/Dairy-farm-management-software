package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.model.Cattle
import com.example.data.model.FarmRole
import com.example.data.model.FarmTransaction
import com.example.data.model.FeedItem
import com.example.data.model.FeedingRecord
import com.example.data.model.FeedingSchedule
import com.example.data.model.MilkRecord
import com.example.data.model.StaffProfile
import com.example.data.model.UserProfile
import com.example.data.remote.unwrapFirestoreError
import com.example.data.repository.FarmProfileRepository
import com.example.data.repository.FeedingRepository
import com.example.data.repository.FinanceRepository
import com.example.data.repository.MilkRepository
import com.example.notifications.FeedingReminderManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class DairyDashboardData(
    val profile: UserProfile? = null,
    val staffProfiles: List<StaffProfile> = emptyList(),
    val cattle: List<Cattle> = emptyList(),
    val milkRecords: List<MilkRecord> = emptyList(),
    val feedItems: List<FeedItem> = emptyList(),
    val feedingSchedules: List<FeedingSchedule> = emptyList(),
    val feedingRecords: List<FeedingRecord> = emptyList(),
    val transactions: List<FarmTransaction> = emptyList()
)

class DairyViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String,
    private val profileRepository: FarmProfileRepository,
    private val milkRepository: MilkRepository,
    private val feedingRepository: FeedingRepository,
    private val financeRepository: FinanceRepository
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences("dairy_prefs", Context.MODE_PRIVATE)
    private val activeFarmPrefKey = "active_farm_owner_$currentUserId"

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _activeProfileId = MutableStateFlow<String?>(null)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _activeFarmOwnerId = MutableStateFlow(
        prefs.getString(activeFarmPrefKey, currentUserId)?.takeIf { it.isNotBlank() } ?: currentUserId
    )
    val activeFarmOwnerId: StateFlow<String> = _activeFarmOwnerId.asStateFlow()

    val isJoinedFarm: StateFlow<Boolean> = _activeFarmOwnerId
        .map { it != currentUserId }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = _activeFarmOwnerId.value != currentUserId
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<UiState<DairyDashboardData>> = _activeFarmOwnerId
        .flatMapLatest { ownerId ->
            combine(
                profileRepository.observeProfile(ownerId),
                profileRepository.observeStaffProfiles(ownerId),
                milkRepository.observeCattle(ownerId),
                milkRepository.observeMilkRecords(ownerId),
                feedingRepository.observeFeedItems(ownerId)
            ) { profile, staffProfiles, cattle, milkRecords, feedItems ->
                DairyDashboardData(
                    profile = profile,
                    staffProfiles = staffProfiles,
                    cattle = cattle,
                    milkRecords = milkRecords,
                    feedItems = feedItems
                )
            }.combine(feedingRepository.observeFeedingSchedules(ownerId)) { partial, schedules ->
                partial.copy(feedingSchedules = schedules)
            }.combine(feedingRepository.observeFeedingRecords(ownerId)) { partial, feedingRecords ->
                partial.copy(feedingRecords = feedingRecords)
            }.combine(financeRepository.observeTransactions(ownerId)) { partial, transactions ->
                partial.copy(transactions = transactions)
            }
        }
        .map<DairyDashboardData, UiState<DairyDashboardData>> { data ->
            FeedingReminderManager.syncAllReminders(
                appContext,
                data.feedingSchedules,
                data.profile?.feedingRemindersEnabled != false
            )
            UiState.Success(data)
        }
        .catch { error ->
            if (error is CancellationException && unwrapFirestoreError(error) === error) {
                throw error
            }
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Error observing farm data", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load farm data"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val activeProfile: StateFlow<StaffProfile?> = combine(uiState, _activeProfileId) { state, selectedId ->
        if (selectedId == null) {
            null
        } else {
            val profiles = (state as? UiState.Success)?.data?.staffProfiles.orEmpty()
            profiles.firstOrNull { it.id == selectedId } ?: defaultFallbackProfile(selectedId)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    init {
        viewModelScope.launch {
            if (_activeFarmOwnerId.value == currentUserId) {
                ensureOwnFarmInitialized()
            }
        }
    }

    private suspend fun ensureOwnFarmInitialized() {
        profileRepository.ensureProfileExists(userDisplayName, userEmail)
            .onFailure { Log.w(TAG, "Profile initialization notice: ${it.message}") }
        val migrationKey = "migrated_currency_inr_v1_$currentUserId"
        if (!prefs.getBoolean(migrationKey, false)) {
            profileRepository.migrateLegacyDollarDefaultToRupees()
                .onSuccess {
                    prefs.edit().putBoolean(migrationKey, true).apply()
                }
                .onFailure { Log.w(TAG, "Currency migration notice: ${it.message}") }
        }
        profileRepository.ensureDefaultStaffProfiles()
            .onFailure { Log.w(TAG, "Staff profile initialization notice: ${it.message}") }
        profileRepository.ensureFarmJoinCode("${userDisplayName.ifBlank { "Dairy Farmer" }}'s Dairy Farm")
            .onFailure { Log.w(TAG, "Farm join code initialization notice: ${it.message}") }
    }

    fun selectProfile(profileId: String) {
        _activeProfileId.value = profileId
    }

    fun clearActiveProfile() {
        _activeProfileId.value = null
    }

    fun joinFarmByCode(code: String) {
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val res = profileRepository.joinFarmByCode(
                    joinCode = code,
                    displayName = userDisplayName,
                    email = userEmail
                )
                res.onSuccess { info ->
                    prefs.edit().putString(activeFarmPrefKey, info.ownerId).apply()
                    _activeProfileId.value = null
                    _activeFarmOwnerId.value = info.ownerId
                    _events.emit("Joined ${info.farmName}")
                }.onFailure { err ->
                    _events.emit(err.localizedMessage ?: "Unable to join farm with that code")
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun leaveJoinedFarm() {
        viewModelScope.launch {
            val previousOwner = _activeFarmOwnerId.value
            _isSaving.value = true
            try {
                if (previousOwner != currentUserId) {
                    profileRepository.leaveFarm(previousOwner)
                        .onFailure { Log.w(TAG, "Leave farm notice: ${it.message}") }
                }
                prefs.edit().putString(activeFarmPrefKey, currentUserId).apply()
                _activeProfileId.value = null
                _activeFarmOwnerId.value = currentUserId
                ensureOwnFarmInitialized()
                _events.emit("Switched back to your own farm")
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun regenerateFarmJoinCode() {
        if (_activeFarmOwnerId.value != currentUserId) {
            viewModelScope.launch { _events.emit("Only the Farm Owner can regenerate the Farm Join ID.") }
            return
        }
        if (!requirePermission { it.canManageFarmSettings }) return
        runWrite("New Farm Join ID generated") {
            profileRepository.regenerateFarmJoinCode("${userDisplayName.ifBlank { "Dairy Farmer" }}'s Dairy Farm")
        }
    }

    private fun currentRoleOrNull(): FarmRole? = activeProfile.value?.farmRole

    private fun requirePermission(check: (FarmRole) -> Boolean): Boolean {
        val role = currentRoleOrNull()
        if (role == null) {
            viewModelScope.launch { _events.emit("Select a staff profile first.") }
            return false
        }
        if (!check(role)) {
            viewModelScope.launch {
                _events.emit("${role.title} does not have edit permission for this section.")
            }
            return false
        }
        return true
    }

    private fun runWrite(successMessage: String, block: suspend () -> Result<Any?>) {
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val res = block()
                res.onSuccess {
                    _events.emit(successMessage)
                }.onFailure { err ->
                    _events.emit(err.localizedMessage ?: "Operation failed")
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    // --- Profile, Staff Roles & Settings ---
    fun updateProfile(profile: UserProfile) {
        if (_activeFarmOwnerId.value != currentUserId) {
            viewModelScope.launch { _events.emit("Only the Farm Owner can modify farm preferences.") }
            return
        }
        if (!requirePermission { it.canManageFarmSettings }) return
        runWrite("Farm settings saved") {
            profileRepository.updateProfile(profile)
        }
    }

    fun saveStaffProfile(staffProfile: StaffProfile) {
        if (_activeFarmOwnerId.value != currentUserId) {
            viewModelScope.launch { _events.emit("Only the Farm Owner can edit staff roles or PINs.") }
            return
        }
        if (!requirePermission { it.canManageFarmSettings }) return
        runWrite("${staffProfile.name.ifBlank { staffProfile.farmRole.title }} profile updated") {
            profileRepository.saveStaffProfile(staffProfile)
        }
    }

    // --- Cattle CRUD ---
    fun saveCattle(cattle: Cattle) {
        if (!requirePermission { it.canAccessMilk }) return
        val targetOwner = _activeFarmOwnerId.value
        if (cattle.id.isBlank()) {
            runWrite("Cattle ${cattle.tagNumber} registered") {
                milkRepository.addCattle(cattle, farmOwnerId = targetOwner)
            }
        } else {
            runWrite("Cattle ${cattle.tagNumber} updated") {
                milkRepository.updateCattle(cattle, farmOwnerId = targetOwner)
            }
        }
    }

    fun deleteCattle(cattleId: String) {
        if (!requirePermission { it.canAccessMilk }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Cattle record removed") {
            milkRepository.deleteCattle(cattleId, farmOwnerId = targetOwner)
        }
    }

    // --- Milk Records CRUD ---
    fun saveMilkRecord(record: MilkRecord) {
        if (!requirePermission { it.canAccessMilk }) return
        val targetOwner = _activeFarmOwnerId.value
        if (record.id.isBlank()) {
            runWrite("Milk yield recorded") {
                milkRepository.addMilkRecord(record, farmOwnerId = targetOwner)
            }
        } else {
            runWrite("Milk record updated") {
                milkRepository.updateMilkRecord(record, farmOwnerId = targetOwner)
            }
        }
    }

    fun deleteMilkRecord(recordId: String) {
        if (!requirePermission { it.canAccessMilk }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Milk record deleted") {
            milkRepository.deleteMilkRecord(recordId, farmOwnerId = targetOwner)
        }
    }

    // --- Feed Inventory CRUD ---
    fun saveFeedItem(item: FeedItem) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        if (item.id.isBlank()) {
            runWrite("${item.name} added to feed stock") {
                feedingRepository.addFeedItem(item, farmOwnerId = targetOwner)
            }
        } else {
            runWrite("${item.name} updated") {
                feedingRepository.updateFeedItem(item, farmOwnerId = targetOwner)
            }
        }
    }

    fun restockFeedItem(
        feedItem: FeedItem,
        addedQty: Double,
        recordExpense: Boolean,
        totalPurchaseCost: Double,
        date: String,
        paymentMethod: String
    ) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val newQty = (feedItem.quantity + addedQty).coerceAtLeast(0.0)
                val res = feedingRepository.restockFeedItem(feedItem.id, newQty, farmOwnerId = targetOwner)
                if (res.isSuccess && recordExpense && totalPurchaseCost > 0.0) {
                    financeRepository.addTransaction(
                        tx = FarmTransaction(
                            date = date,
                            type = "Expense",
                            category = "Cattle Feed",
                            description = "Restocked $addedQty ${feedItem.unit} of ${feedItem.name}",
                            amount = totalPurchaseCost,
                            paymentMethod = paymentMethod
                        ),
                        farmOwnerId = targetOwner
                    )
                }
                res.onSuccess {
                    _events.emit("Restocked ${feedItem.name}")
                }.onFailure { err ->
                    _events.emit(err.localizedMessage ?: "Restock failed")
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun deleteFeedItem(feedId: String) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Feed item removed") {
            feedingRepository.deleteFeedItem(feedId, farmOwnerId = targetOwner)
        }
    }

    // --- Feeding Schedules & Activities ---
    fun saveFeedingSchedule(schedule: FeedingSchedule) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        if (schedule.id.isBlank()) {
            runWrite("Feeding schedule created") {
                feedingRepository.addFeedingSchedule(schedule, farmOwnerId = targetOwner)
            }
        } else {
            runWrite("Feeding schedule updated") {
                feedingRepository.updateFeedingSchedule(schedule, farmOwnerId = targetOwner)
            }
        }
    }

    fun deleteFeedingSchedule(scheduleId: String) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        FeedingReminderManager.cancelReminder(appContext, scheduleId)
        runWrite("Schedule removed") {
            feedingRepository.deleteFeedingSchedule(scheduleId, farmOwnerId = targetOwner)
        }
    }

    fun completeFeedingActivity(
        schedule: FeedingSchedule?,
        feedItem: FeedItem,
        quantityConsumed: Double,
        date: String,
        time: String,
        notes: String
    ) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Feeding logged & stock updated") {
            feedingRepository.completeFeedingActivity(
                schedule = schedule,
                feedItem = feedItem,
                quantityConsumed = quantityConsumed,
                date = date,
                time = time,
                notes = notes,
                farmOwnerId = targetOwner
            )
        }
    }

    fun markFeedingMissed(schedule: FeedingSchedule, date: String, time: String) {
        if (!requirePermission { it.canAccessFeeding }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Marked as missed") {
            feedingRepository.markFeedingMissed(schedule, date, time, farmOwnerId = targetOwner)
        }
    }

    // --- Financial Transactions CRUD ---
    fun saveTransaction(tx: FarmTransaction) {
        if (!requirePermission { it.canAccessFinance }) return
        val targetOwner = _activeFarmOwnerId.value
        if (tx.id.isBlank()) {
            runWrite("${tx.type} recorded") {
                financeRepository.addTransaction(tx, farmOwnerId = targetOwner)
            }
        } else {
            runWrite("Transaction updated") {
                financeRepository.updateTransaction(tx, farmOwnerId = targetOwner)
            }
        }
    }

    fun deleteTransaction(txId: String) {
        if (!requirePermission { it.canAccessFinance }) return
        val targetOwner = _activeFarmOwnerId.value
        runWrite("Transaction deleted") {
            financeRepository.deleteTransaction(txId, farmOwnerId = targetOwner)
        }
    }

    private fun defaultFallbackProfile(id: String): StaffProfile? = when (id) {
        "admin" -> StaffProfile(id = "admin", name = "Farm Admin", role = FarmRole.ADMIN.name)
        "cattle_handler" -> StaffProfile(id = "cattle_handler", name = "Cattle Handler", role = FarmRole.CATTLE_HANDLER.name)
        "inventory_manager" -> StaffProfile(id = "inventory_manager", name = "Inventory Manager", role = FarmRole.INVENTORY_MANAGER.name)
        "auditor" -> StaffProfile(id = "auditor", name = "Farm Auditor", role = FarmRole.AUDITOR.name)
        else -> null
    }

    companion object {
        private const val TAG = "DairyVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L

        fun provideFactory(
            context: Context,
            userId: String,
            displayName: String,
            email: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val auth = FirebaseAuth.getInstance()
                DairyViewModel(
                    appContext = app,
                    currentUserId = userId,
                    userDisplayName = displayName,
                    userEmail = email,
                    profileRepository = FarmProfileRepository(db, auth),
                    milkRepository = MilkRepository(db, auth),
                    feedingRepository = FeedingRepository(db, auth),
                    financeRepository = FinanceRepository(db, auth)
                )
            }
        }
    }
}
