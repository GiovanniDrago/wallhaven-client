package dev.giovannidrago.wallhaven

import dev.giovannidrago.wallhaven.data.album.AlbumExportCodec
import dev.giovannidrago.wallhaven.data.album.AlbumImageCache
import dev.giovannidrago.wallhaven.data.api.WallhavenApi
import dev.giovannidrago.wallhaven.data.db.AlbumDao
import dev.giovannidrago.wallhaven.data.db.AlbumEntity
import dev.giovannidrago.wallhaven.data.db.AlbumImageEntity
import dev.giovannidrago.wallhaven.data.db.AlbumItemEntity
import dev.giovannidrago.wallhaven.data.db.WallhavenDao
import dev.giovannidrago.wallhaven.data.db.WallpaperEntity
import dev.giovannidrago.wallhaven.data.prefs.ApiKeyStore
import dev.giovannidrago.wallhaven.data.repository.AlbumRepository
import dev.giovannidrago.wallhaven.domain.WidgetImage
import dev.giovannidrago.wallhaven.util.AppLogger
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumRepositoryTest {
	private val albumDao = mockk<AlbumDao>(relaxed = true)
	private val wallpaperDao = mockk<WallhavenDao>(relaxed = true)
	private val api = mockk<WallhavenApi>(relaxed = true)
	private val apiKeyStore = mockk<ApiKeyStore>().apply {
		every { apiKey } returns MutableStateFlow("")
	}
	private val imageCache = mockk<AlbumImageCache>(relaxed = true)
	private val codec = AlbumExportCodec(
		Json {
			ignoreUnknownKeys = true
			explicitNulls = false
			coerceInputValues = true
		}
	)
	private val repository = AlbumRepository(
		albumDao = albumDao,
		wallpaperDao = wallpaperDao,
		api = api,
		apiKeyStore = apiKeyStore,
		imageCache = imageCache,
		codec = codec,
		logger = AppLogger(),
		applicationScope = CoroutineScope(Dispatchers.Unconfined)
	)

	@Test
	fun `create album trims the name and rejects blank`() = runTest {
		assertNull(repository.createAlbum("   "))

		val album = repository.createAlbum("  Nature ")

		assertEquals("Nature", album?.name)
		coVerify { albumDao.upsertAlbum(match { it.name == "Nature" }) }
	}

	@Test
	fun `add to album inserts one membership and skips caching when already cached`() = runTest {
		coEvery { albumDao.findAlbumImage("w1") } returns
			AlbumImageEntity("w1", "/p/w1.jpg", "CACHED", 1L, 1L, null)

		repository.addToAlbum("a1", "w1")

		coVerify(exactly = 1) {
			albumDao.insertAlbumEntry(match { it.albumId == "a1" && it.wallpaperId == "w1" })
		}
		coVerify(exactly = 0) { imageCache.cache(any()) }
	}

	@Test
	fun `add to album marks a pending image when nothing is cached yet`() = runTest {
		coEvery { albumDao.findAlbumImage("w2") } returns null

		repository.addToAlbum("a1", "w2")

		coVerify { albumDao.upsertAlbumImage(match { it.status == "PENDING" && it.wallpaperId == "w2" }) }
	}

	@Test
	fun `removing the last reference deletes the cached image and the orphan placeholder`() = runTest {
		coEvery { albumDao.countAlbumsReferencing("w1") } returns 0
		coEvery { albumDao.findAlbumImage("w1") } returns
			AlbumImageEntity("w1", "/p/w1.jpg", "CACHED", 1L, 1L, null)

		repository.removeFromAlbum("a1", "w1")

		coVerify { albumDao.deleteAlbumImage("w1") }
		coVerify { imageCache.delete("/p/w1.jpg") }
		coVerify { albumDao.deleteOrphanPlaceholder("w1") }
	}

	@Test
	fun `removing a wallpaper still referenced elsewhere keeps its cache`() = runTest {
		coEvery { albumDao.countAlbumsReferencing("w2") } returns 1

		repository.removeFromAlbum("a1", "w2")

		coVerify(exactly = 0) { albumDao.deleteAlbumImage("w2") }
		coVerify(exactly = 0) { albumDao.deleteOrphanPlaceholder("w2") }
	}

	@Test
	fun `album for widget keeps only cached existing files in position order`() = runTest {
		val cachedA = File.createTempFile("wallhaven-widget-a", ".jpg")
		val cachedB = File.createTempFile("wallhaven-widget-b", ".jpg")
		val missingPath = File.createTempFile("wallhaven-widget-missing", ".jpg")
			.apply { delete() }
			.path
		try {
			coEvery { albumDao.findAlbum("a1") } returns AlbumEntity(
				id = "a1",
				name = "Nature",
				createdAt = 0L,
				updatedAt = 0L
			)
			coEvery { albumDao.albumItems("a1") } returns listOf(
				albumItem("w1", 0, cachedA.path, AlbumImageCache.STATUS_CACHED),
				albumItem("w2", 1, missingPath, AlbumImageCache.STATUS_CACHED),
				albumItem("w3", 2, cachedA.path, "PENDING"),
				albumItem("w4", 3, null, AlbumImageCache.STATUS_CACHED),
				albumItem("w5", 4, "   ", AlbumImageCache.STATUS_CACHED),
				albumItem("w6", 5, cachedA.path, null),
				albumItem("w7", 6, cachedB.path, AlbumImageCache.STATUS_CACHED)
			)

			val album = repository.albumForWidget("a1")

			assertEquals("a1", album?.id)
			assertEquals("Nature", album?.name)
			assertEquals(
				listOf(
					WidgetImage(wallpaperId = "w1", localPath = cachedA.path),
					WidgetImage(wallpaperId = "w7", localPath = cachedB.path)
				),
				album?.images
			)
			coVerify(exactly = 1) { albumDao.findAlbum("a1") }
			coVerify(exactly = 1) { albumDao.albumItems("a1") }
		} finally {
			cachedA.delete()
			cachedB.delete()
		}
	}

	@Test
	fun `album for widget returns null when the album does not exist`() = runTest {
		coEvery { albumDao.findAlbum("gone") } returns null

		assertNull(repository.albumForWidget("gone"))
		coVerify(exactly = 0) { albumDao.albumItems(any()) }
	}

	private fun albumItem(
		wallpaperId: String,
		position: Int,
		localPath: String?,
		cacheStatus: String?
	): AlbumItemEntity = AlbumItemEntity(
		wallpaper = wallpaper(wallpaperId),
		position = position,
		localPath = localPath,
		cacheStatus = cacheStatus
	)

	private fun wallpaper(id: String): WallpaperEntity = WallpaperEntity(
		id = id,
		url = null,
		shortUrl = null,
		uploader = null,
		views = 0,
		favorites = 0,
		source = null,
		purity = "sfw",
		category = "general",
		dimensionX = 1920,
		dimensionY = 1080,
		resolution = "1920x1080",
		ratio = "1.78",
		fileSize = 10L,
		fileType = "image/jpeg",
		createdAt = null,
		colorsJson = null,
		path = "/full/$id.jpg",
		thumbSmall = null,
		thumbOriginal = null,
		thumbLarge = null,
		tagsJson = null,
		tagsText = null,
		favorited = false,
		favoritedAt = null,
		metadataResolved = true,
		cachedAt = 0L
	)
}
