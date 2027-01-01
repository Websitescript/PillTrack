package com.pilltack.app.ui

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** What we could read from a scanned code. [key] identifies the pack; batch and expiry come from GS1 pharma codes. */
data class ScanInfo(val raw: String, val gtin: String?, val batch: String?, val expiry: String?) {
    val key: String get() {
        val d = (gtin ?: raw).trim()
        // a 14-digit GTIN that starts with 0 is just a 13-digit EAN with a padding zero
        return if (d.length == 14 && d.all { it.isDigit() } && d.startsWith("0")) d.substring(1) else d
    }
}

object BarcodeInfo {
    /** Understands plain barcodes (EAN/UPC) and GS1 codes such as (01)GTIN(17)YYMMDD(10)BATCH. */
    fun parse(raw: String): ScanInfo {
        val s = raw.trim().replace('\u001D', '|')
        val ai = mutableMapOf<String, String>()
        Regex("\\((\\d{2,4})\\)([^(]*)").findAll(s).forEach { ai[it.groupValues[1]] = it.groupValues[2].trim('|', ' ') }
        if (ai["01"] == null && s.length >= 16 && s.startsWith("01") && s.substring(2, 16).all { it.isDigit() }) {
            ai["01"] = s.substring(2, 16)
            var rest = s.substring(16)
            if (rest.startsWith("17") && rest.length >= 8) { ai["17"] = rest.substring(2, 8); rest = rest.substring(8) }
            if (rest.startsWith("10")) ai["10"] = rest.substring(2).substringBefore("|").take(20)
        }
        val exp = ai["17"]?.takeIf { it.length == 6 && it.all { c -> c.isDigit() } }
            ?.let { "${it.substring(2, 4)}/20${it.substring(0, 2)}" }
        return ScanInfo(raw.trim(), ai["01"]?.takeIf { g -> g.all { it.isDigit() } }, ai["10"]?.takeIf { it.isNotBlank() }, exp)
    }
}

/** Opens Google's ready-made scanner screen (needs Google Play services; no camera permission needed). */
fun scanBarcode(ctx: Context, onResult: (String) -> Unit, onError: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
    GmsBarcodeScanning.getClient(ctx, options).startScan()
        .addOnSuccessListener { b ->
            val v = b.rawValue ?: b.displayValue
            if (v.isNullOrBlank()) onError("Couldn't read that code. Try again.") else onResult(v)
        }
        .addOnFailureListener { e -> onError("The scanner isn't available (${e.message ?: "unknown error"}). Type the name instead.") }
}
