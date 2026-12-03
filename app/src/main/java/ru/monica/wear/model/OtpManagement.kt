package ru.monica.wear.model

/** Applies a reviewed selection against the latest vault in one repository transaction. */
object OtpManagement {
    private fun verify(state: WearState,ids: Set<String>) {
        require(ids.size in 1..256)
        require(state.vault.authenticators.map { it.id }.toSet().containsAll(ids)) { "selection_expired" }
    }
    fun move(state: WearState,ids: Set<String>,folder: String): WearState {
        verify(state,ids); require(folder.length<=256)
        return state.copy(vault=state.vault.copy(authenticators=state.vault.authenticators.map { if(it.id in ids) it.copy(folder=folder) else it }),
            folderOverrides=state.folderOverrides+ids.associateWith { folder })
    }
    fun favorite(state: WearState,ids: Set<String>,favorite: Boolean): WearState {
        verify(state,ids)
        return state.copy(favoriteOverrides=state.favoriteOverrides+ids.associateWith { favorite })
    }
    fun delete(state: WearState,ids: Set<String>): WearState {
        verify(state,ids)
        return state.copy(vault=state.vault.copy(authenticators=state.vault.authenticators.filterNot { it.id in ids }),
            excludedIds=state.excludedIds+ids,favoriteOverrides=state.favoriteOverrides-ids,
            folderOverrides=state.folderOverrides-ids,localFavorites=state.localFavorites-ids)
    }
}
