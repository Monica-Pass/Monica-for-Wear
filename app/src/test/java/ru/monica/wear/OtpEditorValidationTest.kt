package ru.monica.wear

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.model.*

class OtpEditorValidationTest {
    private val valid=AuthenticatorEntry("synthetic","Example","","JBSWY3DPEHPK3PXP")
    @Test fun distinguishesRequiredFieldsFromInvalidSecretAndParameters() {
        assertEquals(OtpEditorError.NameRequired,otpEditorError(valid.copy(issuer=" ")))
        assertEquals(OtpEditorError.SecretRequired,otpEditorError(valid.copy(secret=" ")))
        assertEquals(OtpEditorError.SecretInvalid,otpEditorError(valid.copy(secret="!")))
        assertEquals(OtpEditorError.ParametersInvalid,otpEditorError(valid.copy(period=0)))
        assertEquals(OtpEditorError.PinInvalid,otpEditorError(valid.copy(type=OtpType.MOTP,pin="12")))
    }
    @Test fun acceptsAccountOnlyAndFormattedBase32Secrets() {
        assertNull(otpEditorError(valid.copy(issuer="",account="watch@example.test")))
        assertNull(otpEditorError(valid.copy(secret="jbsw y3dp-ehpk3pxp")))
    }
}
