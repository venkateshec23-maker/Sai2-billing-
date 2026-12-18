package com.example.data.remote

import com.example.data.local.*
import com.example.data.remote.FirestoreMapper.toCreateMap
import com.example.data.remote.FirestoreMapper.toFirestoreMap
import com.example.domain.ShopConstants
import com.example.domain.UploadOutcome
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Locale

sealed interface ShopAccessResult {
    data class Authorized(val config: ShopConfigEntity) : ShopAccessResult
    data class Denied(val email: String, val reason: String) : ShopAccessResult
    data class OfflineCached(val config: ShopConfigEntity?) : ShopAccessResult
}

/**
 * Single remote gateway to Firebase Firestore using the provisioned named database ID.
 * - Never instantiates default FirebaseFirestore.getInstance().
 * - Every list/listener query filters by arrayContains("memberEmails", normalizedEmail) to match firestore.rules.
 * - Uses UUID-keyed transactions so retrying an offline outbox upload never duplicates invoices/payments/stock.
 */
class ShopFirestoreClient(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val shopRef get() = db.collection("shops").document(ShopConstants.SHOP_ID)

    private fun sub(name: String) = shopRef.collection(name)

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Not signed in with Google.")

    private fun normalizedEmail(): String? =
        auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }

    /**
     * Checks whether the signed-in Google user belongs to the 3-owner allowlist.
     * If the shop document does not exist yet and caller is the bootstrap owner, creates it with default details.
     */
    suspend fun verifyOrBootstrapShop(cachedConfig: ShopConfigEntity?): ShopAccessResult {
        val user = auth.currentUser ?: return ShopAccessResult.Denied("", "Please sign in with Google.")
        val email = user.email?.trim()?.lowercase(Locale.ROOT) ?: ""
        if (!user.isEmailVerified || email.isBlank()) {
            return ShopAccessResult.Denied(email, "Your Google account email must be verified.")
        }
        return try {
            val snap = shopRef.get().await()
            if (!snap.exists()) {
                if (email == ShopConstants.BOOTSTRAP_OWNER_EMAIL) {
                    val displayName = user.displayName?.trim()?.ifBlank { "Owner 1" } ?: "Owner 1"
                    val initial = ShopConfigEntity(
                        id = ShopConstants.SHOP_ID,
                        memberEmailsCsv = email,
                        ownerNamesCsv = displayName,
                        updatedByUid = user.uid,
                        updatedByName = displayName,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    shopRef.set(initial.toFirestoreMap(isCreate = true, memberEmails = listOf(email), uid = user.uid, name = displayName)).await()
                    ShopAccessResult.Authorized(initial)
                } else {
                    ShopAccessResult.Denied(email, "Shop not initialized yet. Ask Owner 1 to sign in and add $email in Settings.")
                }
            } else {
                val config = FirestoreMapper.toShopConfig(snap)
                    ?: return ShopAccessResult.Denied(email, "Shop settings are corrupted.")
                if (email in config.memberEmailsList()) {
                    ShopAccessResult.Authorized(config)
                } else {
                    ShopAccessResult.Denied(email, "This email ($email) is not in the 3 authorized shop owners.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.GET, shopRef.path)
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    ShopAccessResult.Denied(email, "Access restricted. Ask an existing shop owner to add $email in Settings (max 3 owners).")
                else ->
                    ShopAccessResult.OfflineCached(cachedConfig)
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, shopRef.path)
            ShopAccessResult.OfflineCached(cachedConfig)
        }
    }

    fun attachListeners(
        ownerEmail: String,
        onShopConfig: (ShopConfigEntity) -> Unit,
        onCategories: (List<CategoryEntity>) -> Unit,
        onSubcategories: (List<SubcategoryEntity>) -> Unit,
        onProducts: (List<ProductEntity>) -> Unit,
        onVarieties: (List<VarietyEntity>) -> Unit,
        onCustomers: (List<CustomerEntity>) -> Unit,
        onInvoices: (List<InvoiceEntity>) -> Unit,
        onInvoiceItems: (List<InvoiceItemEntity>) -> Unit,
        onPayments: (List<PaymentEntity>) -> Unit,
        onStockMovements: (List<StockMovementEntity>) -> Unit,
        onAuditLogs: (List<AuditLogEntity>) -> Unit,
        onError: (Throwable) -> Unit
    ): List<ListenerRegistration> {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || ownerEmail.isBlank()) return emptyList()
        val email = ownerEmail.trim().lowercase(Locale.ROOT)
        val regs = mutableListOf<ListenerRegistration>()

        fun handleErr(path: String, err: FirebaseFirestoreException) {
            if (auth.currentUser?.uid == uid) {
                handleFirestoreError(err, OperationType.LIST, path)
                onError(err)
            }
        }

        regs += shopRef.addSnapshotListener { snap, err ->
            if (err != null) { handleErr(shopRef.path, err); return@addSnapshotListener }
            snap?.let { FirestoreMapper.toShopConfig(it) }?.let(onShopConfig)
        }

        fun <T> listen(col: String, parse: (com.google.firebase.firestore.DocumentSnapshot) -> T?, deliver: (List<T>) -> Unit) {
            val path = "${shopRef.path}/$col"
            regs += sub(col).whereArrayContains("memberEmails", email).addSnapshotListener { snap, err ->
                if (err != null) { handleErr(path, err); return@addSnapshotListener }
                if (snap != null) deliver(snap.documents.mapNotNull(parse))
            }
        }

        listen("categories", FirestoreMapper::toCategory, onCategories)
        listen("subcategories", FirestoreMapper::toSubcategory, onSubcategories)
        listen("products", FirestoreMapper::toProduct, onProducts)
        listen("varieties", FirestoreMapper::toVariety, onVarieties)
        listen("customers", FirestoreMapper::toCustomer, onCustomers)
        listen("invoices", FirestoreMapper::toInvoice, onInvoices)
        listen("invoice_items", FirestoreMapper::toInvoiceItem, onInvoiceItems)
        listen("payments", FirestoreMapper::toPayment, onPayments)
        listen("stock_movements", FirestoreMapper::toStockMovement, onStockMovements)
        listen("audit_logs", FirestoreMapper::toAuditLog, onAuditLogs)
        return regs
    }

    suspend fun updateShopConfig(config: ShopConfigEntity, memberEmails: List<String>, actorName: String): Result<Unit> = runFirestore(OperationType.UPDATE, shopRef.path) {
        val uid = requireUid()
        val snap = shopRef.get().await()
        if (snap.exists()) {
            shopRef.update(config.toFirestoreMap(isCreate = false, memberEmails = memberEmails, uid = uid, name = actorName)).await()
        } else {
            shopRef.set(config.toFirestoreMap(isCreate = true, memberEmails = memberEmails, uid = uid, name = actorName)).await()
        }
    }

    suspend fun refreshMemberEmailsAcrossShop(
        oldCallerEmail: String,
        newMemberEmails: List<String>
    ): Result<Unit> = runFirestore(OperationType.UPDATE, shopRef.path) {
        val collections = listOf(
            "categories", "subcategories", "products", "varieties", "customers",
            "invoices", "invoice_items", "payments", "stock_movements", "audit_logs"
        )
        val refsToUpdate = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        for (col in collections) {
            val snap = sub(col).whereArrayContains("memberEmails", oldCallerEmail).get().await()
            snap.documents.forEach { refsToUpdate.add(it.reference) }
        }
        val payload = mapOf(
            "memberEmails" to newMemberEmails.take(ShopConstants.MAX_OWNERS),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (chunk in refsToUpdate.chunked(400)) {
            val batch = db.batch()
            chunk.forEach { ref -> batch.update(ref, payload) }
            batch.commit().await()
        }
    }

    suspend fun upsertCategory(entity: CategoryEntity, memberEmails: List<String>): Result<Unit> =
        upsertMutable("categories", entity.id,
            createMap = { uid -> entity.toFirestoreMap(true, memberEmails, uid) },
            updateMap = { uid -> entity.toFirestoreMap(false, memberEmails, uid) }
        )

    suspend fun deleteDoc(col: String, id: String): Result<Unit> = runFirestore(OperationType.DELETE, "${shopRef.path}/$col/$id") {
        requireUid()
        sub(col).document(id).delete().await()
    }

    suspend fun upsertSubcategory(entity: SubcategoryEntity, memberEmails: List<String>): Result<Unit> =
        upsertMutable("subcategories", entity.id,
            createMap = { uid -> entity.toFirestoreMap(true, memberEmails, uid) },
            updateMap = { uid -> entity.toFirestoreMap(false, memberEmails, uid) }
        )

    suspend fun upsertProduct(entity: ProductEntity, memberEmails: List<String>): Result<Unit> =
        upsertMutable("products", entity.id,
            createMap = { uid -> entity.toFirestoreMap(true, memberEmails, uid) },
            updateMap = { uid -> entity.toFirestoreMap(false, memberEmails, uid) }
        )

    suspend fun upsertVarietyWithAudit(entity: VarietyEntity, auditLog: AuditLogEntity?, memberEmails: List<String>): Result<Unit> =
        runFirestore(OperationType.WRITE, "${shopRef.path}/varieties/${entity.id}") {
            val uid = requireUid()
            val ref = sub("varieties").document(entity.id)
            val exists = ref.get().await().exists()
            val batch = db.batch()
            if (exists) batch.update(ref, entity.toFirestoreMap(false, memberEmails, uid))
            else batch.set(ref, entity.toFirestoreMap(true, memberEmails, uid))
            if (auditLog != null) {
                batch.set(sub("audit_logs").document(auditLog.id), auditLog.toCreateMap(memberEmails, uid))
            }
            batch.commit().await()
        }

    suspend fun upsertCustomer(entity: CustomerEntity, memberEmails: List<String>): Result<Unit> =
        upsertMutable("customers", entity.id,
            createMap = { uid -> entity.toFirestoreMap(true, memberEmails, uid) },
            updateMap = { uid -> entity.toFirestoreMap(false, memberEmails, uid) }
        )

    /**
     * UUID-idempotent atomic invoice upload. If invoice doc already exists, returns ALREADY_EXISTS
     * without adding duplicate line items, payments, or stock deductions.
     */
    suspend fun uploadInvoiceBundle(
        invoice: InvoiceEntity,
        items: List<InvoiceItemEntity>,
        payments: List<PaymentEntity>,
        movements: List<StockMovementEntity>,
        memberEmails: List<String>
    ): Result<UploadOutcome> = runFirestore(OperationType.CREATE, "${shopRef.path}/invoices/${invoice.id}") {
        val uid = requireUid()
        val invRef = sub("invoices").document(invoice.id)
        val outcome = db.runTransaction { tx ->
            val existing = tx.get(invRef)
            if (existing.exists()) {
                UploadOutcome.ALREADY_EXISTS
            } else {
                tx.set(invRef, invoice.toCreateMap(memberEmails, uid))
                items.forEach { item ->
                    tx.set(sub("invoice_items").document(item.id), item.toCreateMap(memberEmails, uid))
                }
                payments.forEach { p ->
                    tx.set(sub("payments").document(p.id), p.toCreateMap(memberEmails, uid))
                }
                movements.forEach { m ->
                    tx.set(sub("stock_movements").document(m.id), m.toCreateMap(memberEmails, uid))
                }
                UploadOutcome.CREATED
            }
        }.await()

        // If restored from backup as already CANCELLED, perform the allowed status transition next
        if (outcome == UploadOutcome.CREATED && invoice.status == "CANCELLED") {
            invRef.update(
                mapOf(
                    "status" to "CANCELLED",
                    "cancelReason" to (invoice.cancelReason ?: "Restored cancelled invoice").take(300),
                    "cancelledByUid" to uid,
                    "cancelledByName" to (invoice.cancelledByName ?: invoice.createdByName).take(120),
                    "cancelledAtMillis" to (invoice.cancelledAtMillis ?: invoice.issuedAtMillis),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        outcome
    }

    suspend fun uploadInvoiceCancellation(
        invoiceId: String,
        cancelReason: String,
        cancelledByName: String,
        cancelledAtMillis: Long,
        reversalPayments: List<PaymentEntity>,
        reversalMovements: List<StockMovementEntity>,
        auditLog: AuditLogEntity,
        memberEmails: List<String>
    ): Result<Unit> = runFirestore(OperationType.UPDATE, "${shopRef.path}/invoices/$invoiceId") {
        val uid = requireUid()
        val invRef = sub("invoices").document(invoiceId)
        db.runTransaction { tx ->
            val snap = tx.get(invRef)
            if (snap.exists() && snap.getString("status") == "ACTIVE") {
                tx.update(
                    invRef,
                    mapOf(
                        "status" to "CANCELLED",
                        "cancelReason" to cancelReason.take(300),
                        "cancelledByUid" to uid,
                        "cancelledByName" to cancelledByName.take(120),
                        "cancelledAtMillis" to cancelledAtMillis,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                reversalPayments.forEach { p ->
                    tx.set(sub("payments").document(p.id), p.toCreateMap(memberEmails, uid))
                }
                reversalMovements.forEach { m ->
                    tx.set(sub("stock_movements").document(m.id), m.toCreateMap(memberEmails, uid))
                }
                tx.set(sub("audit_logs").document(auditLog.id), auditLog.toCreateMap(memberEmails, uid))
            }
            Unit
        }.await()
    }

    suspend fun uploadPaymentIdempotent(payment: PaymentEntity, memberEmails: List<String>): Result<Unit> =
        runFirestore(OperationType.CREATE, "${shopRef.path}/payments/${payment.id}") {
            val uid = requireUid()
            val ref = sub("payments").document(payment.id)
            if (!ref.get().await().exists()) {
                ref.set(payment.toCreateMap(memberEmails, uid)).await()
            }
        }

    suspend fun uploadStockMovementIdempotent(
        movement: StockMovementEntity,
        auditLog: AuditLogEntity?,
        memberEmails: List<String>
    ): Result<Unit> = runFirestore(OperationType.CREATE, "${shopRef.path}/stock_movements/${movement.id}") {
        val uid = requireUid()
        val ref = sub("stock_movements").document(movement.id)
        if (!ref.get().await().exists()) {
            val batch = db.batch()
            batch.set(ref, movement.toCreateMap(memberEmails, uid))
            if (auditLog != null) {
                batch.set(sub("audit_logs").document(auditLog.id), auditLog.toCreateMap(memberEmails, uid))
            }
            batch.commit().await()
        }
    }

    suspend fun uploadStockReview(
        movementId: String,
        reviewerName: String,
        reviewedAtMillis: Long,
        note: String,
        auditLog: AuditLogEntity,
        memberEmails: List<String>
    ): Result<Unit> = runFirestore(OperationType.UPDATE, "${shopRef.path}/stock_movements/$movementId") {
        val uid = requireUid()
        val ref = sub("stock_movements").document(movementId)
        val snap = ref.get().await()
        if (snap.exists() && snap.getString("movementType") == "SALE" && snap.getBoolean("reviewed") == false) {
            val batch = db.batch()
            batch.update(
                ref,
                mapOf(
                    "flaggedNegative" to true,
                    "reviewed" to true,
                    "reviewedByUid" to uid,
                    "reviewedByName" to reviewerName.take(120),
                    "reviewedAtMillis" to reviewedAtMillis,
                    "reviewNote" to note.take(300).ifBlank { "Reviewed" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(sub("audit_logs").document(auditLog.id), auditLog.toCreateMap(memberEmails, uid))
            batch.commit().await()
        }
    }

    suspend fun uploadAuditLog(auditLog: AuditLogEntity, memberEmails: List<String>): Result<Unit> =
        runFirestore(OperationType.CREATE, "${shopRef.path}/audit_logs/${auditLog.id}") {
            val uid = requireUid()
            val ref = sub("audit_logs").document(auditLog.id)
            if (!ref.get().await().exists()) {
                ref.set(auditLog.toCreateMap(memberEmails, uid)).await()
            }
        }

    private suspend fun upsertMutable(
        col: String,
        id: String,
        createMap: (String) -> Map<String, Any>,
        updateMap: (String) -> Map<String, Any>
    ): Result<Unit> = runFirestore(OperationType.WRITE, "${shopRef.path}/$col/$id") {
        val uid = requireUid()
        val ref = sub(col).document(id)
        if (ref.get().await().exists()) {
            ref.update(updateMap(uid)).await()
        } else {
            ref.set(createMap(uid)).await()
        }
    }

    private inline fun <T> runFirestore(op: OperationType, path: String, block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, path)
            Result.failure(e)
        }
    }
}
