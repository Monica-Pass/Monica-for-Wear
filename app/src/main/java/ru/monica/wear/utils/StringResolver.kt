package ru.monica.wear.utils

internal fun interface StringResolver {
    fun get(resourceId: Int, vararg arguments: Any): String
}
