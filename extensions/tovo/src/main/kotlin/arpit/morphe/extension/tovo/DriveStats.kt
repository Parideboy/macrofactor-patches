package arpit.morphe.extension.tovo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds the stats payload Tovo only sends to subscribers, from the drives the phone recorded.
 *
 * `TovoApplication` keeps the recorded drives in `filesDir/Drives`, one `<id>.drive.json` per
 * drive, holding `RecordedDrives$Saved`: `id`, `from`/`to` as ISO dates and `fixes`, a list of
 * `TrackFix(t, lat, lon, speed, accuracy, …)`. Neither distance nor duration is stored, so both
 * are derived here — meters summed with the haversine formula over consecutive fixes, seconds from
 * the fix timestamps.
 *
 * The result is the JSON shape `ServerStats` deserializes, with `locked` empty so the six
 * Statistiche cards render. Buckets the app expects: `bars` is 30 `Bar`s of the last month,
 * `hourSeconds` 24 numbers, `weekdaySeconds` 7 numbers, `drivingDays` a `Day` per ridden day and
 * `A`-`E` the best-effort records.
 */
object DriveStats {

    private val DAY = DateTimeFormatter.ISO_LOCAL_DATE
    /** Fixes faster than this or jumps this big are GPS noise, not riding. */
    private const val MAX_SPEED_MPS = 60.0
    private val EARTH_RADIUS_M = 6_371_000.0

    private class Drive(
        val id: String,
        val meters: Double,
        val seconds: Double,
        val start: Instant,
        val hourSeconds: Map<Int, Double>,
    )

    @JvmStatic
    fun json(context: Context, period: Any?): String = try {
        val zone = ZoneId.systemDefault()
        val drives = load(context, zone)
        val payload = render(drives, zone, (period as? Enum<*>)?.ordinal ?: 3)
        runCatching { File(context.filesDir, "stats_probe.json").writeText(payload) }
        android.util.Log.i(
            TAG,
            "drives=${drives.size} period=$period meters=${drives.sumOf { it.meters }} " +
                "bytes=${payload.length}",
        )
        payload
    } catch (t: Throwable) {
        android.util.Log.e(TAG, "payload failed, falling back to an empty one", t)
        // A payload the app cannot parse would blank every card; an empty one is harmless.
        """{"locked":[]}"""
    }

    private const val TAG = "TovoStats"

    /** Surfaces the reason a seeded payload was rejected, which the app otherwise swallows. */
    @JvmStatic
    fun logError(t: Throwable?) {
        android.util.Log.e(TAG, "deserialize rejected: " + t, t)
    }

    /** Dumps the stats state the accessor reads, to tell a wiped map from a rejected payload. */
    @JvmStatic
    fun probeMap(period: Any?) {
        val ordinal = (period as? Enum<*>)?.ordinal
        val state = runCatching {
            val holder = Class.forName("fi6").getDeclaredField("b").apply { isAccessible = true }.get(null)
            holder?.javaClass?.getMethod("getValue")?.invoke(holder) as? Map<*, *>
        }.getOrElse { null }
        val keys = state?.entries?.joinToString(",") { (key, value) ->
            val name = (key as? Enum<*>)?.ordinal?.toString() ?: "?"
            "$name=${if (value == null) "null" else "set"}"
        }
        android.util.Log.i(TAG, "state period=$ordinal size=${state?.size} [$keys]")
    }

    /**
     * Decodes the payload through the app's own Json and ServerStats serializer, so a rejection
     * reports the field kotlinx objects to instead of being swallowed by the app's catchall.
     */
    @JvmStatic
    fun tryDecode(payload: String) {
        try {
            val json = Class.forName("fi6").getDeclaredField("h").apply { isAccessible = true }.get(null)
                ?: throw IllegalStateException("fi6.h is null")
            val companion = Class.forName("com.worldexia.convoy.main.j0")
                .getField("Companion").get(null)
            val serializer = companion.javaClass.getMethod("serializer").invoke(companion)
            val decode = json.javaClass.methods.firstOrNull { it.name == "b" && it.parameterCount == 2 }
                ?: throw IllegalStateException("no decode method on ${json.javaClass.name}")
            val stats = decode.invoke(json, serializer, payload)
            android.util.Log.i(TAG, "decode ok: $stats")
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            android.util.Log.e(TAG, "decode failed: $cause")
        }
    }

    /** Logs what the renderer actually receives, so a rejected payload is visible in logcat. */
    @JvmStatic
    fun probe(stats: Any?) {
        if (stats == null) {
            android.util.Log.i(TAG, "render stats=null")
            return
        }
        val fields = listOf("a", "b", "c", "f", "g", "h", "i", "q", "r", "v", "w", "x", "y", "z", "F")
        val values = fields.joinToString(" ") { name ->
            val value = runCatching {
                stats.javaClass.getField(name).get(stats)
            }.getOrElse { "?" }
            val shown = if (value is Collection<*>) "size=${value.size}" else "$value"
            "$name=$shown"
        }
        android.util.Log.i(TAG, "render ${stats.javaClass.simpleName} $values")
    }

    private fun load(context: Context, zone: ZoneId): List<Drive> {
        val dir = File(context.filesDir, "Drives")
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".drive.json") }
            ?: return emptyList()
        return files.mapNotNull { file -> parse(file, zone) }.sortedBy { it.start }
    }

    private fun parse(file: File, zone: ZoneId): Drive? = try {
        val root = JSONObject(file.readText())
        val fixes = root.optJSONArray("fixes") ?: JSONArray()
        val start = instant(root.optString("from")) ?: return null
        val end = instant(root.optString("to"))
        var meters = 0.0
        val hours = HashMap<Int, Double>()
        var previous: Triple<Double, Double, Double>? = null
        for (i in 0 until fixes.length()) {
            val fix = fixes.optJSONObject(i) ?: continue
            val lat = fix.optDouble("lat", Double.NaN)
            val lon = fix.optDouble("lon", Double.NaN)
            val stamp = time(fix.optDouble("t", Double.NaN))
            if (lat.isNaN() || lon.isNaN() || stamp == null) continue
            val last = previous
            if (last != null) {
                val deltaSeconds = stamp - last.third
                if (deltaSeconds > 0.0) {
                    val step = distance(last.first, last.second, lat, lon)
                    if (step / deltaSeconds <= MAX_SPEED_MPS) {
                        meters += step
                        val hour = LocalDateTime.ofInstant(Instant.ofEpochMilli((stamp * 1000).toLong()), zone).hour
                        hours[hour] = (hours[hour] ?: 0.0) + deltaSeconds
                    }
                }
            }
            previous = Triple(lat, lon, stamp)
        }
        val seconds = end?.let { (it.toEpochMilli() - start.toEpochMilli()).coerceAtLeast(0) / 1000.0 }
            ?: previous?.third?.minus(start.epochSecond.toDouble())
            ?: 0.0
        Drive(root.optString("id"), meters, seconds, start, hours)
    } catch (t: Throwable) {
        null
    }

    /** `TrackFix.t` is a double whose unit is not declared; epoch millis and seconds both occur. */
    private fun time(raw: Double): Double? = when {
        raw.isNaN() -> null
        raw > 1e11 -> raw / 1000.0
        raw > 1e8 -> raw
        else -> null
    }

    private fun instant(text: String): Instant? = try {
        when {
            text.isEmpty() -> null
            text.endsWith("Z") -> Instant.parse(text)
            else -> OffsetDateTime.parse(text).toInstant()
        }
    } catch (t: Throwable) {
        try {
            LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant()
        } catch (t2: Throwable) {
            null
        }
    }

    private fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }

    private fun render(drives: List<Drive>, zone: ZoneId, period: Int = 3): String {
        val today = LocalDate.now(zone)
        // The app keeps a stored payload only when its `from` is exactly the first day of the
        // period being asked for; anything else is swapped for an all-zero copy before rendering.
        val earliest = drives.minOfOrNull { LocalDateTime.ofInstant(it.start, zone).toLocalDate() }
        val start = when (period) {
            0 -> today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            1 -> today.withDayOfMonth(1)
            2 -> today.withDayOfYear(1)
            else -> earliest ?: today
        }
        val byDay = HashMap<LocalDate, Double>()
        val byWeek = HashMap<Int, Double>()
        val byMonth = HashMap<Int, Double>()
        val hour = DoubleArray(24)
        val weekday = DoubleArray(7)
        var night = 0
        for (drive in drives) {
            val date = LocalDateTime.ofInstant(drive.start, zone).toLocalDate()
            byDay[date] = (byDay[date] ?: 0.0) + drive.meters
            val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + date.year * 100
            byWeek[week] = (byWeek[week] ?: 0.0) + drive.meters
            val month = date.year * 100 + date.monthValue
            byMonth[month] = (byMonth[month] ?: 0.0) + drive.meters
            val startHour = LocalDateTime.ofInstant(drive.start, zone).hour
            if (startHour >= 22 || startHour < 6) night++
            weekday[DayOfWeek.from(date).value - 1] += drive.seconds
            drive.hourSeconds.forEach { (key, value) -> hour[key] += value }
        }
        val totalMeters = drives.sumOf { it.meters }
        val totalSeconds = drives.sumOf { it.seconds }
        val longest = drives.maxByOrNull { it.meters }
        val longestTime = drives.maxByOrNull { it.seconds }
        val bestDay = byDay.maxByOrNull { it.value }
        val bestWeek = byWeek.maxByOrNull { it.value }
        val bestMonth = byMonth.maxByOrNull { it.value }

        val bars = (29 downTo 0).joinToString(",") { back ->
            val date = today.minusDays(back.toLong())
            """{"label":"${date.format(DAY)}","meters":${byDay[date] ?: 0.0},"ahead":false}"""
        }
        val drivingDays = byDay.entries
            .sortedBy { it.key }
            .joinToString(",") { """{"date":"${it.key.format(DAY)}","meters":${it.value}}""" }
        val streak = streak(byDay.keys, today)
        val lastSeven = (6 downTo 0).joinToString(",") { back ->
            (byDay[today.minusDays(back.toLong())] ?: 0.0).let { if (it > 0.0) "true" else "false" }
        }
        fun best(meters: Double, seconds: Double, date: LocalDate, id: String) =
            """{"meters":$meters,"seconds":$seconds,"date":"${date.format(DAY)}","driveID":"$id","shape":[]}"""

        return buildString(4096) {
            append("""{"from":"${start.format(DAY)}"""")
            // `firstDay` and `joinedAt` have no default in the serializer: a null there makes the
            // whole object fail to deserialize and the entry is dropped from the cache.
            append(""","to":"${today.format(DAY)}","today":"${today.format(DAY)}","firstDay":"${(start).format(DAY)}",""")
            append(""""joinedAt":${drives.firstOrNull()?.start?.epochSecond ?: 0},""")
            append(""""meters":$totalMeters,"seconds":$totalSeconds,"drives":${drives.size},""")
            append(""""daysDriven":${byDay.size},"nightDrives":$night,""")
            append(""""climbedMeters":0.0,""")
            append(""""averageMeters":${if (drives.isEmpty()) 0.0 else totalMeters / drives.size},""")
            append(""""averageSeconds":${if (drives.isEmpty()) 0.0 else totalSeconds / drives.size},""")
            append(""""longestDrive":${longest?.let { best(it.meters, it.seconds, LocalDateTime.ofInstant(it.start, zone).toLocalDate(), it.id) } ?: "null"},""")
            append(""""change":0.0,"streak":$streak,"drivenToday":${(byDay[today] ?: 0.0) > 0.0},""")
            append(""""lastSeven":[$lastSeven],"secondsPerCar":{},"passengerSeconds":0.0,"passengerDrives":0,""")
            append(""""bars":[$bars],""")
            append(""""hourSeconds":[${hour.joinToString(",") { it.toString() }}],""")
            append(""""weekdaySeconds":[${weekday.joinToString(",") { it.toString() }}],""")
            append(""""drivingDays":[$drivingDays],""")
            append(""""longestEver":${longest?.let { best(it.meters, it.seconds, LocalDateTime.ofInstant(it.start, zone).toLocalDate(), it.id) } ?: "null"},""")
            append(""""longestTime":${longestTime?.let { best(it.meters, it.seconds, LocalDateTime.ofInstant(it.start, zone).toLocalDate(), it.id) } ?: "null"},""")
            append(""""biggestDay":${bestDay?.let { best(it.value, 0.0, it.key, "day") } ?: "null"},""")
            append(""""biggestWeek":${bestWeek?.let { best(it.value, 0.0, today, "week") } ?: "null"},""")
            append(""""biggestMonth":${bestMonth?.let { best(it.value, 0.0, today, "month") } ?: "null"},""")
            append(""""locked":[]}""")
        }
    }

    private fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var cursor = if (days.contains(today)) today else today.minusDays(1)
        var count = 0
        while (days.contains(cursor)) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }
}
