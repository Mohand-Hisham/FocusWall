package com.focuswall.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.focuswall.app.core.UsageLedger
import com.focuswall.app.data.AppDatabase
import com.focuswall.app.data.AppJson
import com.focuswall.app.data.AppSettings
import com.focuswall.app.data.Backup
import com.focuswall.app.data.ScheduleRow
import com.focuswall.app.data.UsageRow
import com.focuswall.engine.BlockTargets
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.DomainSet
import com.focuswall.engine.Interval
import com.focuswall.engine.Period
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.UsageKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.zip.GZIPInputStream

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class StorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    @After fun close() = db.close()

    private val full = Blocking(
        name = "All", targets = BlockTargets(apps = setOf("a"), keywords = setOf("لعبة"), newAppsSince = 5),
        conditions = listOf(
            Condition.Time(setOf(1), listOf(Interval(1, 2))), Condition.Usage(5, Period.HOURLY), Condition.Launches(3, Period.DAILY),
            Condition.Location(1.0, 2.0, 100, false, "x"), Condition.Wifi(setOf("w"), false),
        ),
    )

    @Test fun schedulesKeepEveryCondition() = runTest {
        val id = db.schedules().insert(ScheduleRow(blocking = full))
        assertEquals(full, db.schedules().all().single { it.id == id }.blocking)
        db.schedules().replaceAll(listOf(ScheduleRow(blocking = full.copy(name = "New"))))
        assertEquals("New", db.schedules().all().single().blocking.name)
    }

    @Test fun importedHistoryIsNotCountedTwice() = runTest {
        val dao = db.usage()
        dao.addAll(listOf(UsageRow(0, UsageKind.APP, "a", 100, 1, 1), UsageRow(0, UsageKind.APP, "a", 50, 1)))
        repeat(2) { dao.mergeAll(listOf(UsageRow(0, UsageKind.APP, "a", 120, 5), UsageRow(0, UsageKind.APP, "b", 7))) }
        val rows = dao.all().associateBy { it.item }
        assertEquals(UsageRow(0, UsageKind.APP, "a", 150, 5, 1), rows["a"])
        assertEquals(7, rows["b"]!!.millis)
    }

    @Test fun ledgerSurvivesReload() = runTest {
        val ledger = UsageLedger(db.usage())
        ledger.add(10, UsageKind.SITE, "x.com", millis = 5, launches = 1)
        ledger.add(20, UsageKind.SITE, "x.com", millis = 6)
        assertEquals(11, ledger.entries(0).single().millis)
        assertEquals(6, ledger.entries(20).single().millis)
        ledger.reload(0)
        assertEquals(11, ledger.entries(0).single().millis)
        ledger.flush()
        assertEquals(11, db.usage().all().sumOf { it.millis })
    }

    @Test fun backupRoundTrip() {
        val backup = Backup(createdAt = 1, settings = AppSettings(dayStartHour = 4), quick = QuickBlock(), schedules = listOf(full))
        assertEquals(backup, Backup.parse(AppJson.encodeToString(Backup.serializer(), backup)))
        assertNull(Backup.parse("{}"))
        assertNull(Backup.parse("not json"))
    }

    @Test fun bundledAdultListLoads() {
        val set = context.assets.open("adult-domains.dat").use { raw ->
            GZIPInputStream(raw).bufferedReader().useLines { DomainSet.of(it) }
        }
        assertTrue(set.size > 50_000)
        assertTrue(set.matches("www.pornhub.com"))
        for (site in listOf("google.com", "youtube.com", "wikipedia.org", "facebook.com", "github.com", "blogspot.com", "reddit.com")) {
            assertFalse(site, set.matches(site))
        }
    }
}
