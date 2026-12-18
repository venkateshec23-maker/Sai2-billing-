package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {

    // Shop config
    @Query("SELECT * FROM shop_config WHERE id = :id LIMIT 1")
    fun observeShopConfig(id: String): Flow<ShopConfigEntity?>

    @Query("SELECT * FROM shop_config WHERE id = :id LIMIT 1")
    suspend fun getShopConfig(id: String): ShopConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShopConfig(config: ShopConfigEntity)

    // Categories
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(item: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: String)

    // Subcategories
    @Query("SELECT * FROM subcategories ORDER BY sortOrder ASC, name ASC")
    fun observeSubcategories(): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM subcategories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllSubcategories(): List<SubcategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubcategories(items: List<SubcategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubcategory(item: SubcategoryEntity)

    @Query("DELETE FROM subcategories WHERE id = :id")
    suspend fun deleteSubcategory(id: String)

    // Products
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllProducts(): List<ProductEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(items: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(item: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProduct(id: String)

    // Varieties
    @Query("SELECT * FROM varieties ORDER BY name ASC")
    fun observeVarieties(): Flow<List<VarietyEntity>>

    @Query("SELECT * FROM varieties ORDER BY name ASC")
    suspend fun getAllVarieties(): List<VarietyEntity>

    @Query("SELECT * FROM varieties WHERE id = :id LIMIT 1")
    suspend fun getVariety(id: String): VarietyEntity?

    @Query("SELECT * FROM varieties WHERE barcode = :barcode AND active = 1 LIMIT 1")
    suspend fun findVarietyByBarcode(barcode: String): VarietyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVarieties(items: List<VarietyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariety(item: VarietyEntity)

    @Query("DELETE FROM varieties WHERE id = :id")
    suspend fun deleteVariety(id: String)

    // Customers
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun observeCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomer(id: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE mobile = :mobile LIMIT 1")
    suspend fun findCustomerByMobile(mobile: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomers(items: List<CustomerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(item: CustomerEntity)

    // Invoices
    @Query("SELECT * FROM invoices ORDER BY issuedAtMillis DESC")
    fun observeInvoices(): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices ORDER BY issuedAtMillis DESC")
    suspend fun getAllInvoices(): List<InvoiceEntity>

    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    suspend fun getInvoice(id: String): InvoiceEntity?

    @Query("SELECT COALESCE(MAX(seqNumber), 0) FROM invoices WHERE deviceId = :deviceId AND financialYear = :fy")
    suspend fun getMaxSeqForDevice(deviceId: String, fy: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoices(items: List<InvoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInvoiceIgnore(item: InvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoice(item: InvoiceEntity)

    // Invoice items
    @Query("SELECT * FROM invoice_items")
    fun observeInvoiceItems(): Flow<List<InvoiceItemEntity>>

    @Query("SELECT * FROM invoice_items")
    suspend fun getAllInvoiceItems(): List<InvoiceItemEntity>

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun getItemsForInvoice(invoiceId: String): List<InvoiceItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoiceItems(items: List<InvoiceItemEntity>)

    // Payments
    @Query("SELECT * FROM payments ORDER BY paidAtMillis DESC")
    fun observePayments(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments ORDER BY paidAtMillis DESC")
    suspend fun getAllPayments(): List<PaymentEntity>

    @Query("SELECT * FROM payments WHERE invoiceId = :invoiceId ORDER BY paidAtMillis ASC")
    suspend fun getPaymentsForInvoice(invoiceId: String): List<PaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayments(items: List<PaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayment(item: PaymentEntity)

    // Stock movements
    @Query("SELECT * FROM stock_movements ORDER BY movedAtMillis DESC")
    fun observeStockMovements(): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements ORDER BY movedAtMillis DESC")
    suspend fun getAllStockMovements(): List<StockMovementEntity>

    @Query("SELECT * FROM stock_movements WHERE invoiceId = :invoiceId")
    suspend fun getStockMovementsForInvoice(invoiceId: String): List<StockMovementEntity>

    @Query("SELECT COALESCE(SUM(deltaMilli), 0) FROM stock_movements WHERE varietyId = :varietyId")
    suspend fun getStockBalanceMilli(varietyId: String): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStockMovements(items: List<StockMovementEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStockMovement(item: StockMovementEntity)

    // Audit logs
    @Query("SELECT * FROM audit_logs ORDER BY occurredAtMillis DESC")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY occurredAtMillis DESC")
    suspend fun getAllAuditLogs(): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLogs(items: List<AuditLogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLog(item: AuditLogEntity)

    // Outbox queue
    @Query("SELECT * FROM outbox_queue ORDER BY createdAtMillis ASC")
    fun observeOutbox(): Flow<List<OutboxEntity>>

    @Query("SELECT COUNT(*) FROM outbox_queue")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM outbox_queue ORDER BY createdAtMillis ASC LIMIT :limit")
    suspend fun getPendingOutbox(limit: Int = 25): List<OutboxEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(item: OutboxEntity)

    @Query("DELETE FROM outbox_queue WHERE id = :id")
    suspend fun deleteOutbox(id: String)

    @Query("UPDATE outbox_queue SET status = :status, retryCount = :retryCount, lastError = :lastError WHERE id = :id")
    suspend fun updateOutboxStatus(id: String, status: String, retryCount: Int, lastError: String?)

    @Query("UPDATE outbox_queue SET status = 'PENDING', retryCount = 0, lastError = NULL WHERE status = 'FAILED'")
    suspend fun resetFailedOutbox()

    @Query("DELETE FROM outbox_queue")
    suspend fun clearOutbox()

    // Atomic ledger transactions
    @Transaction
    suspend fun commitInvoice(
        invoice: InvoiceEntity,
        items: List<InvoiceItemEntity>,
        payments: List<PaymentEntity>,
        stockMovements: List<StockMovementEntity>,
        outbox: OutboxEntity?
    ) {
        upsertInvoice(invoice)
        upsertInvoiceItems(items)
        if (payments.isNotEmpty()) upsertPayments(payments)
        if (stockMovements.isNotEmpty()) upsertStockMovements(stockMovements)
        if (outbox != null) enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun commitInvoiceCancellation(
        cancelledInvoice: InvoiceEntity,
        reversalPayments: List<PaymentEntity>,
        reversalMovements: List<StockMovementEntity>,
        auditLog: AuditLogEntity,
        outbox: OutboxEntity?
    ) {
        upsertInvoice(cancelledInvoice)
        if (reversalPayments.isNotEmpty()) upsertPayments(reversalPayments)
        if (reversalMovements.isNotEmpty()) upsertStockMovements(reversalMovements)
        upsertAuditLog(auditLog)
        if (outbox != null) enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun commitPayment(payment: PaymentEntity, outbox: OutboxEntity?) {
        upsertPayment(payment)
        if (outbox != null) enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun commitStockMovement(
        movement: StockMovementEntity,
        auditLog: AuditLogEntity?,
        outbox: OutboxEntity?
    ) {
        upsertStockMovement(movement)
        if (auditLog != null) upsertAuditLog(auditLog)
        if (outbox != null) enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun commitVarietyWithAudit(
        variety: VarietyEntity,
        auditLog: AuditLogEntity?,
        outbox: OutboxEntity?
    ) {
        upsertVariety(variety)
        if (auditLog != null) upsertAuditLog(auditLog)
        if (outbox != null) enqueueOutbox(outbox)
    }

    @Transaction
    suspend fun clearAllShopData() {
        clearOutbox()
        deleteAllAuditLogs()
        deleteAllStockMovements()
        deleteAllPayments()
        deleteAllInvoiceItems()
        deleteAllInvoices()
        deleteAllCustomers()
        deleteAllVarieties()
        deleteAllProducts()
        deleteAllSubcategories()
        deleteAllCategories()
    }

    @Query("DELETE FROM audit_logs") suspend fun deleteAllAuditLogs()
    @Query("DELETE FROM stock_movements") suspend fun deleteAllStockMovements()
    @Query("DELETE FROM payments") suspend fun deleteAllPayments()
    @Query("DELETE FROM invoice_items") suspend fun deleteAllInvoiceItems()
    @Query("DELETE FROM invoices") suspend fun deleteAllInvoices()
    @Query("DELETE FROM customers") suspend fun deleteAllCustomers()
    @Query("DELETE FROM varieties") suspend fun deleteAllVarieties()
    @Query("DELETE FROM products") suspend fun deleteAllProducts()
    @Query("DELETE FROM subcategories") suspend fun deleteAllSubcategories()
    @Query("DELETE FROM categories") suspend fun deleteAllCategories()
}
