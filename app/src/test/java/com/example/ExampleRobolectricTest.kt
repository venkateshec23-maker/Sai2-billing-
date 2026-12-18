package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.JsonBackupCodec
import com.example.data.backup.ShopBackupSnapshot
import com.example.data.local.*
import com.example.domain.ShopConstants
import com.example.util.QrGenerator
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun appNameAndDatabaseIdConfigured() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Shree Sai Steels", context.getString(R.string.app_name))
    assertEquals(
      "ai-studio-android-shreesai-db1fec99-68ed-445a-b798-4b419789fdce",
      context.getString(R.string.firestore_database_id)
    )
  }

  @Test
  fun jsonBackupCodecRoundTripAndValidation() {
    val snap = ShopBackupSnapshot(
      exportedAtMillis = 1_700_000_000_000L,
      shopConfig = ShopConfigEntity(nameEn = ShopConstants.DEFAULT_NAME_EN, gstin = ShopConstants.DEFAULT_GSTIN),
      categories = listOf(CategoryEntity("c1", "Steel", "ಸ್ಟೀಲ್")),
      subcategories = listOf(SubcategoryEntity("sc1", "c1", "Plates")),
      products = listOf(ProductEntity("p1", "c1", "sc1", "Dinner Plate")),
      varieties = listOf(VarietyEntity("v1", "p1", "12 inch", unit = "kg", retailPaise = 25000L, gstBps = 1200)),
      customers = listOf(CustomerEntity("cu1", "Ramesh", mobile = "9876543210")),
      invoices = emptyList(),
      invoiceItems = emptyList(),
      payments = emptyList(),
      stockMovements = listOf(StockMovementEntity("m1", "v1", movementType = "OPENING", deltaMilli = 10000L, deviceId = "D1", movedAtMillis = 1000L, createdByUid = "u1", createdByName = "Owner 1")),
      auditLogs = emptyList()
    )
    val json = JsonBackupCodec.encode(snap)
    val decoded = JsonBackupCodec.decode(json).getOrThrow()
    assertEquals(snap.totalRecords, decoded.totalRecords)
    assertEquals("ಸ್ಟೀಲ್", decoded.categories.first().nameKn)
    assertEquals(1200, decoded.varieties.first().gstBps)
    assertEquals(10000L, decoded.stockMovements.first().deltaMilli)

    assertTrue(JsonBackupCodec.decode("{}").isFailure)
    assertTrue(JsonBackupCodec.decode("{\"app\":\"Other\"}").isFailure)
  }

  @Test
  fun qrGeneratorValidatesUpiAndBuildsUri() {
    assertTrue(QrGenerator.isValidUpiId("shreesai@sbi"))
    assertFalse(QrGenerator.isValidUpiId("not-a-upi"))
    val uri = QrGenerator.buildUpiUri("shreesai@sbi", "Shree Sai", 128250L, "Bill 1")
    assertTrue(uri.startsWith("upi://pay?"))
    assertTrue(uri.contains("am=1282.50"))
    assertTrue(uri.contains("cu=INR"))
  }
}
