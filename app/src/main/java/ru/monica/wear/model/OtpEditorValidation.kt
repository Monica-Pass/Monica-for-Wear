package ru.monica.wear.model

import ru.monica.wear.crypto.OtpGenerator
import java.util.Locale

enum class OtpEditorError { NameRequired, SecretRequired, ParametersInvalid, PinInvalid, SecretInvalid }

/** Field validation is separate from storage errors; local creation does not use a network session. */
fun otpEditorError(entry: AuthenticatorEntry): OtpEditorError? {
    if(entry.issuer.isBlank() && entry.account.isBlank()) return OtpEditorError.NameRequired
    if(entry.secret.isBlank()) return OtpEditorError.SecretRequired
    if(entry.counter<0 || entry.period !in 1..86400 || entry.digits !in 1..10 ||
        entry.algorithm.uppercase(Locale.ROOT) !in setOf("SHA1","SHA256","SHA512")) return OtpEditorError.ParametersInvalid
    if(entry.type==OtpType.MOTP && (entry.pin.length!=4 || entry.pin.any { it !in '0'..'9' })) return OtpEditorError.PinInvalid
    return if(runCatching { OtpGenerator.validate(entry) }.isSuccess) null else OtpEditorError.SecretInvalid
}
