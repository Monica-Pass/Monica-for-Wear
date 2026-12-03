package ru.monica.wear.sync

import ru.monica.wear.model.*
import ru.monica.wear.steam.data.SteamAccount

object VaultMerge {
    fun deletionCount(state: WearState, peer: String, otp: List<AuthenticatorEntry>, steam: List<SteamAccount>): Int {
        val ids=otp.map { it.id }.toSet(); val steamIds=steam.map { it.id }.toSet()
        return state.vault.authenticators.count { it.id.startsWith("remote:$peer:") && it.id !in ids }+
            state.vault.steamAccounts.count { it.syncOrigin==peer && it.id !in steamIds }
    }
    fun apply(state: WearState, peer: String, otp: List<AuthenticatorEntry>, steam: List<SteamAccount>, delete: Boolean, now: Long): WearState {
        val ids=otp.map { it.id }.toSet(); val steamIds=steam.map { it.id }.toSet()
        val retained=state.vault.authenticators.filter { !it.id.startsWith("remote:$peer:") || (!delete && it.id !in ids) }
        val previous=state.vault.authenticators.associateBy { it.id }
        val incoming=otp.filter { it.id !in state.excludedIds }.map { value ->
            val old=previous[value.id]
            val sameHotp=value.type==OtpType.HOTP && old?.type==OtpType.HOTP && ru.monica.wear.crypto.OtpGenerator.decodeBase32(old.secret).contentEquals(ru.monica.wear.crypto.OtpGenerator.decodeBase32(value.secret))
            val next=if(sameHotp) value.copy(counter=maxOf(value.counter,requireNotNull(old).counter)) else value
            state.folderOverrides[value.id]?.let { next.copy(folder=it) } ?: next
        }
        val retainedSteam=state.vault.steamAccounts.filter { it.syncOrigin!=peer || (!delete && it.id !in steamIds) }
        val priorSteam=state.vault.steamAccounts.associateBy { it.id }
        val incomingSteam=steam.filter { "steam:${it.id}" !in state.excludedIds }.map { value ->
            value.copy(watchFolder=priorSteam[value.id]?.watchFolder ?: value.watchFolder)
        }
        return state.copy(vault=state.vault.copy(authenticators=(retained+incoming).distinctBy { it.id },
            steamAccounts=(retainedSteam+incomingSteam).distinctBy { it.id },
            revision=state.vault.revision+1,lastSyncedAt=now))
    }
}
