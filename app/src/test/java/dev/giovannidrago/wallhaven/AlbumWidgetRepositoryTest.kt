package dev.giovannidrago.wallhaven

import dev.giovannidrago.wallhaven.data.db.AlbumDao
import dev.giovannidrago.wallhaven.data.db.AlbumItemEntity
import dev.giovannidrago.wallhaven.data.db.WallpaperEntity
import dev.giovannidrago.wallhaven.data.prefs.WidgetPreferences
import dev.giovannidrago.wallhaven.data.repository.AlbumRepository
import dev.giovannidrago.wallhaven.data.repository.AlbumWidgetRepository
import dev.giovannidrago.wallhaven.domain.AlbumSummary
import dev.giovannidrago.wallhaven.domain.WidgetAlbum
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import dev.giovannidrago.wallhaven.domain.WidgetDirection
import dev.giovannidrago.wallhaven.domain.WidgetImage
import dev.giovannidrago.wallhaven.domain.WidgetPlaceholder
import dev.giovannidrago.wallhaven.domain.nextAlarmDueAt
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumWidgetRepositoryTest {
	private val albumRepository = mockk<AlbumRepository>(relaxed = true)
	private val widgetPreferences = mockk<WidgetPreferences>(relaxed = true)
	private val albumDao = mockk<AlbumDao>(relaxed = true)
	private val repository = AlbumWidgetRepository(
		albumRepository = albumRepository,
		widgetPreferences = widgetPreferences,
		albumDao = albumDao
	)

	@Test
	fun `bind and reconfigure delegate to preferences`() = runTest {
		repository.bind(7, "a1")
		repository.bind(7, "a2")

		coVerify(exactly = 1) { widgetPreferences.bind(7, "a1") }
		coVerify(exactly = 1) { widgetPreferences.bind(7, "a2") }
		coVerify(exactly = 0) { albumRepository.albumForWidget(any()) }
	}

	@Test
	fun `snapshot with cached album images returns the selected image`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		val config = WidgetConfig(appWidgetId = 7, albumId = "a1", position = 1)

		val snapshot = repository.snapshot(config, nowMs = 1_000L)

		assertEquals(WidgetPlaceholder.NONE, snapshot.placeholder)
		assertEquals("Nature", snapshot.albumName)
		assertEquals("w2", snapshot.image?.wallpaperId)
		assertEquals("/cache/w2.jpg", snapshot.image?.localPath)
		assertEquals(1, snapshot.position)
		assertEquals(2, snapshot.imageCount)
		assertEquals(config, snapshot.config)
		coVerify(exactly = 0) { albumDao.albumItems(any()) }
	}

	@Test
	fun `snapshot of a missing album returns album missing placeholder`() = runTest {
		coEvery { albumRepository.albumForWidget("gone") } returns null
		val config = WidgetConfig(appWidgetId = 7, albumId = "gone", position = 3)

		val snapshot = repository.snapshot(config, nowMs = 1_000L)

		assertEquals(WidgetPlaceholder.ALBUM_MISSING, snapshot.placeholder)
		assertNull(snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		coVerify(exactly = 0) { albumDao.albumItems(any()) }
	}

	@Test
	fun `snapshot of an empty album returns empty album placeholder`() = runTest {
		coEvery { albumRepository.albumForWidget("a1") } returns
			WidgetAlbum(id = "a1", name = "Empty", images = emptyList())
		coEvery { albumDao.albumItems("a1") } returns emptyList()
		val config = WidgetConfig(appWidgetId = 7, albumId = "a1")

		val snapshot = repository.snapshot(config, nowMs = 1_000L)

		assertEquals(WidgetPlaceholder.EMPTY_ALBUM, snapshot.placeholder)
		assertEquals("Empty", snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		coVerify(exactly = 1) { albumDao.albumItems("a1") }
	}

	@Test
	fun `snapshot of an album with entries but no cached images returns images unavailable`() =
		runTest {
			coEvery { albumRepository.albumForWidget("a1") } returns
				WidgetAlbum(id = "a1", name = "Offline", images = emptyList())
			coEvery { albumDao.albumItems("a1") } returns listOf(
				AlbumItemEntity(
					wallpaper = wallpaper("w1"),
					position = 0,
					localPath = null,
					cacheStatus = "PENDING"
				)
			)
			val config = WidgetConfig(appWidgetId = 7, albumId = "a1")

			val snapshot = repository.snapshot(config, nowMs = 1_000L)

			assertEquals(WidgetPlaceholder.IMAGES_UNAVAILABLE, snapshot.placeholder)
			assertEquals("Offline", snapshot.albumName)
			assertNull(snapshot.image)
			assertEquals(0, snapshot.position)
			assertEquals(0, snapshot.imageCount)
			coVerify(exactly = 1) { albumDao.albumItems("a1") }
		}

	@Test
	fun `albums for picker exposes album summaries`() = runTest {
		val summaries = listOf(
			AlbumSummary(id = "a1", name = "Nature", itemCount = 3, previewThumbUrl = "/thumb/a1.jpg"),
			AlbumSummary(id = "a2", name = "Abstract", itemCount = 1, previewThumbUrl = null)
		)
		every { albumRepository.albums() } returns flowOf(summaries)

		assertEquals(summaries, repository.albumsForPicker())
		verify(exactly = 1) { albumRepository.albums() }
	}

	@Test
	fun `configs and config delegate to preferences`() = runTest {
		val stored = listOf(WidgetConfig(appWidgetId = 7, albumId = "a1"))
		coEvery { widgetPreferences.configs() } returns stored
		coEvery { widgetPreferences.config(7) } returns stored.first()

		assertEquals(stored, repository.configs())
		assertEquals(stored.first(), repository.config(7))
		coVerify(exactly = 1) { widgetPreferences.configs() }
		coVerify(exactly = 1) { widgetPreferences.config(7) }
	}

	@Test
	fun `observe configs delegates to preferences`() = runTest {
		val stored = listOf(WidgetConfig(appWidgetId = 7, albumId = "a1"))
		every { widgetPreferences.observeConfigs() } returns flowOf(stored)

		assertEquals(stored, repository.observeConfigs().first())
		verify(exactly = 1) { widgetPreferences.observeConfigs() }
	}

	@Test
	fun `remove and remap delegate to preferences`() = runTest {
		repository.remove(listOf(7, 8))
		repository.remap(oldIds = listOf(7, 8), newIds = listOf(9, 10))

		coVerify(exactly = 1) { widgetPreferences.remove(match { it.toList() == listOf(7, 8) }) }
		coVerify(exactly = 1) { widgetPreferences.remap(listOf(7, 8), listOf(9, 10)) }
	}

	@Test
	fun `tick advances a due rotating widget and persists the next timer`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "a1", position = 1, nextAdvanceAtMs = 1_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, 31_000L) }
	}

	@Test
	fun `tick ignores a widget whose timer is in the future`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "a1", position = 0, nextAdvanceAtMs = 5_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(emptyList<Int>(), affected)
		coVerify(exactly = 0) { widgetPreferences.setPosition(any(), any(), any()) }
	}

	@Test
	fun `tick normalizes a single image widget timer to null without rotating`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Solo",
			images = listOf(WidgetImage("w1", "/cache/w1.jpg"))
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "a1", position = 3, nextAdvanceAtMs = 1_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
	}

	@Test
	fun `tick normalizes a missing album widget timer to null without rotating`() = runTest {
		coEvery { albumRepository.albumForWidget("gone") } returns null
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "gone", position = 2, nextAdvanceAtMs = 1_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
		coVerify(exactly = 0) { albumDao.albumItems(any()) }
	}

	@Test
	fun `tick normalizes an unavailable images widget timer to null without rotating`() = runTest {
		coEvery { albumRepository.albumForWidget("a1") } returns
			WidgetAlbum(id = "a1", name = "Offline", images = emptyList())
		coEvery { albumDao.albumItems("a1") } returns listOf(
			AlbumItemEntity(
				wallpaper = wallpaper("w1"),
				position = 0,
				localPath = null,
				cacheStatus = "PENDING"
			)
		)
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "a1", position = 1, nextAdvanceAtMs = 1_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
		coVerify(exactly = 1) { albumDao.albumItems("a1") }
	}

	@Test
	fun `tick advances only due widgets across multiple different timers`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 8, albumId = "a1", position = 0, nextAdvanceAtMs = 5_000L),
			WidgetConfig(appWidgetId = 7, albumId = "a1", position = 0, nextAdvanceAtMs = 1_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 1, 31_000L) }
		coVerify(exactly = 0) { widgetPreferences.setPosition(8, any(), any()) }
	}

	@Test
	fun `tick with no configured widgets returns an empty list`() = runTest {
		coEvery { widgetPreferences.configs() } returns emptyList()

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(emptyList<Int>(), affected)
		coVerify(exactly = 0) { albumRepository.albumForWidget(any()) }
		coVerify(exactly = 0) { widgetPreferences.setPosition(any(), any(), any()) }
	}

	@Test
	fun `persist state delegates to preferences set position`() = runTest {
		repository.persistState(7, position = 2, nextAdvanceAtMs = 42_000L)
		repository.persistState(8, position = 0, nextAdvanceAtMs = null)

		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 2, 42_000L) }
		coVerify(exactly = 1) { widgetPreferences.setPosition(8, 0, null) }
	}

	@Test
	fun `swipe on an unknown widget id returns null and persists nothing`() = runTest {
		coEvery { widgetPreferences.config(9) } returns null

		val result = repository.swipe(9, WidgetDirection.NEXT, nowMs = 1_000L)

		assertNull(result)
		coVerify(exactly = 0) { albumRepository.albumForWidget(any()) }
		coVerify(exactly = 0) { widgetPreferences.setPosition(any(), any(), any()) }
	}

	@Test
	fun `swipe next wraps past the last image and restarts the countdown`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		val config = WidgetConfig(
			appWidgetId = 7,
			albumId = "a1",
			position = 1,
			nextAdvanceAtMs = null
		)
		coEvery { widgetPreferences.config(7) } returns config

		val result = repository.swipe(7, WidgetDirection.NEXT, nowMs = 1_000L)

		assertEquals(
			config.copy(position = 0, nextAdvanceAtMs = 31_000L),
			result
		)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, 31_000L) }
	}

	@Test
	fun `swipe previous from position zero wraps to the last image and restarts the countdown`() =
		runTest {
			val album = WidgetAlbum(
				id = "a1",
				name = "Nature",
				images = listOf(
					WidgetImage("w1", "/cache/w1.jpg"),
					WidgetImage("w2", "/cache/w2.jpg")
				)
			)
			coEvery { albumRepository.albumForWidget("a1") } returns album
			val config = WidgetConfig(appWidgetId = 7, albumId = "a1", position = 0)
			coEvery { widgetPreferences.config(7) } returns config

			val result = repository.swipe(7, WidgetDirection.PREVIOUS, nowMs = 2_000L)

			assertEquals(
				config.copy(position = 1, nextAdvanceAtMs = 32_000L),
				result
			)
			coVerify(exactly = 1) { widgetPreferences.setPosition(7, 1, 32_000L) }
		}

	@Test
	fun `swipe on a single image album keeps position zero and clears the timer`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Solo",
			images = listOf(WidgetImage("w1", "/cache/w1.jpg"))
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		val config = WidgetConfig(
			appWidgetId = 7,
			albumId = "a1",
			position = 0,
			nextAdvanceAtMs = 1_000L
		)
		coEvery { widgetPreferences.config(7) } returns config

		val result = repository.swipe(7, WidgetDirection.NEXT, nowMs = 2_000L)

		assertEquals(
			config.copy(position = 0, nextAdvanceAtMs = null),
			result
		)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
	}

	@Test
	fun `swipe on a missing album clears position and timer without crashing`() = runTest {
		coEvery { albumRepository.albumForWidget("gone") } returns null
		val config = WidgetConfig(
			appWidgetId = 7,
			albumId = "gone",
			position = 2,
			nextAdvanceAtMs = 1_000L
		)
		coEvery { widgetPreferences.config(7) } returns config

		val result = repository.swipe(7, WidgetDirection.NEXT, nowMs = 2_000L)

		assertEquals(
			config.copy(position = 0, nextAdvanceAtMs = null),
			result
		)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
		coVerify(exactly = 0) { albumDao.albumItems(any()) }
	}

	@Test
	fun `swipe overwrites the previous timer with now plus the rotation interval`() = runTest {
		val album = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("a1") } returns album
		val config = WidgetConfig(
			appWidgetId = 7,
			albumId = "a1",
			position = 0,
			nextAdvanceAtMs = 50_000L
		)
		coEvery { widgetPreferences.config(7) } returns config

		val result = repository.swipe(7, WidgetDirection.NEXT, nowMs = 1_000L)

		assertEquals(
			config.copy(position = 1, nextAdvanceAtMs = 31_000L),
			result
		)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 1, 31_000L) }
	}

	@Test
	fun `album deleted between snapshots yields album missing placeholder without a timer`() =
		runTest {
			val album = WidgetAlbum(
				id = "a1",
				name = "Nature",
				images = listOf(
					WidgetImage("w1", "/cache/w1.jpg"),
					WidgetImage("w2", "/cache/w2.jpg")
				)
			)
			val albumAnswers = listOf<WidgetAlbum?>(album, null)
			coEvery { albumRepository.albumForWidget("a1") } returnsMany albumAnswers
			val config = WidgetConfig(
				appWidgetId = 7,
				albumId = "a1",
				position = 1,
				nextAdvanceAtMs = 5_000L
			)

			val before = repository.snapshot(config, nowMs = 1_000L)
			val after = repository.snapshot(config, nowMs = 2_000L)

			assertEquals(WidgetPlaceholder.NONE, before.placeholder)
			assertEquals("w2", before.image?.wallpaperId)
			assertEquals(2, before.imageCount)
			assertEquals(WidgetPlaceholder.ALBUM_MISSING, after.placeholder)
			assertNull(after.albumName)
			assertNull(after.image)
			assertEquals(0, after.position)
			assertEquals(0, after.imageCount)
			assertNull(after.config.nextAdvanceAtMs)
			coVerify(exactly = 2) { albumRepository.albumForWidget("a1") }
			coVerify(exactly = 0) { albumDao.albumItems(any()) }
		}

	@Test
	fun `album content changes are reflected on the next snapshot without caching images`() =
		runTest {
			val initial = WidgetAlbum(
				id = "a1",
				name = "Nature",
				images = listOf(
					WidgetImage("w1", "/cache/w1.jpg"),
					WidgetImage("w2", "/cache/w2.jpg"),
					WidgetImage("w3", "/cache/w3.jpg")
				)
			)
			val shrunk = WidgetAlbum(
				id = "a1",
				name = "Nature",
				images = listOf(
					WidgetImage("w1", "/cache/w1.jpg"),
					WidgetImage("w2", "/cache/w2.jpg")
				)
			)
			val albumAnswers = listOf<WidgetAlbum?>(initial, shrunk)
			coEvery { albumRepository.albumForWidget("a1") } returnsMany albumAnswers
			val config = WidgetConfig(
				appWidgetId = 7,
				albumId = "a1",
				position = 2,
				nextAdvanceAtMs = 5_000L
			)

			val first = repository.snapshot(config, nowMs = 1_000L)
			val second = repository.snapshot(config, nowMs = 2_000L)

			assertEquals(3, first.imageCount)
			assertEquals(2, first.position)
			assertEquals("w3", first.image?.wallpaperId)
			assertEquals(2, second.imageCount)
			assertEquals(1, second.position)
			assertEquals("w2", second.image?.wallpaperId)
			assertEquals(1, second.config.position)
			coVerify(exactly = 2) { albumRepository.albumForWidget("a1") }
		}

	@Test
	fun `multiple widgets keep independent albums positions and snapshots`() = runTest {
		val nature = WidgetAlbum(
			id = "a1",
			name = "Nature",
			images = listOf(
				WidgetImage("w1", "/cache/w1.jpg"),
				WidgetImage("w2", "/cache/w2.jpg"),
				WidgetImage("w3", "/cache/w3.jpg")
			)
		)
		val abstract = WidgetAlbum(
			id = "a2",
			name = "Abstract",
			images = listOf(
				WidgetImage("x1", "/cache/x1.jpg"),
				WidgetImage("x2", "/cache/x2.jpg")
			)
		)
		val natureConfig = WidgetConfig(
			appWidgetId = 7,
			albumId = "a1",
			position = 2,
			nextAdvanceAtMs = 11_000L
		)
		val abstractConfig = WidgetConfig(
			appWidgetId = 8,
			albumId = "a2",
			position = 0,
			nextAdvanceAtMs = 12_000L
		)
		coEvery { widgetPreferences.configs() } returns listOf(natureConfig, abstractConfig)
		coEvery { albumRepository.albumForWidget("a1") } returns nature
		coEvery { albumRepository.albumForWidget("a2") } returns abstract

		val configs = repository.configs()
		val natureSnapshot = repository.snapshot(configs[0], nowMs = 1_000L)
		val abstractSnapshot = repository.snapshot(configs[1], nowMs = 1_000L)

		assertEquals(listOf(natureConfig, abstractConfig), configs)
		assertEquals("Nature", natureSnapshot.albumName)
		assertEquals("w3", natureSnapshot.image?.wallpaperId)
		assertEquals(2, natureSnapshot.position)
		assertEquals(3, natureSnapshot.imageCount)
		assertEquals(11_000L, natureSnapshot.config.nextAdvanceAtMs)
		assertEquals("Abstract", abstractSnapshot.albumName)
		assertEquals("x1", abstractSnapshot.image?.wallpaperId)
		assertEquals(0, abstractSnapshot.position)
		assertEquals(2, abstractSnapshot.imageCount)
		assertEquals(12_000L, abstractSnapshot.config.nextAdvanceAtMs)
		coVerify(exactly = 1) { albumRepository.albumForWidget("a1") }
		coVerify(exactly = 1) { albumRepository.albumForWidget("a2") }
	}

	@Test
	fun `configs after remap returns the new widget ids and remove drops deleted widgets`() =
		runTest {
			val initial = listOf(
				WidgetConfig(appWidgetId = 7, albumId = "a1", position = 1, nextAdvanceAtMs = 31_000L),
				WidgetConfig(appWidgetId = 8, albumId = "a2", position = 0)
			)
			val remapped = listOf(
				WidgetConfig(appWidgetId = 9, albumId = "a1", position = 1, nextAdvanceAtMs = 31_000L),
				WidgetConfig(appWidgetId = 8, albumId = "a2", position = 0)
			)
			val afterRemove = listOf(
				WidgetConfig(appWidgetId = 9, albumId = "a1", position = 1, nextAdvanceAtMs = 31_000L)
			)
			val answers = listOf(initial, remapped, afterRemove)
			coEvery { widgetPreferences.configs() } returnsMany answers

			assertEquals(initial, repository.configs())
			repository.remap(oldIds = listOf(7), newIds = listOf(9))
			assertEquals(remapped, repository.configs())
			repository.remove(listOf(8))
			assertEquals(afterRemove, repository.configs())

			coVerify(exactly = 1) { widgetPreferences.remap(listOf(7), listOf(9)) }
			coVerify(exactly = 1) { widgetPreferences.remove(match { it.toList() == listOf(8) }) }
			coVerify(exactly = 3) { widgetPreferences.configs() }
		}

	@Test
	fun `tick normalizes a deleted album and clamps a shrunk album independently`() = runTest {
		val shrunk = WidgetAlbum(
			id = "a2",
			name = "Abstract",
			images = listOf(
				WidgetImage("x1", "/cache/x1.jpg"),
				WidgetImage("x2", "/cache/x2.jpg")
			)
		)
		coEvery { albumRepository.albumForWidget("gone") } returns null
		coEvery { albumRepository.albumForWidget("a2") } returns shrunk
		coEvery { widgetPreferences.configs() } returns listOf(
			WidgetConfig(appWidgetId = 7, albumId = "gone", position = 3, nextAdvanceAtMs = 1_000L),
			WidgetConfig(appWidgetId = 8, albumId = "a2", position = 5, nextAdvanceAtMs = 5_000L)
		)

		val affected = repository.tick(nowMs = 1_000L)

		assertEquals(listOf(7, 8), affected)
		coVerify(exactly = 1) { widgetPreferences.setPosition(7, 0, null) }
		coVerify(exactly = 1) { widgetPreferences.setPosition(8, 1, 5_000L) }
	}

	@Test
	fun `tick persists coherent next due timers for multiple widgets ready to reschedule`() =
		runTest {
			val album = WidgetAlbum(
				id = "a1",
				name = "Nature",
				images = listOf(
					WidgetImage("w1", "/cache/w1.jpg"),
					WidgetImage("w2", "/cache/w2.jpg"),
					WidgetImage("w3", "/cache/w3.jpg")
				)
			)
			coEvery { albumRepository.albumForWidget("a1") } returns album
			val dueConfig = WidgetConfig(
				appWidgetId = 7,
				albumId = "a1",
				position = 0,
				nextAdvanceAtMs = 1_000L
			)
			val futureConfig = WidgetConfig(
				appWidgetId = 8,
				albumId = "a1",
				position = 2,
				nextAdvanceAtMs = 5_000L
			)
			coEvery { widgetPreferences.configs() } returns listOf(dueConfig, futureConfig)

			val affected = repository.tick(nowMs = 1_000L)

			assertEquals(listOf(7), affected)
			coVerify(exactly = 1) { widgetPreferences.setPosition(7, 1, 31_000L) }
			coVerify(exactly = 0) { widgetPreferences.setPosition(8, any(), any()) }
			val persisted = listOf(
				dueConfig.copy(position = 1, nextAdvanceAtMs = 31_000L),
				futureConfig
			)
			assertEquals(5_000L, nextAlarmDueAt(persisted))
		}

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
