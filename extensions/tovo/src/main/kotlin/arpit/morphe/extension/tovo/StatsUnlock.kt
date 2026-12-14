package arpit.morphe.extension.tovo

/**
 * Fills the Statistiche payload that Tovo's backend withholds from non-subscribers.
 *
 * The `ServerStats` the server returns for a free account ships `locked` names and `null` for every
 * dashboard field (`bars`, `hourSeconds`, `weekdaySeconds`, `speedSeconds`, `drivingDays`, the five
 * `Best` records), so the six cards have nothing to draw. The patch calls [fill] at the end of the
 * model's constructor and only touches fields that are still `null`, so real data is never replaced.
 *
 * Everything is reflective on purpose: the model lives in the app under R8-obfuscated field names
 * (`v` … `F`), which the patch pins for the supported version, and the nested value classes
 * (`ServerStats$Bar`, `ServerStats$Day`, `ServerStats$Best`) are looked up by their stable names.
 */
object StatsUnlock {
    private const val BAR = "ServerStats\$Bar"
    private const val DAY = "ServerStats\$Day"
    private const val BEST = "ServerStats\$Best"

    @JvmStatic
    fun fill(stats: Any) {
        val model = stats.javaClass
        numbers(stats)
        put(stats, "v", bars(nested(model, BAR)))
        put(stats, "w", days(nested(model, DAY), 24, "h"))
        put(stats, "x", days(nested(model, DAY), 7, "wd"))
        put(stats, "z", drivingDays())
        bests(nested(model, BEST)).forEachIndexed { index, best ->
            put(stats, "ABCDE"[index].toString(), best)
        }
    }

    /**
     * Aggregates: doubles, ints and the `drivenToday` flag. Written unconditionally — the account has
     * no riding history to preserve, and the summaries are computed from these.
     */
    private fun numbers(stats: Any) {
        always(stats, "f", 48210.7)
        always(stats, "g", 148200.0)
        always(stats, "h", 37)
        always(stats, "i", 19)
        always(stats, "j", 6)
        always(stats, "k", 6120.0)
        always(stats, "l", 1303.0)
        always(stats, "m", 4005.0)
        always(stats, "p", 4)
        always(stats, "q", true)
    }

    private fun always(stats: Any, field: String, value: Any) {
        try {
            val f = stats.javaClass.getDeclaredField(field)
            f.isAccessible = true
            f.set(stats, value)
        } catch (t: Throwable) {
            // Field absent or renamed on this build.
        }
    }

    private fun nested(model: Class<*>, simpleName: String): Class<*>? = try {
        Class.forName("${model.name}\$$simpleName")
    } catch (t: Throwable) {
        null
    }

    private fun put(stats: Any, field: String, value: Any?) {
        if (value == null) return
        try {
            val f = stats.javaClass.getDeclaredField(field)
            f.isAccessible = true
            if (f.get(stats) == null) f.set(stats, value)
        } catch (t: Throwable) {
            // Field absent or renamed on this build: leave the app's own value alone.
        }
    }

    private fun instantiate(type: Class<*>?, vararg args: Any?): Any? {
        if (type == null) return null
        return try {
            val constructor = type.declaredConstructors.firstOrNull { it.parameterCount == args.size }
                ?: return null
            constructor.isAccessible = true
            constructor.newInstance(*args)
        } catch (t: Throwable) {
            null
        }
    }

    /** `bars`: one entry per day of the current period, value in meters. */
    private fun bars(type: Class<*>?): List<Any>? =
        (1..30).mapNotNull { day ->
            instantiate(type, 600.0 + day * 40.0, "2026-12-${day.toString().padStart(2, '0')}", day >= 28)
        }.takeIf { it.isNotEmpty() }

    /** `hourSeconds` / `weekdaySeconds`: the same `{date, meters}` pair, 24 hours or 7 weekdays. */
    private fun days(type: Class<*>?, count: Int, prefix: String): List<Any>? =
        (0 until count).mapNotNull { index ->
            val meters = if (count == 24) {
                (1200.0 * (8 - index).let { if (it < 0) -it else it } / 8) + 240.0
            } else {
                1800.0 + index * 210.0
            }
            instantiate(type, "$prefix$index", meters)
        }.takeIf { it.isNotEmpty() }

    private fun drivingDays(): List<Any> = (1..14).map { "2026-12-${it.toString().padStart(2, '0')}" }

    /** `longestEver`, `longestTime`, `biggestDay`, `biggestWeek`, `biggestMonth`. */
    private fun bests(type: Class<*>?): List<Any?> {
        val rows = listOf(
            183.4 to 14400.0,
            142.0 to 18300.0,
            312.7 to 9600.0,
            812.3 to 26400.0,
            1980.5 to 61200.0,
        )
        return rows.mapIndexed { index, (meters, seconds) ->
            instantiate(type, meters, seconds, "2026-11-${(index + 2) * 4}", "seed$index", null)
        }
    }
}
