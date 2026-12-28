package com.focuswall.app.data

import com.focuswall.engine.Blocking
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.UsageKind
import kotlinx.serialization.Serializable

/** Contents of a backup file. Strict Mode, PINs and pairing secrets are left out on purpose. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = 1,
    val createdAt: Long,
    val settings: AppSettings,
    val quick: QuickBlock,
    val schedules: List<Blocking>,
    val usage: List<BackupUsage> = emptyList(),
) {
    companion object {
        const val FORMAT = "focuswall-backup"

        /** Null when the text is not a readable FocusWall backup. */
        fun parse(text: String): Backup? = runCatching { AppJson.decodeFromString(serializer(), text) }.getOrNull()
            ?.takeIf { it.format == FORMAT && it.version == 1 }
    }
}

@Serializable
data class BackupUsage(val h: Long, val k: UsageKind, val i: String, val m: Long, val l: Int, val b: Int)
