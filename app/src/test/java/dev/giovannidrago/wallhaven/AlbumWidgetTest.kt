package dev.giovannidrago.wallhaven

import dev.giovannidrago.wallhaven.domain.WIDGET_DEFAULT_POSITION
import dev.giovannidrago.wallhaven.domain.WIDGET_ROTATION_INTERVAL_MS
import dev.giovannidrago.wallhaven.domain.WidgetAlbum
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import dev.giovannidrago.wallhaven.domain.WidgetDirection
import dev.giovannidrago.wallhaven.domain.WidgetImage
import dev.giovannidrago.wallhaven.domain.WidgetPlaceholder
import dev.giovannidrago.wallhaven.domain.WidgetSnapshot
import dev.giovannidrago.wallhaven.domain.advanceConfigAt
import dev.giovannidrago.wallhaven.domain.applySwipe
import dev.giovannidrago.wallhaven.domain.buildWidgetSnapshot
import dev.giovannidrago.wallhaven.domain.nextAlarmDueAt
import dev.giovannidrago.wallhaven.domain.nextPosition
import dev.giovannidrago.wallhaven.domain.normalizePosition
import dev.giovannidrago.wallhaven.domain.normalizeWidgetConfig
import dev.giovannidrago.wallhaven.domain.previousPosition
import dev.giovannidrago.wallhaven.domain.timerFromNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumWidgetTest {

	private fun image(id: String) = WidgetImage(wallpaperId = id, localPath = "/cache/$id.jpg")

	private fun album(name: String = "Nature", imageCount: Int = 3) = WidgetAlbum(
		id = "a1",
		name = name,
		images = List(imageCount) { index -> image("w${index + 1}") }
	)

	private fun config(position: Int = 0, nextAdvanceAtMs: Long? = null) = WidgetConfig(
		appWidgetId = 7,
		albumId = "a1",
		position = position,
		nextAdvanceAtMs = nextAdvanceAtMs
	)

	@Test
	fun `buildWidgetSnapshot shows the first cached image at index zero`() {
		val snapshot = buildWidgetSnapshot(album(), config())

		assertEquals(WidgetPlaceholder.NONE, snapshot.placeholder)
		assertEquals("Nature", snapshot.albumName)
		assertEquals(image("w1"), snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(3, snapshot.imageCount)
		assertEquals(config(), snapshot.config)
		assertNull(snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot clamps out of range positions`() {
		val belowZero = buildWidgetSnapshot(album(), config(position = -5))
		assertEquals(0, belowZero.position)
		assertEquals(image("w1"), belowZero.image)
		assertEquals(0, belowZero.config.position)

		val beyondEnd = buildWidgetSnapshot(album(), config(position = 99))
		assertEquals(2, beyondEnd.position)
		assertEquals(image("w3"), beyondEnd.image)
		assertEquals(2, beyondEnd.config.position)
	}

	@Test
	fun `buildWidgetSnapshot keeps an existing timer when at least two images exist`() {
		val snapshot = buildWidgetSnapshot(album(), config(position = 1, nextAdvanceAtMs = 5_000L))

		assertEquals(1, snapshot.position)
		assertEquals(5_000L, snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot drops the timer when fewer than two images exist`() {
		val snapshot = buildWidgetSnapshot(album(imageCount = 1), config(nextAdvanceAtMs = 5_000L))

		assertEquals(WidgetPlaceholder.NONE, snapshot.placeholder)
		assertEquals(1, snapshot.imageCount)
		assertEquals(image("w1"), snapshot.image)
		assertNull(snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot renders the missing album placeholder`() {
		val snapshot = buildWidgetSnapshot(
			album = null,
			config = config(position = 3, nextAdvanceAtMs = 9_000L)
		)

		assertEquals(WidgetPlaceholder.ALBUM_MISSING, snapshot.placeholder)
		assertNull(snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		assertEquals(0, snapshot.config.position)
		assertNull(snapshot.config.nextAdvanceAtMs)
		assertEquals(7, snapshot.config.appWidgetId)
		assertEquals("a1", snapshot.config.albumId)
	}

	@Test
	fun `buildWidgetSnapshot renders the empty album placeholder`() {
		val snapshot = buildWidgetSnapshot(
			album = WidgetAlbum(id = "a1", name = "Travel", images = emptyList()),
			config = config(position = 4, nextAdvanceAtMs = 1_000L)
		)

		assertEquals(WidgetPlaceholder.EMPTY_ALBUM, snapshot.placeholder)
		assertEquals("Travel", snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		assertEquals(0, snapshot.config.position)
		assertNull(snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `positionLabel formats one-based position over image count`() {
		val snapshot = buildWidgetSnapshot(album(imageCount = 5), config(position = 1))

		assertEquals(1, snapshot.position)
		assertEquals(5, snapshot.imageCount)
		assertEquals("2/5", snapshot.positionLabel())

		val single = buildWidgetSnapshot(album(imageCount = 1), config())
		assertEquals("1/1", single.positionLabel())
	}

	@Test
	fun `normalizePosition clamps into range and defaults to zero for empty albums`() {
		assertEquals(0, normalizePosition(-1, 5))
		assertEquals(0, normalizePosition(0, 5))
		assertEquals(4, normalizePosition(4, 5))
		assertEquals(4, normalizePosition(5, 5))
		assertEquals(0, normalizePosition(3, 0))
		assertEquals(0, normalizePosition(3, -2))
	}

	@Test
	fun `nextPosition wraps from the last image to the first`() {
		assertEquals(1, nextPosition(0, 3))
		assertEquals(2, nextPosition(1, 3))
		assertEquals(0, nextPosition(2, 3))
	}

	@Test
	fun `nextPosition is safe for zero or one images`() {
		assertEquals(0, nextPosition(0, 0))
		assertEquals(0, nextPosition(5, 0))
		assertEquals(0, nextPosition(0, 1))
		assertEquals(0, nextPosition(4, 1))
	}

	@Test
	fun `previousPosition wraps from the first image to the last`() {
		assertEquals(2, previousPosition(0, 3))
		assertEquals(0, previousPosition(1, 3))
		assertEquals(1, previousPosition(2, 3))
	}

	@Test
	fun `previousPosition is safe for zero or one images`() {
		assertEquals(0, previousPosition(0, 0))
		assertEquals(0, previousPosition(3, 0))
		assertEquals(0, previousPosition(0, 1))
		assertEquals(0, previousPosition(2, 1))
	}

	@Test
	fun `timerFromNow returns null when fewer than two images rotate`() {
		assertEquals(WIDGET_DEFAULT_POSITION, 0)
		assertEquals(30_000L, WIDGET_ROTATION_INTERVAL_MS)
		assertNull(timerFromNow(1_000L, 0))
		assertNull(timerFromNow(1_000L, 1))
		assertNull(timerFromNow(1_000L, -3))
	}

	@Test
	fun `timerFromNow schedules the fixed rotation interval for two or more images`() {
		assertEquals(31_000L, timerFromNow(1_000L, 2))
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, timerFromNow(1_000L, 5))
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, timerFromNow(1_000L, 2))
	}

	@Test
	fun `normalizeWidgetConfig clamps position and drops the timer for fewer than two images`() {
		val shrunk = normalizeWidgetConfig(config(position = 7, nextAdvanceAtMs = 9_000L), 1)
		assertEquals(0, shrunk.position)
		assertNull(shrunk.nextAdvanceAtMs)
		assertEquals(7, shrunk.appWidgetId)
		assertEquals("a1", shrunk.albumId)

		val empty = normalizeWidgetConfig(config(position = 3, nextAdvanceAtMs = 9_000L), 0)
		assertEquals(0, empty.position)
		assertNull(empty.nextAdvanceAtMs)
	}

	@Test
	fun `normalizeWidgetConfig keeps the timer when at least two images are available`() {
		val clamped = normalizeWidgetConfig(config(position = -2, nextAdvanceAtMs = 9_000L), 3)
		assertEquals(0, clamped.position)
		assertEquals(9_000L, clamped.nextAdvanceAtMs)

		val atLast = normalizeWidgetConfig(config(position = 9, nextAdvanceAtMs = 9_000L), 3)
		assertEquals(2, atLast.position)
		assertEquals(9_000L, atLast.nextAdvanceAtMs)

		val unscheduled = normalizeWidgetConfig(config(position = 1), 2)
		assertEquals(1, unscheduled.position)
		assertNull(unscheduled.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt ignores widgets without a timer`() {
		assertNull(advanceConfigAt(config(position = 1), 3, 30_000L))
	}

	@Test
	fun `advanceConfigAt waits until the due time`() {
		assertNull(advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 9_999L))
	}

	@Test
	fun `advanceConfigAt advances when the timer is due`() {
		val atDue = advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 10_000L)
		assertEquals(2, atDue?.position)
		assertEquals(40_000L, atDue?.nextAdvanceAtMs)

		val late = advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 15_000L)
		assertEquals(2, late?.position)
		assertEquals(45_000L, late?.nextAdvanceAtMs)

		val wrapped = advanceConfigAt(config(position = 2, nextAdvanceAtMs = 10_000L), 3, 10_000L)
		assertEquals(0, wrapped?.position)
		assertEquals(40_000L, wrapped?.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt ignores single-image widgets even when due`() {
		assertNull(advanceConfigAt(config(position = 0, nextAdvanceAtMs = 1_000L), 1, 2_000L))
		assertNull(advanceConfigAt(config(position = 0, nextAdvanceAtMs = 1_000L), 0, 2_000L))
	}

	@Test
	fun `advanceConfigAt returns null before the due time boundary`() {
		assertNull(advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 0L))
		assertNull(advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 9_999L))
	}

	@Test
	fun `advanceConfigAt advances at the exact due time and restarts from now`() {
		val atDue = advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 10_000L)

		assertEquals(2, atDue?.position)
		assertEquals(10_000L + WIDGET_ROTATION_INTERVAL_MS, atDue?.nextAdvanceAtMs)
		assertEquals(40_000L, atDue?.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt advances one millisecond after the due time and restarts from the tick`() {
		val late = advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 10_001L)

		assertEquals(2, late?.position)
		assertEquals(10_001L + WIDGET_ROTATION_INTERVAL_MS, late?.nextAdvanceAtMs)
		assertEquals(40_001L, late?.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt restarts the timer from an arbitrary tick instant`() {
		val advanced = advanceConfigAt(config(position = 0, nextAdvanceAtMs = 1_000L), 3, 123_456L)

		assertEquals(1, advanced?.position)
		assertEquals(123_456L + WIDGET_ROTATION_INTERVAL_MS, advanced?.nextAdvanceAtMs)
		assertEquals(153_456L, advanced?.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt wraps across the last image when the timer is due`() {
		val beforeLast = advanceConfigAt(config(position = 1, nextAdvanceAtMs = 10_000L), 3, 10_000L)
		assertEquals(2, beforeLast?.position)
		assertEquals(40_000L, beforeLast?.nextAdvanceAtMs)

		val last = advanceConfigAt(config(position = 2, nextAdvanceAtMs = 10_000L), 3, 10_000L)
		assertEquals(0, last?.position)
		assertEquals(40_000L, last?.nextAdvanceAtMs)
	}

	@Test
	fun `advanceConfigAt leaves a single image widget static with a null timer beyond its due time`() {
		val due = config(position = 0, nextAdvanceAtMs = 1_000L)
		assertNull(advanceConfigAt(due, 1, 1_000L))
		assertNull(advanceConfigAt(due, 1, 31_000L))
		assertNull(advanceConfigAt(due, 1, 1_000_000L))

		val snapshot = buildWidgetSnapshot(album(imageCount = 1), due)
		assertNull(snapshot.config.nextAdvanceAtMs)
		assertEquals(0, snapshot.position)
	}

	@Test
	fun `applySwipe moves next and restarts the countdown`() {
		val next = applySwipe(config(position = 0), 3, WidgetDirection.NEXT, 1_000L)
		assertEquals(1, next.position)
		assertEquals(31_000L, next.nextAdvanceAtMs)

		val wrapped = applySwipe(config(position = 2), 3, WidgetDirection.NEXT, 1_000L)
		assertEquals(0, wrapped.position)
		assertEquals(31_000L, wrapped.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe moves previous and restarts the countdown`() {
		val previous = applySwipe(config(position = 2), 3, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(1, previous.position)
		assertEquals(31_000L, previous.nextAdvanceAtMs)

		val wrapped = applySwipe(config(position = 0), 3, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(2, wrapped.position)
		assertEquals(31_000L, wrapped.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe keeps a single image widget static without a timer`() {
		val next = applySwipe(
			config(position = 0, nextAdvanceAtMs = 99_000L),
			1,
			WidgetDirection.NEXT,
			1_000L
		)
		assertEquals(0, next.position)
		assertNull(next.nextAdvanceAtMs)

		val previous = applySwipe(
			config(position = 0, nextAdvanceAtMs = 99_000L),
			1,
			WidgetDirection.PREVIOUS,
			1_000L
		)
		assertEquals(0, previous.position)
		assertNull(previous.nextAdvanceAtMs)

		val empty = applySwipe(config(position = 0), 0, WidgetDirection.NEXT, 1_000L)
		assertEquals(0, empty.position)
		assertNull(empty.nextAdvanceAtMs)
	}

	@Test
	fun `nextAlarmDueAt returns the earliest timer across configs`() {
		val configs = listOf(
			config(position = 0),
			config(position = 1, nextAdvanceAtMs = 5_000L),
			config(position = 2, nextAdvanceAtMs = 3_000L),
			config(position = 0),
			config(position = 1, nextAdvanceAtMs = 9_000L)
		)

		assertEquals(3_000L, nextAlarmDueAt(configs))
	}

	@Test
	fun `nextAlarmDueAt returns null when no widget rotates or list is empty`() {
		assertNull(nextAlarmDueAt(emptyList()))
		assertNull(nextAlarmDueAt(listOf(config(), config(position = 1))))
	}

	@Test
	fun `nextAlarmDueAt ignores null timers and takes the earliest future timer`() {
		val configs = listOf(
			config(position = 0, nextAdvanceAtMs = null),
			config(position = 1, nextAdvanceAtMs = 40_000L),
			config(position = 2, nextAdvanceAtMs = 30_000L),
			config(position = 0, nextAdvanceAtMs = null)
		)

		assertEquals(30_000L, nextAlarmDueAt(configs))
	}

	@Test
	fun `nextAlarmDueAt returns null when every config has an explicit null timer`() {
		val configs = listOf(
			config(position = 0, nextAdvanceAtMs = null),
			config(position = 1, nextAdvanceAtMs = null),
			config(position = 2, nextAdvanceAtMs = null)
		)

		assertNull(nextAlarmDueAt(configs))
		assertNull(nextAlarmDueAt(emptyList()))
	}

	@Test
	fun `applySwipe wraps next and previous on a two image album`() {
		val nextFromFirst = applySwipe(config(position = 0), 2, WidgetDirection.NEXT, 1_000L)
		assertEquals(1, nextFromFirst.position)
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, nextFromFirst.nextAdvanceAtMs)

		val nextWrapped = applySwipe(config(position = 1), 2, WidgetDirection.NEXT, 1_000L)
		assertEquals(0, nextWrapped.position)
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, nextWrapped.nextAdvanceAtMs)

		val previousFromFirst = applySwipe(config(position = 0), 2, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(1, previousFromFirst.position)
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, previousFromFirst.nextAdvanceAtMs)

		val previousFromSecond = applySwipe(config(position = 1), 2, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(0, previousFromSecond.position)
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, previousFromSecond.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe restarts the timer from a previous schedule at the gesture instant`() {
		val scheduled = config(position = 1, nextAdvanceAtMs = 99_000L)

		val next = applySwipe(scheduled, 3, WidgetDirection.NEXT, 7_000L)
		assertEquals(2, next.position)
		assertEquals(7_000L + WIDGET_ROTATION_INTERVAL_MS, next.nextAdvanceAtMs)
		assertEquals(37_000L, next.nextAdvanceAtMs)

		val previous = applySwipe(scheduled, 3, WidgetDirection.PREVIOUS, 7_000L)
		assertEquals(0, previous.position)
		assertEquals(7_000L + WIDGET_ROTATION_INTERVAL_MS, previous.nextAdvanceAtMs)
		assertEquals(37_000L, previous.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe starts the timer from null at the gesture instant`() {
		val next = applySwipe(config(position = 0, nextAdvanceAtMs = null), 2, WidgetDirection.NEXT, 12_345L)
		assertEquals(1, next.position)
		assertEquals(12_345L + WIDGET_ROTATION_INTERVAL_MS, next.nextAdvanceAtMs)

		val previous = applySwipe(
			config(position = 1, nextAdvanceAtMs = null),
			2,
			WidgetDirection.PREVIOUS,
			12_345L
		)
		assertEquals(0, previous.position)
		assertEquals(12_345L + WIDGET_ROTATION_INTERVAL_MS, previous.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe on a single image album stays at zero without a timer in both directions`() {
		val scheduled = config(position = 5, nextAdvanceAtMs = 9_000L)

		val next = applySwipe(scheduled, 1, WidgetDirection.NEXT, 1_000L)
		assertEquals(0, next.position)
		assertNull(next.nextAdvanceAtMs)

		val previous = applySwipe(scheduled, 1, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(0, previous.position)
		assertNull(previous.nextAdvanceAtMs)
	}

	@Test
	fun `applySwipe on an empty album is safe in both directions`() {
		val scheduled = config(position = 3, nextAdvanceAtMs = 9_000L)

		val next = applySwipe(scheduled, 0, WidgetDirection.NEXT, 1_000L)
		assertEquals(0, next.position)
		assertNull(next.nextAdvanceAtMs)
		assertEquals(7, next.appWidgetId)
		assertEquals("a1", next.albumId)

		val previous = applySwipe(scheduled, 0, WidgetDirection.PREVIOUS, 1_000L)
		assertEquals(0, previous.position)
		assertNull(previous.nextAdvanceAtMs)
		assertEquals(7, previous.appWidgetId)
		assertEquals("a1", previous.albumId)
	}

	@Test
	fun `applySwipe repeated next swipes on a two image album wrap and use the latest gesture timer`() {
		var current = config(position = 0, nextAdvanceAtMs = 99_000L)

		current = applySwipe(current, 2, WidgetDirection.NEXT, 1_000L)
		assertEquals(1, current.position)
		assertEquals(1_000L + WIDGET_ROTATION_INTERVAL_MS, current.nextAdvanceAtMs)

		current = applySwipe(current, 2, WidgetDirection.NEXT, 2_000L)
		assertEquals(0, current.position)
		assertEquals(2_000L + WIDGET_ROTATION_INTERVAL_MS, current.nextAdvanceAtMs)

		current = applySwipe(current, 2, WidgetDirection.NEXT, 3_000L)
		assertEquals(1, current.position)
		assertEquals(3_000L + WIDGET_ROTATION_INTERVAL_MS, current.nextAdvanceAtMs)

		current = applySwipe(current, 2, WidgetDirection.NEXT, 4_000L)
		assertEquals(0, current.position)
		assertEquals(4_000L + WIDGET_ROTATION_INTERVAL_MS, current.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot normalizes position when a populated album shrinks to two images`() {
		val snapshot = buildWidgetSnapshot(
			album = album(imageCount = 2),
			config = config(position = 4, nextAdvanceAtMs = 5_000L)
		)

		assertEquals(WidgetPlaceholder.NONE, snapshot.placeholder)
		assertEquals(2, snapshot.imageCount)
		assertEquals(1, snapshot.position)
		assertEquals(1, snapshot.config.position)
		assertEquals(image("w2"), snapshot.image)
		assertEquals("Nature", snapshot.albumName)
		assertEquals(5_000L, snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot drops the timer when a shrunk album leaves a single image`() {
		val snapshot = buildWidgetSnapshot(
			album = album(imageCount = 1),
			config = config(position = 4, nextAdvanceAtMs = 5_000L)
		)

		assertEquals(WidgetPlaceholder.NONE, snapshot.placeholder)
		assertEquals(1, snapshot.imageCount)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.config.position)
		assertEquals(image("w1"), snapshot.image)
		assertNull(snapshot.config.nextAdvanceAtMs)
	}

	@Test
	fun `buildWidgetSnapshot shows the empty album placeholder after all images are removed`() {
		val snapshot = buildWidgetSnapshot(
			album = WidgetAlbum(id = "a1", name = "Nature", images = emptyList()),
			config = config(position = 4, nextAdvanceAtMs = 9_000L)
		)

		assertEquals(WidgetPlaceholder.EMPTY_ALBUM, snapshot.placeholder)
		assertEquals("Nature", snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		assertEquals(0, snapshot.config.position)
		assertNull(snapshot.config.nextAdvanceAtMs)
		assertEquals(7, snapshot.config.appWidgetId)
		assertEquals("a1", snapshot.config.albumId)
	}

	@Test
	fun `buildWidgetSnapshot shows the missing album placeholder after the album is deleted`() {
		val snapshot = buildWidgetSnapshot(
			album = null,
			config = config(position = 4, nextAdvanceAtMs = 9_000L)
		)

		assertEquals(WidgetPlaceholder.ALBUM_MISSING, snapshot.placeholder)
		assertNull(snapshot.albumName)
		assertNull(snapshot.image)
		assertEquals(0, snapshot.position)
		assertEquals(0, snapshot.imageCount)
		assertEquals(0, snapshot.config.position)
		assertNull(snapshot.config.nextAdvanceAtMs)
		assertEquals(7, snapshot.config.appWidgetId)
		assertEquals("a1", snapshot.config.albumId)
	}

	@Test
	fun `WidgetPlaceholder IMAGES_UNAVAILABLE is distinct and placeholder snapshots carry no image`() {
		assertNotEquals(WidgetPlaceholder.IMAGES_UNAVAILABLE, WidgetPlaceholder.NONE)
		assertNotEquals(WidgetPlaceholder.IMAGES_UNAVAILABLE, WidgetPlaceholder.ALBUM_MISSING)
		assertNotEquals(WidgetPlaceholder.IMAGES_UNAVAILABLE, WidgetPlaceholder.EMPTY_ALBUM)

		val unavailable = WidgetSnapshot(
			config = normalizeWidgetConfig(
				config(position = 2, nextAdvanceAtMs = 9_000L),
				0
			),
			albumName = "Nature",
			image = null,
			position = 0,
			imageCount = 0,
			placeholder = WidgetPlaceholder.IMAGES_UNAVAILABLE
		)
		assertEquals(WidgetPlaceholder.IMAGES_UNAVAILABLE, unavailable.placeholder)
		assertNull(unavailable.image)
		assertEquals(0, unavailable.position)
		assertEquals(0, unavailable.imageCount)
		assertEquals(0, unavailable.config.position)
		assertNull(unavailable.config.nextAdvanceAtMs)

		val rendered = buildWidgetSnapshot(album(), config())
		assertEquals(WidgetPlaceholder.NONE, rendered.placeholder)
		assertEquals(image("w1"), rendered.image)
	}

	@Test
	fun `normalizeWidgetConfig clamps position on a shrunk album and keeps the timer for two images`() {
		val normalized = normalizeWidgetConfig(
			config(position = 4, nextAdvanceAtMs = 9_000L),
			2
		)

		assertEquals(1, normalized.position)
		assertEquals(9_000L, normalized.nextAdvanceAtMs)
		assertEquals(7, normalized.appWidgetId)
		assertEquals("a1", normalized.albumId)
	}

	@Test
	fun `normalizeWidgetConfig clamps position and drops the timer when a shrunk album has fewer than two images`() {
		val single = normalizeWidgetConfig(
			config(position = 4, nextAdvanceAtMs = 9_000L),
			1
		)
		assertEquals(0, single.position)
		assertNull(single.nextAdvanceAtMs)

		val empty = normalizeWidgetConfig(
			config(position = 4, nextAdvanceAtMs = 9_000L),
			0
		)
		assertEquals(0, empty.position)
		assertNull(empty.nextAdvanceAtMs)
	}
}
