package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.FarmRole
import com.example.data.model.StaffProfile
import com.example.data.model.UserProfile
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class JoinedFarmInfo(
    val ownerId: String,
    val farmName: String,
    val joinCode: String
)

class FarmProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val random = java.security.SecureRandom()
    private val validCodeRegex = Regex("^[A-Z0-9\\-]{4,16}$")

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun staffCollection(userId: String) =
        db.collection("users").document(userId).collection("staffProfiles")

    private fun generateRandomCode(length: Int = 6): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(length) {
            repeat(length) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> {
        val docRef = db.collection("users").document(userId)
        return docRef.snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path, auth)
                }
                throw error
            }
    }

    fun observeStaffProfiles(userId: String): Flow<List<StaffProfile>> {
        val colRef = staffCollection(userId)
        return colRef.snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(StaffProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.sortedBy { roleSortOrder(it.farmRole) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path, auth)
                }
                throw error
            }
    }

    suspend fun ensureProfileExists(
        displayName: String,
        email: String
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        try {
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val cleanName = displayName.ifBlank { "Dairy Farmer" }.take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "email" to email.take(150),
                    "farmName" to "$cleanName's Dairy Farm".take(100),
                    "currencySymbol" to "₹",
                    "defaultMilkPrice" to 60.0,
                    "feedingRemindersEnabled" to true,
                    "lowStockAlertsEnabled" to true,
                    "productionDropAlertsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            throw e
        }
    }

    suspend fun ensureFarmJoinCode(defaultFarmName: String): Result<String> = runCatching {
        val uid = requireUserId()
        val userRef = db.collection("users").document(uid)
        try {
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                throw IllegalStateException("Farm profile is still initializing.")
            }
            val farmName = userSnap.getString("farmName")
                ?.takeIf { it.isNotBlank() }
                ?: defaultFarmName.ifBlank { "My Dairy Farm" }.take(100)

            val existingCode = userSnap.getString("farmJoinCode")?.trim()?.uppercase().orEmpty()
            if (existingCode.matches(validCodeRegex)) {
                val codeRef = db.collection("farmCodes").document(existingCode)
                val codeSnap = codeRef.get().await()
                if (!codeSnap.exists()) {
                    codeRef.set(
                        mapOf(
                            "ownerId" to uid,
                            "farmName" to farmName,
                            "joinCode" to existingCode,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                return@runCatching existingCode
            }

            val newCode = allocateUniqueFarmCode()
            val codeRef = db.collection("farmCodes").document(newCode)
            val batch = db.batch()
            batch.set(
                codeRef,
                mapOf(
                    "ownerId" to uid,
                    "farmName" to farmName,
                    "joinCode" to newCode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "farmJoinCode" to newCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            newCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userRef.path, auth)
            throw e
        }
    }

    suspend fun regenerateFarmJoinCode(defaultFarmName: String): Result<String> = runCatching {
        val uid = requireUserId()
        val userRef = db.collection("users").document(uid)
        try {
            val userSnap = userRef.get().await()
            val farmName = userSnap.getString("farmName")
                ?.takeIf { it.isNotBlank() }
                ?: defaultFarmName.ifBlank { "My Dairy Farm" }.take(100)
            val oldCode = userSnap.getString("farmJoinCode")?.trim()?.uppercase().orEmpty()
            val newCode = allocateUniqueFarmCode()

            val batch = db.batch()
            if (oldCode.matches(validCodeRegex)) {
                val oldCodeRef = db.collection("farmCodes").document(oldCode)
                val oldSnap = oldCodeRef.get().await()
                if (oldSnap.exists() && oldSnap.getString("ownerId") == uid) {
                    batch.delete(oldCodeRef)
                }
            }
            batch.set(
                db.collection("farmCodes").document(newCode),
                mapOf(
                    "ownerId" to uid,
                    "farmName" to farmName,
                    "joinCode" to newCode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "farmJoinCode" to newCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            newCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userRef.path, auth)
            throw e
        }
    }

    suspend fun joinFarmByCode(
        joinCode: String,
        displayName: String,
        email: String
    ): Result<JoinedFarmInfo> = runCatching {
        val uid = requireUserId()
        val normalized = joinCode.trim().uppercase()
        if (!normalized.matches(validCodeRegex)) {
            throw IllegalArgumentException("Enter a valid 4–16 character Farm ID (letters and numbers).")
        }
        val codeRef = db.collection("farmCodes").document(normalized)
        try {
            val codeSnap = codeRef.get().await()
            if (!codeSnap.exists()) {
                throw IllegalArgumentException("No dairy farm found for code \"$normalized\". Verify the ID with your Farm Admin.")
            }
            val ownerId = codeSnap.getString("ownerId").orEmpty()
            val farmName = codeSnap.getString("farmName").orEmpty().ifBlank { "Synced Dairy Farm" }
            if (ownerId.isBlank()) {
                throw IllegalStateException("This farm code record is incomplete.")
            }
            if (ownerId == uid) {
                return@runCatching JoinedFarmInfo(
                    ownerId = uid,
                    farmName = farmName,
                    joinCode = normalized
                )
            }
            val memberRef = db.collection("users").document(ownerId)
                .collection("members").document(uid)
            val existingMember = memberRef.get().await()
            val cleanName = displayName.trim().ifBlank { "Farm Staff" }.take(100)
            val cleanEmail = email.trim().take(150)
            if (existingMember.exists()) {
                memberRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "email" to cleanEmail,
                        "joinCodeUsed" to normalized,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                memberRef.set(
                    mapOf(
                        "userId" to ownerId,
                        "memberUid" to uid,
                        "displayName" to cleanName,
                        "email" to cleanEmail,
                        "joinCodeUsed" to normalized,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            JoinedFarmInfo(
                ownerId = ownerId,
                farmName = farmName,
                joinCode = normalized
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, codeRef.path, auth)
            throw e
        }
    }

    suspend fun leaveFarm(farmOwnerId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        if (farmOwnerId.isNotBlank() && farmOwnerId != uid) {
            val memberRef = db.collection("users").document(farmOwnerId)
                .collection("members").document(uid)
            try {
                memberRef.delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, memberRef.path, auth)
                throw e
            }
        }
    }

    private suspend fun allocateUniqueFarmCode(): String {
        repeat(6) {
            val candidate = generateRandomCode()
            val snap = db.collection("farmCodes").document(candidate).get().await()
            if (!snap.exists()) return candidate
        }
        throw IllegalStateException("Unable to allocate a unique Farm ID right now. Please try again.")
    }

    suspend fun migrateLegacyDollarDefaultToRupees(): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        try {
            val existing = docRef.get().await()
            if (existing.exists() && existing.getString("currencySymbol") == "$") {
                val updates = mutableMapOf<String, Any>(
                    "currencySymbol" to "₹",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (existing.getDouble("defaultMilkPrice") == 1.5) {
                    updates["defaultMilkPrice"] = 60.0
                }
                docRef.update(updates).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
            throw e
        }
    }

    suspend fun ensureDefaultStaffProfiles(): Result<Unit> = runCatching {
        val uid = requireUserId()
        val colRef = staffCollection(uid)
        try {
            val existingDocs = colRef.get().await()
            val existingIds = existingDocs.documents.map { it.id }.toSet()
            val defaults = listOf(
                "admin" to ("Farm Admin" to FarmRole.ADMIN),
                "cattle_handler" to ("Cattle Handler" to FarmRole.CATTLE_HANDLER),
                "inventory_manager" to ("Inventory Manager" to FarmRole.INVENTORY_MANAGER),
                "auditor" to ("Farm Auditor" to FarmRole.AUDITOR)
            )
            val missing = defaults.filter { (id, _) -> id !in existingIds }
            if (missing.isNotEmpty()) {
                val batch = db.batch()
                missing.forEach { (id, info) ->
                    val (defaultName, role) = info
                    val payload = mapOf(
                        "userId" to uid,
                        "name" to defaultName,
                        "role" to role.name,
                        "pinCode" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(colRef.document(id), payload)
                }
                batch.commit().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, colRef.path, auth)
            throw e
        }
    }

    suspend fun saveStaffProfile(profile: StaffProfile): Result<String> = runCatching {
        val uid = requireUserId()
        val colRef = staffCollection(uid)
        val cleanName = profile.name.trim().ifBlank { profile.farmRole.title }.take(80)
        val cleanPin = profile.pinCode.trim().take(12)
        if (profile.id.isBlank()) {
            val docRef = colRef.document()
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "role" to profile.farmRole.name,
                "pinCode" to cleanPin,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                docRef.set(payload).await()
                docRef.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
                throw e
            }
        } else {
            val docRef = colRef.document(profile.id)
            val updates = mapOf(
                "name" to cleanName,
                "role" to profile.farmRole.name,
                "pinCode" to cleanPin,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                docRef.update(updates).await()
                docRef.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
                throw e
            }
        }
    }

    suspend fun updateProfile(profile: UserProfile): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        val cleanFarmName = profile.farmName.ifBlank { "My Dairy Farm" }.take(100)
        val updates = mapOf(
            "displayName" to profile.displayName.ifBlank { "Dairy Farmer" }.take(100),
            "email" to profile.email.take(150),
            "farmName" to cleanFarmName,
            "currencySymbol" to profile.currencySymbol.ifBlank { "₹" }.take(6),
            "defaultMilkPrice" to profile.defaultMilkPrice.coerceIn(0.0, 10000.0),
            "feedingRemindersEnabled" to profile.feedingRemindersEnabled,
            "lowStockAlertsEnabled" to profile.lowStockAlertsEnabled,
            "productionDropAlertsEnabled" to profile.productionDropAlertsEnabled,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.update(updates).await()
            val code = profile.farmJoinCode.trim().uppercase()
            if (code.matches(validCodeRegex)) {
                val codeRef = db.collection("farmCodes").document(code)
                val codeSnap = codeRef.get().await()
                if (codeSnap.exists() && codeSnap.getString("ownerId") == uid) {
                    codeRef.update(
                        mapOf(
                            "farmName" to cleanFarmName,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
            throw e
        }
    }

    private fun roleSortOrder(role: FarmRole): Int = when (role) {
        FarmRole.ADMIN -> 0
        FarmRole.CATTLE_HANDLER -> 1
        FarmRole.INVENTORY_MANAGER -> 2
        FarmRole.AUDITOR -> 3
    }
}
