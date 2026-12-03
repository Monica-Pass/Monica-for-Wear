package ru.monica.wear.sync

import org.json.JSONObject
import ru.monica.wear.model.*
import java.net.URI
import java.net.URLDecoder

object OtpImport {
    fun parse(text: String, id: String = java.util.UUID.randomUUID().toString(), title: String = "", account: String = ""): AuthenticatorEntry {
        require(text.length <= 65536) { "otp_too_large" }
        val value=text.trim()
        if(value.startsWith("{")) return AndroidVaultProjection.fromJson(JSONObject(value),id,title).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
        if(value.startsWith("steam://",true)) return AuthenticatorEntry(id,title.ifBlank { "Steam" },account,value,type=OtpType.STEAM,digits=5).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
        if(value.startsWith("motp://",true)) {
            val raw=value.substringAfter("://"); val label=raw.substringBefore('?'); val query=raw.substringAfter('?',"")
            fun decode(v: String)=URLDecoder.decode(v.replace("+","%2B"),"UTF-8")
            val params=query.split('&').associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=',"")) }
            return AuthenticatorEntry(id,decode(label.substringBefore(':')).ifBlank { title },decode(label.substringAfter(':',account)),requireNotNull(params["secret"]),OtpType.MOTP,10,6,pin=params["pin"].orEmpty()).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
        }
        if(!value.startsWith("otpauth://")) return AuthenticatorEntry(id,title,account,value).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
        val uri=URI(value)
        fun decode(v: String)=URLDecoder.decode(v,"UTF-8")
        val params=uri.rawQuery.orEmpty().split('&').filter(String::isNotBlank).associate { it.substringBefore('=') to decode(it.substringAfter('=',"")) }
        val label=decode(uri.rawPath.orEmpty().removePrefix("/").replace("+","%2B"))
        val type=when { params["encoder"]=="steam" -> OtpType.STEAM; uri.host=="hotp" -> OtpType.HOTP; uri.host=="totp" -> OtpType.TOTP; uri.host=="yaotp" -> OtpType.YANDEX; else -> error("otp_type_unsupported") }
        return AuthenticatorEntry(id,params["issuer"] ?: if(':' in label)label.substringBefore(':').ifBlank { title } else title,if(':' in label)label.substringAfter(':') else label.ifBlank { account },
            requireNotNull(params["secret"]),type,if(type==OtpType.STEAM)30 else params["period"]?.toInt() ?: 30,
            if(type==OtpType.STEAM)5 else params["digits"]?.toInt() ?: 6,params["algorithm"] ?: "SHA1",params["counter"]?.toLong() ?: 0,pin=params["pin"].orEmpty()).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
    }
}
