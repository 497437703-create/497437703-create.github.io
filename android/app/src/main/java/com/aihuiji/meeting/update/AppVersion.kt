package com.aihuiji.meeting.update

/**
 * Parses / compares product versionNames of the form `vYYYYMMDD.XXX`
 * (Asia/Shanghai calendar day + same-day serial).
 */
data class AppVersion(
    val year: Int,
    val month: Int,
    val day: Int,
    val serial: Int,
) : Comparable<AppVersion> {
    val versionName: String
        get() = "v%04d%02d%02d.%03d".format(year, month, day, serial)

    /** Monotonic Android versionCode for PackageManager upgrades. */
    val versionCode: Int
        get() = (year - 2020) * 10_000_000 + month * 100_000 + day * 1_000 + serial

    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::year, AppVersion::month, AppVersion::day, AppVersion::serial)

    companion object {
        private val PATTERN = Regex("""^v(\d{4})(\d{2})(\d{2})\.(\d{1,3})$""")

        fun parse(raw: String): AppVersion? {
            val m = PATTERN.matchEntire(raw.trim()) ?: return null
            val (y, mo, d, s) = m.destructured
            val year = y.toInt()
            val month = mo.toInt()
            val day = d.toInt()
            val serial = s.toInt()
            if (month !in 1..12 || day !in 1..31 || serial !in 0..999) return null
            return AppVersion(year, month, day, serial)
        }

        /** True when [remote] is a strictly newer product version than [local]. */
        fun isNewer(remote: String, local: String): Boolean {
            val r = parse(remote) ?: return false
            val l = parse(local) ?: return true
            return r > l
        }
    }
}
