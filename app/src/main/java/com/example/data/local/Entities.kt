package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.PriceList
import com.example.domain.ShopConstants

@Entity(tableName = "shop_config")
data class ShopConfigEntity(
    @PrimaryKey val id: String = ShopConstants.SHOP_ID,
    val nameEn: String = ShopConstants.DEFAULT_NAME_EN,
    val nameKn: String = ShopConstants.DEFAULT_NAME_KN,
    val addressEn: String = ShopConstants.DEFAULT_ADDRESS_EN,
    val addressKn: String = ShopConstants.DEFAULT_ADDRESS_KN,
    val phone1: String = ShopConstants.DEFAULT_PHONE_1,
    val phone2: String = ShopConstants.DEFAULT_PHONE_2,
    val gstin: String = ShopConstants.DEFAULT_GSTIN,
    val jurisdiction: String = ShopConstants.DEFAULT_JURISDICTION,
    val gstMode: String = "COMPOSITION",
    val upiId: String = "",
    val upiPayeeName: String = ShopConstants.DEFAULT_NAME_EN,
    val upiVerified: Boolean = false,
    val shopQrBase64: String = "",
    val ownerQrBase64: String = "",
    /** Pipe-separated lowercase verified emails (max 3) */
    val memberEmailsCsv: String = ShopConstants.BOOTSTRAP_OWNER_EMAIL,
    /** Pipe-separated display names matching memberEmails order */
    val ownerNamesCsv: String = "Owner 1",
    val updatedByUid: String = "",
    val updatedByName: String = "",
    val updatedAtMillis: Long = 0L
) {
    fun memberEmailsList(): List<String> =
        memberEmailsCsv.split("|").map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(ShopConstants.MAX_OWNERS)

    fun ownerNamesList(): List<String> =
        ownerNamesCsv.split("|").map { it.trim() }.take(ShopConstants.MAX_OWNERS)
}

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameKn: String = "",
    val sortOrder: Int = 0,
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "subcategories",
    indices = [Index("categoryId")]
)
data class SubcategoryEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val name: String,
    val nameKn: String = "",
    val sortOrder: Int = 0,
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "products",
    indices = [Index("categoryId"), Index("subcategoryId")]
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val subcategoryId: String,
    val name: String,
    val nameKn: String = "",
    val brand: String = "",
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "varieties",
    indices = [Index("productId"), Index("barcode")]
)
data class VarietyEntity(
    @PrimaryKey val id: String,
    val productId: String,
    val name: String,
    val nameKn: String = "",
    val unit: String = "pcs",
    val retailPaise: Long = 0L,
    val wholesalePaise: Long = 0L,
    val regularPaise: Long = 0L,
    val specialPaise: Long = 0L,
    val purchaseCostPaise: Long? = null,
    val barcode: String? = null,
    val hsn: String? = null,
    val gstBps: Int? = null,
    val taxInclusive: Boolean = false,
    val imageBase64: String? = null,
    val warrantyMonths: Int = 0,
    val trackStock: Boolean = true,
    val lowStockMilli: Long = 0L,
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    val updatedAtMillis: Long = 0L
) {
    fun rateFor(list: PriceList): Long = when (list) {
        PriceList.RETAIL -> retailPaise
        PriceList.WHOLESALE -> if (wholesalePaise > 0L) wholesalePaise else retailPaise
        PriceList.REGULAR -> if (regularPaise > 0L) regularPaise else retailPaise
        PriceList.SPECIAL -> if (specialPaise > 0L) specialPaise else retailPaise
    }
}

@Entity(
    tableName = "customers",
    indices = [Index("mobile")]
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val mobile: String? = null,
    val address: String? = null,
    val gstin: String? = null,
    val priceList: String = "RETAIL",
    val notes: String? = null,
    val createdByUid: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "invoices",
    indices = [Index("invoiceNumber", unique = true), Index("customerId"), Index("issuedAtMillis"), Index("deviceId")]
)
data class InvoiceEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val deviceId: String,
    val financialYear: String,
    val seqNumber: Long,
    val billType: String,
    val interState: Boolean,
    val taxInclusive: Boolean,
    val customerId: String? = null,
    val customerName: String,
    val customerMobile: String? = null,
    val buyerGstin: String? = null,
    val priceList: String = "RETAIL",
    val subtotalPaise: Long,
    val itemDiscountPaise: Long,
    val billDiscountPaise: Long,
    val billDiscountType: String,
    val billDiscountValue: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val roundOffPaise: Long,
    val grandTotalPaise: Long,
    val status: String = "ACTIVE",
    val cancelReason: String? = null,
    val cancelledByUid: String? = null,
    val cancelledByName: String? = null,
    val cancelledAtMillis: Long? = null,
    val notes: String? = null,
    val issuedAtMillis: Long,
    val createdByUid: String,
    val createdByName: String,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "invoice_items",
    indices = [Index("invoiceId"), Index("varietyId"), Index("serialNumber")]
)
data class InvoiceItemEntity(
    @PrimaryKey val id: String,
    val invoiceId: String,
    val varietyId: String? = null,
    val productName: String,
    val varietyName: String = "",
    val categoryName: String? = null,
    val hsn: String? = null,
    val unit: String = "pcs",
    val qtyMilli: Long,
    val ratePaise: Long,
    val discountType: String = "NONE",
    val discountValue: Long = 0L,
    val discountPaise: Long = 0L,
    val billDiscountSharePaise: Long = 0L,
    val gstBps: Int? = null,
    val taxInclusive: Boolean = false,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long,
    val purchaseCostPaise: Long? = null,
    val serialNumber: String? = null,
    val warrantyMonths: Int = 0,
    val warrantyExpiryMillis: Long? = null,
    val createdByUid: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "payments",
    indices = [Index("invoiceId"), Index("customerId"), Index("paidAtMillis")]
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val invoiceId: String? = null,
    val customerId: String? = null,
    val method: String,
    val amountPaise: Long,
    val upiConfirmed: Boolean = false,
    val upiRef: String? = null,
    val upiQrSource: String? = null,
    val note: String? = null,
    val paidAtMillis: Long,
    val deviceId: String,
    val recordedByUid: String,
    val recordedByName: String,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "stock_movements",
    indices = [Index("varietyId"), Index("invoiceId"), Index("movedAtMillis")]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val varietyId: String,
    val invoiceId: String? = null,
    val movementType: String,
    val deltaMilli: Long,
    val reason: String? = null,
    val flaggedNegative: Boolean = false,
    val reviewed: Boolean = false,
    val reviewedByUid: String? = null,
    val reviewedByName: String? = null,
    val reviewedAtMillis: Long? = null,
    val reviewNote: String? = null,
    val deviceId: String,
    val movedAtMillis: Long,
    val createdByUid: String,
    val createdByName: String,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "audit_logs",
    indices = [Index("occurredAtMillis"), Index("action")]
)
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val entityLabel: String,
    val beforeSummary: String? = null,
    val afterSummary: String? = null,
    val reason: String? = null,
    val deviceId: String,
    val actorUid: String,
    val actorName: String,
    val actorEmail: String,
    val occurredAtMillis: Long,
    val updatedAtMillis: Long = 0L
)

@Entity(
    tableName = "outbox_queue",
    indices = [Index("status"), Index("createdAtMillis")]
)
data class OutboxEntity(
    @PrimaryKey val id: String,
    val opType: String,
    val entityId: String,
    val payloadJson: String,
    val status: String = "PENDING", // PENDING, FAILED
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMillis: Long
)
