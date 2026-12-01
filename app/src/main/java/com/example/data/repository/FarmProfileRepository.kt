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

class FarmProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun staffCollection(userId: String) =
        db.collection("users").document(userId).collection("staffProfiles")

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
                if (auth.currentUser?.uid == userId) {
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
                if (auth.currentUser?.uid == userId) {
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
        val updates = mapOf(
            "displayName" to profile.displayName.ifBlank { "Dairy Farmer" }.take(100),
            "email" to profile.email.take(150),
            "farmName" to profile.farmName.ifBlank { "My Dairy Farm" }.take(100),
            "currencySymbol" to profile.currencySymbol.ifBlank { "₹" }.take(6),
            "defaultMilkPrice" to profile.defaultMilkPrice.coerceIn(0.0, 10000.0),
            "feedingRemindersEnabled" to profile.feedingRemindersEnabled,
            "lowStockAlertsEnabled" to profile.lowStockAlertsEnabled,
            "productionDropAlertsEnabled" to profile.productionDropAlertsEnabled,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.update(updates).await()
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
