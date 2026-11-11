package app.qrstudio

import app.qrstudio.core.BarcodeEngine
import app.qrstudio.domain.*
import org.junit.Assert.*
import org.junit.Test

class BarcodesTest {
    @Test fun knownCheckDigits() {
        assertEquals(1, Barcodes.checkDigit("400638133393"))   // EAN-13 4006381333931
        assertEquals(2, Barcodes.checkDigit("03600029145"))    // UPC-A 036000291452
        assertEquals(4, Barcodes.checkDigit("9638507"))        // EAN-8 96385074
        assertEquals(4, Barcodes.checkDigit("04210000526"))    // UPC-A 042100005264
    }
    @Test fun ean13() {
        assertEquals("4006381333931", Barcodes.validate(BarcodeSymbology.EAN_13, "400638133393").value)
        assertEquals("4006381333931", Barcodes.validate(BarcodeSymbology.EAN_13, "4006381333931").value)
        assertFalse(Barcodes.validate(BarcodeSymbology.EAN_13, "4006381333932").ok)
        assertFalse(Barcodes.validate(BarcodeSymbology.EAN_13, "12345").ok)
        assertFalse(Barcodes.validate(BarcodeSymbology.EAN_13, "40063813339a").ok)
    }
    @Test fun ean8AndUpcA() {
        assertEquals("96385074", Barcodes.validate(BarcodeSymbology.EAN_8, "9638507").value)
        assertFalse(Barcodes.validate(BarcodeSymbology.EAN_8, "96385075").ok)
        assertEquals("036000291452", Barcodes.validate(BarcodeSymbology.UPC_A, "03600029145").value)
        assertFalse(Barcodes.validate(BarcodeSymbology.UPC_A, "036000291453").ok)
    }
    @Test fun upcE() {
        // 0 425261 expands to UPC-A 042100005264, so the UPC-E check digit is 4.
        assertEquals("04252614", Barcodes.validate(BarcodeSymbology.UPC_E, "0425261").value)
        assertEquals("04252614", Barcodes.validate(BarcodeSymbology.UPC_E, "04252614").value)
        assertEquals("042100005264", "0" + Barcodes.upcEToUpcABody('0', "425261").drop(1) + "4")
        assertFalse(Barcodes.validate(BarcodeSymbology.UPC_E, "04252615").ok)
        assertFalse(Barcodes.validate(BarcodeSymbology.UPC_E, "2425261").ok)
        assertFalse(Barcodes.validate(BarcodeSymbology.UPC_E, "042526").ok)
    }
    @Test fun itfCode39Code128() {
        assertTrue(Barcodes.validate(BarcodeSymbology.ITF, "1234").ok); assertFalse(Barcodes.validate(BarcodeSymbology.ITF, "123").ok); assertFalse(Barcodes.validate(BarcodeSymbology.ITF, "12a4").ok)
        assertEquals("ABC-123", Barcodes.validate(BarcodeSymbology.CODE_39, "abc-123").value)
        assertFalse(Barcodes.validate(BarcodeSymbology.CODE_39, "a*b").ok); assertFalse(Barcodes.validate(BarcodeSymbology.CODE_39, "é").ok)
        assertTrue(Barcodes.validate(BarcodeSymbology.CODE_128, "Hello, World! 123").ok)
        assertFalse(Barcodes.validate(BarcodeSymbology.CODE_128, "héllo").ok); assertFalse(Barcodes.validate(BarcodeSymbology.CODE_128, "x".repeat(81)).ok); assertFalse(Barcodes.validate(BarcodeSymbology.CODE_128, "").ok)
    }

    /** Generates every symbology and decodes the bars back, proving the output is real and valid. */
    @Test fun generateThenDecodeEverySymbology() {
        val samples = mapOf(
            BarcodeSymbology.CODE_128 to "QR-Studio 42", BarcodeSymbology.CODE_39 to "QRSTUDIO-42", BarcodeSymbology.EAN_13 to "400638133393",
            BarcodeSymbology.EAN_8 to "9638507", BarcodeSymbology.UPC_A to "03600029145", BarcodeSymbology.UPC_E to "0425261", BarcodeSymbology.ITF to "12345670"
        )
        for ((sym, raw) in samples) {
            val content = Barcodes.validate(sym, raw).value!!
            val img = BarcodeEngine.render(sym, content, 800, 200).getOrThrow()
            val dec = BarcodeEngine.decode(img)
            assertNotNull("decode $sym", dec); assertEquals("payload $sym", content, dec!!.second)
        }
    }
}
