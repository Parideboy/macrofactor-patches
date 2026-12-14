package arpit.morphe.patches.tovo.premium

import java.time.LocalDate

/**
 * The server payload the app is fed in place of the one Tovo sends to free accounts.
 *
 * For a non-subscriber the backend answers with every dashboard field `null` and names the six
 * cards in `locked`, so the charts have nothing to draw. This is a complete, self-consistent
 * answer for the shape `com.worldexia.convoy.services.model.ServerStats` deserializes:
 *
 * - `bars` / `drivingDays` are `ServerStats.Bar(label, meters, ahead)` and
 *   `ServerStats.Day(date, meters)`; dates are `yyyy-MM-dd`, which is what `fi6.g` parses.
 * - `hourSeconds` (24) and `weekdaySeconds` (7) are plain numbers, read as `Number` by `p0.w`.
 * - `A`-`E` are `ServerStats.Best(meters, seconds, date, driveID, shape)`.
 * - `locked` is empty, which is what removes the `lock.fill` row from the six cards.
 *
 * `speedSeconds` is left out on purpose: its element type could not be established, and a wrong
 * shape makes the whole payload fail to deserialize.
 */
internal fun seededStatsJson(): String {
    val today = LocalDate.of(2026, 12, 14)
    val bars = (29 downTo 0).joinToString(",") { back ->
        val date = today.minusDays(back.toLong())
        """{"label":"$date","meters":${(600 + (back * 231) % 2900)}.0,"ahead":false}"""
    }
    // Ride-shaped hours: commute in, commute out, a long midday ride.
    val hourly = (0 until 24).joinToString(",") { hour ->
        val seconds = when (hour) {
            7, 8, 9 -> 5400.0
            12, 13 -> 2100.0
            17, 18, 19 -> 4800.0
            else -> 0.0
        }
        "$seconds"
    }
    val weekday = listOf(6120.0, 4980.0, 7440.0, 5280.0, 8100.0, 11220.0, 3060.0).joinToString(",")
    val drivingDays = (21 downTo 1 step 2).take(14).joinToString(",") { back ->
        val date = today.minusDays(back.toLong())
        """{"date":"$date","meters":${(980 + back * 41)}.0}"""
    }
    fun best(meters: Double, seconds: Double, date: String, id: String) =
        """{"meters":$meters,"seconds":$seconds,"date":"$date","driveID":"$id","shape":null}"""

    val json = """
        {
          "from":"2026-01-01","to":"$today","today":"$today","firstDay":null,
          "joinedAt":1797251393.148,
          "meters":48210.7,"seconds":148200.0,"drives":37,"daysDriven":19,"nightDrives":6,
          "climbedMeters":6120.0,"averageMeters":1303.0,"averageSeconds":4005.0,
          "longestDrive":${best(41230.0, 9840.0, "2026-11-02", "seed-ld")},
          "change":0.12,"streak":4,"drivenToday":true,
          "lastSeven":[true,false,true,true,false,true,true],
          "secondsPerCar":{"Honda CB500X":36000.0,"Yamaha MT-07":14400.0},
          "passengerSeconds":7320.0,"passengerDrives":5,
          "bars":[$bars],
          "hourSeconds":[$hourly],
          "weekdaySeconds":[$weekday],
          "drivingDays":[$drivingDays],
          "longestEver":${best(41230.0, 9840.0, "2026-11-02", "seed-le")},
          "longestTime":${best(38400.0, 12600.0, "2026-10-18", "seed-lt")},
          "biggestDay":${best(21800.0, 5400.0, "2026-11-02", "seed-bd")},
          "biggestWeek":${best(76400.0, 19800.0, "2026-11-08", "seed-bw")},
          "biggestMonth":${best(241000.0, 61200.0, "2026-11-30", "seed-bm")},
          "locked":[]
        }
    """.trimIndent()
    // A smali `const-string` holds one line, so the payload is compacted outside string literals.
    return buildString(json.length) {
        var quoted = false
        var escaped = false
        for (char in json) {
            when {
                escaped -> { append(char); escaped = false }
                char == '\\' && quoted -> { append(char); escaped = true }
                char == '"' -> { append(char); quoted = !quoted }
                quoted -> append(char)
                char.isWhitespace() -> Unit
                else -> append(char)
            }
        }
    }
}
