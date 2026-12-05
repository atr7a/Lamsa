package com.lamsa.agent.routine

import com.lamsa.agent.memory.MemoryKind
import com.lamsa.agent.memory.MemoryStore
import com.lamsa.agent.phone.PlaceSearch
import kotlinx.coroutines.CancellationException

/** Where a named place was resolved: a saved memory, a map search or a user-provided coordinate. */
data class ResolvedPlace(val lat: Double, val lng: Double, val from: String, val address: String?)

/** Resolves a place from the user's saved PLACE memories first, then from a map geocode search. */
class PlaceResolver(private val places: PlaceSearch?, private val memories: MemoryStore?) {
    suspend fun resolve(name: String): ResolvedPlace? {
        val memory = try {
            memories?.candidates(name)?.firstOrNull { it.kind == MemoryKind.PLACE && norm(it.text).contains(norm(name)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (memory != null) {
            val address = address(memory.text, name)
            COORDS.find(memory.text)?.let { match ->
                val lat = match.groupValues[1].toDouble()
                val lng = match.groupValues[2].toDouble()
                if (lat in -90.0..90.0 && lng in -180.0..180.0) return ResolvedPlace(lat, lng, FROM_MEMORY, address)
            }
            val search = places ?: return null
            for (query in listOfNotNull(address, memory.text).distinct()) {
                val hit = search(search, query) ?: continue
                return ResolvedPlace(hit.lat, hit.lng, FROM_MEMORY, address ?: hit.address)
            }
        }
        val search = places ?: return null
        val hit = search(search, name) ?: return null
        return ResolvedPlace(hit.lat, hit.lng, FROM_SEARCH, hit.address.ifBlank { hit.name })
    }

    private suspend fun search(places: PlaceSearch, query: String) = try {
        places.search(query, null, null).firstOrNull()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val FROM_MEMORY = "memory"
        const val FROM_SEARCH = "map_search"
        const val FROM_USER = "user"

        fun label(from: String?): String? = when (from) {
            FROM_MEMORY -> "From your memories"
            FROM_SEARCH -> "Map search"
            FROM_USER, "Set by you" -> "Set by you"
            else -> from
        }

        private val COORDS = Regex("""(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})""")
        private val ENDINGS = listOf(" is located at", " is at", " is in")

        private fun norm(value: String) = value.replace(Regex("\\\\s+"), " ").trim().lowercase()

        /** Extract an address from a user statement such as "My office is located at 12 Main Street". */
        fun address(text: String, name: String): String? {
            val index = text.indexOf(name, ignoreCase = true)
            val tail = (if (index >= 0) text.substring(index + name.length) else text)
                .trimStart(' ', ':', '-', '=', ',')
                .trim().trimEnd('.', '!', ' ')
            val candidate = ENDINGS.firstOrNull { tail.endsWith(it, ignoreCase = true) }
                ?.let { tail.removeSuffix(it) } ?: tail
            return candidate.trim().takeIf { it.length >= 2 && !COORDS.matches(it) }
        }
    }
}
