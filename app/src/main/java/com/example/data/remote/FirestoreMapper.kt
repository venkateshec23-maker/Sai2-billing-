package com.example.data.remote

import com.example.data.local.*
import com.example.domain.ShopConstants
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue

/**
 * 1:1 Kotlin <-> Firestore map serialization matching firestore.rules strictly.
 * - Never includes "id" in write maps.
 * - Strips null optional fields via filterValues { it != null }.
 * - Always writes FieldValue.serverTimestamp() for createdAt/updatedAt on create, and updatedAt on update.
 * - Uses ServerTimestampBehavior.ESTIMATE and safe typed getters on read (no unsafe Int casts).
 */
object FirestoreMapper {

    private fun nonNull(map: Map<String, Any?>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>(map.size)
        for ((k, v) in map) {
            if (v != null) out[k] = v
        }
        return out
    }

    private fun DocumentSnapshot.tsMillis(field: String, fallback: Long = 0L): Long =
        getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: fallback

    private fun DocumentSnapshot.stringList(field: String): List<String> {
        val raw = get(field) as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? String }
    }

    private fun DocumentSnapshot.longOrNull(field: String): Long? =
        (get(field) as? Number)?.toLong()

    private fun DocumentSnapshot.intOrNull(field: String): Int? =
        (get(field) as? Number)?.toInt()

    // --- ShopConfig ---
    fun ShopConfigEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String, name: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "nameEn" to nameEn.take(160),
            "nameKn" to nameKn.take(200),
            "addressEn" to addressEn.take(300),
            "addressKn" to addressKn.take(300).ifBlank { null },
            "phone1" to phone1.take(25),
            "phone2" to phone2.take(25).ifBlank { null },
            "gstin" to gstin.take(30),
            "jurisdiction" to jurisdiction.take(160).ifBlank { null },
            "gstMode" to gstMode,
            "upiId" to upiId.take(120).ifBlank { null },
            "upiPayeeName" to upiPayeeName.take(120).ifBlank { null },
            "upiVerified" to upiVerified,
            "shopQrBase64" to shopQrBase64.take(260000).ifBlank { null },
            "ownerQrBase64" to ownerQrBase64.take(260000).ifBlank { null },
            "memberEmails" to memberEmails.take(ShopConstants.MAX_OWNERS),
            "ownerNames" to ownerNamesList().take(ShopConstants.MAX_OWNERS),
            "updatedByUid" to uid,
            "updatedByName" to name.take(120).ifBlank { null },
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) m["createdAt"] = FieldValue.serverTimestamp()
        return nonNull(m)
    }

    fun toShopConfig(doc: DocumentSnapshot): ShopConfigEntity? {
        if (!doc.exists()) return null
        val emails = doc.stringList("memberEmails").ifEmpty { listOf(ShopConstants.BOOTSTRAP_OWNER_EMAIL) }
        val names = doc.stringList("ownerNames")
        return ShopConfigEntity(
            id = doc.id,
            nameEn = doc.getString("nameEn") ?: ShopConstants.DEFAULT_NAME_EN,
            nameKn = doc.getString("nameKn") ?: ShopConstants.DEFAULT_NAME_KN,
            addressEn = doc.getString("addressEn") ?: ShopConstants.DEFAULT_ADDRESS_EN,
            addressKn = doc.getString("addressKn") ?: ShopConstants.DEFAULT_ADDRESS_KN,
            phone1 = doc.getString("phone1") ?: ShopConstants.DEFAULT_PHONE_1,
            phone2 = doc.getString("phone2") ?: "",
            gstin = doc.getString("gstin") ?: ShopConstants.DEFAULT_GSTIN,
            jurisdiction = doc.getString("jurisdiction") ?: ShopConstants.DEFAULT_JURISDICTION,
            gstMode = doc.getString("gstMode") ?: "COMPOSITION",
            upiId = doc.getString("upiId") ?: "",
            upiPayeeName = doc.getString("upiPayeeName") ?: ShopConstants.DEFAULT_NAME_EN,
            upiVerified = doc.getBoolean("upiVerified") ?: false,
            shopQrBase64 = doc.getString("shopQrBase64") ?: "",
            ownerQrBase64 = doc.getString("ownerQrBase64") ?: "",
            memberEmailsCsv = emails.joinToString("|"),
            ownerNamesCsv = names.joinToString("|"),
            updatedByUid = doc.getString("updatedByUid") ?: "",
            updatedByName = doc.getString("updatedByName") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Category ---
    fun CategoryEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "name" to name.take(120),
            "nameKn" to nameKn.take(160).ifBlank { null },
            "sortOrder" to sortOrder,
            "active" to active,
            "memberEmails" to memberEmails,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            m["createdByUid"] = uid
            m["createdAt"] = FieldValue.serverTimestamp()
        }
        return nonNull(m)
    }

    fun toCategory(doc: DocumentSnapshot): CategoryEntity? {
        if (!doc.exists()) return null
        return CategoryEntity(
            id = doc.id,
            name = doc.getString("name") ?: return null,
            nameKn = doc.getString("nameKn") ?: "",
            sortOrder = doc.intOrNull("sortOrder") ?: 0,
            active = doc.getBoolean("active") ?: true,
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Subcategory ---
    fun SubcategoryEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "categoryId" to categoryId,
            "name" to name.take(120),
            "nameKn" to nameKn.take(160).ifBlank { null },
            "sortOrder" to sortOrder,
            "active" to active,
            "memberEmails" to memberEmails,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            m["createdByUid"] = uid
            m["createdAt"] = FieldValue.serverTimestamp()
        }
        return nonNull(m)
    }

    fun toSubcategory(doc: DocumentSnapshot): SubcategoryEntity? {
        if (!doc.exists()) return null
        return SubcategoryEntity(
            id = doc.id,
            categoryId = doc.getString("categoryId") ?: return null,
            name = doc.getString("name") ?: return null,
            nameKn = doc.getString("nameKn") ?: "",
            sortOrder = doc.intOrNull("sortOrder") ?: 0,
            active = doc.getBoolean("active") ?: true,
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Product ---
    fun ProductEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "categoryId" to categoryId,
            "subcategoryId" to subcategoryId,
            "name" to name.take(160),
            "nameKn" to nameKn.take(200).ifBlank { null },
            "brand" to brand.take(100).ifBlank { null },
            "active" to active,
            "memberEmails" to memberEmails,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            m["createdByUid"] = uid
            m["createdAt"] = FieldValue.serverTimestamp()
        }
        return nonNull(m)
    }

    fun toProduct(doc: DocumentSnapshot): ProductEntity? {
        if (!doc.exists()) return null
        return ProductEntity(
            id = doc.id,
            categoryId = doc.getString("categoryId") ?: return null,
            subcategoryId = doc.getString("subcategoryId") ?: return null,
            name = doc.getString("name") ?: return null,
            nameKn = doc.getString("nameKn") ?: "",
            brand = doc.getString("brand") ?: "",
            active = doc.getBoolean("active") ?: true,
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Variety ---
    fun VarietyEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "productId" to productId,
            "name" to name.take(160),
            "nameKn" to nameKn.take(200).ifBlank { null },
            "unit" to unit,
            "retailPaise" to retailPaise,
            "wholesalePaise" to wholesalePaise,
            "regularPaise" to regularPaise,
            "specialPaise" to specialPaise,
            "purchaseCostPaise" to purchaseCostPaise,
            "barcode" to barcode?.take(80)?.ifBlank { null },
            "hsn" to hsn?.take(20)?.ifBlank { null },
            "gstBps" to gstBps,
            "taxInclusive" to taxInclusive,
            "imageBase64" to imageBase64?.take(220000)?.ifBlank { null },
            "warrantyMonths" to warrantyMonths,
            "trackStock" to trackStock,
            "lowStockMilli" to lowStockMilli,
            "active" to active,
            "memberEmails" to memberEmails,
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            m["createdByUid"] = uid
            m["createdAt"] = FieldValue.serverTimestamp()
        }
        return nonNull(m)
    }

    fun toVariety(doc: DocumentSnapshot): VarietyEntity? {
        if (!doc.exists()) return null
        return VarietyEntity(
            id = doc.id,
            productId = doc.getString("productId") ?: return null,
            name = doc.getString("name") ?: return null,
            nameKn = doc.getString("nameKn") ?: "",
            unit = doc.getString("unit") ?: "pcs",
            retailPaise = doc.longOrNull("retailPaise") ?: 0L,
            wholesalePaise = doc.longOrNull("wholesalePaise") ?: 0L,
            regularPaise = doc.longOrNull("regularPaise") ?: 0L,
            specialPaise = doc.longOrNull("specialPaise") ?: 0L,
            purchaseCostPaise = doc.longOrNull("purchaseCostPaise"),
            barcode = doc.getString("barcode"),
            hsn = doc.getString("hsn"),
            gstBps = doc.intOrNull("gstBps"),
            taxInclusive = doc.getBoolean("taxInclusive") ?: false,
            imageBase64 = doc.getString("imageBase64"),
            warrantyMonths = doc.intOrNull("warrantyMonths") ?: 0,
            trackStock = doc.getBoolean("trackStock") ?: true,
            lowStockMilli = doc.longOrNull("lowStockMilli") ?: 0L,
            active = doc.getBoolean("active") ?: true,
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedByUid = doc.getString("updatedByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Customer ---
    fun CustomerEntity.toFirestoreMap(isCreate: Boolean, memberEmails: List<String>, uid: String): Map<String, Any> {
        val m = mutableMapOf<String, Any?>(
            "name" to name.take(160),
            "mobile" to mobile?.take(25)?.ifBlank { null },
            "address" to address?.take(300)?.ifBlank { null },
            "gstin" to gstin?.take(30)?.ifBlank { null },
            "priceList" to priceList,
            "notes" to notes?.take(500)?.ifBlank { null },
            "memberEmails" to memberEmails,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isCreate) {
            m["createdByUid"] = uid
            m["createdAt"] = FieldValue.serverTimestamp()
        }
        return nonNull(m)
    }

    fun toCustomer(doc: DocumentSnapshot): CustomerEntity? {
        if (!doc.exists()) return null
        return CustomerEntity(
            id = doc.id,
            name = doc.getString("name") ?: return null,
            mobile = doc.getString("mobile"),
            address = doc.getString("address"),
            gstin = doc.getString("gstin"),
            priceList = doc.getString("priceList") ?: "RETAIL",
            notes = doc.getString("notes"),
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Invoice (always created ACTIVE; cancellations use cancelUpdateMap) ---
    fun InvoiceEntity.toCreateMap(memberEmails: List<String>, uid: String): Map<String, Any> = nonNull(
        mapOf(
            "invoiceNumber" to invoiceNumber.take(40),
            "deviceId" to deviceId,
            "financialYear" to financialYear.take(12),
            "seqNumber" to seqNumber,
            "billType" to billType,
            "interState" to interState,
            "taxInclusive" to taxInclusive,
            "customerId" to customerId?.ifBlank { null },
            "customerName" to customerName.take(160),
            "customerMobile" to customerMobile?.take(25)?.ifBlank { null },
            "buyerGstin" to buyerGstin?.take(30)?.ifBlank { null },
            "priceList" to priceList,
            "subtotalPaise" to subtotalPaise,
            "itemDiscountPaise" to itemDiscountPaise,
            "billDiscountPaise" to billDiscountPaise,
            "billDiscountType" to billDiscountType,
            "billDiscountValue" to billDiscountValue,
            "taxablePaise" to taxablePaise,
            "cgstPaise" to cgstPaise,
            "sgstPaise" to sgstPaise,
            "igstPaise" to igstPaise,
            "roundOffPaise" to roundOffPaise,
            "grandTotalPaise" to grandTotalPaise,
            "status" to "ACTIVE",
            "notes" to notes?.take(500)?.ifBlank { null },
            "issuedAtMillis" to issuedAtMillis,
            "createdByUid" to uid,
            "createdByName" to createdByName.take(120).ifBlank { "Owner" },
            "memberEmails" to memberEmails,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    fun toInvoice(doc: DocumentSnapshot): InvoiceEntity? {
        if (!doc.exists()) return null
        return InvoiceEntity(
            id = doc.id,
            invoiceNumber = doc.getString("invoiceNumber") ?: return null,
            deviceId = doc.getString("deviceId") ?: "D1",
            financialYear = doc.getString("financialYear") ?: "",
            seqNumber = doc.longOrNull("seqNumber") ?: 1L,
            billType = doc.getString("billType") ?: "NORMAL",
            interState = doc.getBoolean("interState") ?: false,
            taxInclusive = doc.getBoolean("taxInclusive") ?: false,
            customerId = doc.getString("customerId"),
            customerName = doc.getString("customerName") ?: "Walk-in",
            customerMobile = doc.getString("customerMobile"),
            buyerGstin = doc.getString("buyerGstin"),
            priceList = doc.getString("priceList") ?: "RETAIL",
            subtotalPaise = doc.longOrNull("subtotalPaise") ?: 0L,
            itemDiscountPaise = doc.longOrNull("itemDiscountPaise") ?: 0L,
            billDiscountPaise = doc.longOrNull("billDiscountPaise") ?: 0L,
            billDiscountType = doc.getString("billDiscountType") ?: "NONE",
            billDiscountValue = doc.longOrNull("billDiscountValue") ?: 0L,
            taxablePaise = doc.longOrNull("taxablePaise") ?: 0L,
            cgstPaise = doc.longOrNull("cgstPaise") ?: 0L,
            sgstPaise = doc.longOrNull("sgstPaise") ?: 0L,
            igstPaise = doc.longOrNull("igstPaise") ?: 0L,
            roundOffPaise = doc.longOrNull("roundOffPaise") ?: 0L,
            grandTotalPaise = doc.longOrNull("grandTotalPaise") ?: 0L,
            status = doc.getString("status") ?: "ACTIVE",
            cancelReason = doc.getString("cancelReason"),
            cancelledByUid = doc.getString("cancelledByUid"),
            cancelledByName = doc.getString("cancelledByName"),
            cancelledAtMillis = doc.longOrNull("cancelledAtMillis"),
            notes = doc.getString("notes"),
            issuedAtMillis = doc.longOrNull("issuedAtMillis") ?: doc.tsMillis("createdAt"),
            createdByUid = doc.getString("createdByUid") ?: "",
            createdByName = doc.getString("createdByName") ?: "Owner",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- InvoiceItem ---
    fun InvoiceItemEntity.toCreateMap(memberEmails: List<String>, uid: String): Map<String, Any> = nonNull(
        mapOf(
            "invoiceId" to invoiceId,
            "varietyId" to varietyId?.ifBlank { null },
            "productName" to productName.take(200),
            "varietyName" to varietyName.take(200),
            "categoryName" to categoryName?.take(120)?.ifBlank { null },
            "hsn" to hsn?.take(20)?.ifBlank { null },
            "unit" to unit,
            "qtyMilli" to qtyMilli,
            "ratePaise" to ratePaise,
            "discountType" to discountType,
            "discountValue" to discountValue,
            "discountPaise" to discountPaise,
            "billDiscountSharePaise" to billDiscountSharePaise,
            "gstBps" to gstBps,
            "taxInclusive" to taxInclusive,
            "taxablePaise" to taxablePaise,
            "cgstPaise" to cgstPaise,
            "sgstPaise" to sgstPaise,
            "igstPaise" to igstPaise,
            "lineTotalPaise" to lineTotalPaise,
            "purchaseCostPaise" to purchaseCostPaise,
            "serialNumber" to serialNumber?.take(120)?.ifBlank { null },
            "warrantyMonths" to warrantyMonths,
            "warrantyExpiryMillis" to warrantyExpiryMillis,
            "memberEmails" to memberEmails,
            "createdByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    fun toInvoiceItem(doc: DocumentSnapshot): InvoiceItemEntity? {
        if (!doc.exists()) return null
        return InvoiceItemEntity(
            id = doc.id,
            invoiceId = doc.getString("invoiceId") ?: return null,
            varietyId = doc.getString("varietyId"),
            productName = doc.getString("productName") ?: "",
            varietyName = doc.getString("varietyName") ?: "",
            categoryName = doc.getString("categoryName"),
            hsn = doc.getString("hsn"),
            unit = doc.getString("unit") ?: "pcs",
            qtyMilli = doc.longOrNull("qtyMilli") ?: 0L,
            ratePaise = doc.longOrNull("ratePaise") ?: 0L,
            discountType = doc.getString("discountType") ?: "NONE",
            discountValue = doc.longOrNull("discountValue") ?: 0L,
            discountPaise = doc.longOrNull("discountPaise") ?: 0L,
            billDiscountSharePaise = doc.longOrNull("billDiscountSharePaise") ?: 0L,
            gstBps = doc.intOrNull("gstBps"),
            taxInclusive = doc.getBoolean("taxInclusive") ?: false,
            taxablePaise = doc.longOrNull("taxablePaise") ?: 0L,
            cgstPaise = doc.longOrNull("cgstPaise") ?: 0L,
            sgstPaise = doc.longOrNull("sgstPaise") ?: 0L,
            igstPaise = doc.longOrNull("igstPaise") ?: 0L,
            lineTotalPaise = doc.longOrNull("lineTotalPaise") ?: 0L,
            purchaseCostPaise = doc.longOrNull("purchaseCostPaise"),
            serialNumber = doc.getString("serialNumber"),
            warrantyMonths = doc.intOrNull("warrantyMonths") ?: 0,
            warrantyExpiryMillis = doc.longOrNull("warrantyExpiryMillis"),
            createdByUid = doc.getString("createdByUid") ?: "",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- Payment ---
    fun PaymentEntity.toCreateMap(memberEmails: List<String>, uid: String): Map<String, Any> = nonNull(
        mapOf(
            "invoiceId" to invoiceId?.ifBlank { null },
            "customerId" to customerId?.ifBlank { null },
            "method" to method,
            "amountPaise" to amountPaise,
            "upiConfirmed" to upiConfirmed,
            "upiRef" to upiRef?.take(80)?.ifBlank { null },
            "upiQrSource" to upiQrSource?.take(30)?.ifBlank { null },
            "note" to note?.take(300)?.ifBlank { null },
            "paidAtMillis" to paidAtMillis,
            "deviceId" to deviceId,
            "recordedByUid" to uid,
            "recordedByName" to recordedByName.take(120).ifBlank { "Owner" },
            "memberEmails" to memberEmails,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    fun toPayment(doc: DocumentSnapshot): PaymentEntity? {
        if (!doc.exists()) return null
        return PaymentEntity(
            id = doc.id,
            invoiceId = doc.getString("invoiceId"),
            customerId = doc.getString("customerId"),
            method = doc.getString("method") ?: "CASH",
            amountPaise = doc.longOrNull("amountPaise") ?: 0L,
            upiConfirmed = doc.getBoolean("upiConfirmed") ?: false,
            upiRef = doc.getString("upiRef"),
            upiQrSource = doc.getString("upiQrSource"),
            note = doc.getString("note"),
            paidAtMillis = doc.longOrNull("paidAtMillis") ?: doc.tsMillis("createdAt"),
            deviceId = doc.getString("deviceId") ?: "D1",
            recordedByUid = doc.getString("recordedByUid") ?: "",
            recordedByName = doc.getString("recordedByName") ?: "Owner",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- StockMovement ---
    fun StockMovementEntity.toCreateMap(memberEmails: List<String>, uid: String): Map<String, Any> = nonNull(
        mapOf(
            "varietyId" to varietyId,
            "invoiceId" to invoiceId?.ifBlank { null },
            "movementType" to movementType,
            "deltaMilli" to deltaMilli,
            "reason" to reason?.take(300)?.ifBlank { null },
            "flaggedNegative" to flaggedNegative,
            "reviewed" to reviewed,
            "reviewedByUid" to reviewedByUid?.ifBlank { null },
            "reviewedByName" to reviewedByName?.take(120)?.ifBlank { null },
            "reviewedAtMillis" to reviewedAtMillis,
            "reviewNote" to reviewNote?.take(300)?.ifBlank { null },
            "deviceId" to deviceId,
            "movedAtMillis" to movedAtMillis,
            "createdByUid" to uid,
            "createdByName" to createdByName.take(120).ifBlank { "Owner" },
            "memberEmails" to memberEmails,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    fun toStockMovement(doc: DocumentSnapshot): StockMovementEntity? {
        if (!doc.exists()) return null
        return StockMovementEntity(
            id = doc.id,
            varietyId = doc.getString("varietyId") ?: return null,
            invoiceId = doc.getString("invoiceId"),
            movementType = doc.getString("movementType") ?: "CORRECTION",
            deltaMilli = doc.longOrNull("deltaMilli") ?: 0L,
            reason = doc.getString("reason"),
            flaggedNegative = doc.getBoolean("flaggedNegative") ?: false,
            reviewed = doc.getBoolean("reviewed") ?: false,
            reviewedByUid = doc.getString("reviewedByUid"),
            reviewedByName = doc.getString("reviewedByName"),
            reviewedAtMillis = doc.longOrNull("reviewedAtMillis"),
            reviewNote = doc.getString("reviewNote"),
            deviceId = doc.getString("deviceId") ?: "D1",
            movedAtMillis = doc.longOrNull("movedAtMillis") ?: doc.tsMillis("createdAt"),
            createdByUid = doc.getString("createdByUid") ?: "",
            createdByName = doc.getString("createdByName") ?: "Owner",
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }

    // --- AuditLog ---
    fun AuditLogEntity.toCreateMap(memberEmails: List<String>, uid: String): Map<String, Any> = nonNull(
        mapOf(
            "action" to action,
            "entityType" to entityType.take(60),
            "entityId" to entityId.take(128),
            "entityLabel" to entityLabel.take(200),
            "beforeSummary" to beforeSummary?.take(400)?.ifBlank { null },
            "afterSummary" to afterSummary?.take(400)?.ifBlank { null },
            "reason" to reason?.take(300)?.ifBlank { null },
            "deviceId" to deviceId,
            "actorUid" to uid,
            "actorName" to actorName.take(120).ifBlank { "Owner" },
            "actorEmail" to actorEmail.take(160).ifBlank { ShopConstants.BOOTSTRAP_OWNER_EMAIL },
            "occurredAtMillis" to occurredAtMillis,
            "memberEmails" to memberEmails,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    fun toAuditLog(doc: DocumentSnapshot): AuditLogEntity? {
        if (!doc.exists()) return null
        return AuditLogEntity(
            id = doc.id,
            action = doc.getString("action") ?: "SETTINGS_CHANGE",
            entityType = doc.getString("entityType") ?: "",
            entityId = doc.getString("entityId") ?: "",
            entityLabel = doc.getString("entityLabel") ?: "",
            beforeSummary = doc.getString("beforeSummary"),
            afterSummary = doc.getString("afterSummary"),
            reason = doc.getString("reason"),
            deviceId = doc.getString("deviceId") ?: "D1",
            actorUid = doc.getString("actorUid") ?: "",
            actorName = doc.getString("actorName") ?: "Owner",
            actorEmail = doc.getString("actorEmail") ?: "",
            occurredAtMillis = doc.longOrNull("occurredAtMillis") ?: doc.tsMillis("createdAt"),
            updatedAtMillis = doc.tsMillis("updatedAt")
        )
    }
}
