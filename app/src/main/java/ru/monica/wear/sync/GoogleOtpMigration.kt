package ru.monica.wear.sync

import ru.monica.wear.model.*
import ru.monica.wear.crypto.OtpGenerator
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64

/** Google migration decoder adapted from the read-only Monica Android TotpUriParser. */
object GoogleOtpMigration {
    private const val migrationScheme = "otpauth-migration"
    private const val migrationAuthority = "offline"
    private const val maxMigrationUriLength = 64 * 1024
    private const val maxMigrationPayloadBytes = 48 * 1024
    private const val maxMigrationItems = 256
    private const val maxMigrationSecretBytes = 1024
    private const val maxMigrationTextBytes = 4096
    private const val migrationPayloadField = 1
    private const val migrationVersionField = 2
    private const val migrationBatchSizeField = 3
    private const val migrationBatchIndexField = 4
    private const val migrationBatchIdField = 5
    private const val otpSecretField = 1
    private const val otpUsernameField = 2
    private const val otpIssuerField = 3
    private const val otpAlgorithmField = 4
    private const val otpDigitsField = 5
    private const val otpTypeField = 6
    private const val otpCounterField = 7

    fun parse(uri: String): List<AuthenticatorEntry> {
        val payload=parseMigrationPayload(decodeMigrationPayload(extractMigrationData(uri)))
        validateMigrationBatch(payload)
        require(payload.items.isNotEmpty()) { "empty_migration" }
        return payload.items.map(::toParseResult)
    }
    private fun extractMigrationData(uri: String): String {
        if (uri.length > maxMigrationUriLength) {
            migrationFailure(MigrationFailureReason.PAYLOAD_TOO_LARGE)
        }

        val parsed = runCatching { URI(uri) }.getOrElse {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
        if (
            !parsed.scheme.equals(migrationScheme, ignoreCase = true) ||
            !parsed.rawAuthority.equals(migrationAuthority, ignoreCase = true) ||
            parsed.rawFragment != null
        ) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }

        val rawQuery = parsed.rawQuery ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        var encodedData: String? = null
        rawQuery.split('&').forEach { segment ->
            val rawKey = segment.substringBefore('=', "")
            val rawValue = segment.substringAfter('=', "")
            val key = decodeQueryComponent(rawKey)
            if (key == "data") {
                if (encodedData != null || rawValue.isBlank()) {
                    migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                encodedData = decodeQueryComponent(rawValue)
            }
        }
        return encodedData ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
    }

    private fun decodeQueryComponent(value: String): String {
        return runCatching {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        }.getOrElse {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
    }

    private fun decodeMigrationPayload(encodedData: String): ByteArray {
        if (encodedData.length > maxMigrationUriLength) {
            migrationFailure(MigrationFailureReason.PAYLOAD_TOO_LARGE)
        }

        var base64 = encodedData
            .replace(' ', '+')
            .replace('-', '+')
            .replace('_', '/')
        val padding = (4 - (base64.length % 4)) % 4
        if (padding > 0) {
            base64 += "=".repeat(padding)
        }

        val payload = runCatching { Base64.getDecoder().decode(base64) }.getOrElse {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
        if (payload.isEmpty()) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
        if (payload.size > maxMigrationPayloadBytes) {
            migrationFailure(MigrationFailureReason.PAYLOAD_TOO_LARGE)
        }
        return payload
    }

    private fun parseMigrationPayload(payload: ByteArray): MigrationPayloadRaw {
        val reader = ProtoReader(payload)
        val result = mutableListOf<MigrationOtpRaw>()
        var version: Int? = null
        var batchSize: Int? = null
        var batchIndex: Int? = null
        var batchId: Int? = null

        while (!reader.isAtEnd()) {
            val tag = reader.readTag() ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07

            when (fieldNumber) {
                migrationPayloadField -> {
                    requireWireType(wireType, WireType.LENGTH_DELIMITED)
                    if (result.size >= maxMigrationItems) {
                        migrationFailure(MigrationFailureReason.PAYLOAD_TOO_LARGE)
                    }
                    val messageBytes = reader.readBytes()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    result += parseMigrationAuthenticator(messageBytes)
                }
                migrationVersionField -> {
                    requireWireType(wireType, WireType.VARINT)
                    if (version != null) migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    version = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                migrationBatchSizeField -> {
                    requireWireType(wireType, WireType.VARINT)
                    if (batchSize != null) migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    batchSize = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                migrationBatchIndexField -> {
                    requireWireType(wireType, WireType.VARINT)
                    if (batchIndex != null) migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    batchIndex = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                migrationBatchIdField -> {
                    requireWireType(wireType, WireType.VARINT)
                    if (batchId != null) migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    batchId = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                else -> if (!reader.skipField(wireType)) {
                    migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
            }
        }

        return MigrationPayloadRaw(
            items = result,
            version = version,
            batchSize = batchSize,
            batchIndex = batchIndex,
            batchId = batchId
        )
    }

    private fun validateMigrationBatch(payload: MigrationPayloadRaw) {
        if (payload.items.isEmpty()) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
        if (payload.version != null && payload.version !in 1..2) {
            migrationFailure(MigrationFailureReason.UNSUPPORTED_VERSION)
        }

        val batchSize = payload.batchSize ?: 1
        val batchIndex = payload.batchIndex ?: 0
        if (batchSize <= 0 || batchIndex < 0 || batchIndex >= batchSize) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
        if (batchSize > 1) {
            migrationFailure(MigrationFailureReason.MULTI_QR_BATCH)
        }
    }

    private fun parseMigrationAuthenticator(bytes: ByteArray): MigrationOtpRaw {
        val reader = ProtoReader(bytes)
        var secret = ByteArray(0)
        var username = ""
        var issuer = ""
        var algorithm: Int? = null
        var digits: Int? = null
        var type: Int? = null
        var counter = 0L

        while (!reader.isAtEnd()) {
            val tag = reader.readTag() ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x07

            when (fieldNumber) {
                otpSecretField -> {
                    requireWireType(wireType, WireType.LENGTH_DELIMITED)
                    secret = reader.readBytes()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                    if (secret.size > maxMigrationSecretBytes) {
                        migrationFailure(MigrationFailureReason.PAYLOAD_TOO_LARGE)
                    }
                }
                otpUsernameField -> {
                    requireWireType(wireType, WireType.LENGTH_DELIMITED)
                    username = reader.readString(maxMigrationTextBytes)
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                otpIssuerField -> {
                    requireWireType(wireType, WireType.LENGTH_DELIMITED)
                    issuer = reader.readString(maxMigrationTextBytes)
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                otpAlgorithmField -> {
                    requireWireType(wireType, WireType.VARINT)
                    algorithm = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                otpDigitsField -> {
                    requireWireType(wireType, WireType.VARINT)
                    digits = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                otpTypeField -> {
                    requireWireType(wireType, WireType.VARINT)
                    type = reader.readVarInt32()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                otpCounterField -> {
                    requireWireType(wireType, WireType.VARINT)
                    counter = reader.readVarInt64()
                        ?: migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
                else -> if (!reader.skipField(wireType)) {
                    migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
                }
            }
        }

        if (secret.isEmpty()) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }

        return MigrationOtpRaw(
            secret = secret,
            username = username,
            issuer = issuer,
            algorithm = algorithm,
            digits = digits,
            type = type,
            counter = counter
        )
    }

    private fun toParseResult(raw: MigrationOtpRaw): AuthenticatorEntry {
        val otpType = when (raw.type) {
            1 -> OtpType.HOTP
            2 -> OtpType.TOTP
            else -> migrationFailure(MigrationFailureReason.UNSUPPORTED_OTP_TYPE)
        }

        val algorithm = when (raw.algorithm) {
            1 -> "SHA1"
            2 -> "SHA256"
            3 -> "SHA512"
            else -> migrationFailure(MigrationFailureReason.UNSUPPORTED_ALGORITHM)
        }

        val digits = when (raw.digits) {
            1 -> 6
            2 -> 8
            else -> migrationFailure(MigrationFailureReason.UNSUPPORTED_DIGITS)
        }

        val issuer = raw.issuer.trim()
        var accountName = raw.username.trim()
        if (issuer.isNotBlank() && accountName.startsWith("$issuer:", ignoreCase = true)) {
            accountName = accountName.substring(issuer.length + 1).trim()
        }

        if (issuer.isBlank() && accountName.isBlank()) {
            migrationFailure(MigrationFailureReason.MISSING_ACCOUNT_NAME)
        }

        return AuthenticatorEntry(java.util.UUID.randomUUID().toString(), issuer, accountName,
            base32Encode(raw.secret), otpType, 30, digits, algorithm,
            if(otpType==OtpType.HOTP) raw.counter else 0L).also(OtpGenerator::validate)
    }

    private fun requireWireType(actual: Int, expected: Int) {
        if (actual != expected) {
            migrationFailure(MigrationFailureReason.MALFORMED_PAYLOAD)
        }
    }

    private fun migrationFailure(reason: MigrationFailureReason): Nothing {
        throw MigrationParseException(reason)
    }

    private fun base32Encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val output = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0

        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer shr (bitsLeft - 5)) and 0x1F
                output.append(alphabet[index])
                bitsLeft -= 5
            }
        }

        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            output.append(alphabet[index])
        }

        return output.toString()
    }

    private object WireType {
        const val VARINT = 0
        const val FIXED64 = 1
        const val LENGTH_DELIMITED = 2
        const val FIXED32 = 5
    }

    private data class MigrationOtpRaw(
        val secret: ByteArray,
        val username: String,
        val issuer: String,
        val algorithm: Int?,
        val digits: Int?,
        val type: Int?,
        val counter: Long
    )

    private data class MigrationPayloadRaw(
        val items: List<MigrationOtpRaw>,
        val version: Int?,
        val batchSize: Int?,
        val batchIndex: Int?,
        val batchId: Int?
    )

    private class MigrationParseException(
        val reason: MigrationFailureReason
    ) : RuntimeException(reason.name)

    private class ProtoReader(private val data: ByteArray) {
        private var position: Int = 0

        fun isAtEnd(): Boolean = position >= data.size

        fun readTag(): Int? {
            if (isAtEnd()) return null
            return readVarInt32()?.takeIf { it != 0 }
        }

        fun readVarInt32(): Int? {
            return readVarInt64()?.takeIf { it in Int.MIN_VALUE.toLong()..0xffffffffL }?.toInt()
        }

        fun readVarInt64(): Long? {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                if (position >= data.size) return null
                val b = data[position++].toInt() and 0xFF
                if (shift == 63 && b > 1) return null
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) {
                    return result
                }
                shift += 7
            }
            return null
        }

        fun readBytes(): ByteArray? {
            val length = readVarInt32() ?: return null
            if (length < 0 || length > data.size - position) return null
            val result = data.copyOfRange(position, position + length)
            position += length
            return result
        }

        fun readString(maxBytes: Int): String? {
            val bytes = readBytes() ?: return null
            if (bytes.size > maxBytes) return null
            return runCatching {
                StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrNull()
        }

        fun skipField(wireType: Int): Boolean {
            return when (wireType) {
                WireType.VARINT -> readVarInt64() != null
                WireType.FIXED64 -> skipBytes(8)
                WireType.LENGTH_DELIMITED -> {
                    val length = readVarInt32() ?: return false
                    skipBytes(length)
                }
                WireType.FIXED32 -> skipBytes(4)
                else -> false
            }
        }

        private fun skipBytes(count: Int): Boolean {
            if (count < 0 || count > data.size - position) {
                return false
            }
            position += count
            return true
        }
    }
}

enum class MigrationFailureReason {
    MALFORMED_PAYLOAD,
    PAYLOAD_TOO_LARGE,
    UNSUPPORTED_VERSION,
    MULTI_QR_BATCH,
    UNSUPPORTED_ALGORITHM,
    UNSUPPORTED_DIGITS,
    UNSUPPORTED_OTP_TYPE,
    MISSING_ACCOUNT_NAME
}
