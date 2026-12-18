package com.example.data.backup

import com.example.data.local.*
import com.example.domain.ShopConstants
import org.json.JSONArray
import org.json.JSONObject

data class ShopBackupSnapshot(
    val version: Int = CURRENT_VERSION,
    val exportedAtMillis: Long,
    val shopConfig: ShopConfigEntity,
    val categories: List<CategoryEntity>,
    val subcategories: List<SubcategoryEntity>,
    val products: List<ProductEntity>,
    val varieties: List<VarietyEntity>,
    val customers: List<CustomerEntity>,
    val invoices: List<InvoiceEntity>,
    val invoiceItems: List<InvoiceItemEntity>,
    val payments: List<PaymentEntity>,
    val stockMovements: List<StockMovementEntity>,
    val auditLogs: List<AuditLogEntity>
) {
    val totalRecords: Int
        get() = categories.size + subcategories.size + products.size + varieties.size +
            customers.size + invoices.size + invoiceItems.size + payments.size +
            stockMovements.size + auditLogs.size

    companion object {
        const val CURRENT_VERSION = 1
    }
}

object JsonBackupCodec {

    private fun JSONObject.optStrOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    fun encode(snapshot: ShopBackupSnapshot): String {
        val root = JSONObject()
        root.put("app", "ShreeSaiSteelsBilling")
        root.put("version", snapshot.version)
        root.put("exportedAtMillis", snapshot.exportedAtMillis)

        val sc = snapshot.shopConfig
        root.put("shopConfig", JSONObject().apply {
            put("id", sc.id)
            put("nameEn", sc.nameEn)
            put("nameKn", sc.nameKn)
            put("addressEn", sc.addressEn)
            put("addressKn", sc.addressKn)
            put("phone1", sc.phone1)
            put("phone2", sc.phone2)
            put("gstin", sc.gstin)
            put("jurisdiction", sc.jurisdiction)
            put("gstMode", sc.gstMode)
            put("upiId", sc.upiId)
            put("upiPayeeName", sc.upiPayeeName)
            put("upiVerified", sc.upiVerified)
            put("shopQrBase64", sc.shopQrBase64)
            put("ownerQrBase64", sc.ownerQrBase64)
            put("memberEmailsCsv", sc.memberEmailsCsv)
            put("ownerNamesCsv", sc.ownerNamesCsv)
        })

        root.put("categories", JSONArray().apply {
            snapshot.categories.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("name", it.name); put("nameKn", it.nameKn)
                    put("sortOrder", it.sortOrder); put("active", it.active)
                })
            }
        })

        root.put("subcategories", JSONArray().apply {
            snapshot.subcategories.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("categoryId", it.categoryId)
                    put("name", it.name); put("nameKn", it.nameKn)
                    put("sortOrder", it.sortOrder); put("active", it.active)
                })
            }
        })

        root.put("products", JSONArray().apply {
            snapshot.products.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("categoryId", it.categoryId); put("subcategoryId", it.subcategoryId)
                    put("name", it.name); put("nameKn", it.nameKn); put("brand", it.brand); put("active", it.active)
                })
            }
        })

        root.put("varieties", JSONArray().apply {
            snapshot.varieties.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("productId", it.productId)
                    put("name", it.name); put("nameKn", it.nameKn); put("unit", it.unit)
                    put("retailPaise", it.retailPaise); put("wholesalePaise", it.wholesalePaise)
                    put("regularPaise", it.regularPaise); put("specialPaise", it.specialPaise)
                    it.purchaseCostPaise?.let { v -> put("purchaseCostPaise", v) }
                    it.barcode?.let { v -> put("barcode", v) }
                    it.hsn?.let { v -> put("hsn", v) }
                    it.gstBps?.let { v -> put("gstBps", v) }
                    put("taxInclusive", it.taxInclusive)
                    it.imageBase64?.let { v -> put("imageBase64", v) }
                    put("warrantyMonths", it.warrantyMonths); put("trackStock", it.trackStock)
                    put("lowStockMilli", it.lowStockMilli); put("active", it.active)
                })
            }
        })

        root.put("customers", JSONArray().apply {
            snapshot.customers.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("name", it.name)
                    it.mobile?.let { v -> put("mobile", v) }
                    it.address?.let { v -> put("address", v) }
                    it.gstin?.let { v -> put("gstin", v) }
                    put("priceList", it.priceList)
                    it.notes?.let { v -> put("notes", v) }
                })
            }
        })

        root.put("invoices", JSONArray().apply {
            snapshot.invoices.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("invoiceNumber", it.invoiceNumber); put("deviceId", it.deviceId)
                    put("financialYear", it.financialYear); put("seqNumber", it.seqNumber)
                    put("billType", it.billType); put("interState", it.interState); put("taxInclusive", it.taxInclusive)
                    it.customerId?.let { v -> put("customerId", v) }
                    put("customerName", it.customerName)
                    it.customerMobile?.let { v -> put("customerMobile", v) }
                    it.buyerGstin?.let { v -> put("buyerGstin", v) }
                    put("priceList", it.priceList)
                    put("subtotalPaise", it.subtotalPaise); put("itemDiscountPaise", it.itemDiscountPaise)
                    put("billDiscountPaise", it.billDiscountPaise); put("billDiscountType", it.billDiscountType)
                    put("billDiscountValue", it.billDiscountValue); put("taxablePaise", it.taxablePaise)
                    put("cgstPaise", it.cgstPaise); put("sgstPaise", it.sgstPaise); put("igstPaise", it.igstPaise)
                    put("roundOffPaise", it.roundOffPaise); put("grandTotalPaise", it.grandTotalPaise)
                    put("status", it.status)
                    it.cancelReason?.let { v -> put("cancelReason", v) }
                    it.cancelledByUid?.let { v -> put("cancelledByUid", v) }
                    it.cancelledByName?.let { v -> put("cancelledByName", v) }
                    it.cancelledAtMillis?.let { v -> put("cancelledAtMillis", v) }
                    it.notes?.let { v -> put("notes", v) }
                    put("issuedAtMillis", it.issuedAtMillis)
                    put("createdByUid", it.createdByUid); put("createdByName", it.createdByName)
                })
            }
        })

        root.put("invoiceItems", JSONArray().apply {
            snapshot.invoiceItems.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("invoiceId", it.invoiceId)
                    it.varietyId?.let { v -> put("varietyId", v) }
                    put("productName", it.productName); put("varietyName", it.varietyName)
                    it.categoryName?.let { v -> put("categoryName", v) }
                    it.hsn?.let { v -> put("hsn", v) }
                    put("unit", it.unit); put("qtyMilli", it.qtyMilli); put("ratePaise", it.ratePaise)
                    put("discountType", it.discountType); put("discountValue", it.discountValue)
                    put("discountPaise", it.discountPaise); put("billDiscountSharePaise", it.billDiscountSharePaise)
                    it.gstBps?.let { v -> put("gstBps", v) }
                    put("taxInclusive", it.taxInclusive); put("taxablePaise", it.taxablePaise)
                    put("cgstPaise", it.cgstPaise); put("sgstPaise", it.sgstPaise); put("igstPaise", it.igstPaise)
                    put("lineTotalPaise", it.lineTotalPaise)
                    it.purchaseCostPaise?.let { v -> put("purchaseCostPaise", v) }
                    it.serialNumber?.let { v -> put("serialNumber", v) }
                    put("warrantyMonths", it.warrantyMonths)
                    it.warrantyExpiryMillis?.let { v -> put("warrantyExpiryMillis", v) }
                })
            }
        })

        root.put("payments", JSONArray().apply {
            snapshot.payments.forEach {
                put(JSONObject().apply {
                    put("id", it.id)
                    it.invoiceId?.let { v -> put("invoiceId", v) }
                    it.customerId?.let { v -> put("customerId", v) }
                    put("method", it.method); put("amountPaise", it.amountPaise)
                    put("upiConfirmed", it.upiConfirmed)
                    it.upiRef?.let { v -> put("upiRef", v) }
                    it.upiQrSource?.let { v -> put("upiQrSource", v) }
                    it.note?.let { v -> put("note", v) }
                    put("paidAtMillis", it.paidAtMillis); put("deviceId", it.deviceId)
                    put("recordedByUid", it.recordedByUid); put("recordedByName", it.recordedByName)
                })
            }
        })

        root.put("stockMovements", JSONArray().apply {
            snapshot.stockMovements.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("varietyId", it.varietyId)
                    it.invoiceId?.let { v -> put("invoiceId", v) }
                    put("movementType", it.movementType); put("deltaMilli", it.deltaMilli)
                    it.reason?.let { v -> put("reason", v) }
                    put("flaggedNegative", it.flaggedNegative); put("reviewed", it.reviewed)
                    it.reviewedByUid?.let { v -> put("reviewedByUid", v) }
                    it.reviewedByName?.let { v -> put("reviewedByName", v) }
                    it.reviewedAtMillis?.let { v -> put("reviewedAtMillis", v) }
                    it.reviewNote?.let { v -> put("reviewNote", v) }
                    put("deviceId", it.deviceId); put("movedAtMillis", it.movedAtMillis)
                    put("createdByUid", it.createdByUid); put("createdByName", it.createdByName)
                })
            }
        })

        root.put("auditLogs", JSONArray().apply {
            snapshot.auditLogs.forEach {
                put(JSONObject().apply {
                    put("id", it.id); put("action", it.action); put("entityType", it.entityType)
                    put("entityId", it.entityId); put("entityLabel", it.entityLabel)
                    it.beforeSummary?.let { v -> put("beforeSummary", v) }
                    it.afterSummary?.let { v -> put("afterSummary", v) }
                    it.reason?.let { v -> put("reason", v) }
                    put("deviceId", it.deviceId); put("actorUid", it.actorUid)
                    put("actorName", it.actorName); put("actorEmail", it.actorEmail)
                    put("occurredAtMillis", it.occurredAtMillis)
                })
            }
        })

        return root.toString(2)
    }

    fun decode(jsonText: String): Result<ShopBackupSnapshot> = runCatching {
        val root = JSONObject(jsonText)
        val app = root.optString("app")
        require(app == "ShreeSaiSteelsBilling") { "Invalid backup file (not a Shree Sai Steels backup)." }
        val version = root.optInt("version", -1)
        require(version in 1..ShopBackupSnapshot.CURRENT_VERSION) { "Unsupported backup version: $version" }
        val exportedAt = root.optLong("exportedAtMillis", System.currentTimeMillis())

        val scObj = root.getJSONObject("shopConfig")
        val shopConfig = ShopConfigEntity(
            id = ShopConstants.SHOP_ID,
            nameEn = scObj.optString("nameEn", ShopConstants.DEFAULT_NAME_EN),
            nameKn = scObj.optString("nameKn", ShopConstants.DEFAULT_NAME_KN),
            addressEn = scObj.optString("addressEn", ShopConstants.DEFAULT_ADDRESS_EN),
            addressKn = scObj.optString("addressKn", ShopConstants.DEFAULT_ADDRESS_KN),
            phone1 = scObj.optString("phone1", ShopConstants.DEFAULT_PHONE_1),
            phone2 = scObj.optString("phone2", ShopConstants.DEFAULT_PHONE_2),
            gstin = scObj.optString("gstin", ShopConstants.DEFAULT_GSTIN),
            jurisdiction = scObj.optString("jurisdiction", ShopConstants.DEFAULT_JURISDICTION),
            gstMode = scObj.optString("gstMode", "COMPOSITION"),
            upiId = scObj.optString("upiId", ""),
            upiPayeeName = scObj.optString("upiPayeeName", ShopConstants.DEFAULT_NAME_EN),
            upiVerified = scObj.optBoolean("upiVerified", false),
            shopQrBase64 = scObj.optString("shopQrBase64", ""),
            ownerQrBase64 = scObj.optString("ownerQrBase64", ""),
            memberEmailsCsv = scObj.optString("memberEmailsCsv", ShopConstants.BOOTSTRAP_OWNER_EMAIL),
            ownerNamesCsv = scObj.optString("ownerNamesCsv", "Owner 1")
        )

        fun <T> mapArr(key: String, fn: (JSONObject) -> T): List<T> {
            val arr = root.optJSONArray(key) ?: return emptyList()
            return List(arr.length()) { i -> fn(arr.getJSONObject(i)) }
        }

        val categories = mapArr("categories") { o ->
            CategoryEntity(
                id = o.getString("id"), name = o.getString("name"),
                nameKn = o.optString("nameKn", ""), sortOrder = o.optInt("sortOrder", 0),
                active = o.optBoolean("active", true)
            )
        }
        val subcategories = mapArr("subcategories") { o ->
            SubcategoryEntity(
                id = o.getString("id"), categoryId = o.getString("categoryId"),
                name = o.getString("name"), nameKn = o.optString("nameKn", ""),
                sortOrder = o.optInt("sortOrder", 0), active = o.optBoolean("active", true)
            )
        }
        val products = mapArr("products") { o ->
            ProductEntity(
                id = o.getString("id"), categoryId = o.getString("categoryId"),
                subcategoryId = o.getString("subcategoryId"), name = o.getString("name"),
                nameKn = o.optString("nameKn", ""), brand = o.optString("brand", ""),
                active = o.optBoolean("active", true)
            )
        }
        val varieties = mapArr("varieties") { o ->
            VarietyEntity(
                id = o.getString("id"), productId = o.getString("productId"),
                name = o.getString("name"), nameKn = o.optString("nameKn", ""),
                unit = o.optString("unit", "pcs"),
                retailPaise = o.optLong("retailPaise", 0L),
                wholesalePaise = o.optLong("wholesalePaise", 0L),
                regularPaise = o.optLong("regularPaise", 0L),
                specialPaise = o.optLong("specialPaise", 0L),
                purchaseCostPaise = o.optLongOrNull("purchaseCostPaise"),
                barcode = o.optStrOrNull("barcode"),
                hsn = o.optStrOrNull("hsn"),
                gstBps = o.optIntOrNull("gstBps"),
                taxInclusive = o.optBoolean("taxInclusive", false),
                imageBase64 = o.optStrOrNull("imageBase64"),
                warrantyMonths = o.optInt("warrantyMonths", 0),
                trackStock = o.optBoolean("trackStock", true),
                lowStockMilli = o.optLong("lowStockMilli", 0L),
                active = o.optBoolean("active", true)
            )
        }
        val customers = mapArr("customers") { o ->
            CustomerEntity(
                id = o.getString("id"), name = o.getString("name"),
                mobile = o.optStrOrNull("mobile"), address = o.optStrOrNull("address"),
                gstin = o.optStrOrNull("gstin"), priceList = o.optString("priceList", "RETAIL"),
                notes = o.optStrOrNull("notes")
            )
        }
        val invoices = mapArr("invoices") { o ->
            InvoiceEntity(
                id = o.getString("id"), invoiceNumber = o.getString("invoiceNumber"),
                deviceId = o.optString("deviceId", "D1"), financialYear = o.optString("financialYear", ""),
                seqNumber = o.optLong("seqNumber", 1L), billType = o.optString("billType", "NORMAL"),
                interState = o.optBoolean("interState", false), taxInclusive = o.optBoolean("taxInclusive", false),
                customerId = o.optStrOrNull("customerId"), customerName = o.optString("customerName", "Walk-in"),
                customerMobile = o.optStrOrNull("customerMobile"), buyerGstin = o.optStrOrNull("buyerGstin"),
                priceList = o.optString("priceList", "RETAIL"),
                subtotalPaise = o.optLong("subtotalPaise", 0L), itemDiscountPaise = o.optLong("itemDiscountPaise", 0L),
                billDiscountPaise = o.optLong("billDiscountPaise", 0L), billDiscountType = o.optString("billDiscountType", "NONE"),
                billDiscountValue = o.optLong("billDiscountValue", 0L), taxablePaise = o.optLong("taxablePaise", 0L),
                cgstPaise = o.optLong("cgstPaise", 0L), sgstPaise = o.optLong("sgstPaise", 0L),
                igstPaise = o.optLong("igstPaise", 0L), roundOffPaise = o.optLong("roundOffPaise", 0L),
                grandTotalPaise = o.optLong("grandTotalPaise", 0L), status = o.optString("status", "ACTIVE"),
                cancelReason = o.optStrOrNull("cancelReason"), cancelledByUid = o.optStrOrNull("cancelledByUid"),
                cancelledByName = o.optStrOrNull("cancelledByName"), cancelledAtMillis = o.optLongOrNull("cancelledAtMillis"),
                notes = o.optStrOrNull("notes"), issuedAtMillis = o.optLong("issuedAtMillis", exportedAt),
                createdByUid = o.optString("createdByUid", ""), createdByName = o.optString("createdByName", "Owner")
            )
        }
        val invoiceItems = mapArr("invoiceItems") { o ->
            InvoiceItemEntity(
                id = o.getString("id"), invoiceId = o.getString("invoiceId"),
                varietyId = o.optStrOrNull("varietyId"), productName = o.optString("productName", ""),
                varietyName = o.optString("varietyName", ""), categoryName = o.optStrOrNull("categoryName"),
                hsn = o.optStrOrNull("hsn"), unit = o.optString("unit", "pcs"),
                qtyMilli = o.optLong("qtyMilli", 0L), ratePaise = o.optLong("ratePaise", 0L),
                discountType = o.optString("discountType", "NONE"), discountValue = o.optLong("discountValue", 0L),
                discountPaise = o.optLong("discountPaise", 0L), billDiscountSharePaise = o.optLong("billDiscountSharePaise", 0L),
                gstBps = o.optIntOrNull("gstBps"), taxInclusive = o.optBoolean("taxInclusive", false),
                taxablePaise = o.optLong("taxablePaise", 0L), cgstPaise = o.optLong("cgstPaise", 0L),
                sgstPaise = o.optLong("sgstPaise", 0L), igstPaise = o.optLong("igstPaise", 0L),
                lineTotalPaise = o.optLong("lineTotalPaise", 0L), purchaseCostPaise = o.optLongOrNull("purchaseCostPaise"),
                serialNumber = o.optStrOrNull("serialNumber"), warrantyMonths = o.optInt("warrantyMonths", 0),
                warrantyExpiryMillis = o.optLongOrNull("warrantyExpiryMillis")
            )
        }
        val payments = mapArr("payments") { o ->
            PaymentEntity(
                id = o.getString("id"), invoiceId = o.optStrOrNull("invoiceId"),
                customerId = o.optStrOrNull("customerId"), method = o.optString("method", "CASH"),
                amountPaise = o.optLong("amountPaise", 0L), upiConfirmed = o.optBoolean("upiConfirmed", false),
                upiRef = o.optStrOrNull("upiRef"), upiQrSource = o.optStrOrNull("upiQrSource"),
                note = o.optStrOrNull("note"), paidAtMillis = o.optLong("paidAtMillis", exportedAt),
                deviceId = o.optString("deviceId", "D1"), recordedByUid = o.optString("recordedByUid", ""),
                recordedByName = o.optString("recordedByName", "Owner")
            )
        }
        val stockMovements = mapArr("stockMovements") { o ->
            StockMovementEntity(
                id = o.getString("id"), varietyId = o.getString("varietyId"),
                invoiceId = o.optStrOrNull("invoiceId"), movementType = o.optString("movementType", "CORRECTION"),
                deltaMilli = o.optLong("deltaMilli", 0L), reason = o.optStrOrNull("reason"),
                flaggedNegative = o.optBoolean("flaggedNegative", false), reviewed = o.optBoolean("reviewed", false),
                reviewedByUid = o.optStrOrNull("reviewedByUid"), reviewedByName = o.optStrOrNull("reviewedByName"),
                reviewedAtMillis = o.optLongOrNull("reviewedAtMillis"), reviewNote = o.optStrOrNull("reviewNote"),
                deviceId = o.optString("deviceId", "D1"), movedAtMillis = o.optLong("movedAtMillis", exportedAt),
                createdByUid = o.optString("createdByUid", ""), createdByName = o.optString("createdByName", "Owner")
            )
        }
        val auditLogs = mapArr("auditLogs") { o ->
            AuditLogEntity(
                id = o.getString("id"), action = o.optString("action", "SETTINGS_CHANGE"),
                entityType = o.optString("entityType", ""), entityId = o.optString("entityId", ""),
                entityLabel = o.optString("entityLabel", ""), beforeSummary = o.optStrOrNull("beforeSummary"),
                afterSummary = o.optStrOrNull("afterSummary"), reason = o.optStrOrNull("reason"),
                deviceId = o.optString("deviceId", "D1"), actorUid = o.optString("actorUid", ""),
                actorName = o.optString("actorName", "Owner"), actorEmail = o.optString("actorEmail", ""),
                occurredAtMillis = o.optLong("occurredAtMillis", exportedAt)
            )
        }

        ShopBackupSnapshot(
            version = version, exportedAtMillis = exportedAt, shopConfig = shopConfig,
            categories = categories, subcategories = subcategories, products = products,
            varieties = varieties, customers = customers, invoices = invoices,
            invoiceItems = invoiceItems, payments = payments, stockMovements = stockMovements,
            auditLogs = auditLogs
        )
    }
}
