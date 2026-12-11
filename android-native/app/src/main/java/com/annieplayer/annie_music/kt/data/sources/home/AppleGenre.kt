package com.annieplayer.annie_music.kt.data.sources.home

import com.annieplayer.annie_music.kt.data.network.CacheService
import com.annieplayer.annie_music.kt.data.sources.apple.appleApiGet
import com.annieplayer.annie_music.kt.data.sources.apple.appleArtworkUrl
import com.annieplayer.annie_music.kt.data.sources.apple.appleCatalogLang
import com.annieplayer.annie_music.kt.data.sources.apple.appleMusicStorefront

internal const val AppleGenreCachePrefix = "applegenre:v1:"
internal const val AppleGenreDetailCachePrefix = "applegenredetail:v1:"

private const val AppleGenreTileWidth = 1440
private const val AppleGenreTileHeight = 810
private const val AppleGenreHeroWidth = 1440
private const val AppleGenreHeroHeight = 923
private const val AppleGenreCoverSize = 1200

data class AppleGenreCard(
    val id: String,
    val title: String,
    val note: String,
    val hero: String,
    val cover: String,
)

data class AppleGenreDetail(
    val id: String,
    val title: String,
    val note: String,
    val hero: String,
    val cover: String,
    val sections: List<NewTabSection>,
)

internal suspend fun fetchAppleGenreCards(): List<AppleGenreCard> {
    val storefront = appleMusicStorefront
    val cacheKey = AppleGenreCachePrefix + storefront
    val cached = CacheService.get<Map<String, Any?>>(cacheKey)
    val raw = cached ?: runCatching {
        appleApiGet(
            "/v1/recommendations/$storefront",
            mapOf(
                "name" to "search-landing",
                "types" to "editorial-items,apple-curators,activities",
                "extend" to "editorialArtwork",
                "platform" to "android",
                "l" to appleCatalogLang(),
            ),
        )
    }.getOrNull()?.also { CacheService.set(cacheKey, it, HomeCacheTtlMs) }
    if (raw == null) return emptyList()
    return parseAppleGenreCards(raw)
}

internal fun parseAppleGenreCards(raw: Map<String, Any?>): List<AppleGenreCard> {
    val contents = jsonList(raw["data"]).flatMap { recommendation ->
        val rel = jsonMap(jsonMap(recommendation)?.get("relationships")) ?: return@flatMap emptyList()
        jsonList(jsonMap(rel["contents"])?.get("data"))
    }
    return contents.mapNotNull { value ->
        val item = jsonMap(value) ?: return@mapNotNull null
        if (jsonStr(item["type"]) != "apple-curators") return@mapNotNull null
        val id = jsonStr(item["id"])
        if (id.isEmpty()) return@mapNotNull null
        val attrs = jsonMap(item["attributes"]) ?: return@mapNotNull null
        val title = jsonStr(attrs["shortName"]).ifEmpty { jsonStr(attrs["name"]) }
        if (title.isEmpty()) return@mapNotNull null
        val editorialArtwork = jsonMap(attrs["editorialArtwork"])
        val cover = appleArtworkUrl(attrs["artwork"], AppleGenreCoverSize)
        val tile = appleArtworkUrl(
            editorialArtwork?.get("subscriptionHero"),
            AppleGenreTileWidth,
            AppleGenreTileHeight,
        )
        AppleGenreCard(
            id = id,
            title = title,
            note = jsonStr(jsonMap(attrs["editorialNotes"])?.get("short")),
            hero = tile.ifEmpty { cover },
            cover = cover,
        )
    }.distinctBy { it.id }
}

internal suspend fun fetchAppleGenreDetail(curatorId: String): AppleGenreDetail? {
    if (curatorId.isEmpty()) return null
    val storefront = appleMusicStorefront
    val cacheKey = AppleGenreDetailCachePrefix + storefront + ":" + curatorId
    val cached = CacheService.get<Map<String, Any?>>(cacheKey)
    val raw = cached ?: runCatching {
        appleApiGet(
            "/v1/catalog/$storefront/apple-curators/$curatorId",
            mapOf(
                "include" to "grouping",
                "extend" to "editorialArtwork",
                "platform" to "android",
                "l" to appleCatalogLang(),
            ),
        )
    }.getOrNull()?.also { CacheService.set(cacheKey, it, HomeCacheTtlMs) }
    if (raw == null) return null
    return parseAppleGenreDetail(raw)
}

internal fun parseAppleGenreDetail(raw: Map<String, Any?>): AppleGenreDetail? {
    val curator = jsonMap(jsonList(raw["data"]).firstOrNull()) ?: return null
    val id = jsonStr(curator["id"])
    if (id.isEmpty()) return null
    val attrs = jsonMap(curator["attributes"]) ?: emptyMap()
    val title = jsonStr(attrs["shortName"]).ifEmpty { jsonStr(attrs["name"]) }
    val editorialArtwork = jsonMap(attrs["editorialArtwork"])
    val cover = appleArtworkUrl(attrs["artwork"], AppleGenreCoverSize)
    val hero = appleArtworkUrl(
        editorialArtwork?.get("subscriptionHero"),
        AppleGenreHeroWidth,
        AppleGenreHeroHeight,
    )
    val rel = jsonMap(curator["relationships"]) ?: emptyMap()
    val grouping = jsonMap(jsonList(jsonMap(rel["grouping"])?.get("data")).firstOrNull())
    val tab = if (grouping == null) {
        null
    } else {
        jsonMap(
            jsonList(
                jsonMap(jsonMap(grouping["relationships"])?.get("tabs"))?.get("data"),
            ).firstOrNull(),
        )
    }
    return AppleGenreDetail(
        id = id,
        title = title,
        note = jsonStr(jsonMap(attrs["editorialNotes"])?.get("short")),
        hero = hero.ifEmpty { cover },
        cover = cover,
        sections = if (tab == null) emptyList() else parseAppleTabSections(tab),
    )
}
